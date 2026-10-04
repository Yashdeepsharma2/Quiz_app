// Centralised admin SDK initialisation + the helpers shared across
// every callable handler. Pulled out of `index.js` so individual
// handler files can import a stable surface without each pulling in
// `admin.initializeApp()` themselves.
//
// Test note: when unit-testing a handler, swap the `db` export by
// re-requiring this module after `firestore.useEmulator(host, port)`
// has been called by the test harness. Or pass a Firestore instance
// into the handler factory directly — see handlers/_factory.js.

// These handlers and scheduled/Firestore triggers use the first-generation
// `(data, context)` API. firebase-functions v7's package root exposes v2 by
// default; keep imports explicitly on the v1 compatibility surface.
const functions = require("firebase-functions/v1");
const admin = require("firebase-admin");

if (!admin.apps.length) admin.initializeApp();
const db = admin.firestore();

// All callable handlers require a valid Firebase App Check token.
const callable = (typeof functions.runWith === "function")
    ? functions.runWith({ enforceAppCheck: true }).https
    : functions.https;

/**
 * Writes a userNotifications row + (optionally) a routing payload that
 * the client uses for deep linking from the in-app list and from FCM
 * pushes. `routing` is an opaque map of strings; the client's
 * FCMService picks the recognised keys (route / contentId / batchId /
 * testId / attemptId / sessionId) and ignores the rest.
 *
 * The legacy 5-arg form keeps working — `routing` defaults to null
 * which writes nothing and is treated by the client as "no deep
 * link, just open the app".
 */
function writeUserNotification(batch, userId, title, message, type, routing) {
    const ref = db.collection("userNotifications").doc();
    const payload = {
        notificationId: ref.id,
        userId,
        title,
        message,
        type,
        isRead: false,
        createdAt: admin.firestore.FieldValue.serverTimestamp()
    };
    if (routing && typeof routing === "object") {
        // Whitelist routing keys so a careless caller can't smuggle
        // arbitrary client-trusted state into the doc. Every value
        // is toString'd because Firestore + FCM data payloads
        // require string types.
        const allowed = ["route", "contentId", "batchId", "testId", "attemptId", "sessionId"];
        const cleaned = {};
        for (const k of allowed) {
            if (routing[k] != null) cleaned[k] = String(routing[k]);
        }
        if (Object.keys(cleaned).length > 0) {
            payload.routing = cleaned;
        }
    }
    batch.set(ref, payload);
}

/**
 * Lightweight per-user rate limiter backed by
 * `rateLimits/{action}__{userId}__{windowIndex}`. Sliding-fixed-window:
 * each window is `windowMs` long, identified by
 * `Math.floor(now/windowMs)`. Each call increments the counter for the
 * current window; if it exceeds `maxPerWindow`, throws `resource-exhausted`.
 *
 * Approximate at the boundary (a user can briefly hit 2x in a single
 * second spanning two windows). Fine for abuse control; not a billing
 * safeguard.
 */
async function enforceRateLimit({ action, userId, windowMs, maxPerWindow }) {
    if (!userId) return;
    const windowIndex = Math.floor(Date.now() / windowMs);
    const docId = `${action}__${userId}__${windowIndex}`;
    const ref = db.collection("rateLimits").doc(docId);

    await db.runTransaction(async (tx) => {
        const snap = await tx.get(ref);
        const current = snap.exists ? (snap.data().count || 0) : 0;
        if (current >= maxPerWindow) {
            throw new functions.https.HttpsError(
                "resource-exhausted",
                `Rate limit exceeded for ${action}. Please try again later.`
            );
        }
        if (snap.exists) {
            tx.update(ref, {
                count: admin.firestore.FieldValue.increment(1),
                updatedAt: admin.firestore.FieldValue.serverTimestamp()
            });
        } else {
            tx.set(ref, {
                action,
                userId,
                windowIndex,
                count: 1,
                createdAt: admin.firestore.FieldValue.serverTimestamp(),
                expireAt: admin.firestore.Timestamp.fromMillis((windowIndex + 2) * windowMs)
            });
        }
    });
}

/**
 * Parses a purchasable itemId like "batch_<id>" or "test_<id>" into its
 * kind + raw id by stripping the exact prefix. Throws on anything
 * malformed so we never silently miscategorise an itemId.
 */
function parseItemId(itemId) {
    if (typeof itemId !== "string" || itemId.length < 7) {
        throw new functions.https.HttpsError("invalid-argument", "Invalid itemId.");
    }
    let kind, rawId;
    if (itemId.startsWith("batch_")) {
        kind = "batch";
        rawId = itemId.slice("batch_".length);
    } else if (itemId.startsWith("test_")) {
        kind = "test";
        rawId = itemId.slice("test_".length);
    } else {
        throw new functions.https.HttpsError(
            "invalid-argument",
            "itemId must be prefixed with batch_ or test_."
        );
    }
    if (!rawId || rawId.length === 0 || /[^A-Za-z0-9_\-]/.test(rawId)) {
        throw new functions.https.HttpsError("invalid-argument", "Invalid itemId payload.");
    }
    return { kind, rawId, collection: kind === "batch" ? "batches" : "tests" };
}

/**
 * Asserts the caller is authenticated. Returns the userId.
 * Used at the top of every callable handler.
 */
function requireAuth(context) {
    if (!context.auth) {
        throw new functions.https.HttpsError(
            "unauthenticated",
            "User must be logged in."
        );
    }
    return context.auth.uid;
}

/**
 * Asserts the calling user has one of the given roles. Reads the
 * users/{uid} doc, so callers should batch this with their own user
 * lookup if they need other fields too.
 */
async function requireRole(userId, roles) {
    const snap = await db.collection("users").doc(userId).get();
    const role = snap.exists ? (snap.data().role || "") : "";
    if (!roles.includes(role)) {
        throw new functions.https.HttpsError(
            "permission-denied",
            `Caller role '${role}' not in allowed set: ${roles.join(", ")}.`
        );
    }
    return role;
}

/**
 * Audit log entry structure.
 */
async function writeAuditLog({ actorId, actorRole, action, targetType, targetId, description, metadata = {} }) {
    await db.collection("systemLogs").add({
        timestamp: admin.firestore.FieldValue.serverTimestamp(),
        actorId,
        actorRole,
        action,
        targetType,
        targetId,
        description,
        metadata
    });
}

/**
 * Asserts the caller has a specific granular permission.
 * Bypassed completely if the user is OWNER.
 */
async function requirePermission(userId, permission) {
    const snap = await db.collection("users").doc(userId).get();
    const role = snap.exists ? (snap.data().role || "") : "";
    if (role === "OWNER") return; // Super admin

    if (role !== "CREATOR") {
        throw new functions.https.HttpsError("permission-denied", "Requires elevated privileges.");
    }

    const staffSnap = await db.collection("staffPermissions").doc(userId).get();
    const perms = staffSnap.exists ? (staffSnap.data().permissions || []) : [];

    if (!perms.includes(permission)) {
        throw new functions.https.HttpsError(
            "permission-denied",
            `Requires '${permission}' permission.`
        );
    }
}

module.exports = {
    functions,
    admin,
    db,
    callable,
    writeUserNotification,
    enforceRateLimit,
    parseItemId,
    requireAuth,
    requireRole,
    requirePermission,
    writeAuditLog
};
