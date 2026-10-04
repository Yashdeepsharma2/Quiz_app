// Owner-side payout decisions. Approval, ledger settlement, creator notice,
// and immutable settlement audit rows commit in one Firestore transaction.
// A separate create trigger fans the audit event out to administrator inboxes.

const bootstrap = require("../bootstrap");
const { functions, admin, db, enforceRateLimit, requirePermission } = bootstrap;

function createPayoutHandlers({
    functions: functionSdk = functions,
    admin: firebaseAdmin = admin,
    db: firestore = db,
    enforceRateLimit: rateLimit = enforceRateLimit,
    requirePermission: checkPermission = requirePermission
} = {}) {
    async function processPayoutApproval(callerId, data) {
        await rateLimit({ action: "processPayoutApproval", userId: callerId, windowMs: 60000, maxPerWindow: 30 });
        await checkPermission(callerId, "MANAGE_PAYOUTS");

        const { requestId, decision } = data || {};
        if (typeof requestId !== "string" || !/^[A-Za-z0-9_-]{1,128}$/.test(requestId)) {
            throw new functionSdk.https.HttpsError("invalid-argument", "Missing or invalid requestId.");
        }
        if (decision !== "APPROVED" && decision !== "REJECTED") {
            throw new functionSdk.https.HttpsError("invalid-argument", "decision must be APPROVED or REJECTED.");
        }

        const requestRef = firestore.collection("payoutRequests").doc(requestId);
        const auditId = `${requestId}_${decision.toLowerCase()}`;
        const auditRef = firestore.collection("settlementAudits").doc(auditId);
        const systemLogRef = firestore.collection("systemLogs").doc(`payout_${auditId}`);
        const creatorNotificationRef = firestore.collection("userNotifications").doc();

        return firestore.runTransaction(async (tx) => {
            const reqSnap = await tx.get(requestRef);
            if (!reqSnap.exists) {
                throw new functionSdk.https.HttpsError("not-found", "Payout request not found.");
            }
            const req = reqSnap.data() || {};
            if (req.status !== "PENDING") {
                throw new functionSdk.https.HttpsError(
                    "failed-precondition",
                    `Request is already ${req.status}; cannot transition.`
                );
            }

            const amount = Math.round(Number(req.amount) * 100) / 100;
            if (!Number.isFinite(amount) || amount <= 0 || typeof req.creatorId !== "string" || !req.creatorId.trim()) {
                throw new functionSdk.https.HttpsError("failed-precondition", "Payout request has invalid creator or amount data.");
            }
            const processedAt = firebaseAdmin.firestore.FieldValue.serverTimestamp();
            const auditBase = {
                auditId,
                requestId,
                creatorId: req.creatorId,
                amount,
                currency: "INR",
                decision,
                processedBy: callerId,
                processedAt,
                createdAt: processedAt
            };
            const logBase = {
                timestamp: processedAt,
                actorId: callerId,
                actorRole: "OWNER/ADMIN",
                action: decision === "APPROVED" ? "PAYOUT_SETTLED" : "PAYOUT_REJECTED",
                targetType: "PAYOUT_REQUEST",
                targetId: requestId,
                description: decision === "APPROVED"
                    ? `Approved and settled payout of ₹${amount.toFixed(2)}.`
                    : `Rejected payout request of ₹${amount.toFixed(2)}.`,
                metadata: { creatorId: req.creatorId, amount, decision, auditId }
            };

            if (decision === "REJECTED") {
                tx.update(requestRef, {
                    status: "REJECTED",
                    processedAt,
                    processedBy: callerId
                });
                tx.create(auditRef, {
                    ...auditBase,
                    settlementStatus: "REJECTED",
                    settledAmount: 0,
                    ledgerEntryIds: [],
                    remainderEntryIds: []
                });
                tx.create(systemLogRef, logBase);
                tx.create(creatorNotificationRef, {
                    notificationId: creatorNotificationRef.id,
                    userId: req.creatorId,
                    title: "Payout request rejected",
                    message: `Your payout request of ₹${amount.toFixed(2)} was rejected.`,
                    type: "EARNING",
                    isRead: false,
                    createdAt: processedAt,
                    routing: { route: "my_earnings" }
                });
                return { success: true, decision: "REJECTED", auditId };
            }

            // Read every earned ledger row before scheduling transaction writes.
            const ledgerQuery = await tx.get(
                firestore.collection("earningsLedger")
                    .where("creatorId", "==", req.creatorId)
                    .where("status", "==", "EARNED")
                    .orderBy("createdAt", "asc")
            );
            const earnedDocs = ledgerQuery.docs;
            const totalEarned = earnedDocs.reduce(
                (sum, doc) => sum + (Number(doc.data().creatorShare) || 0),
                0
            );
            if (totalEarned + 0.01 < amount) {
                throw new functionSdk.https.HttpsError(
                    "failed-precondition",
                    `Creator has only ₹${totalEarned.toFixed(2)} available; cannot pay out ₹${amount.toFixed(2)}.`
                );
            }

            let remaining = amount;
            let settledAmount = 0;
            const ledgerEntryIds = [];
            const remainderEntryIds = [];
            for (const ledgerDoc of earnedDocs) {
                if (remaining <= 0.01) break;
                const entry = ledgerDoc.data();
                const share = Number(entry.creatorShare) || 0;
                if (share <= remaining + 0.01) {
                    tx.update(ledgerDoc.ref, { status: "SETTLED" });
                    ledgerEntryIds.push(ledgerDoc.id);
                    settledAmount += share;
                    remaining -= share;
                } else {
                    // Split the last entry so the remainder remains available.
                    const remainder = share - remaining;
                    const remainderRef = firestore.collection("earningsLedger").doc();
                    tx.set(remainderRef, {
                        ...entry,
                        entryId: remainderRef.id,
                        creatorShare: remainder,
                        status: "EARNED",
                        createdAt: firebaseAdmin.firestore.FieldValue.serverTimestamp()
                    });
                    tx.update(ledgerDoc.ref, {
                        creatorShare: remaining,
                        status: "SETTLED"
                    });
                    ledgerEntryIds.push(ledgerDoc.id);
                    remainderEntryIds.push(remainderRef.id);
                    settledAmount += remaining;
                    remaining = 0;
                }
            }

            tx.update(requestRef, {
                status: "APPROVED",
                processedAt,
                processedBy: callerId
            });
            tx.create(auditRef, {
                ...auditBase,
                settlementStatus: "SETTLED",
                settledAmount: Math.round(settledAmount * 100) / 100,
                ledgerEntryIds,
                remainderEntryIds
            });
            tx.create(systemLogRef, {
                ...logBase,
                metadata: {
                    ...logBase.metadata,
                    settledAmount: Math.round(settledAmount * 100) / 100,
                    ledgerEntryIds,
                    remainderEntryIds
                }
            });
            tx.create(creatorNotificationRef, {
                notificationId: creatorNotificationRef.id,
                userId: req.creatorId,
                title: "Payout approved",
                message: `Your payout of ₹${amount.toFixed(2)} has been approved.`,
                type: "EARNING",
                isRead: false,
                createdAt: processedAt,
                routing: { route: "my_earnings" }
            });

            return { success: true, decision: "APPROVED", auditId };
        });
    }

    async function markPayoutPaid(callerId, data) {
        await rateLimit({ action: "markPayoutPaid", userId: callerId, windowMs: 60000, maxPerWindow: 30 });
        await checkPermission(callerId, "MANAGE_PAYOUTS");

        const payload = data && typeof data === "object" ? data : {};
        const { requestId } = payload;
        const paymentReference = typeof payload.paymentReference === "string"
            ? payload.paymentReference.trim()
            : "";
        if (typeof requestId !== "string" || !/^[A-Za-z0-9_-]{1,128}$/.test(requestId)) {
            throw new functionSdk.https.HttpsError("invalid-argument", "Missing or invalid requestId.");
        }
        if (paymentReference.length < 3 || paymentReference.length > 128 || !/^[A-Za-z0-9._/-]+$/.test(paymentReference)) {
            throw new functionSdk.https.HttpsError(
                "invalid-argument",
                "A valid transfer reference (3–128 letters, numbers, dot, slash, dash or underscore) is required."
            );
        }
        if (payload.verifiedPayoutDetails !== true) {
            throw new functionSdk.https.HttpsError("failed-precondition", "Confirm that the creator payout destination was verified.");
        }

        const requestRef = firestore.collection("payoutRequests").doc(requestId);
        const auditRef = firestore.collection("settlementAudits").doc();
        const systemLogRef = firestore.collection("systemLogs").doc();
        const creatorNotificationRef = firestore.collection("userNotifications").doc();

        return firestore.runTransaction(async (tx) => {
            const requestSnapshot = await tx.get(requestRef);
            if (!requestSnapshot.exists) {
                throw new functionSdk.https.HttpsError("not-found", "Payout request not found.");
            }
            const request = requestSnapshot.data() || {};
            if (request.status !== "APPROVED") {
                throw new functionSdk.https.HttpsError(
                    "failed-precondition",
                    `Only an approved payout can be marked paid; current status is ${request.status || "unknown"}.`
                );
            }
            const creatorId = typeof request.creatorId === "string" ? request.creatorId.trim() : "";
            const amount = Math.round(Number(request.amount) * 100) / 100;
            if (!creatorId || !Number.isFinite(amount) || amount <= 0) {
                throw new functionSdk.https.HttpsError("failed-precondition", "Payout request has invalid creator or amount data.");
            }

            const payoutDetailsSnapshot = await tx.get(firestore.collection("creatorPayoutDetails").doc(creatorId));
            const payoutDetails = payoutDetailsSnapshot.exists ? payoutDetailsSnapshot.data() || {} : {};
            if (!payoutDetailsSnapshot.exists ||
                (typeof payoutDetails.upiId !== "string" || !payoutDetails.upiId.trim()) &&
                (typeof payoutDetails.bankDetails !== "string" || !payoutDetails.bankDetails.trim())) {
                throw new functionSdk.https.HttpsError(
                    "failed-precondition",
                    "Creator has no UPI ID or bank details on file."
                );
            }

            const processedAt = firebaseAdmin.firestore.FieldValue.serverTimestamp();
            const auditId = auditRef.id;
            tx.update(requestRef, {
                status: "PAID",
                paidAt: processedAt,
                paidBy: callerId,
                paymentReference,
                payoutVerificationConfirmed: true
            });
            tx.create(auditRef, {
                auditId,
                auditType: "PAYOUT",
                requestId,
                creatorId,
                amount,
                currency: "INR",
                decision: "PAID",
                settlementStatus: "PAID",
                processedBy: callerId,
                processedAt,
                createdAt: processedAt,
                paymentReference,
                payoutDestinationReviewed: true,
                ledgerChanged: false
            });
            tx.create(systemLogRef, {
                timestamp: processedAt,
                actorId: callerId,
                actorRole: "OWNER/ADMIN",
                action: "PAYOUT_MARKED_PAID",
                targetType: "PAYOUT_REQUEST",
                targetId: requestId,
                description: `Marked creator payout of ₹${amount.toFixed(2)} paid; reference ${paymentReference}.`,
                metadata: {
                    creatorId,
                    amount,
                    requestId,
                    paymentReference,
                    payoutDestinationReviewed: true,
                    ledgerChanged: false
                }
            });
            tx.create(creatorNotificationRef, {
                notificationId: creatorNotificationRef.id,
                userId: creatorId,
                title: "Payout marked as paid",
                message: `Your approved payout of ₹${amount.toFixed(2)} has been marked paid.`,
                type: "EARNING",
                isRead: false,
                createdAt: processedAt,
                routing: { route: "my_earnings" }
            });
            return { success: true, requestId, status: "PAID", auditId };
        });
    }

    async function revertPayoutPaid(callerId, data) {
        await rateLimit({ action: "revertPayoutPaid", userId: callerId, windowMs: 60000, maxPerWindow: 20 });
        await checkPermission(callerId, "MANAGE_PAYOUTS");

        const payload = data && typeof data === "object" ? data : {};
        const { requestId } = payload;
        const reason = typeof payload.reason === "string" ? payload.reason.trim() : "";
        if (typeof requestId !== "string" || !/^[A-Za-z0-9_-]{1,128}$/.test(requestId)) {
            throw new functionSdk.https.HttpsError("invalid-argument", "Missing or invalid requestId.");
        }
        if (reason.length < 8 || reason.length > 500) {
            throw new functionSdk.https.HttpsError("invalid-argument", "A reversal reason between 8 and 500 characters is required.");
        }

        const requestRef = firestore.collection("payoutRequests").doc(requestId);
        const auditRef = firestore.collection("settlementAudits").doc();
        const systemLogRef = firestore.collection("systemLogs").doc();
        const creatorNotificationRef = firestore.collection("userNotifications").doc();

        return firestore.runTransaction(async (tx) => {
            const requestSnapshot = await tx.get(requestRef);
            if (!requestSnapshot.exists) {
                throw new functionSdk.https.HttpsError("not-found", "Payout request not found.");
            }
            const request = requestSnapshot.data() || {};
            if (request.status !== "PAID") {
                throw new functionSdk.https.HttpsError(
                    "failed-precondition",
                    `Only a paid payout status can be reverted; current status is ${request.status || "unknown"}.`
                );
            }
            const creatorId = typeof request.creatorId === "string" ? request.creatorId.trim() : "";
            const amount = Math.round(Number(request.amount) * 100) / 100;
            if (!creatorId || !Number.isFinite(amount) || amount <= 0) {
                throw new functionSdk.https.HttpsError("failed-precondition", "Payout request has invalid creator or amount data.");
            }

            const revertedAt = firebaseAdmin.firestore.FieldValue.serverTimestamp();
            const auditId = auditRef.id;
            tx.update(requestRef, {
                status: "APPROVED",
                payoutStatusRevertedAt: revertedAt,
                payoutStatusRevertedBy: callerId,
                payoutStatusRevertReason: reason
            });
            tx.create(auditRef, {
                auditId,
                auditType: "PAYOUT",
                requestId,
                creatorId,
                amount,
                currency: "INR",
                decision: "REVERTED",
                previousStatus: "PAID",
                settlementStatus: "APPROVED",
                processedBy: callerId,
                processedAt: revertedAt,
                createdAt: revertedAt,
                paymentReference: typeof request.paymentReference === "string" ? request.paymentReference : "",
                reason,
                ledgerChanged: false
            });
            tx.create(systemLogRef, {
                timestamp: revertedAt,
                actorId: callerId,
                actorRole: "OWNER/ADMIN",
                action: "PAYOUT_PAYMENT_STATUS_REVERTED",
                targetType: "PAYOUT_REQUEST",
                targetId: requestId,
                description: `Reverted the paid marker for payout ${requestId} to APPROVED. Earnings ledger remains settled. Reason: ${reason}`,
                metadata: {
                    creatorId,
                    amount,
                    requestId,
                    paymentReference: typeof request.paymentReference === "string" ? request.paymentReference : "",
                    reason,
                    ledgerChanged: false
                }
            });
            tx.create(creatorNotificationRef, {
                notificationId: creatorNotificationRef.id,
                userId: creatorId,
                title: "Payout status corrected",
                message: `The app status for your ₹${amount.toFixed(2)} payout was corrected to approved. This status-only correction does not reverse a transfer or restore settled earnings.`,
                type: "EARNING",
                isRead: false,
                createdAt: revertedAt,
                routing: { route: "my_earnings" }
            });
            return { success: true, requestId, status: "APPROVED", auditId, ledgerChanged: false };
        });
    }

    return { processPayoutApproval, markPayoutPaid, revertPayoutPaid };
}

const defaultHandlers = createPayoutHandlers();

module.exports = {
    createPayoutHandlers,
    processPayoutApproval: defaultHandlers.processPayoutApproval,
    markPayoutPaid: defaultHandlers.markPayoutPaid,
    revertPayoutPaid: defaultHandlers.revertPayoutPaid
};
