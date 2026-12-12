'use strict';

// Isolated policy primitives. Not connected to existing endpoints or Rules.
// Unknown/missing status is never treated as published.
const { requireProfileRole } = require('./access');

function published(row) {
    return !!row && row.status === 'published' && row.deleted !== true && row.isDeleted !== true;
}
function canManage(profile, uid, row) {
    try {
        const role = requireProfileRole(profile, ['CREATOR', 'OWNER']);
        return typeof uid === 'string' && uid.length > 0 && !!row &&
            (role === 'OWNER' || row.createdBy === uid);
    } catch (_) { return false; }
}
function canPreviewQuiz(profile, uid, row) {
    return !!row && row.deleted !== true && row.isDeleted !== true && canManage(profile, uid, row);
}
function publicCreator(id, profile) {
    try { requireProfileRole(profile, ['CREATOR', 'OWNER']); } catch (_) { return null; }
    if (typeof id !== 'string' || !id) return null;
    const result = { id, role: profile.role };
    if (typeof profile.displayName === 'string' && profile.displayName.trim())
        result.displayName = profile.displayName.trim().slice(0, 120);
    if (typeof profile.avatarUrl === 'string' && profile.avatarUrl.length <= 2048) {
        try {
            const url = new URL(profile.avatarUrl);
            if (url.protocol === 'https:' && url.hostname && !url.username && !url.password)
                result.avatarUrl = url.href;
        } catch (_) { /* omit invalid optional URL */ }
    }
    return result;
}
module.exports = { published, canManage, canPreviewQuiz, publicCreator };
