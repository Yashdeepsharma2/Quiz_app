// User-management callable handlers (role updates, session revocation).
//
// These all need OWNER-gated authorization beyond the basic auth check
// the wrapper does — the role check is here, not in the wrapper, because
// it requires reading the caller's user doc.

const { functions, admin, db, enforceRateLimit, requireRole, requirePermission, writeAuditLog } = require("../bootstrap");
const logger = require("firebase-functions/logger");

/**
 * OWNER-only role mutation. Refuses to demote the last OWNER (would
 * lock the platform out of all admin operations forever).
 */
async function updateUserRole(callerId, data) {
    await enforceRateLimit({ action: "updateUserRole", userId: callerId, windowMs: 60000, maxPerWindow: 30 });
    await requirePermission(callerId, "CHANGE_USER_ROLES");

    const { targetUserId, newRole } = data || {};
    if (!targetUserId || !newRole) {
        throw new functions.https.HttpsError("invalid-argument", "Missing targetUserId or newRole.");
    }
    const validRoles = ["STUDENT", "CREATOR", "OWNER"];
    if (!validRoles.includes(newRole)) {
        throw new functions.https.HttpsError("invalid-argument", "Invalid role provided.");
    }

    // Last-OWNER guard — see comments in the previous index.js version.
    if (newRole !== "OWNER") {
        const targetSnap = await db.collection("users").doc(targetUserId).get();
        const targetCurrent = targetSnap.exists ? (targetSnap.data().role || "") : "";
        if (targetCurrent === "OWNER") {
            const ownerCount = (await db.collection("users")
                .where("role", "==", "OWNER")
                .count()
                .get()).data().count;
            if (ownerCount <= 1) {
                throw new functions.https.HttpsError(
                    "failed-precondition",
                    "Cannot demote the last OWNER. Promote another user to OWNER first."
                );
            }
        }
    }

    try {
        // 2. Commit role change + audit trail notification in a transaction.
        const targetRef = db.collection("users").doc(targetUserId);
        const notifRef = db.collection("userNotifications").doc();

        // Also write an audit log
        await writeAuditLog({
            actorId: callerId,
            actorRole: "OWNER/ADMIN",
            action: "ROLE_CHANGED",
            targetType: "USER",
            targetId: targetUserId,
            description: `Role changed to ${newRole}`,
            metadata: { newRole }
        });

        await db.runTransaction(async (tx) => {
            tx.update(targetRef, {
                role: newRole,
                updatedAt: admin.firestore.FieldValue.serverTimestamp()
            });

            tx.set(notifRef, {
                notificationId: notifRef.id,
                userId: targetUserId,
                title: "Account role updated",
                message: `Your account role has been updated to ${newRole}.`,
                type: "GENERAL",
                isRead: false,
                createdAt: admin.firestore.FieldValue.serverTimestamp()
            });
        });
        return { success: true, message: `Role updated to ${newRole}` };
    } catch (error) {
        logger.error("Error updating role:", error);
        throw new functions.https.HttpsError("internal", "Failed to update role.");
    }
}

/**
 * Logout from all other devices by replacing `activeSessions` with the
 * caller's current sessionId. Subsequent calls from any other session
 * will then fail the SessionManager.validateSession() check on the next
 * heartbeat.
 */
async function logoutOtherDevices(userId, data) {
    await enforceRateLimit({ action: "logoutOtherDevices", userId, windowMs: 60000, maxPerWindow: 5 });
    const { sessionId } = data || {};
    if (!sessionId) {
        throw new functions.https.HttpsError("invalid-argument", "Missing current sessionId.");
    }

    try {
        await db.collection("users").doc(userId).update({
            activeSessions: [sessionId],
            updatedAt: admin.firestore.FieldValue.serverTimestamp()
        });
        return { success: true, message: "Successfully logged out from other devices." };
    } catch (error) {
        logger.error("Error logging out other devices:", error);
        throw new functions.https.HttpsError("internal", "Failed to logout other devices.");
    }
}

/**
 * Append a session id to the user's active list, capped at MAX_SESSIONS.
 * If full, drops the oldest. Idempotent on already-present sessionIds.
 */
async function registerSession(userId, data) {
    await enforceRateLimit({ action: "registerSession", userId, windowMs: 60000, maxPerWindow: 30 });
    const { sessionId } = data || {};
    const MAX_SESSIONS = 3;
    if (!sessionId) {
        throw new functions.https.HttpsError("invalid-argument", "Missing sessionId.");
    }

    try {
        const userRef = db.collection("users").doc(userId);
        await db.runTransaction(async (tx) => {
            const userDoc = await tx.get(userRef);
            if (!userDoc.exists) {
                tx.set(userRef, { activeSessions: [sessionId] }, { merge: true });
                return;
            }
            let sessions = userDoc.data().activeSessions || [];
            if (!sessions.includes(sessionId)) {
                sessions.push(sessionId);
                if (sessions.length > MAX_SESSIONS) sessions.shift(); // drop oldest
                tx.update(userRef, { activeSessions: sessions });
            }
        });
        return { success: true };
    } catch (error) {
        logger.error("Error registering session:", error);
        throw new functions.https.HttpsError("internal", "Failed to register session.");
    }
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
    await db.collection("users").doc(userId).set({
        userId,
        deleted: true,
        deletedAt: Date.now(),
        phone: "",
        email: "",
        displayName: "",
        avatarUrl: "",
        fcmTokens: admin.firestore.FieldValue.delete(),
        activeSessions: admin.firestore.FieldValue.delete()
    }, { merge: true });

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

    // Write audit log
    await writeAuditLog({
        actorId: callerId,
        actorRole: "ADMIN",
        action: isBlocked ? "USER_BLOCKED" : "USER_UNBLOCKED",
        targetType: "USER",
        targetId: targetUserId,
        description: `User ${isBlocked ? "blocked" : "unblocked"}`,
        metadata: { isBlocked }
    });

    try {
        await db.collection("users").doc(targetUserId).update({
            isBlocked,
            updatedAt: admin.firestore.FieldValue.serverTimestamp()
        });

        await admin.auth().updateUser(targetUserId, { disabled: isBlocked });

        return { success: true, message: `User ${isBlocked ? "blocked" : "unblocked"} successfully.` };
    } catch (error) {
        logger.error("Error toggling user block state:", error);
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

    // Write audit log before deleting
    await writeAuditLog({
        actorId: callerId,
        actorRole: "ADMIN",
        action: "USER_DELETED",
        targetType: "USER",
        targetId: targetUserId,
        description: "Admin deleted user account"
    });

    // 1. Scrub PII
    await db.collection("users").doc(targetUserId).set({
        userId: targetUserId,
        deleted: true,
        deletedAt: Date.now(),
        phone: "",
        email: "",
        displayName: "",
        avatarUrl: "",
        fcmTokens: admin.firestore.FieldValue.delete(),
        activeSessions: admin.firestore.FieldValue.delete()
    }, { merge: true });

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

/**
 * Process a pending creator application (approve or reject).
 */
async function processCreatorRequest(callerId, data) {
    await enforceRateLimit({ action: "processCreatorRequest", userId: callerId, windowMs: 60000, maxPerWindow: 20 });
    await requirePermission(callerId, "CHANGE_USER_ROLES");

    const { requestId, approve } = data || {};
    if (!requestId || typeof approve !== "boolean") {
        throw new functions.https.HttpsError("invalid-argument", "Missing requestId or approve status.");
    }

    try {
        const reqRef = db.collection("creatorRequests").doc(requestId);
        const reqSnap = await reqRef.get();

        if (!reqSnap.exists) {
            throw new functions.https.HttpsError("not-found", "Creator request not found.");
        }

        const reqData = reqSnap.data();
        if (reqData.status !== "PENDING") {
            throw new functions.https.HttpsError("failed-precondition", "Request is no longer pending.");
        }

        const targetUserId = reqData.userId;
        const newStatus = approve ? "APPROVED" : "REJECTED";

        await writeAuditLog({
            actorId: callerId,
            actorRole: "ADMIN",
            action: `CREATOR_REQUEST_${newStatus}`,
            targetType: "CREATOR_REQUEST",
            targetId: requestId,
            description: `Creator application ${newStatus.toLowerCase()}`,
            metadata: { targetUserId }
        });

        await db.runTransaction(async (tx) => {
            // Update request status
            tx.update(reqRef, {
                status: newStatus,
                processedAt: admin.firestore.FieldValue.serverTimestamp(),
                processedBy: callerId
            });

            // If approved, update user role
            if (approve) {
                const userRef = db.collection("users").doc(targetUserId);
                tx.update(userRef, {
                    role: "CREATOR",
                    isCreatorApproved: true,
                    updatedAt: admin.firestore.FieldValue.serverTimestamp()
                });
            }

            // Send notification
            const notifRef = db.collection("userNotifications").doc();
            tx.set(notifRef, {
                notificationId: notifRef.id,
                userId: targetUserId,
                title: "Creator Application Update",
                message: approve
                    ? "Congratulations! Your application to become a Creator has been approved."
                    : "Unfortunately, your application to become a Creator has been rejected at this time.",
                type: "GENERAL",
                isRead: false,
                createdAt: admin.firestore.FieldValue.serverTimestamp()
            });
        });

        return { success: true, message: `Application ${newStatus.toLowerCase()} successfully.` };
    } catch (error) {
        logger.error("Error processing creator request:", error);
        throw new functions.https.HttpsError("internal", "Failed to process request.");
    }
}

module.exports = {
    updateUserRole,
    logoutOtherDevices,
    registerSession,
    deleteMyAccount,
    adminBlockUser,
    adminDeleteUser,
    processCreatorRequest
};

/**
 * Update staff granular permissions.
 */
async function updateStaffPermissions(callerId, data) {
    await enforceRateLimit({ action: "updateStaffPermissions", userId: callerId, windowMs: 60000, maxPerWindow: 30 });
    await requirePermission(callerId, "MANAGE_STAFF_PERMISSIONS");

    const { targetUserId, permissions } = data || {};
    if (!targetUserId || !Array.isArray(permissions)) {
        throw new functions.https.HttpsError("invalid-argument", "Missing targetUserId or permissions array.");
    }

    // Write audit log
    await writeAuditLog({
        actorId: callerId,
        actorRole: "OWNER",
        action: "PERMISSIONS_CHANGED",
        targetType: "STAFF",
        targetId: targetUserId,
        description: `Permissions updated`,
        metadata: { permissions }
    });

    try {
        await db.collection("staffPermissions").doc(targetUserId).set({
            userId: targetUserId,
            permissions,
            updatedAt: admin.firestore.FieldValue.serverTimestamp()
        }, { merge: true });
        return { success: true, message: `Permissions updated.` };
    } catch (error) {
        logger.error("Error updating permissions:", error);
        throw new functions.https.HttpsError("internal", "Failed to update permissions.");
    }
}

module.exports.updateStaffPermissions = updateStaffPermissions;
