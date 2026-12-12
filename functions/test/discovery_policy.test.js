'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { published, canManage, canPreviewQuiz, publicCreator } = require('../discovery_policy');
const creator = { role: 'CREATOR', isBlocked: false };
const owner = { role: 'OWNER', isBlocked: false };
test('only explicit published and non-deleted rows qualify', () => {
    for (const row of [null, {}, { status: null }, { status: 'draft' }, { status: 'unpublished' },
        { status: 'PUBLISHED' }, { status: 'other' }, { status: 'published', deleted: true },
        { status: 'published', isDeleted: true }]) assert.equal(published(row), false);
    assert.equal(published({ status: 'published' }), true);
});
test('active creator owns management; active owner can manage; blocked cannot preview', () => {
    const row = { createdBy: 'a', status: 'draft' };
    assert.equal(canManage(creator, 'a', row), true);
    assert.equal(canManage(creator, 'b', row), false);
    assert.equal(canManage(owner, 'b', row), true);
    assert.equal(canManage({ ...owner, isBlocked: true }, 'b', row), false);
    assert.equal(canManage({ role: 'CREATOR' }, 'a', row), false);
    assert.equal(canManage({ role: 'STUDENT', isBlocked: false }, 'a', row), false);
    assert.equal(canPreviewQuiz(creator, 'a', row), true);
    assert.equal(canPreviewQuiz(creator, 'a', { ...row, deleted: true }), false);
});
test('public creator is an explicit minimal projection and blocked profiles disappear', () => {
    const profile = { ...creator, displayName: ' Alice ', avatarUrl: 'https://example.test/avatar',
        email: 'private@example.test', phone: 'private', state: 'private', apiKey: 'private', bio: 'not yet reviewed' };
    assert.deepEqual(publicCreator('a', profile), { id: 'a', role: 'CREATOR', displayName: 'Alice', avatarUrl: 'https://example.test/avatar' });
    assert.equal(publicCreator('a', { ...profile, isBlocked: true }), null);
    assert.equal(publicCreator('a', { ...profile, role: 'STUDENT' }), null);
    assert.deepEqual(publicCreator('a', { ...profile, avatarUrl: 'javascript:alert(1)' }), { id: 'a', role: 'CREATOR', displayName: 'Alice' });
});
