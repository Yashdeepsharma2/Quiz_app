'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { HttpsError } = require('firebase-functions/v1').https;
const bootstrapPath = require.resolve('../bootstrap');
let roomState, memberState, writes;
const roomRef = { id: 'room', collection(name) { return { doc(id) { return { id: id || 'event', kind: name }; } }; } };
const query = { where() { return this; }, limit() { return this; }, async get() { return { empty: false, docs: [{ ref: roomRef }] }; } };
const db = {
    collection(name) {
        if (name === 'teamQuizRooms') return query;
        if (name === 'users') return { doc() { return { async get() { return { data: () => ({}) }; } }; } };
        throw new Error('Unexpected collection');
    },
    async runTransaction(fn) {
        return fn({
            async get(ref) {
                const data = ref === roomRef ? roomState : memberState;
                return { exists: data != null, data: () => data };
            },
            update(ref, value) { writes.push({ op: 'update', ref, value }); },
            set(ref, value) { writes.push({ op: 'set', ref, value }); }
        });
    }
};
require.cache[bootstrapPath] = { id: bootstrapPath, filename: bootstrapPath, loaded: true, exports: {
    functions: { https: { HttpsError } }, db, enforceRateLimit: async () => {},
    admin: { firestore: { FieldValue: { arrayUnion: value => ({ union: value }) } } }
} };
const { joinTeamQuizRoom } = require('../handlers/team_quiz');
test('rechecks lobby status inside the transaction before any write', async () => {
    roomState = { status: 'IN_PROGRESS', joinCode: 'ABC234' }; memberState = null; writes = [];
    await assert.rejects(joinTeamQuizRoom('u', { joinCode: 'ABC234' }), e => e.code === 'failed-precondition');
    assert.equal(writes.length, 0);
});
test('rejoining restores memberIds; duplicate joins do not duplicate activity', async () => {
    roomState = { status: 'LOBBY', joinCode: 'ABC234' }; memberState = { left: true }; writes = [];
    await joinTeamQuizRoom('u', { joinCode: 'ABC234' });
    assert.deepEqual(writes.find(w => w.ref === roomRef).value.memberIds, { union: 'u' });
    assert.equal(writes.filter(w => w.ref.kind === 'activity').length, 1);
    memberState = { left: false }; writes = [];
    await joinTeamQuizRoom('u', { joinCode: 'ABC234' });
    assert.equal(writes.filter(w => w.ref.kind === 'activity').length, 0);
});
