const test = require('node:test');
const assert = require('node:assert/strict');
const cloud = require('../cloudinary');
const bootstrap = require('../bootstrap');
const env = Object.fromEntries(Array.from({ length: 7 }, (_, i) =>
    [`CLOUDINARY_URL${i + 1}`, `cloudinary://123:mock-secret@cloud${i + 1}`]));
const kinds = ['chat', 'question', 'optionA', 'optionB', 'explanation', 'materialThumbnail', 'avatar'];
const fixtures = new Map();
function collection(path) {
    return { doc(id) {
        const key = `${path}/${id}`;
        return { get: async () => ({ exists: fixtures.has(key), data: () => fixtures.get(key) }), collection: name => collection(`${key}/${name}`) };
    } };
}
bootstrap.db.collection = collection;
bootstrap.enforceRateLimit = async () => {};
bootstrap.requireRole = async uid => assert.equal(uid, 'creator');
const media = require('../handlers/media');
const image = 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAAB';

test('all seven destinations, including odd/even options and generated thumbnails', () => {
    for (const [index, kind] of kinds.entries()) assert.equal(cloud.route(kind).secret, `CLOUDINARY_URL${index + 1}`);
    for (const [kind, alias] of [['optionC','optionA'], ['optionD','optionB'], ['solution','explanation'],
        ['aiThumbnail','materialThumbnail'], ['batchThumbnail','materialThumbnail'], ['quizThumbnail','materialThumbnail']]) {
        assert.deepEqual(cloud.route(kind), cloud.route(alias));
    }
    for (const invalid of ['constructor', '__proto__', 'CLOUDINARY_URL2', null]) assert.throws(() => cloud.route(invalid));
    assert.throws(() => cloud.credentials('bad-secret'), { message: 'Invalid Cloudinary configuration' });
});

test('parallel uploads isolate accounts and return only opaque IDs for authenticated media', async () => {
    await Promise.all(kinds.map(async (kind, index) => {
        const privateAsset = [0, 4].includes(index);
        const sdk = { uploader: { upload_stream(opts, cb) {
            assert.equal(opts.cloud_name, `cloud${index + 1}`);
            assert.equal(opts.type, privateAsset ? 'authenticated' : 'upload');
            assert.equal(opts.overwrite, false);
            return { end() { cb(null, { ...opts, format: 'jpg',
                secure_url: `https://res.cloudinary.com/${opts.cloud_name}/image/upload/photo.jpg` }); } };
        } } };
        const value = await cloud.uploadImage(kind, Buffer.from(image, 'base64'), env, sdk);
        assert.ok(!value.includes('mock-secret'));
        if (!privateAsset) return assert.match(value, /^https:\/\/res\.cloudinary\.com\//);
        assert.match(value, /^quizx\//);
        const signed = new URL(cloud.privateLink(kind, value, env));
        assert.equal(signed.searchParams.get('type'), 'authenticated');
        assert.ok(signed.searchParams.get('signature'));
        const ttl = +signed.searchParams.get('expires_at') - Math.floor(Date.now() / 1000);
        assert.ok(ttl > 0 && ttl <= 90);
        assert.ok(!signed.href.includes('mock-secret'));
        assert.throws(() => cloud.privateLink(kind === 'chat' ? 'explanation' : 'chat', value, env));
    }));
});

test('rejects unsupported or oversized files and malformed scope IDs', async () => {
    for (const file of ['YWJj', '', image + 'a'.repeat(6990508), null]) {
        assert.throws(() => media.decodeImage(file), { code: 'invalid-argument' });
    }
    await assert.rejects(media.upload('creator', { kind: 'question', scope: 'a/b', image }), { code: 'invalid-argument' });
});

test('cannot upload into a different creator quiz or another avatar', async () => {
    fixtures.set('tests/t1', { createdBy: 'owner' });
    for (const kind of ['question', 'optionC', 'optionD', 'explanation', 'avatar']) {
        await assert.rejects(media.upload('creator', { kind, scope: 't1', image }), { code: 'permission-denied' });
    }
});

test('only current members can request a room attachment; never trusts caller asset IDs', async t => {
    t.mock.method(cloud, 'privateLink', (kind, asset) => `${kind}:${asset}`);
    const data = { kind: 'chat', scope: 'room1', id: 'event', asset: 'fake' };
    fixtures.set('teamQuizRooms/room1', { status: 'LOBBY' });
    fixtures.set('teamQuizRooms/room1/activity/event', { attachment: 'stored' });
    await assert.rejects(media.read('alice', data), { code: 'permission-denied' });
    fixtures.set('teamQuizRooms/room1/members/alice', { left: false });
    assert.equal((await media.read('alice', data)).url, 'chat:stored');
    fixtures.delete('teamQuizRooms/room1');
    await assert.rejects(media.read('alice', data), { code: 'permission-denied' });
    fixtures.set('teamQuizRooms/room1', { status: 'LOBBY' });
    fixtures.set('teamQuizRooms/room1/members/alice', { left: true });
    await assert.rejects(media.read('alice', data), { code: 'permission-denied' });
    await assert.rejects(media.upload('alice', { ...data, image }), { code: 'permission-denied' });
});

test('private explanation must belong to this student’s submitted review', async t => {
    t.mock.method(cloud, 'privateLink', (kind, asset) => `${kind}:${asset}`);
    const data = { kind: 'explanation', scope: 'attempt', id: 'q1' };
    fixtures.set('results/attempt', { userId: 'alice', review: [{ questionId: 'q1', explanationImage: 'stored' }] });
    assert.equal((await media.read('alice', data)).url, 'explanation:stored');
    await assert.rejects(media.read('bob', data), { code: 'permission-denied' });
    await assert.rejects(media.read('alice', { ...data, id: 'q2' }), { code: 'not-found' });
});
