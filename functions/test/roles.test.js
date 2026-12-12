'use strict';
const { test } = require('node:test');
const assert = require('node:assert/strict');
const { roleService } = require('../handlers/roles');
const { requireProfileRole, requireOwnership, delegated } = require('../access');

const student = { role: 'STUDENT', isBlocked: false };
const owner = { ...student, role: 'OWNER' };
const creator = { ...student, role: 'CREATOR' };
const form = { displayName: 'Teacher', subjects: 'Math', experience: 'Two years', bio: 'Teaching plan' };
const pending = { ...form, userId: 's', status: 'PENDING', requestId: 'r' };
const decision = { requestId: 'r', approve: true };
const denied = { code: 'permission-denied' };
const invalid = { code: 'invalid-argument' };
const conflict = { code: 'failed-precondition' };

// Optimistic transaction double: discard the entire write set and retry the
// callback if any concurrent transaction has committed since the snapshot.
function fixture(seed = {}, rejectCommit = false) {
    let rows = new Map(Object.entries({ 'users/a': owner, 'users/s': student, 'users/c': creator, ...seed }));
    let sequence = 0;
    const store = {
        collection(name) {
            const query = (filter = () => true, max = Infinity) => ({ name, filter, max,
                limit: n => query(filter, n), where: (field, op, value) => query(row => row[field] === value),
                doc: (id = `auto${++sequence}`) => ({ id, path: `${name}/${id}` }) });
            return query();
        },
        async runTransaction(callback) {
            for (;;) {
                const before = rows;
                const next = new Map(before);
                const snap = ref => ({ id: ref.id, data: () => before.get(ref.path) });
                let writing = false;
                const tx = {
                    async get(ref) {
                        assert.ok(!writing);
                        if (ref.path) return snap(ref);
                        const docs = [...before].filter(([key, val]) => key.startsWith(`${ref.name}/`) && ref.filter(val))
                            .slice(0, ref.max).map(([path]) => snap({ path, id: path.split('/')[1] }));
                        return { docs };
                    },
                    async getAll(...refs) { assert.ok(!writing); return refs.map(snap); },
                    create(ref, row) { assert.ok(!next.has(ref.path)); tx.set(ref, row); },
                    update(ref, patch) { assert.ok(next.has(ref.path)); tx.set(ref, { ...next.get(ref.path), ...patch }); },
                    set(ref, row) { writing = true; next.set(ref.path, row); },
                    delete(ref) { writing = true; next.delete(ref.path); }
                };
                const response = await callback(tx);
                if (before !== rows) continue;
                if (rejectCommit) throw new Error('simulation');
                if (writing) rows = next;
                return response;
            }
        }
    };
    return { ...roleService(store, async () => {}), read: key => rows.get(key),
        all: name => [...rows].filter(([k]) => k.startsWith(`${name}/`)).map(([, v]) => v) };
}

test('unauthenticated, blocked, deleted, stale staff/Admin claims and unknown account status fail closed', async () => {
    for (const p of [student, creator, { ...owner, isBlocked: true }, { ...owner, deleted: true },
        { role: 'OWNER' }, { ...owner, accountStatus: 'BLOCKED' }, { ...student, admin: true, claims: { role: 'OWNER' } }]) {
        const api = fixture({ 'users/a': p, 'creatorRequests/r': pending,
            'staffPermissions/a': { permissions: ['CHANGE_USER_ROLES', 'MANAGE_STAFF_PERMISSIONS'] } });
        await assert.rejects(api.listCreatorRequests('a'), denied);
        await assert.rejects(api.processCreatorRequest('a', decision), denied);
        await assert.rejects(api.updateUserRole('a', { targetUserId: 's', newRole: 'OWNER' }), denied);
        await assert.rejects(api.getStaffPermissions('a'), denied);
        await assert.rejects(api.updateStaffPermissions('a', { targetUserId: 'c', permissions: [] }), denied);
        await assert.rejects(api.roleDirectory('a'), denied);
        assert.equal(api.all('systemLogs').length, 0);
    }
    await assert.rejects(fixture().updateUserRole(null, {}), { code: 'unauthenticated' });
    assert.throws(() => requireProfileRole(student, ['OWNER']), denied);
    assert.throws(() => requireOwnership('a', pending), denied);
});

test('submission uses caller, validates exact form and never grants a role', async () => {
    const api = fixture();
    for (const key of ['uid','userId','requestId','role','admin','status','createdAt','approve','processedAt','processedBy','notes']) {
        await assert.rejects(api.submitCreatorRequest('s', { ...form, [key]: 'forged' }), invalid);
    }
    for (const [key, max] of Object.entries({ displayName: 120, subjects: 120, experience: 120, portfolioUrl: 300, bio: 600 })) {
        await assert.rejects(api.submitCreatorRequest('s', { ...form, [key]: 'x'.repeat(max + 1) }), invalid);
        if (key !== 'portfolioUrl') await assert.rejects(api.submitCreatorRequest('s', { ...form, [key]: ' ' }), invalid);
    }
    await assert.rejects(api.submitCreatorRequest('c', form), denied);
    await assert.rejects(fixture({ 'users/s': { ...student, isBlocked: true } }).submitCreatorRequest('s', form), denied);
    assert.equal((await api.submitCreatorRequest('s', form)).status, 'PENDING');
    assert.equal(api.read('users/s').role, 'STUDENT');
    assert.equal(api.all('creatorRequests')[0].userId, 's');
    assert.deepEqual(await api.getMyCreatorApplication('s'), { success: true, status: 'PENDING' });
    await assert.rejects(api.getMyCreatorApplication('c', { userId: 's' }), invalid);
    assert.equal((await api.getMyCreatorApplication('c')).status, null);
    assert.equal((await api.listCreatorRequests('a')).data[0].bio, form.bio);
});

test('duplicate pending submissions serialize, rejected requests allow fresh submission, approved history does not', async () => {
    const api = fixture();
    const results = await Promise.allSettled([api.submitCreatorRequest('s', form), api.submitCreatorRequest('s', form)]);
    assert.equal(results.filter(r => r.status === 'fulfilled').length, 1);
    assert.equal(api.all('creatorRequests').length, 1);
    await assert.rejects(api.submitCreatorRequest('s', form), { code: 'already-exists' });
    await api.processCreatorRequest('a', { requestId: api.all('creatorRequests')[0].requestId, approve: false });
    assert.equal((await api.getMyCreatorApplication('s')).status, 'REJECTED');
    await api.submitCreatorRequest('s', form);
    assert.equal(api.all('creatorRequests').length, 2);
    await assert.rejects(fixture({ 'creatorRequests/r': { ...pending, status: 'APPROVED' } }).submitCreatorRequest('s', form), conflict);
});

test('approval and rejection preserve Admin roles, blocks and unrelated fields; reviewer and audit are server-owned', async () => {
    for (const role of ['STUDENT', 'CREATOR', 'OWNER', 'ADMIN']) for (const approve of [true, false]) {
        const api = fixture({ 'users/s': { role, isBlocked: true, accountStatus: 'BLOCKED' }, 'creatorRequests/r': pending });
        await api.processCreatorRequest('a', { ...decision, approve });
        assert.equal(api.read('users/s').role, approve && role === 'STUDENT' ? 'CREATOR' : role);
        assert.equal(api.read('users/s').isBlocked, true);
        assert.equal(api.read('users/s').accountStatus, 'BLOCKED');
        assert.equal(api.read('creatorRequests/r').processedBy, 'a');
        assert.ok(api.read('creatorRequests/r').processedAt);
        assert.equal(api.read('creatorRequests/r').status, approve ? 'APPROVED' : 'REJECTED');
        assert.equal(api.all('systemLogs').length, 1);
        assert.equal(api.all('userNotifications').length, 1);
        await assert.rejects(api.processCreatorRequest('a', { ...decision, approve }), conflict);
    }
});

test('conflicting reviews commit one matching decision, role, audit and notification', async () => {
    for (const first of [true, false]) {
        const api = fixture({ 'creatorRequests/r': pending, 'users/b': owner });
        const results = await Promise.allSettled([api.processCreatorRequest('a', { ...decision, approve: first }),
            api.processCreatorRequest('b', { ...decision, approve: !first })]);
        assert.equal(results.filter(r => r.status === 'fulfilled').length, 1);
        const status = api.read('creatorRequests/r').status;
        assert.equal(api.read('users/s').role, status === 'APPROVED' ? 'CREATOR' : 'STUDENT');
        assert.equal(api.all('systemLogs').length, 1);
        assert.equal(api.all('userNotifications').length, 1);
    }
});

test('missing, invalid, self and forged decisions fail; failed commit leaks no successful side effects', async () => {
    await assert.rejects(fixture().processCreatorRequest('a', decision), { code: 'not-found' });
    for (const bad of [{ ...decision, approve: 'yes' }, { ...decision, role: 'OWNER' }, { ...decision, userId: 'c' }]) {
        await assert.rejects(fixture().processCreatorRequest('a', bad), invalid);
    }
    await assert.rejects(fixture({ 'creatorRequests/r': { ...pending, userId: 'a' } }).processCreatorRequest('a', decision), denied);
    await assert.rejects(fixture({ 'creatorRequests/r': { ...pending, status: 'INVALID' } }).processCreatorRequest('a', decision), conflict);
    const api = fixture({ 'creatorRequests/r': pending }, true);
    await assert.rejects(api.processCreatorRequest('a', decision), { code: 'unavailable' });
    assert.equal(api.read('creatorRequests/r').status, 'PENDING');
    assert.equal(api.read('users/s').role, 'STUDENT');
    assert.equal(api.all('systemLogs').length + api.all('userNotifications').length, 0);
});

test('only another active Admin can demote an Admin; mutual demotion cannot remove both', async () => {
    const api = fixture({ 'users/b': owner });
    await assert.rejects(api.updateUserRole('a', { targetUserId: 'a', newRole: 'STUDENT' }), conflict);
    await assert.rejects(api.updateUserRole('a', { targetUserId: 's', newRole: 'ADMIN' }), invalid);
    const results = await Promise.allSettled(['a','b'].map(uid => api.updateUserRole(uid,
        { targetUserId: uid === 'a' ? 'b' : 'a', newRole: 'STUDENT' })));
    assert.equal(results.filter(r => r.status === 'fulfilled').length, 1);
    assert.equal(api.all('users').filter(p => p.role === 'OWNER').length, 1);
});

test('only allowlisted Creator grants, no privilege resurrection, directory only returns selected fields', async () => {
    const api = fixture({ 'users/c': { ...creator, activeSessions: ['sample'], fcmTokens: [] } });
    for (const permission of ['CHANGE_USER_ROLES','MANAGE_STAFF_PERMISSIONS','VIEW_SYSTEM_LOGS','DELETE_USERS','BLOCK_USERS','UNKNOWN']) {
        await assert.rejects(api.updateStaffPermissions('a', { targetUserId: 'c', permissions: [permission] }), invalid);
        assert.deepEqual(delegated([permission]), []);
    }
    await assert.rejects(api.updateStaffPermissions('a', { targetUserId: 's', permissions: [] }), denied);
    await api.updateStaffPermissions('a', { targetUserId: 'c', permissions: ['MODERATE_QUIZZES'] });
    assert.deepEqual((await api.getStaffPermissions('a')).data[0].permissions, ['MODERATE_QUIZZES']);
    const row = (await api.roleDirectory('a', { targetUserId: 'c' })).data[0];
    assert.ok(!('activeSessions' in row) && !('fcmTokens' in row));
    await api.updateUserRole('a', { targetUserId: 'c', newRole: 'STUDENT' });
    assert.equal(api.read('staffPermissions/c'), undefined);
});


test('a demoted reviewer cannot reuse privileges; grants are self-only and filtered', async () => {
    const api = fixture({ 'users/b': owner, 'creatorRequests/r': pending,
        'staffPermissions/c': { permissions: ['CHANGE_USER_ROLES', 'MODERATE_BATCHES'] } });
    await api.updateUserRole('a', { targetUserId: 'b', newRole: 'CREATOR' });
    await assert.rejects(api.processCreatorRequest('b', decision), denied);
    await assert.rejects(api.countPendingCreatorRequests('b'), denied);
    await assert.rejects(api.getMyStaffPermissions('s'), denied);
    await assert.rejects(api.getMyStaffPermissions('c', { userId: 'a' }), invalid);
    assert.deepEqual((await api.getMyStaffPermissions('c')).data.permissions, ['MODERATE_BATCHES']);
});

test('ambiguous legacy records require reconciliation, not another promotion', async () => {
    const api = fixture({ 'creatorRequests/r': pending, 'creatorRequests/other': { ...pending, requestId: 'other' } });
    await assert.rejects(api.processCreatorRequest('a', decision), conflict);
    assert.equal(api.read('users/s').role, 'STUDENT');
    const missing = fixture({ 'users/s': { ...student, creatorRequestStatus: 'APPROVED' } });
    await assert.rejects(missing.submitCreatorRequest('s', form), conflict);
    await assert.rejects(missing.getMyCreatorApplication('s'), conflict);
});

test('exported role callables reject missing auth before touching Firestore or trusting payloads', async () => {
    const api = require('../index');
    for (const name of ['submitCreatorRequest', 'getMyCreatorApplication', 'countPendingCreatorRequests',
        'listCreatorRequests', 'processCreatorRequest', 'roleDirectory', 'updateUserRole', 'getStaffPermissions',
        'getMyStaffPermissions', 'updateStaffPermissions', 'getSystemLogs']) {
        await assert.rejects(api[name].run({ uid: 'a', role: 'OWNER' }, {}), { code: 'unauthenticated' });
    }
});
