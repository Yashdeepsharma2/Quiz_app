// FCM topic-broadcast handler. Owner-only — used by the Announcements
// screen to push a notification to every user / batch-subscriber /
// exam-subscriber.

const { functions, admin, db, enforceRateLimit, requirePermission, writeAuditLog } = require("../bootstrap");
const logger = require("firebase-functions/logger");

async function sendTopicNotification(callerId, data) {
    await enforceRateLimit({ action: "sendTopicNotification", userId: callerId, windowMs: 60000, maxPerWindow: 5 });
    await requirePermission(callerId, "BROADCAST_NOTIFICATIONS");

    const { title, message, topic, route, contentId, batchId, testId, attemptId, sessionId } = data || {};
    if (!title || !message || !topic) {
        throw new functions.https.HttpsError("invalid-argument", "Missing title, message, or topic.");
    }
    if (typeof title !== "string" || typeof message !== "string" || typeof topic !== "string") {
        throw new functions.https.HttpsError("invalid-argument", "title/message/topic must be strings.");
    }
    // Defensive caps. FCM trims at 1024 chars per field; we cap tighter so
    // a hostile owner can't blast 4 KB notifications to every user
    // (cost × audience).
    if (title.length > 200 || message.length > 1500) {
        throw new functions.https.HttpsError("invalid-argument", "title or message too long.");
    }
    if (!/^[a-zA-Z0-9_\-.~%]+$/.test(topic) || topic.length > 200) {
        throw new functions.https.HttpsError("invalid-argument", "Invalid topic name.");
    }

    // Optional deep-link routing. Whitelist of route names matches the
    // closed set FCMService.resolveDeepLinkRoute() recognises on the
    // client side. Each id field gets validated against the same chars
    // we use for itemId payloads — defence in depth so a hostile
    // owner can't push a notification with a route="../../"-style
    // payload that the client might try to navigate to.
    const allowedRoutes = new Set([
        "content_screen", "batch_detail", "quiz_result", "live_student", "live_join",
        "take_quiz", "notifications_list", "my_reports", "review_reports", "review_comment_reports",
        "my_payments", "my_downloads",
        "battle_history"
    ]);
    const idChars = /^[A-Za-z0-9_\-]{1,128}$/;
    function safeId(v) {
        if (typeof v !== "string" || !idChars.test(v)) return null;
        return v;
    }
    const dataPayload = { title, body: message, topic };
    if (route && allowedRoutes.has(route)) {
        dataPayload.route = route;
        const cid = safeId(contentId); if (cid) dataPayload.contentId = cid;
        const bid = safeId(batchId); if (bid) dataPayload.batchId = bid;
        const tid = safeId(testId); if (tid) dataPayload.testId = tid;
        const aid = safeId(attemptId); if (aid) dataPayload.attemptId = aid;
        const sid = safeId(sessionId); if (sid) dataPayload.sessionId = sid;
    } else if (route) {
        // Loud fail rather than silently dropping. Owner gets immediate
        // feedback that the route they tried to push isn't in the
        // allowlist instead of seeing notifications that don't deep-link.
        throw new functions.https.HttpsError("invalid-argument",
            `route '${route}' is not in the allowed set.`);
    }

    try {
        // Store broadcast in a central table so we have an audit trail
        // and can display past announcements in the app if desired.
        const ref = db.collection("announcements").doc();
        await ref.set({
            announcementId: ref.id,
            title,
            message,
            topic,
            routing: dataPayload,
            createdBy: callerId,
            createdAt: admin.firestore.FieldValue.serverTimestamp()
        });

        // Audit Log
        await writeAuditLog({
            actorId: callerId,
            actorRole: "OWNER/ADMIN",
            action: "BROADCAST_SENT",
            targetType: "TOPIC",
            targetId: topic,
            description: `Sent broadcast notification to ${topic}`,
            metadata: { title, message }
        });

        const response = await admin.messaging().send({
            topic,
            notification: { title, body: message },
            data: dataPayload
        });
        return { success: true, messageId: response };
    } catch (error) {
        logger.error("sendTopicNotification error:", error);
        throw new functions.https.HttpsError("internal", error.message || "Failed to send notification.");
    }
}

module.exports = { sendTopicNotification };
