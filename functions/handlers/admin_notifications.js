// Event-driven admin, moderation, settlement, payment, and creator-follow
// notifications. Firestore trigger handlers are kept injectable so delivery,
// idempotency, and routing can be exercised without the Firebase emulator.

const crypto = require("node:crypto");
const { admin, db } = require("../bootstrap");
const logger = require("firebase-functions/logger");

const OWNER_ROLE = "OWNER";
const FOLLOWER_PAGE_SIZE = 250;
const RECIPIENT_CONCURRENCY = 25;
const MAX_NOTIFICATION_ID_LENGTH = 128;
const MAX_MESSAGE_LENGTH = 500;
const MAX_TITLE_LENGTH = 120;
const ALLOWED_ROUTES = new Set([
    "batch_detail",
    "content_screen",
    "take_quiz",
    "review_reports",
    "review_comment_reports",
    "manage_creator_requests",
    "owner_reports",
    "owner_payouts",
    "owner_refunds",
    "owner_dashboard",
    "system_logs",
    "my_earnings",
    "my_reports",
    "notifications_list"
]);
const ALLOWED_ROUTING_IDS = new Set([
    "contentId", "batchId", "testId", "attemptId", "sessionId", "requestId", "reportId"
]);
const SAFE_ID = /^[A-Za-z0-9_-]{1,128}$/;
const DRAFT_STATES = new Set(["DRAFT", "PRIVATE", "UNPUBLISHED", "HIDDEN"]);

function stableDocumentId(namespace, value) {
    return crypto.createHash("sha256")
        .update(`${namespace}:${value}`)
        .digest("hex")
        .slice(0, 40);
}

function trimmedString(value, maxLength) {
    return typeof value === "string" ? value.trim().slice(0, maxLength) : "";
}

function numberOrZero(value) {
    const parsed = Number(value);
    return Number.isFinite(parsed) ? parsed : 0;
}

function safeRouting(routing) {
    if (!routing || typeof routing !== "object") return undefined;
    const result = {};
    if (typeof routing.route === "string" && ALLOWED_ROUTES.has(routing.route)) {
        result.route = routing.route;
    }
    for (const key of ALLOWED_ROUTING_IDS) {
        const value = routing[key];
        if (typeof value === "string" && SAFE_ID.test(value)) result[key] = value;
    }
    return Object.keys(result).length > 0 ? result : undefined;
}

function createAdminNotificationHandlers({
    db: firestore,
    admin: firebaseAdmin,
    logger: log = logger,
    sendPush: injectedSendPush
}) {
    async function sendPushToUsers(userIds, event) {
        if (!userIds.length) return;
        const userRefs = userIds.map((userId) => firestore.collection("users").doc(userId));
        const userDocs = await firestore.getAll(...userRefs);
        const tokenOwners = new Map();

        for (const userDoc of userDocs) {
            if (!userDoc.exists) continue;
            const userData = userDoc.data() || {};
            const rawTokens = userData.fcmTokens;
            const tokens = Array.isArray(rawTokens)
                ? rawTokens
                : (typeof rawTokens === "string" ? [rawTokens] : []);
            for (const token of tokens) {
                if (typeof token !== "string" || !token.trim()) continue;
                if (!tokenOwners.has(token)) tokenOwners.set(token, new Set());
                tokenOwners.get(token).add(userDoc.id);
            }
        }

        const uniqueTokens = [...tokenOwners.keys()];
        const routing = safeRouting(event.routing) || {};
        const data = {
            title: trimmedString(event.title, MAX_TITLE_LENGTH) || "QuizX notification",
            body: trimmedString(event.message, MAX_MESSAGE_LENGTH) || "You have a new notification."
        };
        for (const [key, value] of Object.entries(routing)) data[key] = String(value);
        if (typeof event.type === "string") data.type = event.type.slice(0, 48);

        for (let start = 0; start < uniqueTokens.length; start += 500) {
            const tokenChunk = uniqueTokens.slice(start, start + 500);
            const response = await firebaseAdmin.messaging().sendEachForMulticast({
                tokens: tokenChunk,
                data,
                android: { priority: "high" }
            });
            const expiredByUser = new Map();
            response.responses.forEach((result, index) => {
                const code = result.error && result.error.code;
                if (!["messaging/invalid-registration-token", "messaging/registration-token-not-registered"].includes(code)) {
                    return;
                }
                const token = tokenChunk[index];
                for (const userId of tokenOwners.get(token) || []) {
                    if (!expiredByUser.has(userId)) expiredByUser.set(userId, []);
                    expiredByUser.get(userId).push(token);
                }
            });

            await Promise.all([...expiredByUser.entries()].map(async ([userId, tokens]) => {
                try {
                    await firestore.collection("users").doc(userId).update({
                        fcmTokens: firebaseAdmin.firestore.FieldValue.arrayRemove(...tokens)
                    });
                } catch (error) {
                    log.warn("Could not remove expired admin notification token", { userId, error });
                }
            }));
        }
    }

    const deliverPush = injectedSendPush || sendPushToUsers;

    async function createNotificationOnce(userId, eventKey, event) {
        const notificationId = stableDocumentId(`notification:${eventKey}`, userId);
        const notificationRef = firestore.collection("userNotifications").doc(notificationId);
        const payload = {
            notificationId,
            userId,
            title: trimmedString(event.title, MAX_TITLE_LENGTH) || "QuizX notification",
            message: trimmedString(event.message, MAX_MESSAGE_LENGTH) || "You have a new notification.",
            type: trimmedString(event.type, 48) || "GENERAL",
            eventKey: trimmedString(eventKey, 250),
            isRead: false,
            createdAt: firebaseAdmin.firestore.FieldValue.serverTimestamp()
        };
        const routing = safeRouting(event.routing);
        if (routing) payload.routing = routing;

        return firestore.runTransaction(async (transaction) => {
            const existing = await transaction.get(notificationRef);
            if (existing.exists) return false;
            transaction.create(notificationRef, payload);
            return true;
        });
    }

    async function notifyUsers(eventKey, recipientIds, event, options = {}) {
        const excluded = new Set((options.excludeUserIds || []).filter(Boolean));
        const recipients = [...new Set((recipientIds || [])
            .filter((userId) => typeof userId === "string" && userId.trim())
            .map((userId) => userId.trim()))]
            .filter((userId) => !excluded.has(userId));
        const notifiedUserIds = [];

        for (let start = 0; start < recipients.length; start += RECIPIENT_CONCURRENCY) {
            const group = recipients.slice(start, start + RECIPIENT_CONCURRENCY);
            const results = await Promise.all(group.map(async (userId) => ({
                userId,
                created: await createNotificationOnce(userId, eventKey, event)
            })));
            notifiedUserIds.push(...results.filter((result) => result.created).map((result) => result.userId));
        }

        if (notifiedUserIds.length > 0) {
            try {
                await deliverPush(notifiedUserIds, event);
            } catch (error) {
                // In-app notification rows are authoritative. FCM is best
                // effort, and should not make Firestore trigger retries create
                // duplicate alerts after those rows have already committed.
                log.warn("Admin notification push delivery failed", { eventKey, error });
            }
        }
        return { recipientCount: recipients.length, notifiedCount: notifiedUserIds.length };
    }

    async function getOwnerIds() {
        const owners = await firestore.collection("users")
            .where("role", "==", OWNER_ROLE)
            .get();
        return owners.docs.filter(doc => {
            const p = doc.data();
            return p.isBlocked === false && !p.deleted && (!('accountStatus' in p) || p.accountStatus === 'ACTIVE');
        }).map(doc => doc.id);
    }

    async function notifyAdmins(eventKey, event, options = {}) {
        const owners = await getOwnerIds();
        const recipients = [...owners, ...(options.additionalRecipientIds || [])];
        return notifyUsers(eventKey, recipients, event, options);
    }

    async function writeSystemAuditOnce(eventKey, audit) {
        const auditId = stableDocumentId("system-audit", eventKey);
        const auditRef = firestore.collection("systemLogs").doc(auditId);
        const payload = {
            timestamp: firebaseAdmin.firestore.FieldValue.serverTimestamp(),
            actorId: trimmedString(audit.actorId, MAX_NOTIFICATION_ID_LENGTH) || "system",
            actorRole: trimmedString(audit.actorRole, 40) || "SYSTEM",
            action: trimmedString(audit.action, 80),
            targetType: trimmedString(audit.targetType, 80),
            targetId: trimmedString(audit.targetId, MAX_NOTIFICATION_ID_LENGTH),
            description: trimmedString(audit.description, 400),
            metadata: audit.metadata && typeof audit.metadata === "object" ? audit.metadata : {}
        };
        return firestore.runTransaction(async (transaction) => {
            const existing = await transaction.get(auditRef);
            if (existing.exists) return false;
            transaction.create(auditRef, payload);
            return true;
        });
    }

    async function getTestOwnerId(report) {
        if (typeof report.testOwnerId === "string" && report.testOwnerId.trim()) {
            return report.testOwnerId.trim();
        }
        if (typeof report.testId !== "string" || !report.testId.trim()) return "";
        const test = await firestore.collection("tests").doc(report.testId).get();
        return test.exists ? trimmedString((test.data() || {}).createdBy, MAX_NOTIFICATION_ID_LENGTH) : "";
    }

    async function onReportCreated(reportType, reportId, report, eventId) {
        if (!report || typeof report !== "object") return { recipientCount: 0, notifiedCount: 0 };
        const isComment = reportType === "COMMENT";
        const route = isComment ? "review_comment_reports" : "review_reports";
        const ownerId = await getTestOwnerId(report);
        const label = isComment ? "comment" : "question";
        const eventKey = `moderation:new:${isComment ? "comment" : "question"}:${reportId}:${eventId || "create"}`;
        return notifyAdmins(eventKey, {
            type: "ADMIN_MODERATION",
            title: `New ${label} report`,
            message: `A ${label} report was submitted and needs moderation review.`,
            routing: { route, reportId }
        }, { additionalRecipientIds: [ownerId] });
    }

    async function onReportUpdated(reportType, reportId, before, after, eventId) {
        if (!before || !after || before.status === after.status) return { recipientCount: 0, notifiedCount: 0 };
        const isComment = reportType === "COMMENT";
        const label = isComment ? "comment" : "question";
        const route = isComment ? "review_comment_reports" : "review_reports";
        const status = trimmedString(after.status, 32) || "updated";
        const actorId = trimmedString(after.updatedBy, MAX_NOTIFICATION_ID_LENGTH);
        const reopenedByReporter = status === "PENDING" &&
            ["RESOLVED", "DISMISSED"].includes(before.status) &&
            actorId && actorId === after.reporterId;
        const eventKey = `moderation:status:${isComment ? "comment" : "question"}:${reportId}:${eventId || status}`;
        const audit = {
            actorId: actorId || "system",
            actorRole: !actorId ? "SYSTEM" : (actorId === after.reporterId ? "REPORTER" : "MODERATOR"),
            action: reopenedByReporter
                ? `${isComment ? "COMMENT" : "QUESTION"}_REPORT_REOPENED`
                : `${isComment ? "COMMENT" : "QUESTION"}_REPORT_${status}`,
            targetType: isComment ? "COMMENT_REPORT" : "QUESTION_REPORT",
            targetId: reportId,
            description: reopenedByReporter
                ? `Reporter reply reopened the ${label} report.`
                : `${label} report status changed from ${before.status || "unknown"} to ${status}.`,
            metadata: { previousStatus: before.status || "", status, reportId }
        };
        await writeSystemAuditOnce(eventKey, audit);
        return notifyAdmins(eventKey, {
            type: "ADMIN_MODERATION",
            title: reopenedByReporter ? `${label[0].toUpperCase()}${label.slice(1)} report reopened` : `${label[0].toUpperCase()}${label.slice(1)} report updated`,
            message: reopenedByReporter
                ? `The reporter replied and reopened a ${label} report. Review it in the moderation queue.`
                : `A ${label} report status changed from ${before.status || "unknown"} to ${status}.`,
            routing: { route, reportId }
        }, { excludeUserIds: [actorId] });
    }

    async function onCreatorRequestCreated(requestId, request) {
        if (!request || request.status !== "PENDING") return { recipientCount: 0, notifiedCount: 0 };
        return notifyAdmins(`creator-request:new:${requestId}`, {
            type: "ADMIN_MODERATION",
            title: "Creator application received",
            message: "A student has submitted a creator application for review.",
            routing: { route: "manage_creator_requests", requestId }
        });
    }

    async function onPayoutRequestCreated(requestId, request) {
        if (!request || request.status !== "PENDING") return { recipientCount: 0, notifiedCount: 0 };
        const amount = numberOrZero(request.amount);
        return notifyAdmins(`payout-request:new:${requestId}`, {
            type: "ADMIN_SETTLEMENT",
            title: "Payout request pending",
            message: `A creator requested a payout of ₹${amount.toFixed(2)}. Review it in the payout queue.`,
            routing: { route: "owner_payouts", requestId }
        });
    }

    async function onRefundRequestCreated(requestId, request) {
        if (!request || request.status !== "PENDING") return { recipientCount: 0, notifiedCount: 0 };
        const amount = numberOrZero(request.amount);
        return notifyAdmins(`refund-request:new:${requestId}`, {
            type: "ADMIN_SETTLEMENT",
            title: "Refund request pending",
            message: `A customer requested a refund of ₹${amount.toFixed(2)}. Review it in the operations queue.`,
            routing: { route: "owner_refunds", requestId }
        });
    }

    async function onPaymentWritten(paymentId, before, after) {
        if (!after || after.status !== "SUCCESS" || (before && before.status === "SUCCESS")) {
            return { recipientCount: 0, notifiedCount: 0 };
        }
        // A client verification and the later Razorpay webhook can write
        // separate payment documents for the same captured payment. Key the
        // alert by Razorpay's id first so the admin sees it only once.
        const paymentIdentity = trimmedString(after.razorpayPaymentId, MAX_NOTIFICATION_ID_LENGTH) || paymentId;
        const eventKey = `payment-received:${paymentIdentity}`;
        const amount = numberOrZero(after.amount);
        const itemId = trimmedString(after.itemId, MAX_NOTIFICATION_ID_LENGTH);
        await writeSystemAuditOnce(eventKey, {
            actorId: trimmedString(after.userId, MAX_NOTIFICATION_ID_LENGTH) || "system",
            actorRole: "SYSTEM",
            action: "PAYMENT_RECEIVED",
            targetType: "PAYMENT",
            targetId: paymentId,
            description: `Payment of ₹${amount.toFixed(2)} received${itemId ? ` for ${itemId}` : ""}.`,
            metadata: { amount, itemId, status: "SUCCESS" }
        });
        return notifyAdmins(eventKey, {
            type: "ADMIN_PAYMENT_RECEIVED",
            title: "Payment received",
            message: `₹${amount.toFixed(2)} payment received${itemId ? ` for ${itemId}` : ""}.`,
            routing: { route: "system_logs" }
        });
    }

    async function onSettlementAuditCreated(auditId, audit) {
        if (!audit || typeof audit !== "object") return { recipientCount: 0, notifiedCount: 0 };
        const decision = trimmedString(audit.decision || audit.status, 32).toUpperCase();
        const amount = numberOrZero(audit.amount);
        const isRefund = trimmedString(audit.auditType, 24).toUpperCase() === "REFUND";
        const isPaid = !isRefund && decision === "PAID";
        const isReverted = !isRefund && decision === "REVERTED";
        const completed = isRefund
            ? decision === "REFUNDED" || decision === "APPROVED"
            : decision === "APPROVED" || decision === "SETTLED" || isPaid;
        const subject = isRefund ? "refund" : "payout";
        const title = isRefund
            ? (completed ? "Refund settlement recorded" : "Refund decision recorded")
            : (isReverted
                ? "Payout paid marker reverted"
                : isPaid
                    ? "Payout marked paid"
                    : (completed ? "Payout settlement recorded" : "Payout decision recorded"));
        const outcome = isReverted
            ? "paid status was corrected back to approved; no transfer or earnings-ledger changes were made"
            : isPaid
                ? "was marked paid"
                : completed
                    ? "was processed"
                    : "was rejected";
        return notifyAdmins(`settlement-audit:${auditId}`, {
            type: "ADMIN_SETTLEMENT",
            title,
            message: `A ₹${amount.toFixed(2)} ${subject} ${outcome}. The audit entry is available in system logs.`,
            routing: { route: "system_logs", requestId: audit.requestId || audit.refundRequestId }
        });
    }

    function isDraft(data) {
        if (!data || typeof data !== "object") return false;
        if (data.isPublished === false) return true;
        const state = trimmedString(data.publicationStatus || data.publishStatus || data.visibility, 32).toUpperCase();
        return DRAFT_STATES.has(state);
    }

    function isExplicitlyPublished(data) {
        if (!data || typeof data !== "object") return false;
        if (data.isPublished === true || data.publishedAt) return true;
        const state = trimmedString(data.publicationStatus || data.publishStatus || data.visibility, 32).toUpperCase();
        return state === "PUBLISHED" || state === "PUBLIC";
    }

    function hasNewPublication(before, after) {
        if (!after || isDraft(after)) return false;
        if (!before) return true; // Existing public collections publish on create.
        if (isDraft(before)) return true;
        return !isExplicitlyPublished(before) && isExplicitlyPublished(after);
    }

    function publicationDetails(collectionName, itemId, item) {
        const configs = {
            batches: { label: "course batch", route: "batch_detail", idKey: "batchId" },
            tests: { label: "quiz", route: "take_quiz", idKey: "testId" },
            contents: { label: "learning material", route: "content_screen", idKey: "contentId" }
        };
        const config = configs[collectionName];
        if (!config) return null;
        const itemTitle = trimmedString(item.title || item.name, 100);
        if (!itemTitle || typeof itemId !== "string" || !SAFE_ID.test(itemId)) return null;
        return { ...config, itemTitle };
    }

    async function notifyCreatorFollowers(creatorId, eventKey, event) {
        if (!creatorId) return { recipientCount: 0, notifiedCount: 0 };
        const collection = firestore.collection("creatorFollows");
        let lastDocument = null;
        let recipientCount = 0;
        let notifiedCount = 0;

        while (true) {
            let query = collection.where("creatorId", "==", creatorId)
                .orderBy(firebaseAdmin.firestore.FieldPath.documentId())
                .limit(FOLLOWER_PAGE_SIZE);
            if (lastDocument) query = query.startAfter(lastDocument);
            const page = await query.get();
            if (page.empty) break;
            const followerIds = page.docs
                .map((doc) => trimmedString((doc.data() || {}).userId, MAX_NOTIFICATION_ID_LENGTH))
                .filter((userId) => userId && userId !== creatorId);
            const result = await notifyUsers(eventKey, followerIds, event);
            recipientCount += result.recipientCount;
            notifiedCount += result.notifiedCount;
            lastDocument = page.docs[page.docs.length - 1];
            if (page.size < FOLLOWER_PAGE_SIZE) break;
        }
        return { recipientCount, notifiedCount };
    }

    async function onCreatorContentWritten(collectionName, itemId, before, after, eventId) {
        if (!hasNewPublication(before, after)) return { recipientCount: 0, notifiedCount: 0 };
        const creatorId = trimmedString(after.createdBy, MAX_NOTIFICATION_ID_LENGTH);
        const details = publicationDetails(collectionName, itemId, after);
        if (!creatorId || !details) return { recipientCount: 0, notifiedCount: 0 };

        const creatorSnapshot = await firestore.collection("users").doc(creatorId).get();
        const creator = creatorSnapshot.exists ? creatorSnapshot.data() || {} : {};
        const creatorName = trimmedString(creator.displayName || creator.name, 80) || "A creator you follow";
        const publishEventKey = `creator-publish:${collectionName}:${itemId}:${eventId || "published"}`;
        const routing = { route: details.route, [details.idKey]: itemId };
        const event = {
            type: "CREATOR_PUBLISH",
            title: `${creatorName} published new ${details.label}`,
            message: `${creatorName} published “${details.itemTitle}”.`,
            routing
        };
        return notifyCreatorFollowers(creatorId, publishEventKey, event);
    }

    return {
        notifyUsers,
        notifyAdmins,
        writeSystemAuditOnce,
        onReportCreated,
        onReportUpdated,
        onCreatorRequestCreated,
        onPayoutRequestCreated,
        onRefundRequestCreated,
        onPaymentWritten,
        onSettlementAuditCreated,
        onCreatorContentWritten
    };
}

const defaultHandlers = createAdminNotificationHandlers({ db, admin, logger });

module.exports = {
    createAdminNotificationHandlers,
    onReportCreated: defaultHandlers.onReportCreated,
    onReportUpdated: defaultHandlers.onReportUpdated,
    onCreatorRequestCreated: defaultHandlers.onCreatorRequestCreated,
    onPayoutRequestCreated: defaultHandlers.onPayoutRequestCreated,
    onRefundRequestCreated: defaultHandlers.onRefundRequestCreated,
    onPaymentWritten: defaultHandlers.onPaymentWritten,
    onSettlementAuditCreated: defaultHandlers.onSettlementAuditCreated,
    onCreatorContentWritten: defaultHandlers.onCreatorContentWritten
};
