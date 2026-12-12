'use strict';

const { admin, db, functions, enforceRateLimit } = require('../bootstrap');
const { requireProfileRole, requireOwnership, delegated, roles, deny } = require('../access');
const { HttpsError } = functions.https;
const stamp = () => admin.firestore.FieldValue.serverTimestamp();
const statuses = ['PENDING', 'APPROVED', 'REJECTED'];
const fields = { displayName: 120, subjects: 120, experience: 120, portfolioUrl: 300, bio: 600 };

function invalid() { throw new HttpsError('invalid-argument', 'Invalid request.'); }
function conflict() { throw new HttpsError('failed-precondition', 'Record unavailable or already changed. Refresh and retry.'); }
function id(value) {
    if (typeof value !== 'string' || !/^[A-Za-z0-9_-]{1,128}$/.test(value)) invalid();
    return value;
}
function only(data, keys) {
    if (!data || typeof data !== 'object' || Array.isArray(data) || Object.keys(data).some(k => !keys.includes(k))) invalid();
}
function application(data) {
    only(data, Object.keys(fields));
    const output = {};
    for (const [name, max] of Object.entries(fields)) {
        const value = name === 'portfolioUrl' && data[name] === undefined ? '' : data[name];
        if (typeof value !== 'string' || value.length > max || (!value.trim() && name !== 'portfolioUrl')) invalid();
        output[name] = value.trim();
    }
    return output; // Optional portfolio is inert text, never fetched or rendered as HTML.
}
function audit(tx, store, uid, role, action, targetType, targetId, metadata = {}) {
    tx.create(store.collection('systemLogs').doc(), {
        actorId: uid, actorRole: role, action, targetType, targetId, metadata,
        timestamp: stamp(), description: action.replaceAll('_', ' ')
    });
}
function notify(tx, store, uid, title, message) {
    const ref = store.collection('userNotifications').doc();
    tx.create(ref, { notificationId: ref.id, userId: uid, title, message, type: 'GENERAL', isRead: false, createdAt: stamp() });
}
function directoryRow(doc) {
    const p = doc.data();
    if (!p || !roles.includes(p.role)) conflict();
    return { userId: doc.id, role: p.role, phone: typeof p.phone === 'string' ? p.phone : '',
        email: typeof p.email === 'string' ? p.email : '', isCreatorApproved: p.isCreatorApproved === true,
        deleted: p.deleted === true, isBlocked: p.isBlocked !== false || ('accountStatus' in p && p.accountStatus !== 'ACTIVE') };
}

function roleService(store = db, limit = enforceRateLimit) {
    const users = store.collection('users');
    const requests = store.collection('creatorRequests');
    const staff = store.collection('staffPermissions');
    // Callable wrappers authenticate via Firebase, check Admin Auth disabled/revocation
    // and App Check. Re-read the actor inside the same transaction as the resource.
    function operation(action, allowed, handler) {
        return async (uid, data) => {
            if (!uid) throw new HttpsError('unauthenticated', 'Sign in again.');
            try {
                await limit({ action, userId: uid, windowMs: 60000, maxPerWindow: action === 'submitCreatorRequest' ? 5 : 30 });
                return await store.runTransaction(async tx => {
                    const actor = (await tx.get(users.doc(id(uid)))).data();
                    requireProfileRole(actor, allowed);
                    return handler(tx, uid, data ?? {}, actor);
                });
            } catch (error) {
                if (error instanceof HttpsError) throw error;
                throw new HttpsError('unavailable', 'Could not confirm the operation. Refresh before retrying.');
            }
        };
    }
    async function history(tx, uid) {
        // Also covers pre-upgrade auto-ID applications with no profile projection.
        const rows = await tx.get(requests.where('userId', '==', uid));
        const entries = rows.docs.map(doc => requireOwnership(uid, doc.data()));
        if (entries.some(row => !statuses.includes(row.status))) conflict();
        return entries;
    }
    const submitCreatorRequest = operation('submitCreatorRequest', ['STUDENT'], async (tx, uid, data, actor) => {
        const form = application(data);
        const previous = await history(tx, uid);
        if (previous.some(row => row.status === 'PENDING')) throw new HttpsError('already-exists', 'Application already pending.');
        if ((actor.creatorRequestStatus && actor.creatorRequestStatus !== 'REJECTED') || actor.isCreatorApproved === true || previous.some(row => row.status === 'APPROVED')) conflict();
        const ref = requests.doc();
        tx.create(ref, { ...form, requestId: ref.id, userId: uid, status: 'PENDING', createdAt: stamp() });
        // The actor doc serializes concurrent initial submissions even if the query was empty.
        tx.update(users.doc(uid), { creatorRequestId: ref.id, creatorRequestStatus: 'PENDING', updatedAt: stamp() });
        audit(tx, store, uid, actor.role, 'CREATOR_REQUEST_SUBMITTED', 'CREATOR_REQUEST', ref.id);
        return { success: true, status: 'PENDING' };
    });
    const getMyCreatorApplication = operation('getMyCreatorApplication', roles, async (tx, uid, data, actor) => {
        only(data, []);
        const entries = await history(tx, uid);
        const status = statuses.find(s => entries.some(entry => entry.status === s)) || null;
        if ((actor.creatorRequestStatus && actor.creatorRequestStatus !== status) ||
            (actor.isCreatorApproved === true && status !== 'APPROVED')) conflict();
        return { success: true, status };
    });
    const countPendingCreatorRequests = operation('countPendingCreatorRequests', ['OWNER'], async (tx, uid, data) => {
        only(data, []);
        const result = await tx.get(requests.where('status', '==', 'PENDING').count());
        return { success: true, count: result.data().count };
    });
    const listCreatorRequests = operation('listCreatorRequests', ['OWNER'], async (tx, uid, data) => {
        only(data, []);
        const rows = await tx.get(requests.where('status', '==', 'PENDING').limit(100));
        return { success: true, data: rows.docs.map(doc => {
            const row = doc.data();
            const detail = { requestId: doc.id, userId: row.userId };
            for (const key of Object.keys(fields)) detail[key] = typeof row[key] === 'string' ? row[key] : '';
            return detail;
        }) };
    });
    const processCreatorRequest = operation('processCreatorRequest', ['OWNER'], async (tx, uid, data) => {
        only(data, ['requestId', 'approve']);
        if (typeof data.approve !== 'boolean') invalid();
        const ref = requests.doc(id(data.requestId));
        const request = (await tx.get(ref)).data();
        if (!request) throw new HttpsError('not-found', 'Application not found.');
        if (request.status !== 'PENDING') conflict();
        const targetId = id(request.userId);
        if (targetId === uid) deny();
        const target = users.doc(targetId);
        const profile = (await tx.get(target)).data();
        if (!profile || profile.deleted || ![...roles, 'ADMIN'].includes(profile.role)) conflict();
        if (profile.creatorRequestId && profile.creatorRequestId !== ref.id) conflict();
        if (profile.creatorRequestStatus && profile.creatorRequestStatus !== 'PENDING') conflict();
        const prior = await history(tx, targetId);
        if (prior.filter(r => r.status === 'PENDING').length !== 1 || prior.some(r => r.status === 'APPROVED')) conflict();
        const status = data.approve ? 'APPROVED' : 'REJECTED';
        const updates = { creatorRequestId: ref.id, creatorRequestStatus: status, updatedAt: stamp() };
        if (data.approve) {
            updates.isCreatorApproved = true;
            if (profile.role === 'STUDENT') {
                updates.role = 'CREATOR';
                tx.delete(staff.doc(targetId)); // No revival of an old delegation on promotion.
            }
        }
        tx.update(ref, { status, processedAt: stamp(), processedBy: uid });
        tx.update(target, updates);
        audit(tx, store, uid, 'OWNER', `CREATOR_REQUEST_${status}`, 'CREATOR_REQUEST', ref.id,
            { targetUserId: targetId, previousRole: profile.role, newRole: updates.role || profile.role });
        notify(tx, store, targetId, 'Creator Application Update', `Your creator application was ${status.toLowerCase()}.`);
        return { success: true, status };
    });
    const updateUserRole = operation('updateUserRole', ['OWNER'], async (tx, uid, data) => {
        only(data, ['targetUserId', 'newRole']);
        const targetId = id(data.targetUserId);
        const newRole = data.newRole;
        if (!roles.includes(newRole)) invalid();
        const target = users.doc(targetId);
        const profile = (await tx.get(target)).data();
        if (!profile || profile.deleted || !roles.includes(profile.role)) conflict();
        // Another active OWNER must execute a demotion. The actor and target reads
        // serialize two owners attempting to demote each other.
        if (uid === targetId) throw new HttpsError('failed-precondition', 'Another active Admin must change your role.');
        if (newRole === profile.role) return { success: true };
        tx.update(target, { role: newRole, updatedAt: stamp() });
        tx.delete(staff.doc(targetId));
        audit(tx, store, uid, 'OWNER', 'ROLE_CHANGED', 'USER', targetId, { previousRole: profile.role, newRole });
        notify(tx, store, targetId, 'Account role updated', `Your account role has been updated to ${newRole}.`);
        return { success: true };
    });
    const updateStaffPermissions = operation('updateStaffPermissions', ['OWNER'], async (tx, uid, data) => {
        only(data, ['targetUserId', 'permissions']);
        const targetId = id(data.targetUserId);
        const permissions = delegated(data.permissions);
        if (!Array.isArray(data.permissions) || data.permissions.length !== permissions.length) invalid();
        requireProfileRole((await tx.get(users.doc(targetId))).data(), ['CREATOR']);
        tx.set(staff.doc(targetId), { userId: targetId, permissions, updatedAt: stamp() });
        audit(tx, store, uid, 'OWNER', 'PERMISSIONS_CHANGED', 'STAFF', targetId, { permissions });
        return { success: true };
    });
    const roleDirectory = operation('roleDirectory', ['OWNER'], async (tx, uid, data) => {
        only(data, ['targetUserId']);
        if ('targetUserId' in data) {
            const row = await tx.get(users.doc(id(data.targetUserId)));
            return { success: true, data: [directoryRow(row)] };
        }
        const rows = await tx.get(users.limit(200));
        return { success: true, data: rows.docs.filter(d => roles.includes(d.data().role)).map(directoryRow) };
    });
    const getMyStaffPermissions = operation('getMyStaffPermissions', ['CREATOR'], async (tx, uid, data) => {
        only(data, []);
        const row = await tx.get(staff.doc(uid));
        return { success: true, data: { permissions: delegated(row.data()?.permissions) } };
    });
    const getStaffPermissions = operation('getStaffPermissions', ['OWNER'], async (tx, uid, data) => {
        only(data, []);
        const rows = await tx.get(users.where('role', '==', 'CREATOR').limit(200));
        const refs = rows.docs.filter(d => {
            const p = d.data();
            return p.isBlocked === false && !p.deleted && (!('accountStatus' in p) || p.accountStatus === 'ACTIVE');
        }).map(d => staff.doc(d.id));
        const grants = refs.length ? await tx.getAll(...refs) : [];
        return { success: true, data: grants.map(doc => ({ userId: doc.id, permissions: delegated(doc.data()?.permissions) })) };
    });
    return { submitCreatorRequest, getMyCreatorApplication, listCreatorRequests, countPendingCreatorRequests, processCreatorRequest,
        updateUserRole, updateStaffPermissions, roleDirectory, getStaffPermissions, getMyStaffPermissions };
}
module.exports = { roleService, ...roleService() };
