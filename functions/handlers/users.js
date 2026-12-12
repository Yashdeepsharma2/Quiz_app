// User-management callable handlers (role updates, session revocation).
//
// These all need OWNER-gated authorization beyond the basic auth check
// the wrapper does — the role check is here, not in the wrapper, because
// it requires reading the caller's user doc.

const { functions, admin, db, enforceRateLimit, requirePermission } = require("../bootstrap");
const logger = require("firebase-functions/logger");
const accounts = require("./auth");

const { requireProfileRole } = require('../access');
const { processCreatorRequest, updateUserRole, updateStaffPermissions } = require('./roles');

// Account removal/blocking must not bypass the last-Admin role guard. Serialize
// with promotion/demotion by reading both profiles before changing the target.
async function mutateAccount(caller, target, patch, action) {
    if (typeof target !== 'string' || !/^[A-Za-z0-9_-]{1,128}$/.test(target)) {
        throw new functions.https.HttpsError('invalid-argument', 'Invalid account.');
    }
    const ref = db.collection('users').doc(target);
    await db.runTransaction(async tx => {
        if (action) requireProfileRole((await tx.get(db.collection('users').doc(caller))).data(), ['OWNER']);
        const profile = (await tx.get(ref)).data();
        if (!profile || profile.deleted || !['STUDENT', 'CREATOR'].includes(profile.role)) {
            throw new functions.https.HttpsError('failed-precondition', 'A current Admin must be demoted by another Admin first.');
        }
        if (!action) requireProfileRole(profile, ['STUDENT', 'CREATOR']);
        tx.update(ref, patch);
        if (action) tx.create(db.collection('systemLogs').doc(), {
            actorId: caller, actorRole: 'OWNER', action, targetType: 'USER', targetId: target,
            timestamp: admin.firestore.FieldValue.serverTimestamp(), description: action
        });
    });
}

/**
 * Logout from all other devices by replacing `activeSessions` with the
 * caller's current sessionId. Subsequent calls from any other session
 * will then fail the next server membership check.
 */
async function logoutOtherDevices(userId, data) {
    await enforceRateLimit({ action: "logoutOtherDevices", userId, windowMs: 60000, maxPerWindow: 5 });
    if (!data?.sessionId) throw new functions.https.HttpsError("invalid-argument", "Missing current sessionId.");
    return changeSessions(userId, accounts.sessionId(data), true);
}

async function registerSession(userId, data) {
    await enforceRateLimit({ action: "registerSession", userId, windowMs: 60000, maxPerWindow: 30 });
    return changeSessions(userId, accounts.sessionId(data), false);
}

async function changeSessions(uid, id, keepOnly) {
    const ref = db.collection("users").doc(uid);
    await db.runTransaction(async tx => {
        const profile = accounts.activeProfile((await tx.get(ref)).data());
        const sessions = profile.activeSessions ?? [];
        if (!Array.isArray(sessions) || (keepOnly && !sessions.includes(id))) {
            throw new functions.https.HttpsError("permission-denied", "Session unavailable.");
        }
        if (!keepOnly && sessions.includes(id)) return;
        tx.update(ref, { activeSessions: keepOnly ? [id] : [...sessions, id].slice(-3),
            updatedAt: admin.firestore.FieldValue.serverTimestamp() });
    });
    return { success: true, message: keepOnly ? "Other devices signed out." : "Session registered." };
}

// Creators with active content (batches/tests/contents) are blocked from
// deletion until they transfer or delete their content; otherwise students
// lose access mid-flight.
const DELETION_BLOCKING_COLLECTIONS = [
    { name: "batches", field: "createdBy" },
    { name: "tests", field: "createdBy" },
    { name: "contents", field: "createdBy" }
];

async function hasBlockingContent(userId) {
    for (const col of DELETION_BLOCKING_COLLECTIONS) {
        const snap = await db.collection(col.name)
            .where(col.field, "==", userId)
            .limit(1)
            .get();
        if (!snap.empty) return col.name;
    }
    return null;
}

async function purgeUserOwnedDocs(userId, collectionName, field) {
    let last = null;
    while (true) {
        let q = db.collection(collectionName)
            .where(field, "==", userId)
            .limit(450); // Firestore batch cap = 500 ops
        if (last) q = q.startAfter(last);
        const snap = await q.get();
        if (snap.empty) return;
        const batch = db.batch();
        snap.docs.forEach(d => batch.delete(d.ref));
        await batch.commit();
        if (snap.size < 450) return;
        last = snap.docs[snap.docs.length - 1];
    }
}

/**
 * GDPR-style account deletion. Strict rate limit (3/hour) plus a forced
 * re-auth check (auth_time within 5 minutes). PII is scrubbed from the
 * users doc but the doc itself stays so historical FK references
 * (results, payments, etc.) still resolve to a placeholder.
 */
async function deleteMyAccount(userId, _data, authTime = 0) {
    // Strictest rate limit on the platform — destructive op.
    await enforceRateLimit({ action: "deleteMyAccount", userId, windowMs: 3600000, maxPerWindow: 3 });

    const FIVE_MIN = 5 * 60;
    if (Math.floor(Date.now() / 1000) - authTime > FIVE_MIN) {
        throw new functions.https.HttpsError(
            "permission-denied",
            "Re-authentication required. Sign in again and retry."
        );
    }

    const blocker = await hasBlockingContent(userId);
    if (blocker) {
        throw new functions.https.HttpsError(
            "failed-precondition",
            `You still own ${blocker}. Transfer or delete them before closing your account, or contact support.`
        );
    }

    // 1. Scrub PII; keep the doc so back-refs resolve to a placeholder.
    await mutateAccount(userId, userId, {
        userId,
        deleted: true,
        deletedAt: Date.now(),
        phone: "",
        email: "",
        displayName: "",
        avatarUrl: "",
        fcmTokens: admin.firestore.FieldValue.delete(),
        activeSessions: admin.firestore.FieldValue.delete()
    });

    // 2. Delete user-owned ephemera. Each call paginates internally so
    //    prolific users don't blow the batch cap.
    const ephemeralPurges = [
        ["bookmarks", "userId"],
        ["notes", "userId"],
        ["userNotifications", "userId"],
        ["creatorRequests", "userId"]
    ];
    for (const [col, field] of ephemeralPurges) {
        try {
            await purgeUserOwnedDocs(userId, col, field);
        } catch (e) {
            logger.error(`purge ${col} failed for ${userId}`, e);
        }
    }

    // Single-doc deletes (best-effort).
    await Promise.all([
        db.collection("gamification").doc(userId).delete().catch(() => {}),
        db.collection("creatorPayoutDetails").doc(userId).delete().catch(() => {}),
        db.collection("battleQueue").doc(userId).delete().catch(() => {})
    ]);

    // 3. Delete the auth user. Tolerates "user-not-found" (a Firestore
    //    record without an auth row can happen if signOut + re-create
    //    raced).
    try {
        await admin.auth().deleteUser(userId);
    } catch (e) {
        if (e.code !== "auth/user-not-found") {
            logger.error("auth deleteUser failed", e);
            throw new functions.https.HttpsError(
                "internal",
                "Account data scrubbed but auth deletion failed. Contact support."
            );
        }
    }

    return { ok: true };
}

/**
 * Admin block/unblock a user.
 * Toggles Firestore `isBlocked` flag and Firebase Auth `disabled` state.
 */
async function adminBlockUser(callerId, data) {
    await enforceRateLimit({ action: "adminBlockUser", userId: callerId, windowMs: 60000, maxPerWindow: 20 });
    await requirePermission(callerId, "BLOCK_USERS");

    const { targetUserId, isBlocked } = data || {};
    if (!targetUserId || typeof isBlocked !== "boolean") {
        throw new functions.https.HttpsError("invalid-argument", "Missing targetUserId or isBlocked.");
    }

    await mutateAccount(callerId, targetUserId, {
        isBlocked, updatedAt: admin.firestore.FieldValue.serverTimestamp()
    }, isBlocked ? 'USER_BLOCKED' : 'USER_UNBLOCKED');
    try {
        await admin.auth().updateUser(targetUserId, { disabled: isBlocked });

        return { success: true, message: `User ${isBlocked ? "blocked" : "unblocked"} successfully.` };
    } catch (error) {
        logger.error("Auth block synchronization failed.");
        throw new functions.https.HttpsError("internal", "Failed to block/unblock user.");
    }
}

/**
 * Admin delete a user account with cascade logic.
 */
async function adminDeleteUser(callerId, data) {
    await enforceRateLimit({ action: "adminDeleteUser", userId: callerId, windowMs: 60000, maxPerWindow: 10 });
    await requirePermission(callerId, "DELETE_USERS");

    const { targetUserId } = data || {};
    if (!targetUserId) {
        throw new functions.https.HttpsError("invalid-argument", "Missing targetUserId.");
    }

    const blocker = await hasBlockingContent(targetUserId);
    if (blocker) {
        throw new functions.https.HttpsError(
            "failed-precondition",
            `User still owns ${blocker}. Transfer or delete them before deleting the account.`
        );
    }

    await mutateAccount(callerId, targetUserId, {
        userId: targetUserId,
        deleted: true,
        deletedAt: Date.now(),
        phone: "",
        email: "",
        displayName: "",
        avatarUrl: "",
        fcmTokens: admin.firestore.FieldValue.delete(),
        activeSessions: admin.firestore.FieldValue.delete()
    }, "USER_DELETED");

    // 2. Delete user-owned ephemera
    const ephemeralPurges = [
        ["bookmarks", "userId"],
        ["notes", "userId"],
        ["userNotifications", "userId"],
        ["creatorRequests", "userId"]
    ];
    for (const [col, field] of ephemeralPurges) {
        try {
            await purgeUserOwnedDocs(targetUserId, col, field);
        } catch (e) {
            logger.error(`purge ${col} failed for ${targetUserId}`, e);
        }
    }

    await Promise.all([
        db.collection("gamification").doc(targetUserId).delete().catch(() => {}),
        db.collection("creatorPayoutDetails").doc(targetUserId).delete().catch(() => {}),
        db.collection("battleQueue").doc(targetUserId).delete().catch(() => {})
    ]);

    // 3. Delete the auth user
    try {
        await admin.auth().deleteUser(targetUserId);
    } catch (e) {
        if (e.code !== "auth/user-not-found") {
            logger.error("auth deleteUser failed", e);
            throw new functions.https.HttpsError(
                "internal",
                "Account data scrubbed but auth deletion failed."
            );
        }
    }

    return { success: true, message: "User deleted successfully." };
}

module.exports = {
    updateUserRole, updateStaffPermissions, processCreatorRequest, logoutOtherDevices,
    registerSession, deleteMyAccount, adminBlockUser, adminDeleteUser
};
