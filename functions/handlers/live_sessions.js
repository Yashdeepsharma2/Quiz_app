// Live (host-paced) quiz session handlers.
//
// Creator hosts a session keyed by a 6-char join code. Students join,
// the host explicitly advances through questions (no client clock
// drives state changes), and answers are graded server-side against
// `questionsPrivate`. State sits in `liveSessions/{sessionId}` with a
// `participants` subcollection.

const { functions, admin, db, enforceRateLimit, requireRole } = require("../bootstrap");
const logger = require("firebase-functions/logger");

const LIVE_SESSIONS_COLLECTION = "liveSessions";
const LIVE_DEFAULT_PER_QUESTION_SECONDS = 30;
const LIVE_START_GATE_MS = 5000;
const MIN_PER_QUESTION_SECONDS = 5;
const MAX_PER_QUESTION_SECONDS = 600;
// Skip 0/O/1/I — visually ambiguous when read off a screen at the back of
// a classroom.
const LIVE_JOIN_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

function generateJoinCode() {
    let s = "";
    for (let i = 0; i < 6; i++) {
        s += LIVE_JOIN_CODE_ALPHABET[Math.floor(Math.random() * LIVE_JOIN_CODE_ALPHABET.length)];
    }
    return s;
}

async function createLiveSession(hostId, data) {
    await enforceRateLimit({ action: "createLiveSession", userId: hostId, windowMs: 60000, maxPerWindow: 5 });
    await requireRole(hostId, ["CREATOR", "OWNER"]);

    const { testId, hostDisplayName, perQuestionSeconds } = data || {};
    if (!testId || typeof testId !== "string") {
        throw new functions.https.HttpsError("invalid-argument", "Missing testId.");
    }

    const testSnap = await db.collection("tests").doc(testId).get();
    if (!testSnap.exists) {
        throw new functions.https.HttpsError("not-found", "Test not found.");
    }
    const test = testSnap.data();
    if (test.createdBy !== hostId) {
        // Strict for now — only the test owner can host. OWNER could be
        // relaxed later but for now we keep ownership checks tight.
        throw new functions.https.HttpsError("permission-denied", "Only the test owner can host this test.");
    }

    const questionsSnap = await db.collection("questions")
        .where("testId", "==", testId).get();
    if (questionsSnap.empty) {
        throw new functions.https.HttpsError("failed-precondition", "Test has no questions.");
    }
    const questionIds = questionsSnap.docs.map(d => d.id);

    // Allocate a unique join code with a small retry. Probability of clash
    // is tiny but not zero, especially as concurrent active sessions grow.
    let joinCode = "";
    for (let i = 0; i < 5; i++) {
        const candidate = generateJoinCode();
        const existing = await db.collection(LIVE_SESSIONS_COLLECTION)
            .where("joinCode", "==", candidate)
            .where("status", "in", ["LOBBY", "IN_QUESTION", "IN_REVEAL"])
            .limit(1)
            .get();
        if (existing.empty) { joinCode = candidate; break; }
    }
    if (!joinCode) {
        throw new functions.https.HttpsError("internal", "Failed to allocate join code. Try again.");
    }

    const ref = db.collection(LIVE_SESSIONS_COLLECTION).doc();
    const now = Date.now();
    const parsedSeconds = Number(perQuestionSeconds) || LIVE_DEFAULT_PER_QUESTION_SECONDS;
    const safePerQuestionSeconds = Math.max(
        MIN_PER_QUESTION_SECONDS,
        Math.min(MAX_PER_QUESTION_SECONDS, Math.floor(parsedSeconds))
    );
    await ref.set({
        sessionId: ref.id,
        testId,
        testTitle: test.title || "",
        hostId,
        hostDisplayName: typeof hostDisplayName === "string" ? hostDisplayName.slice(0, 64) : "",
        joinCode,
        questionIds,
        totalQuestions: questionIds.length,
        perQuestionSeconds: safePerQuestionSeconds,
        currentQuestionIndex: -1,
        currentQuestionStartedAt: 0,
        currentQuestionEndsAt: 0,
        status: "LOBBY",
        participantCount: 0,
        createdAt: now,
        startedAt: 0,
        endedAt: 0
    });
    await admin.messaging().send({
        topic: "all_users",
        notification: {
            title: "Upcoming live quiz",
            body: `${test.title || "A live quiz"} is waiting. Join code: ${joinCode}`
        },
        data: {
            route: "live_join",
            title: "Upcoming live quiz",
            body: `${test.title || "A live quiz"} is waiting. Join code: ${joinCode}`,
            joinCode,
            sessionId: ref.id
        }
    }).catch((error) => {
        logger.warn("live quiz notification failed", error);
    });
    return { sessionId: ref.id, joinCode };
}

async function joinLiveSession(userId, data) {
    await enforceRateLimit({ action: "joinLiveSession", userId, windowMs: 60000, maxPerWindow: 20 });

    const { joinCode, displayName } = data || {};
    if (!joinCode || typeof joinCode !== "string") {
        throw new functions.https.HttpsError("invalid-argument", "Missing joinCode.");
    }
    const code = joinCode.toUpperCase().trim();

    const lookup = await db.collection(LIVE_SESSIONS_COLLECTION)
        .where("joinCode", "==", code)
        .where("status", "==", "LOBBY")
        .limit(1).get();
    if (lookup.empty) {
        throw new functions.https.HttpsError("not-found", "No active session with that code.");
    }
    const sessionId = lookup.docs[0].data().sessionId;
    const sessionRef = db.collection(LIVE_SESSIONS_COLLECTION).doc(sessionId);
    const participantRef = sessionRef.collection("participants").doc(userId);

    const avatarUrl = (await db.collection("users").doc(userId).get()).data()?.avatarUrl || "";
    await db.runTransaction(async (tx) => {
        // The lobby or join code may change after the lookup and before the
        // transaction. Never recreate access for a closed or deleted lobby.
        const [session, existing] = await Promise.all([tx.get(sessionRef), tx.get(participantRef)]);
        if (!session.exists || session.data().status !== "LOBBY" || session.data().joinCode !== code) {
            throw new functions.https.HttpsError("failed-precondition", "Session is no longer open.");
        }
        const now = Date.now();
        if (existing.exists) {
            // Re-join (lost connection); refresh lastSeenAt + clear `left`.
            tx.update(participantRef, { lastSeenAt: now, left: false, avatarUrl });
            return;
        }
        tx.set(participantRef, {
            userId,
            avatarUrl,
            displayName: typeof displayName === "string" ? displayName.slice(0, 64) : "",
            joinedAt: now,
            score: 0,
            correctCount: 0,
            answeredQuestions: 0,
            lastSeenAt: now,
            left: false
        });
        tx.update(sessionRef, {
            participantCount: admin.firestore.FieldValue.increment(1)
        });
    });

    return { sessionId };
}

async function startLiveSession(hostId, data) {
    await enforceRateLimit({ action: "startLiveSession", userId: hostId, windowMs: 60000, maxPerWindow: 10 });
    const { sessionId } = data || {};
    if (!sessionId || typeof sessionId !== "string") {
        throw new functions.https.HttpsError("invalid-argument", "Missing sessionId.");
    }

    const sessionRef = db.collection(LIVE_SESSIONS_COLLECTION).doc(sessionId);
    await db.runTransaction(async (tx) => {
        const snap = await tx.get(sessionRef);
        if (!snap.exists) throw new functions.https.HttpsError("not-found", "Session not found.");
        const session = snap.data();
        if (session.hostId !== hostId) {
            throw new functions.https.HttpsError("permission-denied", "Only the host can start.");
        }
        if (session.status !== "LOBBY") {
            throw new functions.https.HttpsError("failed-precondition", "Session already started.");
        }
        if (!session.totalQuestions || session.totalQuestions === 0) {
            throw new functions.https.HttpsError("failed-precondition", "Session has no questions.");
        }
        if ((session.participantCount || 0) <= 0) {
            throw new functions.https.HttpsError("failed-precondition", "At least one participant is required.");
        }
        const now = Date.now();
        const startsAt = now + LIVE_START_GATE_MS;
        tx.update(sessionRef, {
            status: "IN_QUESTION",
            currentQuestionIndex: 0,
            currentQuestionStartedAt: startsAt,
            currentQuestionEndsAt: startsAt + (session.perQuestionSeconds * 1000),
            startedAt: startsAt
        });
    });
    return { ok: true };
}

async function advanceLiveSession(hostId, data) {
    await enforceRateLimit({ action: "advanceLiveSession", userId: hostId, windowMs: 60000, maxPerWindow: 60 });
    const { sessionId } = data || {};
    if (!sessionId || typeof sessionId !== "string") {
        throw new functions.https.HttpsError("invalid-argument", "Missing sessionId.");
    }

    const sessionRef = db.collection(LIVE_SESSIONS_COLLECTION).doc(sessionId);
    return await db.runTransaction(async (tx) => {
        const snap = await tx.get(sessionRef);
        if (!snap.exists) throw new functions.https.HttpsError("not-found", "Session not found.");
        const session = snap.data();
        if (session.hostId !== hostId) {
            throw new functions.https.HttpsError("permission-denied", "Only the host can advance.");
        }
        const now = Date.now();
        if (session.status === "IN_QUESTION") {
            if (now < (session.currentQuestionEndsAt || 0)) {
                throw new functions.https.HttpsError("failed-precondition", "Question timer is still running.");
            }
            // Question phase → reveal. Reveal has no auto-cutoff; host taps
            // again to either advance or end.
            tx.update(sessionRef, { status: "IN_REVEAL" });
            return { phase: "REVEAL" };
        }
        if (session.status === "IN_REVEAL") {
            const next = session.currentQuestionIndex + 1;
            if (next >= session.totalQuestions) {
                tx.update(sessionRef, { status: "ENDED", endedAt: now });
                return { phase: "ENDED" };
            }
            tx.update(sessionRef, {
                status: "IN_QUESTION",
                currentQuestionIndex: next,
                currentQuestionStartedAt: now,
                currentQuestionEndsAt: now + (session.perQuestionSeconds * 1000)
            });
            return { phase: "QUESTION", index: next };
        }
        throw new functions.https.HttpsError("failed-precondition", "Cannot advance from current status.");
    });
}

async function submitLiveAnswer(userId, data) {
    await enforceRateLimit({ action: "submitLiveAnswer", userId, windowMs: 60000, maxPerWindow: 60 });

    const { sessionId, questionIndex, selectedAnswer } = data || {};
    if (!sessionId || typeof sessionId !== "string" || typeof questionIndex !== "number") {
        throw new functions.https.HttpsError("invalid-argument", "Missing sessionId or questionIndex.");
    }
    if (selectedAnswer != null && (typeof selectedAnswer !== "string" || selectedAnswer.length > 64)) {
        throw new functions.https.HttpsError("invalid-argument", "Invalid selectedAnswer.");
    }

    const sessionRef = db.collection(LIVE_SESSIONS_COLLECTION).doc(sessionId);
    const participantRef = sessionRef.collection("participants").doc(userId);

    await db.runTransaction(async (tx) => {
        const sessionSnap = await tx.get(sessionRef);
        if (!sessionSnap.exists) {
            throw new functions.https.HttpsError("not-found", "Session not found.");
        }
        const session = sessionSnap.data();
        if (session.status !== "IN_QUESTION") {
            throw new functions.https.HttpsError("failed-precondition", "Not accepting answers right now.");
        }
        if (session.currentQuestionIndex !== questionIndex) {
            throw new functions.https.HttpsError("failed-precondition", "Stale question index.");
        }
        // Server-enforced cutoff — reject late answers even if the rule let
        // the call through.
        const now = Date.now();
        if (now < (session.currentQuestionStartedAt || 0)) {
            throw new functions.https.HttpsError("failed-precondition", "Question has not started yet.");
        }
        if (now > session.currentQuestionEndsAt) {
            throw new functions.https.HttpsError("deadline-exceeded", "Time's up for this question.");
        }

        const participantSnap = await tx.get(participantRef);
        if (!participantSnap.exists) {
            throw new functions.https.HttpsError("permission-denied", "Not a participant.");
        }
        const participant = participantSnap.data();
        if ((participant.answeredQuestions || 0) > questionIndex) {
            // Idempotent no-op: already answered this index.
            return;
        }

        const qId = session.questionIds[questionIndex];
        const [pubSnap, privSnap] = await Promise.all([
            tx.get(db.collection("questions").doc(qId)),
            tx.get(db.collection("questionsPrivate").doc(qId))
        ]);
        if (!pubSnap.exists) {
            throw new functions.https.HttpsError("not-found", "Question not found.");
        }
        const pub = pubSnap.data();
        const priv = privSnap.exists ? privSnap.data() : {};
        const correct = priv.correctAnswer || "";
        const marks = Number(pub.marks) || 0;

        const isCorrect = typeof selectedAnswer === "string" && selectedAnswer && selectedAnswer === correct;
        const award = isCorrect ? marks : 0;

        tx.update(participantRef, {
            score: (participant.score || 0) + award,
            correctCount: (participant.correctCount || 0) + (isCorrect ? 1 : 0),
            answeredQuestions: questionIndex + 1,
            lastSeenAt: Date.now()
        });

        // Per-question host analytics. Stored as a map on the session
        // doc keyed by `questionIndex` so the host UI can show
        // "Question 3: 18/22 correct (82%)" without an aggregation
        // query at reveal time. The map keys are stringified indices
        // because Firestore map keys must be strings.
        const statsKey = `questionStats.${questionIndex}`;
        tx.update(sessionRef, {
            [`${statsKey}.attempted`]: admin.firestore.FieldValue.increment(1),
            [`${statsKey}.correct`]: admin.firestore.FieldValue.increment(isCorrect ? 1 : 0)
        });
    });

    return { ok: true };
}

async function endLiveSession(hostId, data) {
    await enforceRateLimit({ action: "endLiveSession", userId: hostId, windowMs: 60000, maxPerWindow: 10 });
    const { sessionId } = data || {};
    if (!sessionId || typeof sessionId !== "string") {
        throw new functions.https.HttpsError("invalid-argument", "Missing sessionId.");
    }

    const sessionRef = db.collection(LIVE_SESSIONS_COLLECTION).doc(sessionId);
    await db.runTransaction(async (tx) => {
        const snap = await tx.get(sessionRef);
        if (!snap.exists) return; // idempotent
        const session = snap.data();
        if (session.hostId !== hostId) {
            throw new functions.https.HttpsError("permission-denied", "Only the host can end.");
        }
        if (session.status === "ENDED") return;
        tx.update(sessionRef, { status: "ENDED", endedAt: Date.now() });
    });
    return { ok: true };
}

async function leaveLiveSession(userId, data) {
    await enforceRateLimit({ action: "leaveLiveSession", userId, windowMs: 60000, maxPerWindow: 20 });
    const { sessionId } = data || {};
    if (!sessionId || typeof sessionId !== "string") {
        throw new functions.https.HttpsError("invalid-argument", "Missing sessionId.");
    }
    const sessionRef = db.collection(LIVE_SESSIONS_COLLECTION).doc(sessionId);
    const participantRef = sessionRef.collection("participants").doc(userId);
    await db.runTransaction(async (tx) => {
        const sessionSnap = await tx.get(sessionRef);
        const participantSnap = await tx.get(participantRef);
        if (!sessionSnap.exists || !participantSnap.exists) return;
        const participant = participantSnap.data();
        if (participant.left === true) return;
        tx.update(participantRef, { left: true, lastSeenAt: Date.now() });
        tx.update(sessionRef, {
            participantCount: admin.firestore.FieldValue.increment(-1)
        });
    });
    return { ok: true };
}

/**
 * Returns the most recent live session the user is still a participant
 * of (i.e. their participants/{userId} doc has `left == false` and the
 * session's status is not ENDED). Used by the client on app start to
 * show a "Resume live class?" prompt so a user who closed the app
 * mid-session doesn't have to re-enter the join code.
 *
 * Returns `{ session: {...} }` when a candidate exists, `{ session: null }`
 * otherwise. The session payload is the full liveSessions/{id} doc so
 * the client can decide whether to deeplink straight into the student
 * screen or just show the prompt.
 */
async function findActiveLiveSession(userId) {
    await enforceRateLimit({ action: "findActiveLiveSession", userId, windowMs: 60000, maxPerWindow: 30 });

    // collectionGroup query crosses ALL participants subcollections; the
    // admin SDK bypasses rules so this works without a per-user
    // collectionGroup rule.
    const partsSnap = await db.collectionGroup("participants")
        .where("userId", "==", userId)
        .where("left", "==", false)
        .get();
    if (partsSnap.empty) return { session: null };

    // Walk candidates newest-first by joinedAt so a user who joined
    // multiple sessions ends up resuming the most recent one.
    const sortedDocs = [...partsSnap.docs].sort((a, b) =>
        (b.data().joinedAt || 0) - (a.data().joinedAt || 0)
    );
    for (const partDoc of sortedDocs) {
        const sessionRef = partDoc.ref.parent.parent;
        if (!sessionRef) continue;
        const sessSnap = await sessionRef.get();
        if (!sessSnap.exists) continue;
        const data = sessSnap.data();
        if (data.status && data.status !== "ENDED") {
            return { session: data };
        }
    }
    return { session: null };
}

/**
 * Scheduled cleanup: ENDS sessions that have been idle for too long.
 *
 * Why: a host who closes their app or loses internet leaves the session
 * stuck in IN_QUESTION / IN_REVEAL. Participants stop being able to
 * answer (the per-question deadline already passed) but the session
 * doesn't transition to ENDED on its own — `findActiveLiveSession`
 * happily resumes them into a frozen room.
 *
 * Heuristic: any non-ENDED session whose `currentQuestionEndsAt` is
 * older than [maxIdleMs] (default 2 hours) gets transitioned to ENDED
 * with `endedAt = now`. Sessions still in LOBBY (never started) get
 * the same treatment if `createdAt` is older than [maxIdleMs] — empty
 * lobbies should expire too.
 *
 * Pure logic — Firestore client + clock are injectable so the unit
 * test can run deterministically against the emulator.
 */
const LIVE_SESSION_STALE_MS = 2 * 60 * 60 * 1000; // 2 hours
const LIVE_SESSION_UPDATE_BATCH = 400;

async function cleanupLiveSessions({
    firestore = db,
    now = Date.now(),
    maxIdleMs = LIVE_SESSION_STALE_MS,
    logger: log = logger
} = {}) {
    const cutoff = now - maxIdleMs;
    // Pull all non-ENDED sessions and filter in-memory because the
    // staleness rule combines two different time fields (LOBBY uses
    // createdAt, in-progress uses currentQuestionEndsAt). Firestore
    // can't OR across fields in a single query.
    const snap = await firestore.collection(LIVE_SESSIONS_COLLECTION)
        .where("status", "in", ["LOBBY", "IN_QUESTION", "IN_REVEAL"])
        .get();

    if (snap.empty) {
        log.log("[cleanupLiveSessions] no active sessions");
        return { scanned: 0, ended: 0 };
    }

    const stale = [];
    snap.forEach(d => {
        const data = d.data();
        const lastActivity = data.status === "LOBBY"
            ? (data.createdAt || 0)
            : (data.currentQuestionEndsAt || data.startedAt || data.createdAt || 0);
        if (lastActivity > 0 && lastActivity < cutoff) {
            stale.push(d);
        }
    });

    if (stale.length === 0) {
        log.log(`[cleanupLiveSessions] scanned=${snap.size}, none stale`);
        return { scanned: snap.size, ended: 0 };
    }

    let ended = 0;
    let failed = 0;
    for (let i = 0; i < stale.length; i += LIVE_SESSION_UPDATE_BATCH) {
        const slice = stale.slice(i, i + LIVE_SESSION_UPDATE_BATCH);
        const batch = firestore.batch();
        slice.forEach(d => batch.update(d.ref, { status: "ENDED", endedAt: now }));
        try {
            await batch.commit();
            ended += slice.length;
        } catch (e) {
            failed += slice.length;
            log.error(
                `[cleanupLiveSessions] batch update failed for ${slice.length} ` +
                `sessions (first=${slice[0].id}):`, e.message
            );
        }
    }

    log.log(`[cleanupLiveSessions] scanned=${snap.size}, ended=${ended}, failed=${failed}`);
    return { scanned: snap.size, ended, failed };
}

module.exports = {
    createLiveSession,
    joinLiveSession,
    startLiveSession,
    advanceLiveSession,
    submitLiveAnswer,
    endLiveSession,
    leaveLiveSession,
    findActiveLiveSession,
    cleanupLiveSessions
};
