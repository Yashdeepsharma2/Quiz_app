// 1v1 quiz battle handlers — server-paced, server-graded.
//
// Two students drop into a queue keyed by testId. The first matching
// pair is atomically removed from the queue, a `battles/{id}` doc is
// created with a server-shuffled question subset, and both players
// advance through the questions strictly in order. Answers are graded
// against `questionsPrivate` (rule `read: if false`) so a hostile
// client can't pre-compute correct answers.
//
// Coin awards happen outside the txn — best-effort. If the gamification
// write fails, the battle outcome still stands.

const { functions, admin, db, enforceRateLimit, writeUserNotification } = require("../bootstrap");
const logger = require("firebase-functions/logger");

const BATTLE_QUEUE_COLLECTION = "battleQueue";
const BATTLES_COLLECTION = "battles";
const BATTLE_DEFAULT_QUESTIONS = 10;
const BATTLE_DEFAULT_PER_QUESTION_SECONDS = 30;
const BATTLE_WIN_COINS = 50;
const BATTLE_DRAW_COINS = 10;
const BATTLE_LOSS_COINS = 0;

function shuffleInPlace(arr) {
    for (let i = arr.length - 1; i > 0; i--) {
        const j = Math.floor(Math.random() * (i + 1));
        [arr[i], arr[j]] = [arr[j], arr[i]];
    }
    return arr;
}

async function awardBattleCoins(userId, coins) {
    if (!userId || !coins || coins <= 0) return;
    await db.collection("gamification").doc(userId).set({
        userId,
        totalCoins: admin.firestore.FieldValue.increment(coins)
    }, { merge: true });
}

async function writeBattleCompletionNotifications(battle) {
    if (!battle || !battle.battleId || battle.completionNotified === true) return;
    const batch = db.batch();
    const p1 = battle.player1 || {};
    const p2 = battle.player2 || {};
    const outcome = battle.outcomeForPlayer1 || "PENDING";
    const p1Won = outcome === "WIN" || outcome === "FORFEIT_OTHER";
    const p2Won = outcome === "LOSS" || outcome === "FORFEITED";
    const draw = outcome === "DRAW";

    function messageFor(userWon, opponent) {
        if (draw) return `Your battle with ${opponent.displayName || "opponent"} ended in a draw.`;
        return userWon
            ? `You won your battle against ${opponent.displayName || "opponent"}.`
            : `You lost your battle against ${opponent.displayName || "opponent"}.`;
    }

    writeUserNotification(
        batch,
        p1.userId,
        "Battle completed",
        `${messageFor(p1Won, p2)} battle_${battle.battleId}`,
        "BATTLE",
        { route: "battle_history" }
    );
    writeUserNotification(
        batch,
        p2.userId,
        "Battle completed",
        `${messageFor(p2Won, p1)} battle_${battle.battleId}`,
        "BATTLE",
        { route: "battle_history" }
    );
    batch.update(db.collection(BATTLES_COLLECTION).doc(battle.battleId), {
        completionNotified: true
    });
    await batch.commit();
}

async function joinBattleQueue(userId, data) {
    await enforceRateLimit({ action: "joinBattleQueue", userId, windowMs: 60000, maxPerWindow: 10 });

    const { testId, displayName } = data || {};
    if (!testId || typeof testId !== "string") {
        throw new functions.https.HttpsError("invalid-argument", "Missing testId.");
    }

    const testSnap = await db.collection("tests").doc(testId).get();
    if (!testSnap.exists) {
        throw new functions.https.HttpsError("not-found", "Test not found.");
    }

    const activeBattle = await db.collection(BATTLES_COLLECTION)
        .where("participantUserIds", "array-contains", userId)
        .where("testId", "==", testId)
        .where("status", "==", "IN_PROGRESS")
        .limit(1)
        .get();
    if (!activeBattle.empty) {
        return { matched: true, battleId: activeBattle.docs[0].id };
    }

    // Find the oldest waiting opponent for this test, excluding self.
    const waitingSnap = await db
        .collection(BATTLE_QUEUE_COLLECTION)
        .where("testId", "==", testId)
        .orderBy("joinedAt", "asc")
        .limit(5)
        .get();
    let opponentDoc = null;
    waitingSnap.forEach(d => {
        if (!opponentDoc && d.id !== userId) opponentDoc = d;
    });

    const avatarUrl = (await db.collection("users").doc(userId).get()).data()?.avatarUrl || "";
    if (!opponentDoc) {
        await db.collection(BATTLE_QUEUE_COLLECTION).doc(userId).set({
            userId,
            displayName: typeof displayName === "string" ? displayName.slice(0, 64) : "",
            testId,
            avatarUrl,
            joinedAt: Date.now()
        });
        return { matched: false };
    }

    const opponent = opponentDoc.data();
    const questionsSnap = await db.collection("questions")
        .where("testId", "==", testId).get();
    if (questionsSnap.size === 0) {
        throw new functions.https.HttpsError("failed-precondition", "Test has no questions.");
    }
    const allIds = questionsSnap.docs.map(d => d.id);
    shuffleInPlace(allIds);
    const totalQ = Math.min(BATTLE_DEFAULT_QUESTIONS, allIds.length);
    const questionIds = allIds.slice(0, totalQ);

    const battleRef = db.collection(BATTLES_COLLECTION).doc();
    const now = Date.now();

    await db.runTransaction(async (tx) => {
        // Re-read opponent inside the txn so two simultaneous joiners
        // can't both think they matched the same person.
        const oppRef = db.collection(BATTLE_QUEUE_COLLECTION).doc(opponent.userId);
        const oppFresh = await tx.get(oppRef);
        if (!oppFresh.exists) {
            throw new functions.https.HttpsError("aborted", "Opponent withdrew. Try again.");
        }
        tx.set(battleRef, {
            battleId: battleRef.id,
            testId,
            // Top-level array so the client can do a single
            // `array-contains` query for "battles I was in" — Firestore
            // doesn't allow OR across `player1.userId == X || player2.userId == X`,
            // so this denormalised field is the cheapest way to back the
            // BattleHistory screen.
            participantUserIds: [opponent.userId, userId],
            player1: {
                userId: opponent.userId,
                displayName: opponent.displayName || "",
                avatarUrl: opponent.avatarUrl || "",
                score: 0,
                currentAnswerIndex: 0,
                lastSeenAt: now,
                forfeited: false
            },
            player2: {
                userId,
                displayName: typeof displayName === "string" ? displayName.slice(0, 64) : "",
                avatarUrl,
                score: 0,
                currentAnswerIndex: 0,
                lastSeenAt: now,
                forfeited: false
            },
            questionIds,
            totalQuestions: totalQ,
            perQuestionSeconds: BATTLE_DEFAULT_PER_QUESTION_SECONDS,
            status: "IN_PROGRESS",
            createdAt: now,
            startedAt: now,
            completedAt: 0,
            outcomeForPlayer1: "PENDING",
            completionNotified: false
        });
        tx.delete(oppRef);
        tx.delete(db.collection(BATTLE_QUEUE_COLLECTION).doc(userId));
    });

    return { matched: true, battleId: battleRef.id };
}

async function cancelBattleQueue(userId /* data unused */) {
    await enforceRateLimit({ action: "cancelBattleQueue", userId, windowMs: 60000, maxPerWindow: 30 });
    await db.collection(BATTLE_QUEUE_COLLECTION).doc(userId).delete().catch(() => {});
    return { ok: true };
}

async function getBattleStatus(userId, data) {
    await enforceRateLimit({ action: "getBattleStatus", userId, windowMs: 60000, maxPerWindow: 60 });
    const { battleId } = data || {};
    if (!battleId || typeof battleId !== "string") {
        throw new functions.https.HttpsError("invalid-argument", "Missing battleId.");
    }
    const snap = await db.collection(BATTLES_COLLECTION).doc(battleId).get();
    if (!snap.exists) {
        throw new functions.https.HttpsError("not-found", "Battle not found.");
    }
    const battle = snap.data();
    if (!Array.isArray(battle.participantUserIds) || !battle.participantUserIds.includes(userId)) {
        throw new functions.https.HttpsError("permission-denied", "Not a participant.");
    }
    const player = battle.player1?.userId === userId ? battle.player1 : battle.player2;
    const opponent = battle.player1?.userId === userId ? battle.player2 : battle.player1;
    return {
        battleId,
        status: battle.status || "CANCELLED",
        currentAnswerIndex: player?.currentAnswerIndex || 0,
        opponentAnswerIndex: opponent?.currentAnswerIndex || 0,
        totalQuestions: battle.totalQuestions || 0,
        completedAt: battle.completedAt || 0,
        outcomeForPlayer1: battle.outcomeForPlayer1 || "PENDING"
    };
}

async function getBattleScore(userId, data) {
    await enforceRateLimit({ action: "getBattleScore", userId, windowMs: 60000, maxPerWindow: 60 });
    const { battleId } = data || {};
    if (!battleId || typeof battleId !== "string") {
        throw new functions.https.HttpsError("invalid-argument", "Missing battleId.");
    }
    const snap = await db.collection(BATTLES_COLLECTION).doc(battleId).get();
    if (!snap.exists) {
        throw new functions.https.HttpsError("not-found", "Battle not found.");
    }
    const battle = snap.data();
    if (!Array.isArray(battle.participantUserIds) || !battle.participantUserIds.includes(userId)) {
        throw new functions.https.HttpsError("permission-denied", "Not a participant.");
    }
    return {
        battleId,
        player1: {
            userId: battle.player1?.userId || "",
            score: battle.player1?.score || 0,
            currentAnswerIndex: battle.player1?.currentAnswerIndex || 0
        },
        player2: {
            userId: battle.player2?.userId || "",
            score: battle.player2?.score || 0,
            currentAnswerIndex: battle.player2?.currentAnswerIndex || 0
        }
    };
}

async function submitBattleAnswer(userId, data, options = {}) {
    await enforceRateLimit({ action: "submitBattleAnswer", userId, windowMs: 60000, maxPerWindow: 60 });

    const { battleId, questionIndex, selectedAnswer } = data || {};
    if (!battleId || typeof battleId !== "string" || typeof questionIndex !== "number") {
        throw new functions.https.HttpsError("invalid-argument", "Missing battleId or questionIndex.");
    }
    if (selectedAnswer != null && (typeof selectedAnswer !== "string" || selectedAnswer.length > 64)) {
        throw new functions.https.HttpsError("invalid-argument", "Invalid selectedAnswer.");
    }

    const battleRef = db.collection(BATTLES_COLLECTION).doc(battleId);
    const finalState = await db.runTransaction(async (tx) => {
        const snap = await tx.get(battleRef);
        if (!snap.exists) {
            throw new functions.https.HttpsError("not-found", "Battle not found.");
        }
        const battle = snap.data();
        if (battle.status !== "IN_PROGRESS") {
            throw new functions.https.HttpsError("failed-precondition", "Battle is not active.");
        }
        const isPlayer1 = battle.player1 && battle.player1.userId === userId;
        const isPlayer2 = battle.player2 && battle.player2.userId === userId;
        if (!isPlayer1 && !isPlayer2) {
            throw new functions.https.HttpsError("permission-denied", "Not a participant.");
        }
        const playerKey = isPlayer1 ? "player1" : "player2";
        const player = battle[playerKey];

        // Strict in-order answering — no random index jumps, no replays.
        if (questionIndex !== player.currentAnswerIndex) {
            throw new functions.https.HttpsError("failed-precondition", "Answer index out of order.");
        }
        if (questionIndex >= battle.totalQuestions) {
            throw new functions.https.HttpsError("out-of-range", "All questions already answered.");
        }
        const questionStartsAt = (battle.startedAt || 0) + (questionIndex * (battle.perQuestionSeconds || BATTLE_DEFAULT_PER_QUESTION_SECONDS) * 1000);
        const questionEndsAt = questionStartsAt + ((battle.perQuestionSeconds || BATTLE_DEFAULT_PER_QUESTION_SECONDS) * 1000);
        const now = Date.now();
        if (now < questionStartsAt) {
            throw new functions.https.HttpsError("failed-precondition", "Question is not open yet.");
        }
        if (now > questionEndsAt + 3000 && !options.forceSubmit) {
            throw new functions.https.HttpsError("deadline-exceeded", "Time's up for this question.");
        }

        const qId = battle.questionIds[questionIndex];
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

        let award = 0;
        if (typeof selectedAnswer === "string" && selectedAnswer && selectedAnswer === correct) {
            award = marks;
        } // wrong / skip = 0; no negative marking in battles to keep them snappy.

        const updated = { ...battle };
        updated[playerKey] = {
            ...player,
            score: (player.score || 0) + award,
            currentAnswerIndex: questionIndex + 1,
            lastSeenAt: Date.now()
        };

        // If both players are done, finalise outcome.
        const p1Done = updated.player1.currentAnswerIndex >= updated.totalQuestions;
        const p2Done = updated.player2.currentAnswerIndex >= updated.totalQuestions;
        if (p1Done && p2Done) {
            updated.status = "COMPLETED";
            updated.completedAt = Date.now();
            const s1 = updated.player1.score;
            const s2 = updated.player2.score;
            if (s1 > s2) updated.outcomeForPlayer1 = "WIN";
            else if (s2 > s1) updated.outcomeForPlayer1 = "LOSS";
            else updated.outcomeForPlayer1 = "DRAW";
            updated.completionNotified = false;
        }

        tx.update(battleRef, updated);
        return { ...updated, justCompleted: p1Done && p2Done };
    });

    if (finalState.status === "COMPLETED") {
        try {
            const out = finalState.outcomeForPlayer1;
            if (out === "WIN") {
                await awardBattleCoins(finalState.player1.userId, BATTLE_WIN_COINS);
                await awardBattleCoins(finalState.player2.userId, BATTLE_LOSS_COINS);
            } else if (out === "LOSS") {
                await awardBattleCoins(finalState.player1.userId, BATTLE_LOSS_COINS);
                await awardBattleCoins(finalState.player2.userId, BATTLE_WIN_COINS);
            } else if (out === "DRAW") {
                await awardBattleCoins(finalState.player1.userId, BATTLE_DRAW_COINS);
                await awardBattleCoins(finalState.player2.userId, BATTLE_DRAW_COINS);
            }
        } catch (e) {
            logger.error("Battle coin award failed", e);
        }
        if (finalState.justCompleted) {
            await writeBattleCompletionNotifications(finalState).catch(e => {
                logger.error("Battle completion notification failed", e);
            });
        }
    }

    return { ok: true };
}

async function forceSubmitBattleAttempt(userId, data) {
    await enforceRateLimit({ action: "forceSubmitBattleAttempt", userId, windowMs: 60000, maxPerWindow: 60 });
    const { battleId, questionIndex } = data || {};
    if (!battleId || typeof battleId !== "string" || typeof questionIndex !== "number") {
        throw new functions.https.HttpsError("invalid-argument", "Missing battleId or questionIndex.");
    }
    return submitBattleAnswer(
        userId,
        { battleId, questionIndex, selectedAnswer: "" },
        { forceSubmit: true }
    );
}

async function forfeitBattle(userId, data) {
    await enforceRateLimit({ action: "forfeitBattle", userId, windowMs: 60000, maxPerWindow: 5 });
    const { battleId } = data || {};
    if (!battleId || typeof battleId !== "string") {
        throw new functions.https.HttpsError("invalid-argument", "Missing battleId.");
    }

    const battleRef = db.collection(BATTLES_COLLECTION).doc(battleId);
    const finalState = await db.runTransaction(async (tx) => {
        const snap = await tx.get(battleRef);
        if (!snap.exists) {
            throw new functions.https.HttpsError("not-found", "Battle not found.");
        }
        const battle = snap.data();
        if (battle.status !== "IN_PROGRESS") {
            // Idempotent: ignore double-forfeits.
            return { ...battle, justCompleted: false };
        }
        const isPlayer1 = battle.player1.userId === userId;
        const isPlayer2 = battle.player2.userId === userId;
        if (!isPlayer1 && !isPlayer2) {
            throw new functions.https.HttpsError("permission-denied", "Not a participant.");
        }

        const updated = { ...battle };
        if (isPlayer1) {
            updated.player1 = { ...battle.player1, forfeited: true };
            updated.outcomeForPlayer1 = "FORFEITED";
        } else {
            updated.player2 = { ...battle.player2, forfeited: true };
            updated.outcomeForPlayer1 = "FORFEIT_OTHER"; // p1 wins by forfeit
        }
        updated.status = "COMPLETED";
        updated.completedAt = Date.now();
        updated.completionNotified = false;
        tx.update(battleRef, updated);
        return { ...updated, justCompleted: true };
    });

    if (finalState.status === "COMPLETED" && finalState.justCompleted) {
        try {
            const out = finalState.outcomeForPlayer1;
            if (out === "FORFEIT_OTHER") {
                await awardBattleCoins(finalState.player1.userId, BATTLE_WIN_COINS);
            } else if (out === "FORFEITED") {
                await awardBattleCoins(finalState.player2.userId, BATTLE_WIN_COINS);
            }
        } catch (e) {
            logger.error("Forfeit coin award failed", e);
        }
        if (finalState.justCompleted) {
            await writeBattleCompletionNotifications(finalState).catch(e => {
                logger.error("Battle completion notification failed", e);
            });
        }
    }

    return { ok: true };
}

/**
 * Scheduled cleanup: deletes battleQueue entries older than [maxAgeMs].
 *
 * Why: when a user closes the app while waiting for a match, their queue
 * doc stays around. Without this sweep, the queue accumulates "ghost"
 * entries that the matchmaking transaction would happily pair other
 * users against — leading to "matched with someone who isn't actually
 * there" bug reports.
 *
 * Pure logic — Firestore client is injected so the unit test can run
 * against the emulator. The exported function is a thin wrapper used
 * by the scheduled function in index.js.
 *
 * Returns counts so logs / alerts can see how many ghosts got swept.
 */
const BATTLE_QUEUE_STALE_MS = 5 * 60 * 1000; // 5 minutes
const BATTLE_QUEUE_DELETE_BATCH = 400;

async function cleanupBattleQueue({
    firestore = db,
    now = Date.now(),
    maxAgeMs = BATTLE_QUEUE_STALE_MS,
    logger: log = logger
} = {}) {
    const cutoff = now - maxAgeMs;
    const stale = await firestore.collection(BATTLE_QUEUE_COLLECTION)
        .where("joinedAt", "<", cutoff)
        .get();

    if (stale.empty) {
        log.log("[cleanupBattleQueue] no stale entries");
        return { scanned: 0, deleted: 0 };
    }

    let deleted = 0;
    let failed = 0;
    const docs = stale.docs;
    for (let i = 0; i < docs.length; i += BATTLE_QUEUE_DELETE_BATCH) {
        const slice = docs.slice(i, i + BATTLE_QUEUE_DELETE_BATCH);
        const batch = firestore.batch();
        slice.forEach(d => batch.delete(d.ref));
        try {
            await batch.commit();
            deleted += slice.length;
        } catch (e) {
            failed += slice.length;
            log.error(
                `[cleanupBattleQueue] batch delete failed for ${slice.length} ` +
                `entries (first=${slice[0].id}):`, e.message
            );
        }
    }

    log.log(`[cleanupBattleQueue] scanned=${docs.length}, deleted=${deleted}, failed=${failed}`);
    return { scanned: docs.length, deleted, failed };
}

module.exports = {
    joinBattleQueue,
    cancelBattleQueue,
    getBattleStatus,
    getBattleScore,
    submitBattleAnswer,
    forceSubmitBattleAttempt,
    forfeitBattle,
    cleanupBattleQueue
};
