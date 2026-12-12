'use strict';

const { admin, db, functions, enforceRateLimit } = require('../bootstrap');
const { HttpsError } = functions.https;

const { activeProfile, deny } = require('../access');

function caller(context) {
    const uid = context?.auth?.uid;
    if (typeof uid !== 'string' || !uid) throw new HttpsError('unauthenticated', 'Sign in again.');
    return uid;
}

async function safe(operation) {
    try {
        return await operation();
    } catch (error) {
        if (error instanceof HttpsError) throw error;
        if (error.code === 'auth/user-not-found') throw new HttpsError('unauthenticated', 'Sign in again.');
        // Do not include SDK errors, provider data, identifiers or request bodies.
        throw new HttpsError('unavailable', 'Account check unavailable. Retry later.');
    }
}

function accountService({ store = db, lookup = uid => admin.auth().getUser(uid), limit = enforceRateLimit } = {}) {
    async function identity(context) {
        const uid = caller(context);
        const user = await lookup(uid);
        if (user.uid !== uid || user.disabled !== false) deny(user.disabled ? 'BLOCKED' : 'UNKNOWN');
        const validAfter = Date.parse(user.tokensValidAfterTime);
        const signedIn = context.auth.token?.auth_time;
        if (!Number.isFinite(signedIn) || (Number.isFinite(validAfter) && signedIn < Math.floor(validAfter / 1000))) {
            throw new HttpsError('unauthenticated', 'Sign in again.');
        }
        return user;
    }

    const profileRef = uid => store.collection('users').doc(uid);
    function result(profile) {
        activeProfile(profile);
        if (typeof profile.role !== 'string' || !profile.role) deny('UNKNOWN');
        return { status: 'ACTIVE', role: profile.role };
    }

    function bootstrapUser(data, context) {
        return safe(async () => {
            const uid = caller(context);
            if (data != null && (typeof data !== 'object' || Array.isArray(data) || Object.keys(data).length)) {
                throw new HttpsError('invalid-argument', 'No profile fields accepted.');
            }
            await limit({ action: 'bootstrapUser', userId: uid, windowMs: 60000, maxPerWindow: 15 });
            const user = await identity(context);
            const provider = context.auth.token.firebase?.sign_in_provider;
            if (!['google.com', 'phone', 'password'].includes(provider) ||
                !user.providerData?.some(entry => entry.providerId === provider)) deny('UNKNOWN');
            const ref = profileRef(uid);
            return store.runTransaction(async tx => {
                const existing = await tx.get(ref);
                if (existing.exists) return result(existing.data());
                const timestamp = admin.firestore.FieldValue.serverTimestamp();
                const profile = {
                    userId: uid, role: 'STUDENT', isBlocked: false,
                    email: user.email || '', phone: user.phoneNumber || '',
                    referralCode: uid.slice(0, 6).toUpperCase(), createdAt: timestamp, updatedAt: timestamp
                };
                if (user.displayName) profile.displayName = user.displayName.slice(0, 100);
                if (user.photoURL?.startsWith('https://')) profile.avatarUrl = user.photoURL;
                tx.create(ref, profile);
                return result(profile);
            });
        });
    }

    function requireActiveAccount(context) {
        return safe(async () => {
            const { uid } = await identity(context);
            return activeProfile((await profileRef(uid).get()).data());
        });
    }

    function checkSession(data, context) {
        return safe(async () => {
            const uid = caller(context);
            const id = sessionId(data);
            await limit({ action: 'checkSession', userId: uid, windowMs: 60000, maxPerWindow: 30 });
            const profile = await requireActiveAccount(context);
            if (!Array.isArray(profile.activeSessions) || !profile.activeSessions.includes(id)) deny('EXPIRED');
            return result(profile);
        });
    }

    // Only after an explicit email-change action. Never merge profile fields on login.
    function syncVerifiedEmail(data, context) {
        return safe(async () => {
            const uid = caller(context);
            if (data != null && (typeof data !== 'object' || Array.isArray(data) || Object.keys(data).length)) {
                throw new HttpsError('invalid-argument', 'No profile fields accepted.');
            }
            await limit({ action: 'syncVerifiedEmail', userId: uid, windowMs: 60000, maxPerWindow: 5 });
            const user = await identity(context);
            if (user.emailVerified !== true || !user.email) deny('UNKNOWN');
            const ref = profileRef(uid);
            await store.runTransaction(async tx => {
                activeProfile((await tx.get(ref)).data());
                tx.update(ref, { email: user.email, updatedAt: admin.firestore.FieldValue.serverTimestamp() });
            });
            return { success: true };
        });
    }

    return { bootstrapUser, checkSession, syncVerifiedEmail, requireActiveAccount };
}

function sessionId(data) {
    if (typeof data?.sessionId !== 'string' || !/^[A-Za-z0-9_-]{1,128}$/.test(data.sessionId) ||
        Object.keys(data).length !== 1) throw new HttpsError('invalid-argument', 'Missing sessionId.');
    return data.sessionId;
}

async function removeSession(data, context) {
    const uid = caller(context);
    const id = sessionId(data);
    return safe(async () => {
        await enforceRateLimit({ action: 'removeSession', userId: uid, windowMs: 60000, maxPerWindow: 15 });
        await db.collection('users').doc(uid).update({ activeSessions: admin.firestore.FieldValue.arrayRemove(id) });
        return { success: true };
    });
}

module.exports = { ...accountService(), accountService, activeProfile, sessionId, removeSession };
