// Agora token issuance — replaces the old "use empty token in dev"
// pattern. App ID stays in runtime config; the App Certificate (the
// actual signing secret) is server-only. Both are returned along with
// a channel-scoped, role-scoped, time-limited token.
//
// Authorization model:
// - Caller must be authenticated (App Check + Firebase Auth via the
//   shared `callable` helper in index.js).
// - For an audience role: caller must be enrolled in the batch that
//   contains the chapter that contains this content (same gate the
//   existing SecureVideoPlayer uses for paid videos).
// - For a publisher role: caller must be the content's `createdBy`,
//   or OWNER. We never let random students request publisher.
// - Token TTL is 2h; clients renew by re-calling.
//
// The channel name is derived server-side from the content doc — never
// trust the client to pass it directly because that would let any
// authed client request a token for any channel.

const { functions, db, enforceRateLimit } = require("../bootstrap");

const AGORA_TOKEN_TTL_SECONDS = 2 * 60 * 60; // 2h

let _agoraConfig = null;
function getAgoraConfig() {
    if (_agoraConfig) return _agoraConfig;
    const appId = process.env.AGORA_APP_ID ||
        (functions.config().agora && functions.config().agora.app_id);
    const appCertificate = process.env.AGORA_APP_CERTIFICATE ||
        (functions.config().agora && functions.config().agora.app_certificate);
    if (!appId || !appCertificate) {
        throw new functions.https.HttpsError(
            "failed-precondition",
            "Agora is not configured on the server. Set AGORA_APP_ID + AGORA_APP_CERTIFICATE."
        );
    }
    _agoraConfig = { appId, appCertificate };
    return _agoraConfig;
}

async function getAgoraToken(userId, data) {
    await enforceRateLimit({ action: "getAgoraToken", userId, windowMs: 60000, maxPerWindow: 20 });

    const { contentId, role } = data || {};
    if (typeof contentId !== "string" || !contentId.trim()) {
        throw new functions.https.HttpsError("invalid-argument", "Missing contentId.");
    }
    if (role !== "publisher" && role !== "audience") {
        throw new functions.https.HttpsError("invalid-argument", "role must be publisher or audience.");
    }

    // Resolve content + parent batch.
    const contentSnap = await db.collection("contents").doc(contentId).get();
    if (!contentSnap.exists) {
        throw new functions.https.HttpsError("not-found", "Content not found.");
    }
    const content = contentSnap.data();
    if ((content.type || "").toUpperCase() !== "LIVE") {
        throw new functions.https.HttpsError("failed-precondition", "Content is not a live class.");
    }
    const channelName = content.videoUrl;
    if (typeof channelName !== "string" || !channelName.trim()) {
        throw new functions.https.HttpsError("failed-precondition", "Live channel not configured.");
    }

    if (role === "publisher") {
        // Either the creator who owns the content, or an OWNER.
        if (content.createdBy !== userId) {
            const userSnap = await db.collection("users").doc(userId).get();
            const userRole = userSnap.exists ? (userSnap.data().role || "") : "";
            if (userRole !== "OWNER") {
                throw new functions.https.HttpsError(
                    "permission-denied",
                    "Only the content creator can broadcast."
                );
            }
        }
    } else {
        // Audience: must be enrolled in the parent batch. Resolve the
        // content -> chapter -> subject -> batch chain.
        const chapterId = content.chapterId;
        if (!chapterId) {
            throw new functions.https.HttpsError("failed-precondition", "Content has no parent chapter.");
        }
        const chapterSnap = await db.collection("chapters").doc(chapterId).get();
        if (!chapterSnap.exists) {
            throw new functions.https.HttpsError("not-found", "Parent chapter missing.");
        }
        const subjectId = chapterSnap.data().subjectId;
        if (!subjectId) {
            throw new functions.https.HttpsError("failed-precondition", "Parent subject not set.");
        }
        const subjectSnap = await db.collection("subjects").doc(subjectId).get();
        if (!subjectSnap.exists) {
            throw new functions.https.HttpsError("not-found", "Parent subject missing.");
        }
        const batchId = subjectSnap.data().batchId;
        if (!batchId) {
            throw new functions.https.HttpsError("failed-precondition", "Parent batch not set.");
        }

        // Owner / creator-of-batch can also audience-join their own content
        // for testing; otherwise must be enrolled.
        const userSnap = await db.collection("users").doc(userId).get();
        const userRole = userSnap.exists ? (userSnap.data().role || "") : "";
        if (userRole !== "OWNER" && content.createdBy !== userId) {
            const enrollmentId = `${userId}_${batchId}`;
            const enrollSnap = await db.collection("enrollments").doc(enrollmentId).get();
            if (!enrollSnap.exists) {
                throw new functions.https.HttpsError(
                    "permission-denied",
                    "Enrol in this batch to join the live class."
                );
            }
        }
    }

    // Mint the token.
    const { RtcTokenBuilder, RtcRole } = require("agora-token");
    const { appId, appCertificate } = getAgoraConfig();
    const expiresAtSeconds = Math.floor(Date.now() / 1000) + AGORA_TOKEN_TTL_SECONDS;
    // uid = 0 mints a token usable by any user-id the SDK chooses on join.
    // Keeps the client integration minimal; if you want per-user-uid tokens
    // later, change to a deterministic numeric uid derived from userId.
    const token = RtcTokenBuilder.buildTokenWithUid(
        appId,
        appCertificate,
        channelName,
        0,
        role === "publisher" ? RtcRole.PUBLISHER : RtcRole.SUBSCRIBER,
        expiresAtSeconds,
        expiresAtSeconds
    );

    return {
        appId,
        token,
        channelName,
        expiresAt: expiresAtSeconds * 1000,
        role
    };
}

module.exports = { getAgoraToken };
