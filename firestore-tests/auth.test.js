// Disposable Auth emulator only. No client config, passwords or links are read from disk.
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const { randomUUID } = require('node:crypto');
const { initializeApp, deleteApp } = require('firebase/app');
const { getAuth, connectAuthEmulator, signInWithEmailAndPassword, signInWithEmailLink,
    signOut, confirmPasswordReset, getIdToken } = require('firebase/auth');
const admin = require('firebase-admin');

let client, auth, server;
const projectId = 'demo-quizx';
const settings = { url: 'https://example.invalid/login', handleCodeInApp: true };
before(() => {
    assert.equal(process.env.FIREBASE_AUTH_EMULATOR_HOST, '127.0.0.1:9099');
    assert.equal(process.env.GCLOUD_PROJECT, projectId);
    client = initializeApp({ projectId, apiKey: projectId });
    auth = getAuth(client);
    connectAuthEmulator(auth, 'http://127.0.0.1:9099', { disableWarnings: true });
    server = admin.initializeApp({ projectId });
});
after(async () => {
    if (client) await deleteApp(client);
    if (server) await server.delete();
});

test('email-link first sign-in, verified provider, server bootstrap, refresh, logout and one-time use', async () => {
    const email = `${randomUUID()}@example.invalid`;
    const link = await server.auth().generateSignInWithEmailLink(email, settings);
    const { user } = await signInWithEmailLink(auth, email, link);
    assert.equal(user.emailVerified, true);
    const token = await server.auth().verifyIdToken(await getIdToken(user, true));
    assert.equal(token.firebase.sign_in_provider, 'password');
    const { accountService } = require('../functions/handlers/auth');
    // Exercise the real Admin Auth lookup, with no connection to Firestore.
    const store = { collection: () => ({ doc: () => ({}) }),
        runTransaction: callback => callback({ get: async () => ({ exists: false }),
            create: (_, fields) => { assert.equal(fields.userId, user.uid); assert.equal(fields.isBlocked, false); } }) };
    const api = accountService({ store, limit: async () => {}, lookup: uid => server.auth().getUser(uid) });
    const context = { auth: { uid: token.uid, token } };
    assert.equal((await api.bootstrapUser({}, context)).role, 'STUDENT');
    await signOut(auth);
    assert.equal(auth.currentUser, null);
    await assert.rejects(signInWithEmailLink(auth, email, link));
    await server.auth().updateUser(user.uid, { disabled: true });
    await assert.rejects(api.bootstrapUser({}, context), e => e.details?.reason === 'BLOCKED');
});

test('existing password account rejects bad password, accepts reset once and denies disabled login', async () => {
    const email = `${randomUUID()}@example.invalid`;
    const password = randomUUID();
    const { uid } = await server.auth().createUser({ email, password });
    await assert.rejects(signInWithEmailAndPassword(auth, email, randomUUID()));
    await signInWithEmailAndPassword(auth, email, password);
    await signOut(auth);
    const reset = new URL(await server.auth().generatePasswordResetLink(email));
    const replacement = randomUUID();
    const code = reset.searchParams.get('oobCode');
    await confirmPasswordReset(auth, code, replacement);
    await assert.rejects(confirmPasswordReset(auth, code, randomUUID()));
    await assert.rejects(signInWithEmailAndPassword(auth, email, password));
    await signInWithEmailAndPassword(auth, email, replacement);
    await signOut(auth);
    await server.auth().updateUser(uid, { disabled: true });
    await assert.rejects(signInWithEmailAndPassword(auth, email, replacement), { code: 'auth/user-disabled' });
});
