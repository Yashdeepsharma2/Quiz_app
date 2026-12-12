'use strict';

const { HttpsError } = require('firebase-functions/v1').https;
const roles = Object.freeze(['STUDENT', 'CREATOR', 'OWNER']);
// These operations cannot be delegated, even by stale staffPermissions documents.
const reserved = new Set(['CHANGE_USER_ROLES', 'MANAGE_STAFF_PERMISSIONS', 'VIEW_SYSTEM_LOGS', 'BLOCK_USERS', 'DELETE_USERS']);
// Only permissions consumed by existing privileged callable handlers.
const staffKeys = new Set([
    'MODERATE_QUIZZES', 'MODERATE_BATCHES', 'VIEW_TRANSACTIONS', 'VIEW_CREATOR_EARNINGS',
    'MANAGE_SETTLEMENTS', 'MANAGE_PAYOUTS', 'EXPORT_FINANCIAL_REPORTS', 'BROADCAST_NOTIFICATIONS'
]);

function deny(reason = 'FORBIDDEN') {
    throw new HttpsError('permission-denied', 'Account access unavailable.', { reason });
}

function activeProfile(profile) {
    if (profile?.isBlocked === true || profile?.accountStatus === 'BLOCKED') deny('BLOCKED');
    if (profile?.isBlocked !== false || profile.deleted === true ||
        ('accountStatus' in profile && profile.accountStatus !== 'ACTIVE')) deny('UNKNOWN');
    return profile;
}

function requireProfileRole(profile, allowed) {
    const { role } = activeProfile(profile);
    if (!roles.includes(role) || !allowed.includes(role)) deny();
    return role;
}

function requireOwnership(uid, resource, field = 'userId') {
    if (!uid || resource?.[field] !== uid) deny();
    return resource;
}

function delegated(keys) {
    return Array.isArray(keys) ? [...new Set(keys.filter(k => staffKeys.has(k)))] : [];
}

module.exports = { roles, reserved, deny, activeProfile, requireProfileRole, requireOwnership, delegated };
