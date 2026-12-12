'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const p = require('../quiz_access_policy');
const creator = { role: 'CREATOR', isBlocked: false };
const admin = { role: 'OWNER', isBlocked: false };
const row = { createdBy: 'creator', status: 'published', accessMode: 'BATCH_ONLY' };
const linked = { verified: true, count: 1 }, absent = { verified: true, count: 0 };
test('legacy classification requires verified links and never overwrites explicit or unknown modes', () => {
    for (const links of [undefined, { verified: false, count: 1 }, absent, { verified: true, count: -1 }, { verified: true, count: 1.2 }])
        assert.deepEqual(p.planLegacyClassification({}, links), { action: 'review' });
    assert.deepEqual(p.planLegacyClassification({ status: 'published' }, linked), { action: 'classify', accessMode: 'BATCH_ONLY' });
    for (const accessMode of ['STANDALONE', 'BATCH_ONLY', 'unknown', ''])
        assert.deepEqual(p.planLegacyClassification({ accessMode }, linked), { action: 'unchanged' });
    assert.deepEqual(p.planLegacyClassification({ accessMode: null }, linked), { action: 'classify', accessMode: 'BATCH_ONLY' });
});
test('owner or admin may change mode only when active; batch-only requires a confirmed link', () => {
    assert.equal(p.canChangeMode(creator, 'creator', row, 'STANDALONE', linked), true);
    assert.equal(p.canChangeMode(creator, 'other', row, 'STANDALONE', linked), false);
    assert.equal(p.canChangeMode(admin, 'admin', row, 'STANDALONE', absent), true);
    assert.equal(p.canChangeMode({ ...admin, isBlocked: true }, 'admin', row, 'STANDALONE', linked), false);
    assert.equal(p.canChangeMode({ role: 'CREATOR' }, 'creator', row, 'STANDALONE', linked), false);
    assert.equal(p.canChangeMode(creator, 'creator', row, 'BATCH_ONLY', absent), false);
    assert.equal(p.canChangeMode(creator, 'creator', row, 'BATCH_ONLY', { verified: false, count: 1 }), false);
    assert.equal(p.canChangeMode(creator, 'creator', row, 'FREE', linked), false);
});
test('publication is independent from mode; batch membership does not hide standalone', () => {
    assert.equal(p.canListStandalone({ ...row, accessMode: 'STANDALONE', batchId: 'batch' }), true);
    assert.equal(p.canListStandalone(row), false);
    assert.equal(p.canListStandalone({ ...row, accessMode: 'STANDALONE', status: 'draft' }), false);
    assert.equal(p.canListStandalone({ ...row, accessMode: 'STANDALONE', deleted: true }), false);
    assert.equal(p.batchOnlyAvailable(row, linked), true);
    assert.equal(p.batchOnlyAvailable(row, absent), false);
    assert.equal(p.canListStandalone(row), false); // Losing a link never converts the mode.
    assert.equal(p.batchOnlyAvailable({ ...row, status: null }, linked), false);
});

test('batch browsing requires published quiz and batch plus a verified specific link', () => {
    const batch = { status: 'published' }, link = { verified: true, matches: true };
    for (const accessMode of ['STANDALONE', 'BATCH_ONLY']) {
        const quiz = { ...row, accessMode };
        assert.equal(p.canShowQuizInBatch(quiz, batch, link), true);
        for (const invalid of [null, {}, { verified: false, matches: true }, { verified: true, matches: false }])
            assert.equal(p.canShowQuizInBatch(quiz, batch, invalid), false);
        for (const hidden of [null, {}, { status: 'draft' }, { status: 'PUBLISHED' }, { status: 'published', deleted: true }]) {
            assert.equal(p.canShowQuizInBatch(quiz, hidden, link), false);
            assert.equal(p.canShowQuizInBatch(hidden, batch, link), false);
        }
    }
    for (const accessMode of [undefined, null, '', 'UNKNOWN'])
        assert.equal(p.canShowQuizInBatch({ ...row, accessMode }, batch, link), false);
    // A blocked creator does not itself unpublish previously published content.
    assert.equal(p.canShowQuizInBatch({ ...row, creatorBlocked: true }, batch, link), true);
});
