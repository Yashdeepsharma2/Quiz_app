// Test-attempt-related callable handlers.
//
// Each handler is a plain async function that takes `(userId, data)` —
// the thin wrapper in `index.js` does auth/App-Check/rate-limiting and
// then delegates here. This makes them unit-testable without the
// Functions emulator: pass a fake `db` via the factory, call the
// handler with synthetic input, assert on the result.

const { entryId, bestEntry } = require("./leaderboard");
const {
    functions,
    admin,
    db,
    enforceRateLimit,
    writeUserNotification
} = require("../bootstrap");

/**
 * Returns the caller's current rank on a given test plus the total
 * participant count. Implemented with three count() aggregation queries
 * so cost stays O(1) regardless of leaderboard size.
 *
 * Tiebreak rule: same score, strictly faster timeTaken ranks higher.
 * Equal scores and times share a rank. Only each student’s best entry counts.
 */
async function getMyRank(userId, data) {
    await enforceRateLimit({ action: "getMyRank", userId, windowMs: 60000, maxPerWindow: 30 });

    const { testId } = data || {};
    if (!testId || typeof testId !== "string" || testId.length > 128) {
        throw new functions.https.HttpsError("invalid-argument", "Missing testId.");
    }

    const mine = await db.collection("leaderboard").doc(entryId(testId, userId)).get();
    if (!mine.exists) return { success: true, rank: 0, totalParticipants: 0 };
    const my = mine.data();
    const myScore = Number(my.score) || 0;
    const myTime = Number(my.timeTaken) || 0;

    // Higher score → strictly better rank.
    const higherCount = (
        await db.collection("leaderboard")
            .where("testId", "==", testId)
            .where("score", ">", myScore)
            .count()
            .get()
    ).data().count;

    // Same score with strictly faster time → also strictly better rank.
    const tiedFasterCount = (
        await db.collection("leaderboard")
            .where("testId", "==", testId)
            .where("score", "==", myScore)
            .where("timeTaken", "<", myTime)
            .count()
            .get()
    ).data().count;

    const totalParticipants = (
        await db.collection("leaderboard")
            .where("testId", "==", testId)
            .count()
            .get()
    ).data().count;

    return {
        success: true,
        rank: higherCount + tiedFasterCount + 1,
        totalParticipants
    };
}

/**
 * Server-side test grading. The client uploads its `answers` map; the
 * server reads `questionsPrivate` (rule `read: if false` for clients),
 * grades against the actual answer key, computes per-topic
 * performance, awards badges, and writes a `results` doc that embeds
 * the answer key for the client's QuizReview screen.
 *
 * Idempotent on `attemptId`: a duplicate submit returns the existing
 * resultId without re-grading or re-incrementing `tests.attemptCount`.
 */
async function submitTestAttempt(userId, data) {
    await enforceRateLimit({ action: "submitTestAttempt", userId, windowMs: 60000, maxPerWindow: 5 });
    const { attemptId, testId, answers, startedAt, submittedAt, totalPausedMs, questionTimeMs } = data || {};

    if (data?.userId != null && data.userId !== userId) {
        throw new functions.https.HttpsError("permission-denied", "Account changed during submission.");
    }
    if (!attemptId || !testId || typeof answers !== "object" || answers === null) {
        throw new functions.https.HttpsError("invalid-argument", "Missing attemptId, testId, or answers.");
    }
    if (typeof attemptId !== "string" || typeof testId !== "string" ||
        attemptId.includes("/") || testId.includes("/") || attemptId.length > 128 || testId.length > 128) {
        throw new functions.https.HttpsError("invalid-argument", "attemptId and testId must be strings.");
    }
    // Defensive bounds — a real test rarely exceeds 200 questions.
    const answerKeys = Object.keys(answers);
    if (answerKeys.length > 500) {
        throw new functions.https.HttpsError("invalid-argument", "Too many answers.");
    }
    for (const k of answerKeys) {
        if (typeof k !== "string" || k.length > 128) {
            throw new functions.https.HttpsError("invalid-argument", "Invalid answer key.");
        }
        const v = answers[k];
        if (v != null && (typeof v !== "string" || v.length > 64)) {
            throw new functions.https.HttpsError("invalid-argument", "Invalid answer value.");
        }
    }

    const endMs = Number(submittedAt) || Date.now();

    // Idempotency: same attemptId returns the existing resultId.
    const existing = await db.collection("results")
        .where("attemptId", "==", attemptId).limit(1).get();
    if (!existing.empty) {
        const row = existing.docs[0].data();
        if (row.userId !== userId || row.testId !== testId) {
            throw new functions.https.HttpsError("permission-denied", "Attempt mismatch.");
        }
        return {
            success: true,
            resultId: existing.docs[0].id,
            alreadySubmitted: true
        };
    }

    const attemptRef = db.collection("testAttempts").doc(attemptId);
    const attemptSnap = await attemptRef.get();
    const persistedAttempt = attemptSnap.exists ? attemptSnap.data() : {};
    if (attemptSnap.exists) {
        if (persistedAttempt.userId !== userId || persistedAttempt.testId !== testId) {
            throw new functions.https.HttpsError("permission-denied", "Attempt does not belong to this user/test.");
        }
        // A concurrent submit may have just committed. Resolve that race
        // against the deterministic result and attempt together below.
    }
    const startMs = Number(persistedAttempt.startedAt) || Number(startedAt) || 0;
    const pausedMs = Math.max(0, Number(persistedAttempt.totalPausedMs) || 0, Number(totalPausedMs) || 0);

    // Public question metadata + private answer key.
    const [questionsSnap, privateSnap] = await Promise.all([
        db.collection("questions").where("testId", "==", testId).get(),
        db.collection("questionsPrivate").where("testId", "==", testId).get()
    ]);
    if (questionsSnap.empty) {
        throw new functions.https.HttpsError("failed-precondition", "Test has no questions.");
    }
    const questions = questionsSnap.docs.map(d => d.data());
    const privateById = {};
    privateSnap.forEach(d => { privateById[d.id] = d.data(); });

    let score = 0;
    let totalMarks = 0;
    let correctCount = 0;
    let wrongCount = 0;
    let skippedCount = 0;
    const topicCorrect = {};
    const topicTotal = {};
    const reviewEntries = [];

    for (const q of questions) {
        const marks = Number(q.marks) || 0;
        const negative = Number(q.negativeMarks) || 0;
        totalMarks += marks;

        const topicKey = (q.topic && String(q.topic).trim()) ? q.topic : "Uncategorized";
        topicTotal[topicKey] = (topicTotal[topicKey] || 0) + 1;

        const priv = privateById[q.questionId] || {};
        const correctAnswer = priv.correctAnswer || "";
        const explanation = priv.explanation || "";

        const selected = answers[q.questionId];
        let outcome;
        if (selected == null || selected === "") {
            skippedCount += 1;
            outcome = "SKIPPED";
        } else if (selected === correctAnswer) {
            correctCount += 1;
            score += marks;
            topicCorrect[topicKey] = (topicCorrect[topicKey] || 0) + 1;
            outcome = "CORRECT";
        } else {
            wrongCount += 1;
            score -= negative;
            outcome = "WRONG";
        }

        reviewEntries.push({
            questionId: q.questionId,
            selected: selected || "",
            correctAnswer,
            explanation,
            explanationImage: priv.explanationImage || "",
            outcome,
            marksAwarded: outcome === "CORRECT" ? marks : (outcome === "WRONG" ? -negative : 0)
        });
    }

    const finalScore = Math.max(score, 0);
    const attempted = correctCount + wrongCount;
    const accuracy = attempted > 0 ? (correctCount / attempted) * 100 : 0;
    const topicPerformance = {};
    for (const topic of Object.keys(topicTotal)) {
        const total = topicTotal[topic];
        const correct = topicCorrect[topic] || 0;
        topicPerformance[topic] = total > 0 ? (correct / total) * 100 : 0;
    }

    const timeTaken = Math.max(0, endMs - startMs - pausedMs);
    const resultId = attemptId;
    const resultRef = db.collection("results").doc(resultId);
    const rankRef = db.collection("leaderboard").doc(entryId(testId, userId));
    return db.runTransaction(async batch => {
        const [prior, latest, rank] = await batch.getAll(resultRef, attemptRef, rankRef);
        for (const doc of [prior, latest]) {
            if (doc.exists && (doc.get("userId") !== userId || doc.get("testId") !== testId)) {
                throw new functions.https.HttpsError("permission-denied", "Attempt mismatch.");
            }
        }
        if (prior.exists) return { success: true, resultId, alreadySubmitted: true };
        if (latest.exists && latest.get("status") === "SUBMITTED") {
            throw new functions.https.HttpsError("failed-precondition", "Attempt already submitted.");
        }
        const entry = bestEntry({ testId, userId, score: finalScore, timeTaken }, rank.data());
        if (entry) batch.set(rankRef, entry);

        batch.set(attemptRef, {
            attemptId,
            userId,
            testId,
            answers,
            startedAt: startMs,
            submittedAt: endMs,
            questionTimeMs: (questionTimeMs && typeof questionTimeMs === "object") ? questionTimeMs : {},
            totalPausedMs: pausedMs,
            status: "SUBMITTED"
        }, { merge: true });

        batch.set(resultRef, {
            resultId,
            userId,
            testId,
            attemptId,
            score: finalScore,
            totalMarks,
            correctCount,
            wrongCount,
            skippedCount,
            accuracy,
            topicPerformance,
            timeTaken,
            questionTimeMs: (questionTimeMs && typeof questionTimeMs === "object") ? questionTimeMs : {},
            rank: 0,
            review: reviewEntries,
            createdAt: admin.firestore.FieldValue.serverTimestamp()
        });

        // Badges.
        const newBadges = [];
        if (accuracy >= 95) newBadges.push("Perfectionist");
        if (accuracy >= 80 && timeTaken < 300000) newBadges.push("Fast Learner");
        let topTopic = null;
        let topTopicScore = -1;
        for (const t of Object.keys(topicPerformance)) {
            if (topicPerformance[t] > topTopicScore) {
                topTopicScore = topicPerformance[t];
                topTopic = t;
            }
        }
        if (topTopic && topTopic !== "Uncategorized" && topTopicScore >= 85) {
            newBadges.push(`${topTopic} Expert`);
        }
        if (newBadges.length > 0) {
            batch.set(db.collection("gamification").doc(userId), {
                badges: admin.firestore.FieldValue.arrayUnion(...newBadges)
            }, { merge: true });
        }

        writeUserNotification(
            batch, userId,
            "Test Submitted",
            `Your test result is ready. You scored ${finalScore.toFixed(2)} out of ${totalMarks.toFixed(2)}.`,
            "RESULT"
        );

        batch.set(db.collection("tests").doc(testId), {
            attemptCount: admin.firestore.FieldValue.increment(1)
        }, { merge: true });

        return { success: true, resultId };
    });
}

module.exports = { getMyRank, submitTestAttempt };
