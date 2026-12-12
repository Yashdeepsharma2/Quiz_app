'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { HttpsError } = require('firebase-functions/v1').https;
const bootstrapPath = require.resolve('../bootstrap');
let state, writes;
const participant = { kind: 'participant' };
const session = { collection: () => ({ doc: () => participant }) };
const query = { where() { return this; }, limit() { return this; },
    async get() { return { empty: false, docs: [{ data: () => ({ sessionId: 's1' }) }] }; },
    doc() { return session; } };
const db = {
    collection(name) {
        if (name === 'liveSessions') return query;
        if (name === 'users') return { doc: () => ({ get: async () => ({ data: () => ({}) }) }) };
        throw new Error('unexpected collection');
    },
    async runTransaction(fn) {
        return fn({
            async get(ref) { return ref === session ? { exists: !!state, data: () => state } : { exists: false }; },
            update(ref, value) { writes.push({ ref, value }); },
            set(ref, value) { writes.push({ ref, value }); }
        });
    }
};
require.cache[bootstrapPath] = { id: bootstrapPath, filename: bootstrapPath, loaded: true, exports: {
    functions: { https: { HttpsError } }, db, enforceRateLimit: async () => {},
    admin: { firestore: { FieldValue: { increment: n => n } } }
} };
const { joinLiveSession } = require('../handlers/live_sessions');

test('join rechecks lobby and join code inside transaction', async () => {
    for (const value of [null, { status: 'ENDED', joinCode: 'ABC123' }, { status: 'LOBBY', joinCode: 'OTHER' }]) {
        state = value; writes = [];
        await assert.rejects(joinLiveSession('alice', { joinCode: 'abc123' }), e => e.code === 'failed-precondition');
        assert.equal(writes.length, 0);
    }
    state = { status: 'LOBBY', joinCode: 'ABC123' }; writes = [];
    await joinLiveSession('alice', { joinCode: 'abc123' });
    assert.equal(writes.length, 2);
});
