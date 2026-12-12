const test = require('node:test');
const assert = require('node:assert/strict');
const { bestEntry, entryId } = require('../handlers/leaderboard');
const { searchPatch } = require('../handlers/maintenance');
const { finalizeCapture } = require('../handlers/payments');
const { db } = require('../bootstrap');

const row = { userId: 'alice', testId: 'math', score: 9, timeTaken: 500 };
test('projection excludes answers, timing breakdown and review data', () => {
    assert.deepEqual(bestEntry({ ...row, answers: {}, review: [{}], questionTimeMs: {} }), row);
});
test('leaderboard uses best score and faster time, not most recent result', () => {
    assert.equal(bestEntry({ ...row, score: 8 }, row), null);
    assert.equal(bestEntry({ ...row, timeTaken: 501 }, row), null);
    assert.equal(bestEntry(row, row), null);
    assert.equal(bestEntry({ ...row, timeTaken: 499 }, row).timeTaken, 499);
    assert.equal(bestEntry({ ...row, score: 10 }, row).score, 10);
    assert.notEqual(entryId('a_b', 'c'), entryId('a', 'b_c'));
});
test('normalized search updates converge and skip student profiles', () => {
    assert.deepEqual(searchPatch('contents', 'c', { title: '  Hindi ' }), { title_lowercase: 'hindi' });
    assert.equal(searchPatch('users', 'u', { role: 'STUDENT' }), null);
    const creator = { role: 'CREATOR', displayName: 'Asha' };
    const patch = searchPatch('users', 'u', creator);
    assert.deepEqual(patch, { searchName: 'asha' });
    assert.equal(searchPatch('users', 'u', { ...creator, ...patch }), null);
});
const capture = { id: 'pay1', order_id: 'order1', amount: 10000, status: 'captured', currency: 'INR' };
test('incomplete and non-INR payments do not enter fulfillment', async () => {
    for (const change of [{ status: 'authorized' }, { currency: 'USD' }, { amount: 0 }]) {
        await assert.rejects(finalizeCapture({ ...capture, ...change }), /Invalid capture/);
    }
});
test('webhook and checkout share a single ledger, order, notification pair and entitlement', async t => {
    const order = { userId: 'alice', itemId: 'batch_b1', amount: 100, status: 'PENDING' };
    const writes = [];
    t.mock.method(db, 'runTransaction', async fn => fn({
        get: async ref => ref.path === 'batches/b1' ? { exists: true, data: () => ({ createdBy: 'teacher' }) } : {
            size: 1, empty: false, docs: [{ id: 'order1', ref: db.doc('payments/order1'), data: () => order }]
        },
        update(ref, patch) { writes.push(ref.path); Object.assign(order, patch); },
        set(ref) { writes.push(ref.path); }
    }));
    await assert.rejects(finalizeCapture({ ...capture, amount: 9999 }), /mismatch/);
    await assert.rejects(finalizeCapture(capture, { ...order, userId: 'bob' }), /mismatch/);
    assert.equal(writes.length, 0);
    await finalizeCapture(capture);
    await finalizeCapture(capture, order);
    assert.equal(order.status, 'SUCCESS');
    assert.equal(writes.length, 5);
    assert.ok(writes.includes('payments/order1'));
    assert.ok(writes.includes('earningsLedger/order1'));
    assert.ok(writes.includes('enrollments/alice_b1'));
    order.status = 'REFUNDED';
    await assert.rejects(finalizeCapture(capture), /closed/);
});
