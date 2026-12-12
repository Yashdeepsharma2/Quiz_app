// Trusted report-management operations: status changes, report conversations,
// in-app notification records, and per-user FCM pushes. Clients can read their
// own report threads, but all writes in this file are authorized server-side.

const { functions, admin, db, enforceRateLimit } = require("../bootstrap");
const logger = require("firebase-functions/logger");

const REPORT_COLLECTIONS = Object.freeze({
    QUESTION: "reportedQuestions",
    COMMENT: "reportedComments"
});
const QUESTION_STATUSES = new Set(["PENDING", "RE_EVALUATING", "RESOLVED", "DISMISSED"]);
const COMMENT_STATUSES = new Set(["PENDING", "RESOLVED", "DISMISSED"]);
const MAX_REPORT_ID_LENGTH = 128;
const MAX_REPLY_LENGTH = 2000;

function createReportManagementHandlers({
    db: firestore,
    admin: firebaseAdmin,
    HttpsError,
    enforceRateLimit: rateLimit = async () => {},
    sendPush: injectedSendPush
}) {
    const makeError = (code, message) => new HttpsError(code, message);

    function normalizeReportType(value) {
        const type = typeof value === "string" ? value.trim().toUpperCase() : "";
        if (!Object.prototype.hasOwnProperty.call(REPORT_COLLECTIONS, type)) {
            throw makeError("invalid-argument", "reportType must be QUESTION or COMMENT.");
        }
        return type;
    }

    function validateReportId(reportId) {
        if (typeof reportId !== "string" ||
            reportId.length < 1 ||
            reportId.length > MAX_REPORT_ID_LENGTH ||
            !/^[A-Za-z0-9_-]+$/.test(reportId)) {
            throw makeError("invalid-argument", "Invalid reportId.");
        }
        return reportId;
    }

    async function loadReportContext(reportType, reportId) {
        const reportRef = firestore.collection(REPORT_COLLECTIONS[reportType]).doc(reportId);
        const reportSnap = await reportRef.get();
        if (!reportSnap.exists) throw makeError("not-found", "Report not found.");

        const report = reportSnap.data() || {};
        let testId = report.testId;
        if (reportType === "COMMENT" && typeof testId !== "string") {
            if (typeof report.questionId !== "string" || !report.questionId) {
                throw makeError("failed-precondition", "The reported comment is missing its question reference.");
            }
            const questionSnap = await firestore.collection("questions").doc(report.questionId).get();
            if (!questionSnap.exists) throw makeError("failed-precondition", "The reported question no longer exists.");
            testId = questionSnap.data().testId;
        }
        if (typeof testId !== "string" || !testId) {
            throw makeError("failed-precondition", "The report is missing its test reference.");
        }

        const testSnap = await firestore.collection("tests").doc(testId).get();
        if (!testSnap.exists) throw makeError("failed-precondition", "The report's test no longer exists.");
        const testOwnerId = testSnap.data().createdBy;
        if (typeof testOwnerId !== "string" || !testOwnerId) {
            throw makeError("failed-precondition", "The report's test has no creator.");
        }
        const commentRef = reportType === "COMMENT" && typeof report.commentId === "string" && report.commentId
            ? firestore.collection("discussion_comments").doc(report.commentId)
            : null;
        return { reportRef, report, testId, testOwnerId, commentRef };
    }

    async function loadUser(userId) {
        const snap = await firestore.collection("users").doc(userId).get();
        const user = snap.exists ? (snap.data() || {}) : {};
        const access = require('../access');
        access.requireProfileRole(user, access.roles);
        return {
            ...user,
            role: typeof user.role === "string" ? user.role : "STUDENT",
            displayName: typeof user.displayName === "string" && user.displayName.trim()
                ? user.displayName.trim().slice(0, 80)
                : "Quiz-X user"
        };
    }

    function isModerator(user, testOwnerId) {
        return user.role === "OWNER" || (user.role === "CREATOR" && testOwnerId === user.userId);
    }

    async function defaultSendPush(userId, title, message, route = "my_reports") {
        const userRef = firestore.collection("users").doc(userId);
        const userSnap = await userRef.get();
        if (!userSnap.exists) return;
        const rawTokens = userSnap.data().fcmTokens;
        const tokens = Array.isArray(rawTokens)
            ? [...new Set(rawTokens.filter((token) => typeof token === "string" && token.trim()))]
            : (typeof rawTokens === "string" && rawTokens.trim() ? [rawTokens] : []);
        if (tokens.length === 0) return;

        // FCM multicast accepts at most 500 tokens per request. Chunk large
        // historical token sets and remove tokens that FCM confirms expired.
        for (let start = 0; start < tokens.length; start += 500) {
            const chunk = tokens.slice(start, start + 500);
            // Use a data-only message so FCMService can build the tap intent
            // with its namespaced route extras even when Android is in the
            // background (system-rendered notification payloads bypass it).
            const response = await firebaseAdmin.messaging().sendEachForMulticast({
                tokens: chunk,
                data: { title, body: message, route }
            });
            const invalidTokens = response.responses
                .map((result, index) => ({ result, token: chunk[index] }))
                .filter(({ result }) => result.error && [
                    "messaging/invalid-registration-token",
                    "messaging/registration-token-not-registered"
                ].includes(result.error.code))
                .map(({ token }) => token);
            if (invalidTokens.length > 0) {
                await userRef.update({
                    fcmTokens: firebaseAdmin.firestore.FieldValue.arrayRemove(...invalidTokens)
                }).catch((error) => logger.warn("Could not remove expired FCM token", { userId, error }));
            }
        }
    }

    const sendPush = injectedSendPush || defaultSendPush;

    async function notifyUser(userId, title, message, type, route, transaction) {
        if (!userId) return null;
        const notificationRef = firestore.collection("userNotifications").doc();
        transaction.set(notificationRef, {
            notificationId: notificationRef.id,
            userId,
            title,
            message,
            type,
            isRead: false,
            createdAt: firebaseAdmin.firestore.FieldValue.serverTimestamp(),
            routing: { route }
        });
        return notificationRef;
    }

    async function updateReportStatus(callerId, data) {
        await rateLimit({ action: "updateReportStatus", userId: callerId, windowMs: 60_000, maxPerWindow: 40 });
        const reportType = normalizeReportType(data && data.reportType);
        const reportId = validateReportId(data && data.reportId);
        const status = typeof (data && data.status) === "string" ? data.status.trim().toUpperCase() : "";
        const allowedStatuses = reportType === "QUESTION" ? QUESTION_STATUSES : COMMENT_STATUSES;
        if (!allowedStatuses.has(status)) {
            throw makeError("invalid-argument", `Invalid ${reportType.toLowerCase()} report status.`);
        }

        const [context, caller] = await Promise.all([
            loadReportContext(reportType, reportId),
            loadUser(callerId)
        ]);
        caller.userId = callerId;
        if (!isModerator(caller, context.testOwnerId)) {
            throw makeError("permission-denied", "Only the report's test creator or an owner can change its status.");
        }

        const reporterId = typeof context.report.reporterId === "string" ? context.report.reporterId : "";
        const shouldNotify = reporterId.length > 0 && reporterId !== callerId;
        const label = reportType === "QUESTION" ? "question" : "comment";
        const statusLabel = {
            PENDING: "pending review",
            RE_EVALUATING: "under review",
            RESOLVED: "resolved",
            DISMISSED: "dismissed"
        }[status];
        const title = "Report status updated";
        const message = `Your ${label} report is now ${statusLabel}.`;
        const notificationRef = shouldNotify
            ? firestore.collection("userNotifications").doc()
            : null;
        let changed = false;
        let statusChanged = false;

        await firestore.runTransaction(async (transaction) => {
            changed = false;
            statusChanged = false;
            const freshSnap = await transaction.get(context.reportRef);
            if (!freshSnap.exists) throw makeError("not-found", "Report not found.");
            const fresh = freshSnap.data() || {};
            let commentSnap = null;
            if (reportType === "COMMENT" && status === "RESOLVED" && context.commentRef) {
                // Read every transaction document before scheduling writes.
                commentSnap = await transaction.get(context.commentRef);
                if (commentSnap.exists && commentSnap.data().questionId !== fresh.questionId) {
                    throw makeError("failed-precondition", "The reported comment does not belong to this report.");
                }
            }
            if (fresh.reporterId !== context.report.reporterId) {
                throw makeError("aborted", "Report changed while the status update was being processed.");
            }

            statusChanged = fresh.status !== status;
            const deleteComment = Boolean(commentSnap && commentSnap.exists);
            if (!statusChanged && !deleteComment) return;

            if (statusChanged) {
                const updates = {
                    status,
                    statusUpdatedAt: firebaseAdmin.firestore.FieldValue.serverTimestamp(),
                    updatedBy: callerId
                };
                if (status === "RE_EVALUATING") {
                    updates.reevaluationRequestedAt = firebaseAdmin.firestore.FieldValue.serverTimestamp();
                }
                transaction.update(context.reportRef, updates);
                if (notificationRef) {
                    transaction.set(notificationRef, {
                        notificationId: notificationRef.id,
                        userId: reporterId,
                        title,
                        message,
                        type: "REPORT_STATUS",
                        isRead: false,
                        createdAt: firebaseAdmin.firestore.FieldValue.serverTimestamp(),
                        routing: { route: "my_reports" }
                    });
                }
            }
            if (deleteComment) transaction.delete(context.commentRef);
            changed = true;
        });

        if (statusChanged && shouldNotify) {
            try {
                await sendPush(reporterId, title, message);
            } catch (error) {
                // The authoritative in-app notification and status are already
                // committed. A temporary FCM failure must not undo moderation.
                logger.warn("Report status push failed", { reportId, reporterId, error });
            }
        }
        return { success: true, changed };
    }

    async function replyToReport(callerId, data) {
        await rateLimit({ action: "replyToReport", userId: callerId, windowMs: 60_000, maxPerWindow: 40 });
        const reportType = normalizeReportType(data && data.reportType);
        const reportId = validateReportId(data && data.reportId);
        const message = typeof (data && data.message) === "string" ? data.message.trim() : "";
        if (!message || message.length > MAX_REPLY_LENGTH) {
            throw makeError("invalid-argument", `message must be between 1 and ${MAX_REPLY_LENGTH} characters.`);
        }

        const [context, caller] = await Promise.all([
            loadReportContext(reportType, reportId),
            loadUser(callerId)
        ]);
        caller.userId = callerId;
        const reporterId = typeof context.report.reporterId === "string" ? context.report.reporterId : "";
        if (!reporterId) throw makeError("failed-precondition", "The report has no reporter.");
        const isReporter = callerId === reporterId;
        if (!isReporter && !isModerator(caller, context.testOwnerId)) {
            throw makeError("permission-denied", "Only the reporter or the report's test creator can reply.");
        }

        const senderRole = ["STUDENT", "CREATOR", "OWNER"].includes(caller.role) ? caller.role : "STUDENT";
        const senderName = caller.displayName;
        let recipientId = isReporter ? context.testOwnerId : reporterId;
        if (recipientId === callerId) recipientId = "";
        const recipientRoute = isReporter
            ? (reportType === "QUESTION" ? "review_reports" : "review_comment_reports")
            : "my_reports";

        const replyRef = context.reportRef.collection("replies").doc();
        const replyId = replyRef.id;
        const reportLabel = reportType === "QUESTION" ? "question" : "comment";
        const title = "New reply to your report";
        const notificationMessage = `${senderName} replied to your ${reportLabel} report.`;
        let committed = false;
        let reopened = false;

        await firestore.runTransaction(async (transaction) => {
            committed = false;
            reopened = false;
            const freshSnap = await transaction.get(context.reportRef);
            if (!freshSnap.exists) throw makeError("not-found", "Report not found.");
            const fresh = freshSnap.data() || {};
            if (fresh.reporterId !== reporterId) {
                throw makeError("aborted", "Report changed while the reply was being processed.");
            }
            reopened = isReporter && ["RESOLVED", "DISMISSED"].includes(fresh.status);
            if (reopened) {
                transaction.update(context.reportRef, {
                    status: "PENDING",
                    statusUpdatedAt: firebaseAdmin.firestore.FieldValue.serverTimestamp(),
                    updatedBy: callerId
                });
            }
            transaction.set(replyRef, {
                replyId,
                reportId,
                reportType,
                senderId: callerId,
                senderName,
                senderRole,
                message,
                createdAt: firebaseAdmin.firestore.FieldValue.serverTimestamp()
            });
            if (recipientId) {
                await notifyUser(recipientId, title, notificationMessage, "REPORT_REPLY", recipientRoute, transaction);
            }
            committed = true;
        });

        if (committed && recipientId) {
            try {
                await sendPush(recipientId, title, notificationMessage, recipientRoute);
            } catch (error) {
                logger.warn("Report reply push failed", { reportId, recipientId, error });
            }
        }
        return { success: true, replyId, reopened };
    }

    return { updateReportStatus, replyToReport };
}

const handlers = createReportManagementHandlers({
    db,
    admin,
    HttpsError: functions.https.HttpsError,
    enforceRateLimit
});

module.exports = { ...handlers, createReportManagementHandlers };
