// Owner-side finance monitoring, transaction browsing, creator earnings,
// revenue reporting, and bounded CSV-export source data.
//
// Finance records are intentionally read through callables: Firestore rules
// keep payments and the earnings ledger private from client-wide queries.

const bootstrap = require("../bootstrap");
const {
    functions,
    admin,
    db,
    enforceRateLimit,
    requirePermission
} = bootstrap;

const SAFE_DOCUMENT_ID = /^[A-Za-z0-9_-]{1,128}$/;
const TRANSACTION_STATUSES = new Set(["ALL", "SUCCESS", "PENDING", "FAILED", "REFUNDED"]);
const DEFAULT_PAGE_SIZE = 50;
const MAX_PAGE_SIZE = 500;
const MAX_REPORT_RANGE_MS = 5 * 366 * 24 * 60 * 60 * 1000;
const RECENT_WINDOW_MS = 30 * 24 * 60 * 60 * 1000;

function payloadObject(data) {
    return data && typeof data === "object" && !Array.isArray(data) ? data : {};
}

function createFinanceHandlers({
    functions: functionSdk = functions,
    admin: firebaseAdmin = admin,
    db: firestore = db,
    enforceRateLimit: rateLimit = enforceRateLimit,
    requirePermission: checkPermission = requirePermission,
    logger = require("firebase-functions/logger")
} = {}) {
    function amount(value) {
        const parsed = Number(value);
        return Number.isFinite(parsed) ? parsed : 0;
    }

    function roundMoney(value) {
        return Math.round((value + Number.EPSILON) * 100) / 100;
    }

    function roundCreatorSummary(summary) {
        for (const key of [
            "totalSales", "gatewayFees", "netAfterFees", "creatorEarnings", "availableEarnings",
            "settledEarnings", "refundedCreatorShare", "platformShare"
        ]) summary[key] = roundMoney(summary[key]);
        return summary;
    }

    function timestampMillis(value) {
        if (value && typeof value.toMillis === "function") return value.toMillis();
        if (value && typeof value.toDate === "function") return value.toDate().getTime();
        if (value instanceof Date) return value.getTime();
        if (typeof value === "number" && Number.isFinite(value)) return value;
        if (typeof value === "string") {
            const parsed = Date.parse(value);
            return Number.isFinite(parsed) ? parsed : 0;
        }
        return 0;
    }

    function safeText(value, maxLength = 200) {
        return typeof value === "string" ? value.trim().slice(0, maxLength) : "";
    }

    function validateRange(data = {}, { required = false } = {}) {
        data = payloadObject(data);
        const fromMillis = data.fromMillis == null ? null : Number(data.fromMillis);
        const toMillis = data.toMillis == null ? null : Number(data.toMillis);
        if ((required && (fromMillis == null || toMillis == null)) ||
            (fromMillis != null && !Number.isFinite(fromMillis)) ||
            (toMillis != null && !Number.isFinite(toMillis))) {
            throw new functionSdk.https.HttpsError(
                "invalid-argument",
                "A valid start and end date are required."
            );
        }
        if (fromMillis != null && toMillis != null &&
            (fromMillis < 0 || toMillis <= fromMillis || toMillis - fromMillis > MAX_REPORT_RANGE_MS)) {
            throw new functionSdk.https.HttpsError(
                "invalid-argument",
                "Date range must be positive and no longer than five years."
            );
        }
        return { fromMillis, toMillis };
    }

    function validatePageSize(value) {
        const parsed = Number(value);
        if (!Number.isInteger(parsed) || parsed < 1 || parsed > MAX_PAGE_SIZE) {
            throw new functionSdk.https.HttpsError(
                "invalid-argument",
                `pageSize must be between 1 and ${MAX_PAGE_SIZE}.`
            );
        }
        return parsed;
    }

    function addCreatedAtRange(query, range) {
        if (range.fromMillis != null) {
            query = query.where(
                "createdAt",
                ">=",
                firebaseAdmin.firestore.Timestamp.fromMillis(range.fromMillis)
            );
        }
        if (range.toMillis != null) {
            query = query.where(
                "createdAt",
                "<=",
                firebaseAdmin.firestore.Timestamp.fromMillis(range.toMillis)
            );
        }
        return query;
    }

    function mapPayment(snapshot) {
        const data = snapshot.data() || {};
        return {
            documentId: snapshot.id,
            paymentId: safeText(data.paymentId, 128) || snapshot.id,
            userId: safeText(data.userId, 128),
            itemId: safeText(data.itemId, 160),
            amount: amount(data.amount),
            basePrice: amount(data.basePrice),
            couponId: safeText(data.couponId, 128),
            couponCode: safeText(data.couponCode, 80),
            couponDiscount: amount(data.couponDiscount),
            coinsUsed: amount(data.coinsUsed),
            coinDiscount: amount(data.coinDiscount),
            status: safeText(data.status, 32).toUpperCase() || "UNKNOWN",
            razorpayOrderId: safeText(data.razorpayOrderId, 128),
            razorpayPaymentId: safeText(data.razorpayPaymentId, 128),
            createdAtMillis: timestampMillis(data.createdAt),
            updatedAtMillis: timestampMillis(data.updatedAt)
        };
    }

    function mapLedger(snapshot) {
        const data = snapshot.data() || {};
        return {
            entryId: safeText(data.entryId, 128) || snapshot.id,
            paymentId: safeText(data.paymentId, 128),
            creatorId: safeText(data.creatorId, 128),
            itemId: safeText(data.itemId, 160),
            totalAmount: amount(data.totalAmount),
            razorpayFee: amount(data.razorpayFee),
            gstOnFee: amount(data.gstOnFee),
            netAmount: amount(data.netAmount),
            creatorShare: amount(data.creatorShare),
            ownerShare: amount(data.ownerShare),
            status: safeText(data.status, 32).toUpperCase() || "EARNED",
            createdAtMillis: timestampMillis(data.createdAt)
        };
    }

    function addLedgerToSummary(summary, entry) {
        summary.entryCount += 1;
        summary.totalSales += entry.totalAmount;
        summary.gatewayFees += entry.razorpayFee + entry.gstOnFee;
        summary.netAfterFees += entry.netAmount;
        if (entry.status === "REFUNDED") {
            summary.refundedCount += 1;
            summary.refundedCreatorShare += entry.creatorShare;
            return;
        }
        if (entry.status !== "EARNED" && entry.status !== "SETTLED") return;
        summary.creatorEarnings += entry.creatorShare;
        summary.platformShare += entry.ownerShare;
        if (entry.status === "EARNED") summary.availableEarnings += entry.creatorShare;
        if (entry.status === "SETTLED") summary.settledEarnings += entry.creatorShare;
    }

    function emptyCreatorSummary(creatorId, creatorName = "") {
        return {
            creatorId,
            creatorName,
            entryCount: 0,
            refundedCount: 0,
            totalSales: 0,
            gatewayFees: 0,
            netAfterFees: 0,
            creatorEarnings: 0,
            availableEarnings: 0,
            settledEarnings: 0,
            refundedCreatorShare: 0,
            platformShare: 0
        };
    }

    async function getCursorSnapshot(collectionName, cursorId) {
        if (cursorId == null || cursorId === "") return null;
        if (typeof cursorId !== "string" || !SAFE_DOCUMENT_ID.test(cursorId)) {
            throw new functionSdk.https.HttpsError("invalid-argument", "Invalid page cursor.");
        }
        const snapshot = await firestore.collection(collectionName).doc(cursorId).get();
        if (!snapshot.exists) {
            throw new functionSdk.https.HttpsError("invalid-argument", "Page cursor is no longer available.");
        }
        return snapshot;
    }

    async function getFinanceDashboard(callerId, data = {}) {
        await rateLimit({ action: "getFinanceDashboard", userId: callerId, windowMs: 60000, maxPerWindow: 10 });
        await checkPermission(callerId, "VIEW_TRANSACTIONS");

        try {
            const [paymentSnapshot, ledgerSnapshot] = await Promise.all([
                firestore.collection("payments").get(),
                firestore.collection("earningsLedger").get()
            ]);
            const now = Date.now();
            const recentThreshold = now - RECENT_WINDOW_MS;
            const payments = paymentSnapshot.docs.map(mapPayment);
            const ledgerEntries = ledgerSnapshot.docs.map(mapLedger);

            const aggregatePayments = (rows) => {
                const stats = {
                    transactionCount: rows.length,
                    successfulCount: 0,
                    pendingCount: 0,
                    failedCount: 0,
                    refundedCount: 0,
                    grossRevenue: 0,
                    refundAmount: 0,
                    netRevenue: 0
                };
                for (const payment of rows) {
                    if (payment.status === "SUCCESS") {
                        stats.successfulCount += 1;
                        stats.grossRevenue += payment.amount;
                        stats.netRevenue += payment.amount;
                    } else if (payment.status === "PENDING") {
                        stats.pendingCount += 1;
                    } else if (payment.status === "FAILED") {
                        stats.failedCount += 1;
                    } else if (payment.status === "REFUNDED") {
                        stats.refundedCount += 1;
                        stats.grossRevenue += payment.amount;
                        stats.refundAmount += payment.amount;
                    }
                }
                for (const key of ["grossRevenue", "refundAmount", "netRevenue"]) stats[key] = roundMoney(stats[key]);
                return stats;
            };
            const allTime = aggregatePayments(payments);
            const recent = aggregatePayments(payments.filter((payment) => payment.createdAtMillis >= recentThreshold));
            const ledgerSummary = emptyCreatorSummary("");
            for (const entry of ledgerEntries) addLedgerToSummary(ledgerSummary, entry);

            const recentTransactions = payments
                .slice()
                .sort((a, b) => b.createdAtMillis - a.createdAtMillis || b.documentId.localeCompare(a.documentId))
                .slice(0, 12);

            return {
                success: true,
                allTime,
                last30Days: recent,
                ledger: {
                    entryCount: ledgerSummary.entryCount,
                    refundedCount: ledgerSummary.refundedCount,
                    creatorEarnings: roundMoney(ledgerSummary.creatorEarnings),
                    availableEarnings: roundMoney(ledgerSummary.availableEarnings),
                    settledEarnings: roundMoney(ledgerSummary.settledEarnings),
                    platformShare: roundMoney(ledgerSummary.platformShare),
                    gatewayFees: roundMoney(ledgerSummary.gatewayFees)
                },
                recentTransactions
            };
        } catch (error) {
            if (error instanceof functionSdk.https.HttpsError) throw error;
            logger.error("Failed to build finance dashboard:", error);
            throw new functionSdk.https.HttpsError("internal", "Failed to load finance dashboard.");
        }
    }

    async function listTransactions(callerId, data = {}, permission = "VIEW_TRANSACTIONS", actionName = "getFinanceTransactions") {
        data = payloadObject(data);
        await rateLimit({ action: actionName, userId: callerId, windowMs: 60000, maxPerWindow: 60 });
        await checkPermission(callerId, permission);

        const status = safeText(data.status, 32).toUpperCase() || "ALL";
        if (!TRANSACTION_STATUSES.has(status)) {
            throw new functionSdk.https.HttpsError("invalid-argument", "Unsupported transaction status filter.");
        }
        const range = validateRange(data);
        const pageSize = validatePageSize(data.pageSize == null ? DEFAULT_PAGE_SIZE : data.pageSize);
        const cursor = await getCursorSnapshot("payments", data.cursorId);
        if (cursor) {
            const cursorData = cursor.data() || {};
            const cursorDate = timestampMillis(cursorData.createdAt);
            if ((status !== "ALL" && safeText(cursorData.status, 32).toUpperCase() !== status) ||
                (range.fromMillis != null && cursorDate < range.fromMillis) ||
                (range.toMillis != null && cursorDate > range.toMillis)) {
                throw new functionSdk.https.HttpsError("invalid-argument", "Page cursor does not match the transaction query.");
            }
        }

        try {
            let query = firestore.collection("payments");
            if (status !== "ALL") query = query.where("status", "==", status);
            query = addCreatedAtRange(query, range)
                .orderBy("createdAt", "desc")
                .orderBy(firebaseAdmin.firestore.FieldPath.documentId(), "desc");
            if (cursor) query = query.startAfter(cursor);

            const snapshot = await query.limit(pageSize + 1).get();
            const hasMore = snapshot.docs.length > pageSize;
            const pageDocs = snapshot.docs.slice(0, pageSize);
            return {
                success: true,
                rows: pageDocs.map(mapPayment),
                hasMore,
                nextCursor: hasMore && pageDocs.length ? pageDocs[pageDocs.length - 1].id : null
            };
        } catch (error) {
            if (error instanceof functionSdk.https.HttpsError) throw error;
            logger.error("Failed to load finance transactions:", error);
            throw new functionSdk.https.HttpsError("internal", "Failed to load transactions.");
        }
    }

    async function getFinanceTransactions(callerId, data = {}) {
        return listTransactions(callerId, data, "VIEW_TRANSACTIONS", "getFinanceTransactions");
    }

    async function exportFinanceTransactions(callerId, data = {}) {
        data = payloadObject(data);
        const range = validateRange(data, { required: true });
        return listTransactions(callerId, { ...data, ...range, pageSize: data.pageSize == null ? MAX_PAGE_SIZE : data.pageSize }, "EXPORT_FINANCIAL_REPORTS", "exportFinanceTransactions");
    }

    async function getCreatorEarnings(callerId, _data = {}) {
        await rateLimit({ action: "getCreatorEarnings", userId: callerId, windowMs: 60000, maxPerWindow: 10 });
        await checkPermission(callerId, "VIEW_CREATOR_EARNINGS");

        try {
            const [ledgerSnapshot, userSnapshot] = await Promise.all([
                firestore.collection("earningsLedger").get(),
                firestore.collection("users").get()
            ]);
            const users = new Map(userSnapshot.docs.map((doc) => [doc.id, doc.data() || {}]));
            const groups = new Map();
            for (const snapshot of ledgerSnapshot.docs) {
                const entry = mapLedger(snapshot);
                if (!entry.creatorId || entry.creatorId === "system") continue;
                if (!groups.has(entry.creatorId)) {
                    const user = users.get(entry.creatorId) || {};
                    groups.set(entry.creatorId, emptyCreatorSummary(
                        entry.creatorId,
                        safeText(user.displayName || user.name, 120) || "Creator"
                    ));
                }
                addLedgerToSummary(groups.get(entry.creatorId), entry);
            }
            const creators = [...groups.values()]
                .map(roundCreatorSummary)
                .sort((a, b) => b.creatorEarnings - a.creatorEarnings || a.creatorName.localeCompare(b.creatorName));
            const totals = creators.reduce((total, creator) => {
                for (const key of [
                    "entryCount", "refundedCount", "totalSales", "gatewayFees", "netAfterFees",
                    "creatorEarnings", "availableEarnings", "settledEarnings", "refundedCreatorShare", "platformShare"
                ]) total[key] += creator[key];
                return total;
            }, emptyCreatorSummary("TOTAL", "All creators"));
            return { success: true, creators, totals: roundCreatorSummary(totals) };
        } catch (error) {
            if (error instanceof functionSdk.https.HttpsError) throw error;
            logger.error("Failed to load creator earnings summaries:", error);
            throw new functionSdk.https.HttpsError("internal", "Failed to load creator earnings.");
        }
    }

    async function getCreatorEarningsSheet(callerId, data = {}) {
        data = payloadObject(data);
        await rateLimit({ action: "getCreatorEarningsSheet", userId: callerId, windowMs: 60000, maxPerWindow: 20 });
        await checkPermission(callerId, "VIEW_CREATOR_EARNINGS");
        const creatorId = safeText(data.creatorId, 128);
        if (!SAFE_DOCUMENT_ID.test(creatorId)) {
            throw new functionSdk.https.HttpsError("invalid-argument", "A valid creatorId is required.");
        }
        const pageSize = validatePageSize(data.pageSize == null ? DEFAULT_PAGE_SIZE : data.pageSize);
        const cursor = await getCursorSnapshot("earningsLedger", data.cursorId);
        if (cursor && safeText((cursor.data() || {}).creatorId, 128) !== creatorId) {
            throw new functionSdk.https.HttpsError("invalid-argument", "Page cursor does not belong to this creator.");
        }

        try {
            const creatorRef = firestore.collection("users").doc(creatorId);
            const [creatorSnapshot, ledgerSnapshot] = await Promise.all([
                creatorRef.get(),
                firestore.collection("earningsLedger").where("creatorId", "==", creatorId).get()
            ]);
            const creator = creatorSnapshot.exists ? creatorSnapshot.data() || {} : {};
            const summary = emptyCreatorSummary(
                creatorId,
                safeText(creator.displayName || creator.name, 120) || "Creator"
            );
            for (const snapshot of ledgerSnapshot.docs) addLedgerToSummary(summary, mapLedger(snapshot));

            let query = firestore.collection("earningsLedger")
                .where("creatorId", "==", creatorId)
                .orderBy("createdAt", "desc")
                .orderBy(firebaseAdmin.firestore.FieldPath.documentId(), "desc");
            if (cursor) query = query.startAfter(cursor);
            const page = await query.limit(pageSize + 1).get();
            const hasMore = page.docs.length > pageSize;
            const pageDocs = page.docs.slice(0, pageSize);
            return {
                success: true,
                summary: roundCreatorSummary(summary),
                rows: pageDocs.map(mapLedger),
                hasMore,
                nextCursor: hasMore && pageDocs.length ? pageDocs[pageDocs.length - 1].id : null
            };
        } catch (error) {
            if (error instanceof functionSdk.https.HttpsError) throw error;
            logger.error("Failed to load creator earnings sheet:", error);
            throw new functionSdk.https.HttpsError("internal", "Failed to load creator earnings sheet.");
        }
    }

    async function getRevenueReport(callerId, data = {}) {
        data = payloadObject(data);
        await rateLimit({ action: "getRevenueReport", userId: callerId, windowMs: 60000, maxPerWindow: 10 });
        await checkPermission(callerId, "EXPORT_FINANCIAL_REPORTS");
        const range = validateRange(data, { required: true });

        try {
            const [paymentSnapshot, ledgerSnapshot] = await Promise.all([
                firestore.collection("payments").get(),
                firestore.collection("earningsLedger").get()
            ]);
            const days = new Map();
            const dayBucket = (millis) => {
                const key = new Date(millis).toISOString().slice(0, 10);
                if (!days.has(key)) days.set(key, {
                    date: key,
                    grossRevenue: 0,
                    refundAmount: 0,
                    netRevenue: 0,
                    successfulPayments: 0,
                    refundedPayments: 0,
                    creatorEarnings: 0,
                    platformShare: 0,
                    gatewayFees: 0
                });
                return days.get(key);
            };
            const inRange = (millis) => millis > 0 && millis >= range.fromMillis && millis <= range.toMillis;
            let grossRevenue = 0;
            let refundAmount = 0;
            let netRevenue = 0;
            let successfulPayments = 0;
            let refundedPayments = 0;

            for (const snapshot of paymentSnapshot.docs) {
                const payment = mapPayment(snapshot);
                if ((payment.status === "SUCCESS" || payment.status === "REFUNDED") && inRange(payment.createdAtMillis)) {
                    const bucket = dayBucket(payment.createdAtMillis);
                    bucket.grossRevenue += payment.amount;
                    grossRevenue += payment.amount;
                    if (payment.status === "SUCCESS") {
                        bucket.netRevenue += payment.amount;
                        bucket.successfulPayments += 1;
                        netRevenue += payment.amount;
                        successfulPayments += 1;
                    }
                }
                if (payment.status === "REFUNDED") {
                    const refundDate = payment.updatedAtMillis || payment.createdAtMillis;
                    if (inRange(refundDate)) {
                        const bucket = dayBucket(refundDate);
                        bucket.refundAmount += payment.amount;
                        bucket.refundedPayments += 1;
                        refundAmount += payment.amount;
                        refundedPayments += 1;
                    }
                }
            }

            let creatorEarnings = 0;
            let platformShare = 0;
            let gatewayFees = 0;
            for (const snapshot of ledgerSnapshot.docs) {
                const entry = mapLedger(snapshot);
                if (!inRange(entry.createdAtMillis)) continue;
                const bucket = dayBucket(entry.createdAtMillis);
                bucket.gatewayFees += entry.razorpayFee + entry.gstOnFee;
                gatewayFees += entry.razorpayFee + entry.gstOnFee;
                if (entry.status !== "EARNED" && entry.status !== "SETTLED") continue;
                bucket.creatorEarnings += entry.creatorShare;
                bucket.platformShare += entry.ownerShare;
                creatorEarnings += entry.creatorShare;
                platformShare += entry.ownerShare;
            }

            for (const bucket of days.values()) {
                bucket.netRevenue = bucket.grossRevenue - bucket.refundAmount;
            }
            netRevenue = grossRevenue - refundAmount;
            const daily = [...days.values()]
                .map((bucket) => {
                    for (const key of ["grossRevenue", "refundAmount", "netRevenue", "creatorEarnings", "platformShare", "gatewayFees"]) {
                        bucket[key] = roundMoney(bucket[key]);
                    }
                    return bucket;
                })
                .sort((a, b) => a.date.localeCompare(b.date));
            return {
                success: true,
                fromMillis: range.fromMillis,
                toMillis: range.toMillis,
                grossRevenue: roundMoney(grossRevenue),
                refundAmount: roundMoney(refundAmount),
                netRevenue: roundMoney(netRevenue),
                successfulPayments,
                refundedPayments,
                creatorEarnings: roundMoney(creatorEarnings),
                platformShare: roundMoney(platformShare),
                gatewayFees: roundMoney(gatewayFees),
                daily
            };
        } catch (error) {
            if (error instanceof functionSdk.https.HttpsError) throw error;
            logger.error("Failed to create revenue report:", error);
            throw new functionSdk.https.HttpsError("internal", "Failed to create revenue report.");
        }
    }

    return {
        getFinanceDashboard,
        getFinanceTransactions,
        getCreatorEarnings,
        getCreatorEarningsSheet,
        getRevenueReport,
        exportFinanceTransactions
    };
}

const handlers = createFinanceHandlers();

module.exports = {
    createFinanceHandlers,
    getFinanceDashboard: handlers.getFinanceDashboard,
    getFinanceTransactions: handlers.getFinanceTransactions,
    getCreatorEarnings: handlers.getCreatorEarnings,
    getCreatorEarningsSheet: handlers.getCreatorEarningsSheet,
    getRevenueReport: handlers.getRevenueReport,
    exportFinanceTransactions: handlers.exportFinanceTransactions
};
