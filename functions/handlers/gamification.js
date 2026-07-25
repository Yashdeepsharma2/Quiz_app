// Gamification handlers — referral bonus + daily streak.
//
// Both involve cross-user or trust-bound state (referral grants 50
// coins to the referrer; streak math determines a daily reward), so
// they HAVE to run server-side. Client writes to `gamification` are
// blocked by Firestore rules.

const { functions, admin, db, enforceRateLimit } = require("../bootstrap");

const REFERRAL_REWARD = 50;
const DAILY_REWARD = 10;
const MS_PER_DAY = 24 * 60 * 60 * 1000;

function startOfUtcDay(ms) {
    const d = new Date(ms);
    return Date.UTC(d.getUTCFullYear(), d.getUTCMonth(), d.getUTCDate());
}

/**
 * Resolves a 6-char referral code to its referrer user. Indexed lookup
 * via `users.referralCode`; falls back to a bounded prefix scan for
 * users predating the field (the backfill in VerifyOtp / VerifyEmailLink
 * makes that path dry up over time).
 */
async function claimReferralBonus(callerId, data) {
    await enforceRateLimit({ action: "claimReferralBonus", userId: callerId, windowMs: 3600000, maxPerWindow: 5 });

    const code = (data && typeof data.code === "string") ? data.code.trim().toUpperCase() : "";
    if (code.length !== 6) {
        throw new functions.https.HttpsError("invalid-argument", "Referral code must be 6 characters.");
    }

    const myCode = callerId.slice(0, 6).toUpperCase();
    if (code === myCode) {
        throw new functions.https.HttpsError("invalid-argument", "Cannot use your own code.");
    }

    let referrerId = null;
    const indexedSnap = await db.collection("users")
        .where("referralCode", "==", code)
        .limit(1).get();
    if (!indexedSnap.empty) {
        referrerId = indexedSnap.docs[0].id;
    } else {
        const usersSnap = await db.collection("users").limit(50).get();
        const referrerDoc = usersSnap.docs.find(d => d.id.slice(0, 6).toUpperCase() === code);
        if (referrerDoc) referrerId = referrerDoc.id;
    }
    if (!referrerId) {
        throw new functions.https.HttpsError("not-found", "Invalid referral code.");
    }
    if (referrerId === callerId) {
        throw new functions.https.HttpsError("invalid-argument", "Cannot use your own code.");
    }

    const myGamiRef = db.collection("gamification").doc(callerId);
    const referrerGamiRef = db.collection("gamification").doc(referrerId);

    return await db.runTransaction(async (tx) => {
        const myDoc = await tx.get(myGamiRef);
        const refDoc = await tx.get(referrerGamiRef);

        if (myDoc.exists && myDoc.data().usedReferralCode === true) {
            throw new functions.https.HttpsError("already-exists", "You have already applied a referral code.");
        }

        // Caller: +50 coins, set usedReferralCode = true so this can't
        // ever happen twice per account.
        if (myDoc.exists) {
            tx.update(myGamiRef, {
                totalCoins: admin.firestore.FieldValue.increment(REFERRAL_REWARD),
                usedReferralCode: true,
                referredBy: referrerId
            });
        } else {
            tx.set(myGamiRef, {
                userId: callerId,
                currentStreak: 0,
                maxStreak: 0,
                totalCoins: REFERRAL_REWARD,
                lastLoginTimestamp: 0,
                badges: [],
                usedReferralCode: true,
                referredBy: referrerId
            });
        }

        const callerNotifRef = db.collection("userNotifications").doc();
        tx.set(callerNotifRef, {
            notificationId: callerNotifRef.id,
            userId: callerId,
            title: "Referral Bonus",
            message: `You successfully used a referral code. ${REFERRAL_REWARD} coins added!`,
            type: "EARNING",
            isRead: false,
            createdAt: admin.firestore.FieldValue.serverTimestamp()
        });

        // Referrer: +50 coins, create gamification doc if missing.
        if (refDoc.exists) {
            tx.update(referrerGamiRef, {
                totalCoins: admin.firestore.FieldValue.increment(REFERRAL_REWARD)
            });
        } else {
            tx.set(referrerGamiRef, {
                userId: referrerId,
                currentStreak: 0,
                maxStreak: 0,
                totalCoins: REFERRAL_REWARD,
                lastLoginTimestamp: 0,
                badges: []
            });
        }

        const referrerNotifRef = db.collection("userNotifications").doc();
        tx.set(referrerNotifRef, {
            notificationId: referrerNotifRef.id,
            userId: referrerId,
            title: "Referral Bonus",
            message: `Someone used your referral code! ${REFERRAL_REWARD} coins added!`,
            type: "EARNING",
            isRead: false,
            createdAt: admin.firestore.FieldValue.serverTimestamp()
        });

        return { success: true, reward: REFERRAL_REWARD };
    });
}

/**
 * Daily streak / coin grant. Streak math runs against the SERVER clock —
 * a hostile client could otherwise fake a 365-day streak by writing
 * lastLoginTimestamp = (now - 1 day) repeatedly to pocket the daily
 * coin bonus. Idempotent within a UTC day.
 */
async function checkAndUpdateStreak(userId, _data) {
    await enforceRateLimit({ action: "checkAndUpdateStreak", userId, windowMs: 60000, maxPerWindow: 10 });
    const ref = db.collection("gamification").doc(userId);

    return await db.runTransaction(async (tx) => {
        const snap = await tx.get(ref);
        const now = Date.now();
        const todayStart = startOfUtcDay(now);

        if (!snap.exists) {
            const fresh = {
                userId,
                currentStreak: 1,
                maxStreak: 1,
                totalCoins: DAILY_REWARD,
                lastLoginTimestamp: now,
                badges: []
            };
            tx.set(ref, fresh);
            return fresh;
        }

        const data = snap.data() || {};
        const last = Number(data.lastLoginTimestamp) || 0;
        const lastStart = startOfUtcDay(last);
        const daysDiff = Math.round((todayStart - lastStart) / MS_PER_DAY);

        let next;
        if (daysDiff <= 0) {
            // Already counted today (or clock skew). Don't award again.
            return {
                userId,
                currentStreak: data.currentStreak || 0,
                maxStreak: data.maxStreak || 0,
                totalCoins: data.totalCoins || 0,
                lastLoginTimestamp: data.lastLoginTimestamp || now,
                badges: data.badges || []
            };
        } else if (daysDiff === 1) {
            const newStreak = (data.currentStreak || 0) + 1;
            next = {
                userId,
                currentStreak: newStreak,
                maxStreak: Math.max(newStreak, data.maxStreak || 0),
                totalCoins: (data.totalCoins || 0) + DAILY_REWARD,
                lastLoginTimestamp: now,
                badges: data.badges || []
            };
        } else {
            // Streak broken — reset to 1 but still grant the daily reward.
            next = {
                userId,
                currentStreak: 1,
                maxStreak: data.maxStreak || 1,
                totalCoins: (data.totalCoins || 0) + DAILY_REWARD,
                lastLoginTimestamp: now,
                badges: data.badges || []
            };
        }
        tx.set(ref, next, { merge: true });
        return next;
    });
}

module.exports = { claimReferralBonus, checkAndUpdateStreak };
