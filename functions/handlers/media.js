const { functions, db, requireRole, enforceRateLimit } = require('../bootstrap');
const cloud = require('../cloudinary');
const fail = (code, message) => { throw new functions.https.HttpsError(code, message); };
function documentId(id) {
    if (typeof id !== 'string' || !/^[a-zA-Z0-9_-]{1,160}$/.test(id)) fail('invalid-argument', 'Invalid ID.');
    return id;
}
function decodeImage(value) {
    if (typeof value === 'string' && value.length <= 6990508 && /^[a-zA-Z0-9+/]+={0,2}$/.test(value)) {
        const bytes = Buffer.from(value, 'base64');
        const start = bytes.subarray(0, 12).toString('hex');
        if (bytes.length <= 5242880 && /^(ffd8ff|89504e470d0a1a0a|52494646.{8}57454250)/.test(start)) return bytes;
    }
    fail('invalid-argument', 'Expected a JPEG, PNG or WebP up to 5 MiB.');
}
async function member(uid, id) {
    const room = db.collection('teamQuizRooms').doc(documentId(id));
    const [roomSnap, memberSnap] = await Promise.all([room.get(), room.collection('members').doc(uid).get()]);
    const row = memberSnap.data();
    // Firestore leaves subcollections behind when their parent is deleted.
    if (!roomSnap.exists || !row || row.left !== false) fail('permission-denied', 'Active room membership required.');
    return { room, row };
}
async function upload(uid, data) {
    const { kind, scope } = data;
    let slot;
    try { slot = cloud.route(kind).secret; } catch { fail('invalid-argument', 'Unsupported image category.'); }
    const bytes = decodeImage(data.image);
    let chat;
    if (kind === 'chat') chat = await member(uid, scope);
    else if (kind !== 'avatar') {
        await requireRole(uid, ['CREATOR', 'OWNER']);
        if (slot !== 'CLOUDINARY_URL6') {
            const test = await db.collection('tests').doc(documentId(scope)).get();
            if (test.data()?.createdBy !== uid) fail('permission-denied', 'Quiz ownership required.');
        }
    } else if (scope !== uid) fail('permission-denied', 'Only your own avatar can be changed.');
    await enforceRateLimit({ action: 'mediaUpload', userId: uid, windowMs: 60000,
        maxPerWindow: chat || kind === 'avatar' ? 12 : 180 });
    let asset;
    try { asset = await cloud.uploadImage(kind, bytes); }
    catch { fail('unavailable', 'Image upload unavailable.'); }
    if (chat) {
        const ref = chat.room.collection('activity').doc();
        await db.runTransaction(async tx => {
            const [room, current] = await Promise.all([
                tx.get(chat.room), tx.get(chat.room.collection('members').doc(uid))
            ]);
            if (!room.exists || current.data()?.left !== false) fail('permission-denied', 'Membership expired.');
            tx.set(ref, { activityId: ref.id, userId: uid, displayName: chat.row.displayName || '',
                message: '📷', attachment: asset, createdAt: Date.now() });
        });
        return { asset: ref.id };
    }
    return { asset };
}
async function read(uid, { kind, scope, id }) {
    documentId(id);
    await enforceRateLimit({ action: 'privateImage', userId: uid, windowMs: 60000, maxPerWindow: 120 });
    let asset;
    if (kind === 'chat') {
        const { room } = await member(uid, scope);
        asset = (await room.collection('activity').doc(id).get()).data()?.attachment;
    } else if (kind === 'explanation') {
        const result = (await db.collection('results').doc(documentId(scope)).get()).data();
        if (result?.userId !== uid) fail('permission-denied', 'Your submitted result is required.');
        asset = result.review?.find(row => row.questionId === id)?.explanationImage;
    } else fail('invalid-argument', 'Invalid media category.');
    if (!asset) fail('not-found', 'Image unavailable.');
    try { return { url: cloud.privateLink(kind, asset) }; }
    catch { fail('unavailable', 'Private image unavailable.'); }
}
module.exports = { upload, read, decodeImage };
