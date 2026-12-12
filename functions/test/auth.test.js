'use strict';
const { test } = require('node:test');
const assert = require('node:assert/strict');
const { accountService } = require('../handlers/auth');

const context = { auth: { uid: 'member1', token: { auth_time: 100, firebase: { sign_in_provider: 'phone' } } } };
const denied = reason => e => e.code === 'permission-denied' && e.details.reason === reason;

// Simulate optimistic Firestore conflicts. All first readers see the same missing
// document; only the first create commits. Later transactions must read again.
function fixture(initial, overrides = {}) {
    let row = initial;
    let creates = 0;
    const snapshot = () => { const copy = row; return { exists: !!copy, data: () => copy }; };
    const ref = { get: async () => snapshot() };
    const store = {
        collection(name) {
            assert.equal(name, 'users');
            return { doc(uid) { assert.equal(uid, context.auth.uid); return ref; } };
        },
        async runTransaction(callback) {
            for (;;) {
                const before = row;
                let pending;
                const result = await callback({
                    get: async () => snapshot(),
                    update(target, fields) { assert.equal(target, ref); pending = { ...row, ...fields }; },
                    create(target, value) { assert.equal(target, ref); assert.equal(before, undefined); pending = value; }
                });
                if (before !== row) continue;
                if (pending) { creates++; row = pending; }
                return result;
            }
        }
    };
    const lookup = async uid => ({ uid, disabled: false, providerData: [{ providerId: 'phone' }], ...overrides });
    return { ...accountService({ store, lookup, limit: async () => {} }), row: () => row, creates: () => creates };
}

test('no auth: bootstrap, status and shared account gate reject', async () => {
    const api = fixture();
    await assert.rejects(api.bootstrapUser({}, {}), { code: 'unauthenticated' });
    await assert.rejects(api.checkSession({ sessionId: 's' }, {}), { code: 'unauthenticated' });
    await assert.rejects(api.requireActiveAccount({}), { code: 'unauthenticated' });
    assert.equal(api.creates(), 0);
});

test('no caller-controlled identity, claims, profile fields or verification', async () => {
    const api = fixture();
    for (const key of ['uid','userId','role','isBlocked','accountStatus','admin','claims','provider','emailVerified','email','activeSessions']) {
        await assert.rejects(api.bootstrapUser({ [key]: true }, context), { code: 'invalid-argument' });
    }
    assert.equal(api.creates(), 0);
});

test('concurrent first login creates exactly one server-authored Student and retry is read only', async () => {
    const api = fixture();
    const results = await Promise.all(Array.from({ length: 25 }, () => api.bootstrapUser({}, context)));
    for (const result of results) assert.deepEqual(result, { status: 'ACTIVE', role: 'STUDENT' });
    const original = api.row();
    assert.equal(original.userId, context.auth.uid);
    assert.equal(original.isBlocked, false);
    assert.equal(original.role, 'STUDENT');
    assert.equal(original.referralCode, 'MEMBER');
    assert.ok(original.createdAt && original.updatedAt);
    await api.bootstrapUser(null, context);
    assert.equal(api.row(), original);
    assert.equal(api.creates(), 1);
});

test('supported providers must agree with Admin SDK and never overwrite existing profiles', async () => {
    for (const role of ['ADMIN', 'OWNER', 'CREATOR', 'STUDENT']) {
        const existing = { role, isBlocked: false, accountStatus: 'ACTIVE', displayName: 'original' };
        for (const provider of ['google.com', 'password', 'phone']) {
            const api = fixture(existing, { providerData: [{ providerId: provider }], displayName: 'other' });
            const token = { auth_time: 100, firebase: { sign_in_provider: provider } };
            assert.equal((await api.bootstrapUser({}, { auth: { uid: context.auth.uid, token } })).role, role);
            assert.equal(api.row(), existing);
            assert.equal(api.row().displayName, 'original');
            assert.equal(api.creates(), 0);
        }
    }
});

test('missing, malformed and contradictory status never grants access or repairs an existing row', async () => {
    for (const fields of [{}, { isBlocked: null }, { isBlocked: 'false' }, { isBlocked: 0 },
        { isBlocked: false, accountStatus: null }, { isBlocked: false, accountStatus: 'OTHER' }]) {
        const original = { role: 'OWNER', ...fields };
        const api = fixture(original);
        await assert.rejects(api.bootstrapUser({}, context), denied('UNKNOWN'));
        await assert.rejects(api.requireActiveAccount(context), denied('UNKNOWN'));
        assert.equal(api.row(), original);
    }
    const missing = fixture();
    await assert.rejects(missing.checkSession({ sessionId: 's' }, context), denied('UNKNOWN'));
    assert.equal(missing.creates(), 0);
});

test('blocked and disabled identities stay blocked, including admin', async () => {
    for (const api of [fixture({ role: 'ADMIN', isBlocked: true }),
        fixture({ role: 'OWNER', isBlocked: false, accountStatus: 'BLOCKED' }),
        fixture(undefined, { disabled: true })]) {
        await assert.rejects(api.bootstrapUser({}, context), denied('BLOCKED'));
        await assert.rejects(api.requireActiveAccount(context), denied('BLOCKED'));
        assert.equal(api.creates(), 0);
    }
});

test('revoked token, mismatched provider and unsupported provider fail closed', async () => {
    const revoked = fixture(undefined, { tokensValidAfterTime: new Date(101000).toISOString() });
    await assert.rejects(revoked.bootstrapUser({}, context), { code: 'unauthenticated' });
    await assert.rejects(fixture(undefined, { providerData: [] }).bootstrapUser({}, context), denied('UNKNOWN'));
    await assert.rejects(fixture().bootstrapUser({}, { auth: { uid: context.auth.uid, token: {
        auth_time: 100, firebase: { sign_in_provider: 'anonymous' }
    } } }), denied('UNKNOWN'));
});

test('active account helper, exact session membership and response minimization', async () => {
    const api = fixture({ role: 'CREATOR', isBlocked: false, activeSessions: ['current'] });
    assert.equal((await api.requireActiveAccount(context)).role, 'CREATOR');
    assert.deepEqual(await api.checkSession({ sessionId: 'current' }, context), { role: 'CREATOR', status: 'ACTIVE' });
    await assert.rejects(api.checkSession({ sessionId: 'old' }, context), denied('EXPIRED'));
    await assert.rejects(api.checkSession({ sessionId: 'current', uid: 'other' }, context), { code: 'invalid-argument' });
});

test('upstream errors are not surfaced; a retry can finish without another sign-in', async () => {
    let first = true;
    const api = accountService({ lookup: async uid => {
        if (first) { first = false; throw new Error('internal detail'); }
        return { uid, disabled: false };
    }, store: { collection: () => ({ doc: () => ({ get: async () => ({ data: () => ({ isBlocked: false }) }) }) }) } });
    await assert.rejects(api.requireActiveAccount(context), { code: 'unavailable', message: 'Account check unavailable. Retry later.' });
    assert.equal((await api.requireActiveAccount(context)).isBlocked, false);
});

test('explicit verified email sync accepts no user fields and cannot change role or status', async () => {
    const profile = { isBlocked: false, role: 'OWNER' };
    const api = fixture(profile, { email: 'synthetic@example.invalid', emailVerified: true });
    await assert.rejects(api.syncVerifiedEmail({ emailVerified: true }, context), { code: 'invalid-argument' });
    await assert.rejects(fixture(profile).syncVerifiedEmail({}, context), denied('UNKNOWN'));
    await api.syncVerifiedEmail({}, context);
    assert.equal(api.row().role, 'OWNER');
    assert.equal(api.row().isBlocked, false);
    assert.equal(api.row().email, 'synthetic@example.invalid');
});
