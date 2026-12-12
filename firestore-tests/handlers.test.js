/**
 * Unit tests for the extracted Cloud Functions handlers.
 *
 * Why this exists: `functions/index.js` used to mix admin SDK
 * initialisation with the handler bodies, which made unit testing
 * impossible without spinning up the Functions emulator. The handlers
 * in `functions/handlers/*.js` now take `(userId, data)` directly, so
 * we can call them with a real Firestore (against the rules-test
 * emulator) and assert on the result.
 *
 * Run via `npm test` from `firestore-tests/`. The Firestore emulator
 * is started by `firebase emulators:exec`.
 */
const assert = require("assert");
const admin = require("firebase-admin");

const PROJECT_ID = "demo-quizx";
let app;
let originalDb;

// Silent logger injected into cleanup-handler tests so the test
// output isn't drowned in successful-cleanup log lines.
const silentLogger = {
    log: () => {},
    error: () => {}
};

before(function () {
    this.timeout(30000);
    process.env.FIRESTORE_EMULATOR_HOST = process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8080";
    process.env.GCLOUD_PROJECT = PROJECT_ID;
    app = admin.initializeApp({ projectId: PROJECT_ID }, `handlers-test-${Date.now()}`);
});

after(async () => {
    if (app) await app.delete();
});

async function clearCollection(name) {
    const snap = await app.firestore().collection(name).get();
    const batch = app.firestore().batch();
    snap.forEach(d => batch.delete(d.ref));
    if (!snap.empty) await batch.commit();
}

beforeEach(async () => {
    // The handlers import `bootstrap.js` which initialises its own
    // admin app. To make them target our test instance, we can't share
    // the singleton because firebase-admin uses the default app. Each
    // test re-requires the handler module inside a fresh module cache
    // so it picks up whatever default app is currently registered.
    // We seed via app.firestore() (the named test app) and then call
    // handlers, which use their own (default) admin instance. Both
    // resolve to the same emulator via the env var, so they see the
    // same data.
    await clearCollection("results");
    await clearCollection("leaderboard");
    await clearCollection("users");
    await clearCollection("enrollments");
    await clearCollection("batches");
    await clearCollection("rateLimits");
    await clearCollection("payments");
    await clearCollection("earningsLedger");
    await clearCollection("refundRequests");
    await clearCollection("gamification");
    await clearCollection("tests");
    await clearCollection("questions");
    await clearCollection("questionsPrivate");
    await clearCollection("testAttempts");
    await clearCollection("battleQueue");
    await clearCollection("liveSessions");
    await clearCollection("userNotifications");
});

const { entryId } = require("../functions/handlers/leaderboard");
describe("getMyRank handler", () => {
    it("returns 0/0 when user has no result for the test", async () => {
        const { getMyRank } = require("../functions/handlers/test_attempts");
        const result = await getMyRank("alice", { testId: "t1" });
        assert.strictEqual(result.success, true);
        assert.strictEqual(result.rank, 0);
        assert.strictEqual(result.totalParticipants, 0);
    });

    it("computes rank correctly with score-based ordering", async () => {
        // 3 students, scores 90/85/95. Alice is at 85, so rank should be 3.
        const fs = app.firestore();
        const now = Date.now();
        await fs.collection("leaderboard").doc(entryId("t1", "bob")).set({
            testId: "t1", userId: "bob",
            score: 95, timeTaken: 100, createdAt: now
        });
        await fs.collection("leaderboard").doc(entryId("t1", "carol")).set({
            testId: "t1", userId: "carol",
            score: 90, timeTaken: 100, createdAt: now
        });
        await fs.collection("leaderboard").doc(entryId("t1", "alice")).set({
            testId: "t1", userId: "alice",
            score: 85, timeTaken: 100, createdAt: now
        });

        const { getMyRank } = require("../functions/handlers/test_attempts");
        const result = await getMyRank("alice", { testId: "t1" });
        assert.strictEqual(result.rank, 3);
        assert.strictEqual(result.totalParticipants, 3);
    });

    it("uses faster timeTaken as tiebreak", async () => {
        const fs = app.firestore();
        const now = Date.now();
        // Tied at 90, but alice was 200s slower → ranks 2.
        await fs.collection("leaderboard").doc(entryId("t1", "bob")).set({
            testId: "t1", userId: "bob",
            score: 90, timeTaken: 100, createdAt: now
        });
        await fs.collection("leaderboard").doc(entryId("t1", "alice")).set({
            testId: "t1", userId: "alice",
            score: 90, timeTaken: 300, createdAt: now
        });

        const { getMyRank } = require("../functions/handlers/test_attempts");
        const result = await getMyRank("alice", { testId: "t1" });
        assert.strictEqual(result.rank, 2);
    });

    it("rejects oversized testId", async () => {
        const { getMyRank } = require("../functions/handlers/test_attempts");
        const longId = "x".repeat(200);
        await assert.rejects(
            () => getMyRank("alice", { testId: longId }),
            /Missing testId/
        );
    });
});

describe("enrollFreeBatch handler", () => {
    it("enrolls a free batch and creates the deterministic doc id", async () => {
        const fs = app.firestore();
        await fs.collection("batches").doc("b1").set({
            batchId: "b1", title: "Free", status: "published", price: 0, discountedPrice: 0, isPaid: false
        });

        const { enrollFreeBatch } = require("../functions/handlers/enrollments");
        const result = await enrollFreeBatch("alice", { batchId: "b1" });
        assert.strictEqual(result.success, true);
        assert.strictEqual(result.enrollmentId, "alice_b1");

        const enrollSnap = await fs.collection("enrollments").doc("alice_b1").get();
        assert.ok(enrollSnap.exists);
    });

    it("refuses to enrol in a paid batch", async () => {
        const fs = app.firestore();
        await fs.collection("batches").doc("b1").set({
            batchId: "b1", title: "Paid", price: 499, discountedPrice: 0, isPaid: true
        });

        const { enrollFreeBatch } = require("../functions/handlers/enrollments");
        await assert.rejects(
            () => enrollFreeBatch("alice", { batchId: "b1" }),
            /not available for free enrollment/
        );
    });

    it("fails closed on unpublished, deleted, malformed and conflicting price data", async () => {
        const fs = app.firestore();
        const { enrollFreeBatch } = require("../functions/handlers/enrollments");
        const valid = { status: "published", price: 0, discountedPrice: 0, isPaid: false };
        const bad = [
            { status: undefined }, { status: "draft" }, { status: "PUBLISHED" }, { deleted: true }, { isDeleted: true },
            { price: undefined }, { price: "0" }, { price: "oops" }, { price: -1 }, { price: NaN },
            { discountedPrice: undefined }, { discountedPrice: null }, { discountedPrice: 1 },
            { isPaid: undefined }, { isPaid: true }, { isPaid: "false" }
        ];
        for (const [i, overrides] of bad.entries()) {
            const id = `invalid${i}`, row = { ...valid, ...overrides };
            for (const key of Object.keys(row)) if (row[key] === undefined) delete row[key];
            await fs.doc(`batches/${id}`).set(row);
            await assert.rejects(() => enrollFreeBatch(`user${i}`, { batchId: id }), e => e.code === "permission-denied");
            assert.equal((await fs.doc(`enrollments/user${i}_${id}`).get()).exists, false);
        }
    });

    it("preserves matching existing entitlements after unpublishing", async () => {
        const fs = app.firestore();
        const { enrollFreeBatch } = require("../functions/handlers/enrollments");
        await fs.doc("batches/b1").set({ status: "draft", isPaid: true, price: 100, discountedPrice: 0 });
        await fs.doc("enrollments/alice_b1").set({ userId: "alice", batchId: "b1" });
        assert.equal((await enrollFreeBatch("alice", { batchId: "b1" })).alreadyEnrolled, true);
        await fs.doc("enrollments/bob_b1").set({ userId: "other", batchId: "b1" });
        await assert.rejects(() => enrollFreeBatch("bob", { batchId: "b1" }), e => e.code === "failed-precondition");
    });

    it("allows only one enrollment under simultaneous requests", async () => {
        const fs = app.firestore();
        const { enrollFreeBatch } = require("../functions/handlers/enrollments");
        await fs.doc("batches/b1").set({ status: "published", price: 0, discountedPrice: 0, isPaid: false });
        const results = await Promise.all([enrollFreeBatch("alice", { batchId: "b1" }), enrollFreeBatch("alice", { batchId: "b1" })]);
        assert.equal(results.filter(r => r.alreadyEnrolled === true).length, 1);
        assert.equal((await fs.collection("enrollments").get()).size, 1);
        assert.equal((await fs.collection("userNotifications").get()).size, 1);
    });

    it("returns alreadyEnrolled on duplicate call", async () => {
        const fs = app.firestore();
        await fs.collection("batches").doc("b1").set({
            batchId: "b1", title: "Free", status: "published", price: 0, discountedPrice: 0, isPaid: false
        });

        const { enrollFreeBatch } = require("../functions/handlers/enrollments");
        await enrollFreeBatch("alice", { batchId: "b1" });
        const result = await enrollFreeBatch("alice", { batchId: "b1" });
        assert.strictEqual(result.alreadyEnrolled, true);
    });
});

describe("updateUserRole handler", () => {
    it("rejects callers who are not OWNER", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("alice").set({ userId: "alice", role: "CREATOR", isBlocked: false });
        await fs.collection("users").doc("bob").set({ userId: "bob", role: "STUDENT", isBlocked: false });

        const { updateUserRole } = require("../functions/handlers/users");
        await assert.rejects(
            () => updateUserRole("alice", { targetUserId: "bob", newRole: "CREATOR" }),
            /Account access unavailable/
        );
    });

    it("refuses to demote the last OWNER", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("admin").set({ userId: "admin", role: "OWNER", isBlocked: false });

        const { updateUserRole } = require("../functions/handlers/users");
        await assert.rejects(
            () => updateUserRole("admin", { targetUserId: "admin", newRole: "STUDENT" }),
            /Another active Admin/
        );
    });

    it("allows demotion when another OWNER exists", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("admin").set({ userId: "admin", role: "OWNER", isBlocked: false });
        await fs.collection("users").doc("admin2").set({ userId: "admin2", role: "OWNER", isBlocked: false });

        const { updateUserRole } = require("../functions/handlers/users");
        const result = await updateUserRole("admin", {
            targetUserId: "admin2",
            newRole: "STUDENT"
        });
        assert.strictEqual(result.success, true);

        const after = await fs.collection("users").doc("admin2").get();
        assert.strictEqual(after.data().role, "STUDENT");
    });
});


describe("requestRefund handler", () => {
    const { requestRefund } = require("../functions/handlers/payments");

    it("rejects calls with missing args", async () => {
        await assert.rejects(
            () => requestRefund("alice", { paymentId: "p1" }),
            /Missing paymentId or reason/
        );
    });

    it("rejects refunds on payments owned by another user", async () => {
        const fs = app.firestore();
        await fs.collection("payments").doc("p1").set({
            paymentId: "p1", userId: "bob", amount: 100, status: "SUCCESS"
        });
        await assert.rejects(
            () => requestRefund("alice", { paymentId: "p1", reason: "test" }),
            /Not authorized to request refund/
        );
    });

    it("rejects refunds on non-SUCCESS payments", async () => {
        const fs = app.firestore();
        await fs.collection("payments").doc("p1").set({
            paymentId: "p1", userId: "alice", amount: 100, status: "PENDING"
        });
        await assert.rejects(
            () => requestRefund("alice", { paymentId: "p1", reason: "test" }),
            /Can only refund successful payments/
        );
    });

    it("creates a PENDING refundRequest doc on a valid call", async () => {
        const fs = app.firestore();
        await fs.collection("payments").doc("p1").set({
            paymentId: "p1", userId: "alice", itemId: "batch_b1", amount: 100, status: "SUCCESS"
        });
        const result = await requestRefund("alice", {
            paymentId: "p1",
            reason: "Wrong batch enrolled"
        });
        assert.strictEqual(result.success, true);
        assert.ok(typeof result.refundRequestId === "string");

        const reqSnap = await fs.collection("refundRequests")
            .where("paymentId", "==", "p1").get();
        assert.strictEqual(reqSnap.size, 1);
        assert.strictEqual(reqSnap.docs[0].data().status, "PENDING");
    });

    it("refuses a duplicate request while one is PENDING", async () => {
        const fs = app.firestore();
        await fs.collection("payments").doc("p1").set({
            paymentId: "p1", userId: "alice", itemId: "batch_b1", amount: 100, status: "SUCCESS"
        });
        await requestRefund("alice", { paymentId: "p1", reason: "first" });
        await assert.rejects(
            () => requestRefund("alice", { paymentId: "p1", reason: "second" }),
            /already exists/
        );
    });
});

describe("claimReferralBonus handler", () => {
    const { claimReferralBonus } = require("../functions/handlers/gamification");

    it("rejects codes that are not exactly 6 chars", async () => {
        await assert.rejects(
            () => claimReferralBonus("alicewithlongid", { code: "ABC" }),
            /must be 6 characters/
        );
    });

    it("rejects the caller's own code", async () => {
        // Caller's id starts with "alice1" (6 chars uppercase = ALICE1).
        await assert.rejects(
            () => claimReferralBonus("alice1xxx", { code: "ALICE1" }),
            /Cannot use your own code/
        );
    });

    it("rejects an unknown code", async () => {
        await assert.rejects(
            () => claimReferralBonus("alicewithlongid", { code: "ZZZZZZ" }),
            /Invalid referral code/
        );
    });

    it("awards both users on a valid claim and is idempotent", async () => {
        const fs = app.firestore();
        // Seed referrer bob whose userId starts with "bobref".
        await fs.collection("users").doc("bobrefxxx").set({
            userId: "bobrefxxx", role: "STUDENT", isBlocked: false, referralCode: "BOBREF"
        });
        await fs.collection("gamification").doc("bobrefxxx").set({
            userId: "bobrefxxx", totalCoins: 0
        });
        // Seed caller alice.
        await fs.collection("users").doc("alicexxx").set({
            userId: "alicexxx", role: "STUDENT", isBlocked: false
        });
        await fs.collection("gamification").doc("alicexxx").set({
            userId: "alicexxx", totalCoins: 0
        });

        const result = await claimReferralBonus("alicexxx", { code: "BOBREF" });
        assert.strictEqual(result.success, true);

        const aliceGami = await fs.collection("gamification").doc("alicexxx").get();
        assert.ok(aliceGami.data().totalCoins > 0,
            "caller should have gained referral coins");
        assert.strictEqual(aliceGami.data().usedReferralCode, true,
            "usedReferralCode must be set so this can't fire again");

        const bobGami = await fs.collection("gamification").doc("bobrefxxx").get();
        assert.ok(bobGami.data().totalCoins > 0,
            "referrer should have gained coins too");

        // Replay must fail because usedReferralCode is now true.
        await assert.rejects(
            () => claimReferralBonus("alicexxx", { code: "BOBREF" }),
            /already applied a referral code/
        );
    });
});

describe("submitTestAttempt handler", () => {
    const { submitTestAttempt } = require("../functions/handlers/test_attempts");

    async function seedTestWithQuestions(fs, testId, questions) {
        await fs.collection("tests").doc(testId).set({
            testId, title: "T1", totalQuestions: questions.length, attemptCount: 0
        });
        for (const q of questions) {
            await fs.collection("questions").doc(q.id).set({
                questionId: q.id, testId, marks: q.marks || 1,
                negativeMarks: q.negativeMarks || 0,
                topic: q.topic || "Uncategorized"
            });
            await fs.collection("questionsPrivate").doc(q.id).set({
                questionId: q.id, testId, correctAnswer: q.correct
            });
        }
    }

    it("rejects calls with missing or malformed args", async () => {
        await assert.rejects(
            () => submitTestAttempt("alice", {}),
            /Missing attemptId/
        );
        await assert.rejects(
            () => submitTestAttempt("alice", { attemptId: "a1", testId: "t1" }),
            /Missing attemptId/
        );
    });

    it("scores a 100% attempt correctly", async () => {
        const fs = app.firestore();
        await seedTestWithQuestions(fs, "t1", [
            { id: "q1", correct: "B" },
            { id: "q2", correct: "A" }
        ]);

        const result = await submitTestAttempt("alice", {
            attemptId: "att-1",
            testId: "t1",
            answers: { q1: "B", q2: "A" },
            startedAt: 1000,
            submittedAt: 2000
        });
        assert.strictEqual(result.success, true);
        const resSnap = await fs.collection("results").doc(result.resultId).get();
        const r = resSnap.data();
        assert.strictEqual(r.correctCount, 2);
        assert.strictEqual(r.score, 2);
        assert.strictEqual(r.accuracy, 100);
    });

    it("applies negative marking on wrong answers", async () => {
        const fs = app.firestore();
        await seedTestWithQuestions(fs, "t1", [
            { id: "q1", correct: "A", marks: 1, negativeMarks: 0.25 },
            { id: "q2", correct: "B", marks: 1, negativeMarks: 0.25 }
        ]);

        const result = await submitTestAttempt("alice", {
            attemptId: "att-2",
            testId: "t1",
            answers: { q1: "A", q2: "C" }, // q1 right, q2 wrong
            startedAt: 1000,
            submittedAt: 2000
        });
        const r = (await fs.collection("results").doc(result.resultId).get()).data();
        // q1 +1, q2 -0.25 = 0.75
        assert.strictEqual(r.correctCount, 1);
        assert.ok(Math.abs(r.score - 0.75) < 0.001,
            `expected 0.75, got ${r.score}`);
    });

    it("concurrent submissions produce one result, one increment and one public best score", async () => {
        const fs = app.firestore();
        await seedTestWithQuestions(fs, "t1", [{ id: "q1", correct: "A" }]);
        const data = { attemptId: "parallel", testId: "t1", answers: { q1: "A" } };
        const both = await Promise.all([submitTestAttempt("alice", data), submitTestAttempt("alice", data)]);
        assert.strictEqual(both[0].resultId, both[1].resultId);
        assert.strictEqual((await fs.doc("tests/t1").get()).get("attemptCount"), 1);
        await submitTestAttempt("alice", { ...data, attemptId: "second", answers: {} });
        const entries = await fs.collection("leaderboard").get();
        assert.strictEqual(entries.size, 1);
        assert.strictEqual(entries.docs[0].get("score"), 1);
        assert.strictEqual(entries.docs[0].get("review"), undefined);
    });

    it("is idempotent on duplicate attemptId", async () => {
        const fs = app.firestore();
        await seedTestWithQuestions(fs, "t1", [{ id: "q1", correct: "A" }]);

        const a = await submitTestAttempt("alice", {
            attemptId: "att-3", testId: "t1", answers: { q1: "A" },
            startedAt: 1000, submittedAt: 2000
        });
        const b = await submitTestAttempt("alice", {
            attemptId: "att-3", testId: "t1", answers: { q1: "B" },
            startedAt: 1000, submittedAt: 2000
        });
        assert.strictEqual(a.resultId, b.resultId,
            "second call must return the same resultId");
        assert.strictEqual(b.alreadySubmitted, true);

        const all = await fs.collection("results").where("attemptId", "==", "att-3").get();
        assert.strictEqual(all.size, 1, "must not double-write the result doc");
    });
});

describe("deleteMyAccount handler", () => {
    const { deleteMyAccount } = require("../functions/handlers/users");

    it("rejects when re-auth happened more than 5 minutes ago", async () => {
        const fiveMinPlusOne = Math.floor(Date.now() / 1000) - (6 * 60);
        await assert.rejects(
            () => deleteMyAccount("alice", {}, fiveMinPlusOne),
            /Re-authentication required|recent re-auth/i
        );
    });

    it("refuses to delete an OWNER (creator-side blocking content rule)", async () => {
        // Owner has authored content; deleteMyAccount must refuse so we
        // don't orphan published material.
        const fs = app.firestore();
        await fs.collection("users").doc("admin").set({ userId: "admin", role: "OWNER", isBlocked: false });
        await fs.collection("batches").doc("b1").set({
            batchId: "b1", createdBy: "admin"
        });
        const recent = Math.floor(Date.now() / 1000);
        await assert.rejects(
            () => deleteMyAccount("admin", {}, recent),
            /content|published|owner|batches/i
        );
    });

    it("deletes a vanilla student account end-to-end", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("alice").set({ userId: "alice", role: "STUDENT", isBlocked: false });
        const recent = Math.floor(Date.now() / 1000);

        // Stub only the Auth SDK call; never reach a real Firebase project.
        const auth = require("../functions/node_modules/firebase-admin").auth();
        const originalDelete = auth.deleteUser;
        let deletedUser;
        auth.deleteUser = async id => { deletedUser = id; };
        try {
            const result = await deleteMyAccount("alice", {}, recent);
            assert.strictEqual(result.ok, true);
            assert.strictEqual(deletedUser, "alice");
        } finally {
            auth.deleteUser = originalDelete;
        }

        const userSnap = await fs.collection("users").doc("alice").get();
        assert.strictEqual(userSnap.data().deleted, true);
        assert.strictEqual(userSnap.data().email, "");
    });
});

describe("cleanupBattleQueue handler", () => {
    const { cleanupBattleQueue } = require("../functions/handlers/battles");

    it("returns zero counts when the queue is empty", async () => {
        const result = await cleanupBattleQueue({ now: 0, logger: silentLogger });
        assert.strictEqual(result.scanned, 0);
        assert.strictEqual(result.deleted, 0);
    });

    it("deletes only entries older than the cutoff", async () => {
        const fs = app.firestore();
        const now = 10_000_000;
        // Cutoff with default 5min window = 9_700_000.
        await fs.collection("battleQueue").doc("stale1").set({
            userId: "stale1", testId: "t1", joinedAt: 9_000_000 // older
        });
        await fs.collection("battleQueue").doc("fresh1").set({
            userId: "fresh1", testId: "t1", joinedAt: 9_900_000 // recent
        });

        const result = await cleanupBattleQueue({ now, logger: silentLogger });
        assert.strictEqual(result.deleted, 1);

        const remaining = await fs.collection("battleQueue").get();
        const ids = remaining.docs.map(d => d.id).sort();
        assert.deepStrictEqual(ids, ["fresh1"]);
    });

    it("respects an injected maxAgeMs override", async () => {
        const fs = app.firestore();
        const now = 10_000_000;
        await fs.collection("battleQueue").doc("a").set({ userId: "a", testId: "t", joinedAt: 9_000_000 });
        await fs.collection("battleQueue").doc("b").set({ userId: "b", testId: "t", joinedAt: 5_000_000 });

        // Cutoff = now - 1s = 9_999_000 → both stale.
        const result = await cleanupBattleQueue({ now, maxAgeMs: 1000, logger: silentLogger });
        assert.strictEqual(result.deleted, 2);
    });
});

describe("cleanupLiveSessions handler", () => {
    const { cleanupLiveSessions } = require("../functions/handlers/live_sessions");

    it("ENDS sessions whose currentQuestionEndsAt is past the cutoff", async () => {
        const fs = app.firestore();
        const now = 10_000_000;
        const TWO_HOURS = 2 * 60 * 60 * 1000;
        // currentQuestionEndsAt at now - 2h - 1s → stale.
        await fs.collection("liveSessions").doc("stale1").set({
            sessionId: "stale1", testId: "t1", hostId: "h1",
            status: "IN_QUESTION", currentQuestionEndsAt: now - TWO_HOURS - 1000,
            createdAt: now - TWO_HOURS - 2000
        });
        // Fresh session — currentQuestionEndsAt 1s before now.
        await fs.collection("liveSessions").doc("fresh1").set({
            sessionId: "fresh1", testId: "t1", hostId: "h1",
            status: "IN_QUESTION", currentQuestionEndsAt: now - 1000,
            createdAt: now - 1000
        });

        const result = await cleanupLiveSessions({ now, logger: silentLogger });
        assert.strictEqual(result.ended, 1);

        const stale = await fs.collection("liveSessions").doc("stale1").get();
        assert.strictEqual(stale.data().status, "ENDED");
        assert.strictEqual(stale.data().endedAt, now);

        const fresh = await fs.collection("liveSessions").doc("fresh1").get();
        assert.strictEqual(fresh.data().status, "IN_QUESTION",
            "fresh session must not be touched");
    });

    it("ENDS LOBBY sessions whose createdAt is past the cutoff", async () => {
        const fs = app.firestore();
        const now = 10_000_000;
        const TWO_HOURS = 2 * 60 * 60 * 1000;
        // Lobby that was created 3h ago, never started.
        await fs.collection("liveSessions").doc("ghost-lobby").set({
            sessionId: "ghost-lobby", status: "LOBBY",
            createdAt: now - TWO_HOURS - 1000,
            currentQuestionEndsAt: 0
        });

        const result = await cleanupLiveSessions({ now, logger: silentLogger });
        assert.strictEqual(result.ended, 1);

        const after = await fs.collection("liveSessions").doc("ghost-lobby").get();
        assert.strictEqual(after.data().status, "ENDED");
    });

    it("does not touch already-ENDED sessions", async () => {
        const fs = app.firestore();
        const now = 10_000_000;
        await fs.collection("liveSessions").doc("e1").set({
            sessionId: "e1", status: "ENDED",
            createdAt: now - 1_000_000_000, // ancient
            endedAt: now - 1_000
        });
        const result = await cleanupLiveSessions({ now, logger: silentLogger });
        assert.strictEqual(result.scanned, 0,
            "ENDED sessions are filtered out by the .where(\"status\", \"in\", ...) clause");

        const after = await fs.collection("liveSessions").doc("e1").get();
        assert.strictEqual(after.data().endedAt, now - 1_000,
            "endedAt must NOT be re-stamped on already-ENDED sessions");
    });
});



describe("cancelBattleQueue handler", () => {
    const { cancelBattleQueue } = require("../functions/handlers/battles");

    it("removes the caller's queue entry if present", async () => {
        const fs = app.firestore();
        await fs.collection("battleQueue").doc("alice").set({
            userId: "alice", testId: "t1", joinedAt: Date.now()
        });
        const result = await cancelBattleQueue("alice");
        assert.strictEqual(result.ok, true);
        const after = await fs.collection("battleQueue").doc("alice").get();
        assert.strictEqual(after.exists, false);
    });

    it("is idempotent when no queue entry exists", async () => {
        const result = await cancelBattleQueue("alice");
        assert.strictEqual(result.ok, true);
    });
});

describe("joinBattleQueue handler", () => {
    const { joinBattleQueue } = require("../functions/handlers/battles");

    async function seedTestWithQuestions(fs, testId, n) {
        await fs.collection("tests").doc(testId).set({
            testId, title: "T", totalQuestions: n
        });
        for (let i = 0; i < n; i++) {
            await fs.collection("questions").doc(`${testId}-q${i}`).set({
                questionId: `${testId}-q${i}`, testId, marks: 1
            });
        }
    }

    it("rejects calls with missing testId", async () => {
        await assert.rejects(
            () => joinBattleQueue("alice", {}),
            /Missing testId/
        );
    });

    it("rejects calls when the test does not exist", async () => {
        await assert.rejects(
            () => joinBattleQueue("alice", { testId: "ghost" }),
            /Test not found/
        );
    });

    it("inserts caller into the queue when no opponent waits", async () => {
        const fs = app.firestore();
        await seedTestWithQuestions(fs, "t1", 5);

        const result = await joinBattleQueue("alice", { testId: "t1" });
        assert.strictEqual(result.matched, false);

        const queueSnap = await fs.collection("battleQueue").doc("alice").get();
        assert.ok(queueSnap.exists);
        assert.strictEqual(queueSnap.data().testId, "t1");
    });

    it("matches caller against the oldest waiting opponent", async () => {
        const fs = app.firestore();
        await seedTestWithQuestions(fs, "t1", 5);
        // Bob has been waiting longer.
        await fs.collection("battleQueue").doc("bob").set({
            userId: "bob", testId: "t1", displayName: "Bob",
            joinedAt: Date.now() - 30000
        });

        const result = await joinBattleQueue("alice", {
            testId: "t1", displayName: "Alice"
        });
        assert.strictEqual(result.matched, true);
        assert.ok(result.battleId);

        // Both queue entries should be removed by the txn.
        const aliceQ = await fs.collection("battleQueue").doc("alice").get();
        const bobQ = await fs.collection("battleQueue").doc("bob").get();
        assert.strictEqual(aliceQ.exists, false);
        assert.strictEqual(bobQ.exists, false);

        // Battle doc should exist with both players + participantUserIds.
        const battleSnap = await fs.collection("battles").doc(result.battleId).get();
        assert.ok(battleSnap.exists);
        const battle = battleSnap.data();
        assert.strictEqual(battle.status, "IN_PROGRESS");
        assert.strictEqual(battle.player1.userId, "bob"); // older waiter is p1
        assert.strictEqual(battle.player2.userId, "alice");
        assert.deepStrictEqual(
            battle.participantUserIds.sort(),
            ["alice", "bob"].sort()
        );
    });

    it("rejects matchmaking when the test has no questions", async () => {
        const fs = app.firestore();
        await fs.collection("tests").doc("t-empty").set({
            testId: "t-empty", title: "Empty", totalQuestions: 0
        });
        await fs.collection("battleQueue").doc("bob").set({
            userId: "bob", testId: "t-empty", joinedAt: Date.now() - 1000
        });

        await assert.rejects(
            () => joinBattleQueue("alice", { testId: "t-empty" }),
            /no questions/i
        );
    });
});

describe("submitBattleAnswer handler", () => {
    const { submitBattleAnswer } = require("../functions/handlers/battles");

    async function seedBattle(fs, battleId, overrides = {}) {
        const base = {
            battleId, testId: "t1",
            participantUserIds: ["alice", "bob"],
            player1: {
                userId: "alice", displayName: "Alice",
                score: 0, currentAnswerIndex: 0, lastSeenAt: 0, forfeited: false
            },
            player2: {
                userId: "bob", displayName: "Bob",
                score: 0, currentAnswerIndex: 0, lastSeenAt: 0, forfeited: false
            },
            questionIds: ["q1", "q2"],
            totalQuestions: 2,
            perQuestionSeconds: 30,
            status: "IN_PROGRESS",
            createdAt: 1000, startedAt: 1000, completedAt: 0,
            outcomeForPlayer1: "PENDING"
        };
        await fs.collection("battles").doc(battleId).set({ ...base, ...overrides });
        // Seed the two questions referenced.
        await fs.collection("questions").doc("q1").set({
            questionId: "q1", testId: "t1", marks: 1
        });
        await fs.collection("questionsPrivate").doc("q1").set({
            questionId: "q1", correctAnswer: "B"
        });
        await fs.collection("questions").doc("q2").set({
            questionId: "q2", testId: "t1", marks: 1
        });
        await fs.collection("questionsPrivate").doc("q2").set({
            questionId: "q2", correctAnswer: "A"
        });
    }

    it("rejects calls with missing args", async () => {
        await assert.rejects(
            () => submitBattleAnswer("alice", { battleId: "b1" }),
            /Missing battleId or questionIndex/
        );
    });

    it("rejects non-participants", async () => {
        const fs = app.firestore();
        await seedBattle(fs, "b1");
        await assert.rejects(
            () => submitBattleAnswer("ghost", {
                battleId: "b1", questionIndex: 0, selectedAnswer: "B"
            }),
            /Not a participant/
        );
    });

    it("rejects out-of-order index jumps", async () => {
        const fs = app.firestore();
        await seedBattle(fs, "b1");
        await assert.rejects(
            () => submitBattleAnswer("alice", {
                battleId: "b1", questionIndex: 1, selectedAnswer: "A"
            }),
            /out of order/i
        );
    });

    it("scores a correct answer and advances the index", async () => {
        const fs = app.firestore();
        await seedBattle(fs, "b1", { startedAt: Date.now() });
        await submitBattleAnswer("alice", {
            battleId: "b1", questionIndex: 0, selectedAnswer: "B"
        });
        const after = (await fs.collection("battles").doc("b1").get()).data();
        assert.strictEqual(after.player1.score, 1);
        assert.strictEqual(after.player1.currentAnswerIndex, 1);
        // Status still IN_PROGRESS because bob has not finished.
        assert.strictEqual(after.status, "IN_PROGRESS");
    });

    it("scores a wrong answer with zero marks (no negative) and advances", async () => {
        const fs = app.firestore();
        await seedBattle(fs, "b1", { startedAt: Date.now() });
        await submitBattleAnswer("alice", {
            battleId: "b1", questionIndex: 0, selectedAnswer: "Z"
        });
        const after = (await fs.collection("battles").doc("b1").get()).data();
        assert.strictEqual(after.player1.score, 0);
        assert.strictEqual(after.player1.currentAnswerIndex, 1);
    });

    it("finalises battle outcome when both players finish", async () => {
        const fs = app.firestore();
        // Pre-fill bob already on his last question.
        await seedBattle(fs, "b1", {
            startedAt: Date.now() - 31000,
            player2: {
                userId: "bob", displayName: "Bob",
                score: 1, currentAnswerIndex: 1, lastSeenAt: 0, forfeited: false
            }
        });
        // Force-submit q1 after its deadline; q2 is now open.
        await submitBattleAnswer("alice", {
            battleId: "b1", questionIndex: 0, selectedAnswer: "B"
        }, { forceSubmit: true });
        await submitBattleAnswer("bob", {
            battleId: "b1", questionIndex: 1, selectedAnswer: "A"
        });
        await submitBattleAnswer("alice", {
            battleId: "b1", questionIndex: 1, selectedAnswer: "WRONG"
        });
        const after = (await fs.collection("battles").doc("b1").get()).data();
        assert.strictEqual(after.status, "COMPLETED");
        // alice = 1 (q1 right, q2 wrong), bob = 2 (q1 right preseed, q2 right)
        assert.strictEqual(after.outcomeForPlayer1, "LOSS");
        assert.ok(after.completedAt > 0);
    });
});

describe("forfeitBattle handler", () => {
    const { forfeitBattle } = require("../functions/handlers/battles");
    const { submitBattleAnswer } = require("../functions/handlers/battles");

    async function seedBattle(fs, battleId, overrides = {}) {
        const base = {
            battleId, testId: "t1",
            participantUserIds: ["alice", "bob"],
            player1: {
                userId: "alice", displayName: "Alice",
                score: 0, currentAnswerIndex: 0, lastSeenAt: 0, forfeited: false
            },
            player2: {
                userId: "bob", displayName: "Bob",
                score: 0, currentAnswerIndex: 0, lastSeenAt: 0, forfeited: false
            },
            questionIds: ["q1"],
            totalQuestions: 1,
            perQuestionSeconds: 30,
            status: "IN_PROGRESS",
            createdAt: 1000, startedAt: 1000, completedAt: 0,
            outcomeForPlayer1: "PENDING"
        };
        await fs.collection("battles").doc(battleId).set({ ...base, ...overrides });
    }

    it("rejects missing battleId", async () => {
        await assert.rejects(
            () => forfeitBattle("alice", {}),
            /Missing battleId/
        );
    });

    it("rejects non-participants", async () => {
        const fs = app.firestore();
        await seedBattle(fs, "b1");
        await assert.rejects(
            () => forfeitBattle("ghost", { battleId: "b1" }),
            /Not a participant/
        );
    });

    it("forfeits player1 → outcome=FORFEITED", async () => {
        const fs = app.firestore();
        await seedBattle(fs, "b1");
        await forfeitBattle("alice", { battleId: "b1" });
        const after = (await fs.collection("battles").doc("b1").get()).data();
        assert.strictEqual(after.status, "COMPLETED");
        assert.strictEqual(after.outcomeForPlayer1, "FORFEITED");
        assert.strictEqual(after.player1.forfeited, true);
        assert.strictEqual(after.player2.forfeited, false);
    });

    it("forfeits player2 → outcome=FORFEIT_OTHER (p1 wins)", async () => {
        const fs = app.firestore();
        await seedBattle(fs, "b1");
        await forfeitBattle("bob", { battleId: "b1" });
        const after = (await fs.collection("battles").doc("b1").get()).data();
        assert.strictEqual(after.outcomeForPlayer1, "FORFEIT_OTHER");
        assert.strictEqual(after.player2.forfeited, true);
    });

    it("is idempotent on already-completed battles", async () => {
        const fs = app.firestore();
        await seedBattle(fs, "b1", {
            status: "COMPLETED",
            outcomeForPlayer1: "WIN",
            completedAt: 5000
        });
        // Should not throw.
        await forfeitBattle("alice", { battleId: "b1" });
        const after = (await fs.collection("battles").doc("b1").get()).data();
        // Outcome must NOT be overwritten by the late forfeit.
        assert.strictEqual(after.outcomeForPlayer1, "WIN");
    });
});


describe("createLiveSession handler", () => {
    const { createLiveSession } = require("../functions/handlers/live_sessions");

    async function seedTestAndQuestions(fs, testId, hostId, n) {
        await fs.collection("tests").doc(testId).set({
            testId, title: "T", createdBy: hostId, totalQuestions: n
        });
        for (let i = 0; i < n; i++) {
            await fs.collection("questions").doc(`${testId}-q${i}`).set({
                questionId: `${testId}-q${i}`, testId, marks: 1
            });
        }
    }

    it("rejects callers without the CREATOR/OWNER role", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("student1").set({
            userId: "student1", role: "STUDENT", isBlocked: false
        });
        await assert.rejects(
            () => createLiveSession("student1", { testId: "t1" }),
            /Account access unavailable/
        );
    });

    it("rejects calls with missing testId", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("creator1").set({
            userId: "creator1", role: "CREATOR", isBlocked: false
        });
        await assert.rejects(
            () => createLiveSession("creator1", {}),
            /Missing testId/
        );
    });

    it("rejects when caller does not own the test", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("creator1").set({
            userId: "creator1", role: "CREATOR", isBlocked: false
        });
        await seedTestAndQuestions(fs, "t1", "someone-else", 3);
        await assert.rejects(
            () => createLiveSession("creator1", { testId: "t1" }),
            /test owner/
        );
    });

    it("rejects when test has no questions", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("creator1").set({
            userId: "creator1", role: "CREATOR", isBlocked: false
        });
        await fs.collection("tests").doc("t-empty").set({
            testId: "t-empty", title: "Empty", createdBy: "creator1"
        });
        await assert.rejects(
            () => createLiveSession("creator1", { testId: "t-empty" }),
            /no questions/
        );
    });

    it("creates a session in LOBBY with a 6-char join code", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("creator1").set({
            userId: "creator1", role: "CREATOR", isBlocked: false
        });
        await seedTestAndQuestions(fs, "t1", "creator1", 5);

        const result = await createLiveSession("creator1", {
            testId: "t1",
            hostDisplayName: "Mr Smith",
            perQuestionSeconds: 45
        });
        assert.ok(result.sessionId);
        assert.strictEqual(result.joinCode.length, 6);

        const sessSnap = await fs.collection("liveSessions")
            .doc(result.sessionId).get();
        const sess = sessSnap.data();
        assert.strictEqual(sess.status, "LOBBY");
        assert.strictEqual(sess.hostId, "creator1");
        assert.strictEqual(sess.hostDisplayName, "Mr Smith");
        assert.strictEqual(sess.perQuestionSeconds, 45);
        assert.strictEqual(sess.totalQuestions, 5);
        assert.strictEqual(sess.currentQuestionIndex, -1);
    });
});

describe("joinLiveSession handler", () => {
    const { joinLiveSession } = require("../functions/handlers/live_sessions");

    async function seedSession(fs, joinCode, status = "LOBBY") {
        const sessionId = `sess-${joinCode}`;
        await fs.collection("liveSessions").doc(sessionId).set({
            sessionId, testId: "t1", testTitle: "T",
            hostId: "creator1", hostDisplayName: "Host",
            joinCode, questionIds: ["q1"], totalQuestions: 1,
            perQuestionSeconds: 30,
            currentQuestionIndex: -1, currentQuestionStartedAt: 0, currentQuestionEndsAt: 0,
            status, participantCount: 0, createdAt: 1000, startedAt: 0, endedAt: 0
        });
        return sessionId;
    }

    it("rejects calls with missing joinCode", async () => {
        await assert.rejects(
            () => joinLiveSession("alice", {}),
            /Missing joinCode/
        );
    });

    it("rejects unknown join codes", async () => {
        await assert.rejects(
            () => joinLiveSession("alice", { joinCode: "ZZZZZZ" }),
            /No active session/
        );
    });

    it("rejects join codes whose session has ENDED", async () => {
        const fs = app.firestore();
        await seedSession(fs, "ENDED1", "ENDED");
        await assert.rejects(
            () => joinLiveSession("alice", { joinCode: "ENDED1" }),
            /No active session/
        );
    });

    it("creates a participant doc and bumps participantCount", async () => {
        const fs = app.firestore();
        const sessionId = await seedSession(fs, "ABC123");

        const result = await joinLiveSession("alice", {
            joinCode: "ABC123", displayName: "Alice"
        });
        assert.strictEqual(result.sessionId, sessionId);

        const partSnap = await fs.collection("liveSessions").doc(sessionId)
            .collection("participants").doc("alice").get();
        const part = partSnap.data();
        assert.strictEqual(part.userId, "alice");
        assert.strictEqual(part.displayName, "Alice");
        assert.strictEqual(part.left, false);
        assert.strictEqual(part.score, 0);

        const sessSnap = await fs.collection("liveSessions").doc(sessionId).get();
        assert.strictEqual(sessSnap.data().participantCount, 1);
    });

    it("re-joins gracefully (idempotent for existing participant)", async () => {
        const fs = app.firestore();
        const sessionId = await seedSession(fs, "REJOIN");
        await joinLiveSession("alice", { joinCode: "REJOIN", displayName: "Alice" });
        await joinLiveSession("alice", { joinCode: "REJOIN", displayName: "Alice" });

        const sessSnap = await fs.collection("liveSessions").doc(sessionId).get();
        // Re-join must NOT increment participantCount.
        assert.strictEqual(sessSnap.data().participantCount, 1);
    });
});

describe("startLiveSession handler", () => {
    const { startLiveSession } = require("../functions/handlers/live_sessions");

    async function seedLobby(fs, sessionId, hostId, totalQuestions = 2) {
        await fs.collection("liveSessions").doc(sessionId).set({
            sessionId, testId: "t1", testTitle: "T",
            hostId, hostDisplayName: "Host",
            joinCode: "X1", questionIds: ["q1", "q2"],
            totalQuestions, perQuestionSeconds: 30,
            currentQuestionIndex: -1,
            status: "LOBBY", participantCount: 1,
            createdAt: 1000, startedAt: 0, endedAt: 0
        });
    }

    it("rejects non-host callers", async () => {
        const fs = app.firestore();
        await seedLobby(fs, "s1", "creator1");
        await assert.rejects(
            () => startLiveSession("ghost", { sessionId: "s1" }),
            /Only the host/
        );
    });

    it("rejects calls when session has already started", async () => {
        const fs = app.firestore();
        await seedLobby(fs, "s1", "creator1");
        await fs.collection("liveSessions").doc("s1").update({ status: "IN_QUESTION" });
        await assert.rejects(
            () => startLiveSession("creator1", { sessionId: "s1" }),
            /already started/
        );
    });

    it("transitions LOBBY → IN_QUESTION and stamps deadlines", async () => {
        const fs = app.firestore();
        await seedLobby(fs, "s1", "creator1");
        const before = Date.now();
        await startLiveSession("creator1", { sessionId: "s1" });
        const after = (await fs.collection("liveSessions").doc("s1").get()).data();
        assert.strictEqual(after.status, "IN_QUESTION");
        assert.strictEqual(after.currentQuestionIndex, 0);
        assert.ok(after.currentQuestionStartedAt >= before);
        assert.strictEqual(
            after.currentQuestionEndsAt - after.currentQuestionStartedAt,
            after.perQuestionSeconds * 1000
        );
        assert.ok(after.startedAt > 0);
    });
});

describe("advanceLiveSession handler", () => {
    const { advanceLiveSession } = require("../functions/handlers/live_sessions");

    async function seedSession(fs, sessionId, hostId, status, currentIdx = 0) {
        await fs.collection("liveSessions").doc(sessionId).set({
            sessionId, testId: "t1", testTitle: "T",
            hostId, hostDisplayName: "Host",
            joinCode: "X1", questionIds: ["q1", "q2"],
            totalQuestions: 2, perQuestionSeconds: 30,
            currentQuestionIndex: currentIdx,
            currentQuestionStartedAt: 1000,
            currentQuestionEndsAt: 1000 + 30000,
            status, participantCount: 1,
            createdAt: 1000, startedAt: 1000, endedAt: 0
        });
    }

    it("rejects non-host callers", async () => {
        const fs = app.firestore();
        await seedSession(fs, "s1", "creator1", "IN_QUESTION");
        await assert.rejects(
            () => advanceLiveSession("ghost", { sessionId: "s1" }),
            /Only the host/
        );
    });

    it("transitions IN_QUESTION → IN_REVEAL", async () => {
        const fs = app.firestore();
        await seedSession(fs, "s1", "creator1", "IN_QUESTION");
        const result = await advanceLiveSession("creator1", { sessionId: "s1" });
        assert.strictEqual(result.phase, "REVEAL");
        const after = (await fs.collection("liveSessions").doc("s1").get()).data();
        assert.strictEqual(after.status, "IN_REVEAL");
    });

    it("transitions IN_REVEAL → next IN_QUESTION", async () => {
        const fs = app.firestore();
        await seedSession(fs, "s1", "creator1", "IN_REVEAL", 0);
        const result = await advanceLiveSession("creator1", { sessionId: "s1" });
        assert.strictEqual(result.phase, "QUESTION");
        assert.strictEqual(result.index, 1);
        const after = (await fs.collection("liveSessions").doc("s1").get()).data();
        assert.strictEqual(after.status, "IN_QUESTION");
        assert.strictEqual(after.currentQuestionIndex, 1);
    });

    it("transitions IN_REVEAL on last question → ENDED", async () => {
        const fs = app.firestore();
        // currentIdx = totalQuestions - 1 means no more questions.
        await seedSession(fs, "s1", "creator1", "IN_REVEAL", 1);
        const result = await advanceLiveSession("creator1", { sessionId: "s1" });
        assert.strictEqual(result.phase, "ENDED");
        const after = (await fs.collection("liveSessions").doc("s1").get()).data();
        assert.strictEqual(after.status, "ENDED");
        assert.ok(after.endedAt > 0);
    });

    it("rejects advance from LOBBY status", async () => {
        const fs = app.firestore();
        await seedSession(fs, "s1", "creator1", "LOBBY");
        await assert.rejects(
            () => advanceLiveSession("creator1", { sessionId: "s1" }),
            /Cannot advance/
        );
    });
});

describe("submitLiveAnswer handler", () => {
    const { submitLiveAnswer } = require("../functions/handlers/live_sessions");

    async function seedActiveSession(fs, sessionId, opts = {}) {
        const now = Date.now();
        await fs.collection("liveSessions").doc(sessionId).set({
            sessionId, testId: "t1",
            hostId: "creator1",
            joinCode: "X", questionIds: ["q1", "q2"],
            totalQuestions: 2, perQuestionSeconds: 30,
            currentQuestionIndex: opts.currentQuestionIndex ?? 0,
            currentQuestionStartedAt: now - 1000,
            currentQuestionEndsAt: opts.currentQuestionEndsAt ?? now + 30000,
            status: opts.status ?? "IN_QUESTION",
            participantCount: 1,
            createdAt: now, startedAt: now, endedAt: 0
        });
        await fs.collection("liveSessions").doc(sessionId)
            .collection("participants").doc("alice").set({
                userId: "alice", displayName: "Alice", joinedAt: now,
                score: 0, correctCount: 0, answeredQuestions: 0,
                lastSeenAt: 0, left: false
            });
        await fs.collection("questions").doc("q1").set({
            questionId: "q1", testId: "t1", marks: 2
        });
        await fs.collection("questionsPrivate").doc("q1").set({
            questionId: "q1", correctAnswer: "B"
        });
        await fs.collection("questions").doc("q2").set({
            questionId: "q2", testId: "t1", marks: 2
        });
        await fs.collection("questionsPrivate").doc("q2").set({
            questionId: "q2", correctAnswer: "A"
        });
    }

    it("rejects calls with missing args", async () => {
        await assert.rejects(
            () => submitLiveAnswer("alice", { sessionId: "s1" }),
            /Missing sessionId or questionIndex/
        );
    });

    it("rejects when session is not IN_QUESTION", async () => {
        const fs = app.firestore();
        await seedActiveSession(fs, "s1", { status: "IN_REVEAL" });
        await assert.rejects(
            () => submitLiveAnswer("alice", {
                sessionId: "s1", questionIndex: 0, selectedAnswer: "B"
            }),
            /Not accepting answers/
        );
    });

    it("rejects stale question index", async () => {
        const fs = app.firestore();
        await seedActiveSession(fs, "s1", { currentQuestionIndex: 1 });
        await assert.rejects(
            () => submitLiveAnswer("alice", {
                sessionId: "s1", questionIndex: 0, selectedAnswer: "B"
            }),
            /Stale question/
        );
    });

    it("rejects late answers past currentQuestionEndsAt", async () => {
        const fs = app.firestore();
        await seedActiveSession(fs, "s1", {
            currentQuestionEndsAt: Date.now() - 5000
        });
        await assert.rejects(
            () => submitLiveAnswer("alice", {
                sessionId: "s1", questionIndex: 0, selectedAnswer: "B"
            }),
            /Time's up/
        );
    });

    it("rejects non-participants", async () => {
        const fs = app.firestore();
        await seedActiveSession(fs, "s1");
        await assert.rejects(
            () => submitLiveAnswer("ghost", {
                sessionId: "s1", questionIndex: 0, selectedAnswer: "B"
            }),
            /Not a participant/
        );
    });

    it("scores correct answer (+marks) and bumps counters", async () => {
        const fs = app.firestore();
        await seedActiveSession(fs, "s1");
        await submitLiveAnswer("alice", {
            sessionId: "s1", questionIndex: 0, selectedAnswer: "B"
        });
        const part = (await fs.collection("liveSessions").doc("s1")
            .collection("participants").doc("alice").get()).data();
        assert.strictEqual(part.score, 2);
        assert.strictEqual(part.correctCount, 1);
        assert.strictEqual(part.answeredQuestions, 1);
    });

    it("scores wrong answer with zero (no negative marking)", async () => {
        const fs = app.firestore();
        await seedActiveSession(fs, "s1");
        await submitLiveAnswer("alice", {
            sessionId: "s1", questionIndex: 0, selectedAnswer: "Z"
        });
        const part = (await fs.collection("liveSessions").doc("s1")
            .collection("participants").doc("alice").get()).data();
        assert.strictEqual(part.score, 0);
        assert.strictEqual(part.correctCount, 0);
        assert.strictEqual(part.answeredQuestions, 1);
    });

    it("is idempotent on duplicate submit for the same index", async () => {
        const fs = app.firestore();
        await seedActiveSession(fs, "s1");
        await submitLiveAnswer("alice", {
            sessionId: "s1", questionIndex: 0, selectedAnswer: "B"
        });
        // Second call same index — should be a silent no-op (return without updates).
        await submitLiveAnswer("alice", {
            sessionId: "s1", questionIndex: 0, selectedAnswer: "Z"
        });
        const part = (await fs.collection("liveSessions").doc("s1")
            .collection("participants").doc("alice").get()).data();
        // Still 2 from the first call; not overwritten by the second.
        assert.strictEqual(part.score, 2);
        assert.strictEqual(part.answeredQuestions, 1);
    });
});

describe("endLiveSession handler", () => {
    const { endLiveSession } = require("../functions/handlers/live_sessions");

    async function seedSession(fs, sessionId, hostId, status) {
        await fs.collection("liveSessions").doc(sessionId).set({
            sessionId, testId: "t1", hostId,
            joinCode: "X", questionIds: ["q1"], totalQuestions: 1,
            perQuestionSeconds: 30, currentQuestionIndex: 0,
            currentQuestionStartedAt: 1000, currentQuestionEndsAt: 31000,
            status, participantCount: 0, createdAt: 1000, startedAt: 1000, endedAt: 0
        });
    }

    it("rejects non-host callers", async () => {
        const fs = app.firestore();
        await seedSession(fs, "s1", "creator1", "IN_QUESTION");
        await assert.rejects(
            () => endLiveSession("ghost", { sessionId: "s1" }),
            /Only the host/
        );
    });

    it("transitions to ENDED with endedAt stamped", async () => {
        const fs = app.firestore();
        await seedSession(fs, "s1", "creator1", "IN_QUESTION");
        await endLiveSession("creator1", { sessionId: "s1" });
        const after = (await fs.collection("liveSessions").doc("s1").get()).data();
        assert.strictEqual(after.status, "ENDED");
        assert.ok(after.endedAt > 0);
    });

    it("is idempotent on already-ENDED session", async () => {
        const fs = app.firestore();
        await seedSession(fs, "s1", "creator1", "ENDED");
        // Should not throw.
        await endLiveSession("creator1", { sessionId: "s1" });
    });

    it("is idempotent on a missing sessionId (treats as already-cleaned)", async () => {
        const result = await endLiveSession("creator1", { sessionId: "ghost" });
        assert.strictEqual(result.ok, true);
    });
});

describe("findActiveLiveSession handler", () => {
    const { findActiveLiveSession } = require("../functions/handlers/live_sessions");

    async function seedSessionWithParticipant(fs, sessionId, status, participantUserId, participantOpts = {}) {
        await fs.collection("liveSessions").doc(sessionId).set({
            sessionId, testId: "t1", testTitle: `Title ${sessionId}`,
            hostId: "creator1", joinCode: sessionId.toUpperCase(),
            questionIds: ["q1"], totalQuestions: 1, perQuestionSeconds: 30,
            currentQuestionIndex: 0, currentQuestionStartedAt: 1000,
            currentQuestionEndsAt: 31000,
            status, participantCount: 1, createdAt: 1000, startedAt: 1000,
            endedAt: status === "ENDED" ? 5000 : 0
        });
        await fs.collection("liveSessions").doc(sessionId)
            .collection("participants").doc(participantUserId).set({
                userId: participantUserId, displayName: "P", joinedAt: participantOpts.joinedAt ?? 1000,
                score: 0, correctCount: 0, answeredQuestions: 0,
                lastSeenAt: 0, left: participantOpts.left ?? false
            });
    }

    it("returns null when user has no active participation", async () => {
        const result = await findActiveLiveSession("alice");
        assert.strictEqual(result.session, null);
    });

    it("returns the session when user is an active participant", async () => {
        const fs = app.firestore();
        await seedSessionWithParticipant(fs, "s1", "IN_QUESTION", "alice");
        const result = await findActiveLiveSession("alice");
        assert.ok(result.session);
        assert.strictEqual(result.session.sessionId, "s1");
        assert.strictEqual(result.session.testTitle, "Title s1");
    });

    it("ignores participant rows where left=true", async () => {
        const fs = app.firestore();
        await seedSessionWithParticipant(fs, "s1", "IN_QUESTION", "alice", { left: true });
        const result = await findActiveLiveSession("alice");
        assert.strictEqual(result.session, null);
    });

    it("skips ENDED sessions even when participant exists", async () => {
        const fs = app.firestore();
        await seedSessionWithParticipant(fs, "ended-1", "ENDED", "alice");
        const result = await findActiveLiveSession("alice");
        assert.strictEqual(result.session, null);
    });

    it("returns the most-recent session when user is in multiple", async () => {
        const fs = app.firestore();
        await seedSessionWithParticipant(fs, "old", "IN_QUESTION", "alice", { joinedAt: 1000 });
        await seedSessionWithParticipant(fs, "new", "IN_QUESTION", "alice", { joinedAt: 5000 });
        const result = await findActiveLiveSession("alice");
        assert.strictEqual(result.session.sessionId, "new");
    });
});


describe("logoutOtherDevices handler", () => {
    const { logoutOtherDevices } = require("../functions/handlers/users");

    it("rejects calls with missing sessionId", async () => {
        await assert.rejects(
            () => logoutOtherDevices("alice", {}),
            /Missing current sessionId/
        );
    });

    it("collapses activeSessions to just the surviving sessionId", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("alice").set({
            userId: "alice", role: "STUDENT", isBlocked: false,
            activeSessions: ["sess-A", "sess-B", "sess-C"]
        });
        const result = await logoutOtherDevices("alice", { sessionId: "sess-B" });
        assert.strictEqual(result.success, true);

        const after = (await fs.collection("users").doc("alice").get()).data();
        assert.deepStrictEqual(after.activeSessions, ["sess-B"]);
    });
});

describe("account bootstrap transaction", () => {
    it("uses the emulator transaction under concurrent first logins and denies later blocked sessions", async () => {
        const { accountService } = require("../functions/handlers/auth");
        const service = accountService({ lookup: async uid => ({ uid, disabled: false, providerData: [{ providerId: "phone" }] }) });
        const context = { auth: { uid: "member", token: { auth_time: 100, firebase: { sign_in_provider: "phone" } } } };
        const responses = await Promise.all([service.bootstrapUser({}, context), service.bootstrapUser({}, context)]);
        responses.forEach(result => assert.deepStrictEqual(result, { role: "STUDENT", status: "ACTIVE" }));
        const ref = app.firestore().doc("users/member");
        const saved = (await ref.get()).data();
        assert.equal(saved.isBlocked, false);
        assert.ok(saved.createdAt.toMillis() > 0);
        await ref.update({ isBlocked: true, role: "OWNER" });
        await assert.rejects(service.bootstrapUser({}, context), e => e.details.reason === "BLOCKED");
        assert.equal((await ref.get()).data().role, "OWNER");
    });
});

describe("registerSession handler", () => {
    const { registerSession } = require("../functions/handlers/users");

    it("rejects calls with missing sessionId", async () => {
        await assert.rejects(
            () => registerSession("alice", {}),
            /Missing sessionId/
        );
    });

    it("cannot create a partial profile via session registration", async () => {
        await assert.rejects(() => registerSession("alice", { sessionId: "sess-1" }), /Account access unavailable/);
        assert.equal((await app.firestore().collection("users").doc("alice").get()).exists, false);
    });

    it("appends a new sessionId to the existing list", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("alice").set({
            userId: "alice", role: "STUDENT", isBlocked: false, activeSessions: ["a", "b"]
        });
        await registerSession("alice", { sessionId: "c" });
        const after = (await fs.collection("users").doc("alice").get()).data();
        assert.deepStrictEqual(after.activeSessions, ["a", "b", "c"]);
    });

    it("is idempotent on already-registered sessionId", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("alice").set({
            userId: "alice", role: "STUDENT", isBlocked: false, activeSessions: ["a", "b"]
        });
        await registerSession("alice", { sessionId: "b" });
        const after = (await fs.collection("users").doc("alice").get()).data();
        assert.deepStrictEqual(after.activeSessions, ["a", "b"]);
    });

    it("drops the oldest session when MAX_SESSIONS=3 is exceeded", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("alice").set({
            userId: "alice", role: "STUDENT", isBlocked: false, activeSessions: ["a", "b", "c"]
        });
        await registerSession("alice", { sessionId: "d" });
        const after = (await fs.collection("users").doc("alice").get()).data();
        // Oldest "a" dropped; new "d" appended at the end.
        assert.deepStrictEqual(after.activeSessions, ["b", "c", "d"]);
    });
});

describe("checkAndUpdateStreak handler", () => {
    const { checkAndUpdateStreak } = require("../functions/handlers/gamification");
    const MS_PER_DAY = 24 * 60 * 60 * 1000;

    it("creates a fresh gamification doc on first login", async () => {
        const fs = app.firestore();
        const result = await checkAndUpdateStreak("alice", {});
        assert.strictEqual(result.currentStreak, 1);
        assert.strictEqual(result.maxStreak, 1);
        assert.strictEqual(result.totalCoins, 10); // DAILY_REWARD

        const persisted = (await fs.collection("gamification").doc("alice").get()).data();
        assert.strictEqual(persisted.currentStreak, 1);
        assert.strictEqual(persisted.totalCoins, 10);
    });

    it("does not double-award on the same UTC day", async () => {
        const fs = app.firestore();
        const earlierToday = Date.now() - 1000;
        await fs.collection("gamification").doc("alice").set({
            userId: "alice",
            currentStreak: 5,
            maxStreak: 5,
            totalCoins: 100,
            lastLoginTimestamp: earlierToday,
            badges: []
        });
        const result = await checkAndUpdateStreak("alice", {});
        assert.strictEqual(result.currentStreak, 5);
        assert.strictEqual(result.totalCoins, 100, "Coins must not be re-awarded same day");
    });

    it("increments streak when last login was exactly 1 day ago", async () => {
        const fs = app.firestore();
        const yesterday = Date.now() - MS_PER_DAY;
        await fs.collection("gamification").doc("alice").set({
            userId: "alice",
            currentStreak: 7,
            maxStreak: 10,
            totalCoins: 50,
            lastLoginTimestamp: yesterday,
            badges: []
        });
        const result = await checkAndUpdateStreak("alice", {});
        assert.strictEqual(result.currentStreak, 8);
        assert.strictEqual(result.maxStreak, 10, "maxStreak unchanged when current < max");
        assert.strictEqual(result.totalCoins, 60); // +DAILY_REWARD
    });

    it("bumps maxStreak when current overtakes it", async () => {
        const fs = app.firestore();
        const yesterday = Date.now() - MS_PER_DAY;
        await fs.collection("gamification").doc("alice").set({
            userId: "alice",
            currentStreak: 9,
            maxStreak: 9,
            totalCoins: 0,
            lastLoginTimestamp: yesterday,
            badges: []
        });
        const result = await checkAndUpdateStreak("alice", {});
        assert.strictEqual(result.currentStreak, 10);
        assert.strictEqual(result.maxStreak, 10);
    });

    it("resets streak to 1 when more than 1 day has passed", async () => {
        const fs = app.firestore();
        const threeDaysAgo = Date.now() - (3 * MS_PER_DAY);
        await fs.collection("gamification").doc("alice").set({
            userId: "alice",
            currentStreak: 12,
            maxStreak: 20,
            totalCoins: 100,
            lastLoginTimestamp: threeDaysAgo,
            badges: []
        });
        const result = await checkAndUpdateStreak("alice", {});
        assert.strictEqual(result.currentStreak, 1);
        assert.strictEqual(result.maxStreak, 20, "broken streak preserves maxStreak");
        assert.strictEqual(result.totalCoins, 110); // +DAILY_REWARD even on reset
    });
});


describe("sendTopicNotification handler", () => {
    const { sendTopicNotification } = require("../functions/handlers/notifications");

    it("rejects callers without OWNER role", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("alice").set({
            userId: "alice", role: "STUDENT", isBlocked: false
        });
        await assert.rejects(
            () => sendTopicNotification("alice", {
                title: "Hello", message: "World", topic: "all"
            }),
            /Account access unavailable/
        );
    });

    it("rejects calls with missing fields", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("admin").set({
            userId: "admin", role: "OWNER", isBlocked: false
        });
        await assert.rejects(
            () => sendTopicNotification("admin", { title: "Hi" }),
            /Missing title, message, or topic/
        );
    });

    it("rejects oversized title", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("admin").set({
            userId: "admin", role: "OWNER", isBlocked: false
        });
        await assert.rejects(
            () => sendTopicNotification("admin", {
                title: "x".repeat(201),
                message: "ok",
                topic: "all"
            }),
            /too long/
        );
    });

    it("rejects oversized message", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("admin").set({
            userId: "admin", role: "OWNER", isBlocked: false
        });
        await assert.rejects(
            () => sendTopicNotification("admin", {
                title: "Hi",
                message: "x".repeat(1501),
                topic: "all"
            }),
            /too long/
        );
    });

    it("rejects topic with invalid characters", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("admin").set({
            userId: "admin", role: "OWNER", isBlocked: false
        });
        await assert.rejects(
            () => sendTopicNotification("admin", {
                title: "Hi", message: "ok", topic: "bad topic with spaces!"
            }),
            /Invalid topic/
        );
    });

    // Note: we deliberately don't test the success path here because
    // admin.messaging().send() hits FCM, which has no emulator and would
    // either fail noisily or send a real notification. Validation
    // coverage above is the safe boundary; the actual FCM send is one
    // line of code calling a Google SDK we trust.
});

describe("getAdminAnalytics handler", () => {
    const { getAdminAnalytics } = require("../functions/handlers/analytics");

    it("rejects callers without OWNER role", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("creator1").set({
            userId: "creator1", role: "CREATOR", isBlocked: false
        });
        await assert.rejects(
            () => getAdminAnalytics("creator1", {}),
            /Account access unavailable/
        );
    });

    it("aggregates DAU, revenue, and attempts", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("admin").set({
            userId: "admin", role: "OWNER", isBlocked: false, activeSessions: ["s1"]
        });
        // 1 active student (non-empty activeSessions), 1 inactive student.
        await fs.collection("users").doc("active1").set({
            userId: "active1", role: "STUDENT", isBlocked: false, activeSessions: ["s1"]
        });
        await fs.collection("users").doc("inactive1").set({
            userId: "inactive1", role: "STUDENT", isBlocked: false, activeSessions: []
        });
        // 2 successful payments.
        await fs.collection("payments").doc("p1").set({
            paymentId: "p1", status: "SUCCESS", amount: 499
        });
        await fs.collection("payments").doc("p2").set({
            paymentId: "p2", status: "SUCCESS", amount: 999
        });
        // 1 failed payment must NOT count.
        await fs.collection("payments").doc("p3").set({
            paymentId: "p3", status: "FAILED", amount: 100
        });
        // 3 attempts.
        await fs.collection("testAttempts").doc("a1").set({ attemptId: "a1" });
        await fs.collection("testAttempts").doc("a2").set({ attemptId: "a2" });
        await fs.collection("testAttempts").doc("a3").set({ attemptId: "a3" });

        const result = await getAdminAnalytics("admin", {});
        assert.strictEqual(result.success, true);
        // active1 + admin both count as DAU.
        assert.strictEqual(result.data.dailyActiveUsers, 2);
        assert.strictEqual(result.data.totalRevenue, 499 + 999);
        assert.strictEqual(result.data.totalTestAttempts, 3);
    });
});

describe("getCreatorAnalytics handler", () => {
    const { getCreatorAnalytics } = require("../functions/handlers/analytics");

    it("rejects callers without CREATOR/OWNER role", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("student1").set({
            userId: "student1", role: "STUDENT", isBlocked: false
        });
        await assert.rejects(
            () => getCreatorAnalytics("student1", {}),
            /Account access unavailable/
        );
    });

    it("returns zero counts when creator owns nothing", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("creator1").set({
            userId: "creator1", role: "CREATOR", isBlocked: false
        });
        const result = await getCreatorAnalytics("creator1", {});
        // The handler returns the data object directly (not wrapped in success).
        assert.ok(result);
        assert.strictEqual(result.totalBatches, 0);
        assert.strictEqual(result.totalTests, 0);
        assert.strictEqual(result.totalAttempts, 0);
        assert.strictEqual(result.totalRevenue, 0);
    });

    it("aggregates owned batches/tests, attempts, and revenue", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("creator1").set({
            userId: "creator1", role: "CREATOR", isBlocked: false
        });
        // 2 batches owned by creator1.
        await fs.collection("batches").doc("b1").set({
            batchId: "b1", title: "B1", createdBy: "creator1"
        });
        await fs.collection("batches").doc("b2").set({
            batchId: "b2", title: "B2", createdBy: "creator1"
        });
        // 1 batch owned by someone else (must not count).
        await fs.collection("batches").doc("b-other").set({
            batchId: "b-other", title: "Other", createdBy: "someone-else"
        });
        // 2 tests owned by creator1, with attempt counts.
        await fs.collection("tests").doc("t1").set({
            testId: "t1", title: "T1", createdBy: "creator1",
            attemptCount: 30, isPaid: true, price: 99
        });
        await fs.collection("tests").doc("t2").set({
            testId: "t2", title: "T2", createdBy: "creator1",
            attemptCount: 10, isPaid: false, price: 0
        });
        // Payments — only the SUCCESS ones referencing owned items count.
        await fs.collection("payments").doc("p1").set({
            paymentId: "p1", status: "SUCCESS",
            itemId: "batch_b1", amount: 1500, createdAt: Date.now()
        });
        await fs.collection("payments").doc("p2").set({
            paymentId: "p2", status: "SUCCESS",
            itemId: "test_t1", amount: 99, createdAt: Date.now()
        });
        await fs.collection("payments").doc("p3").set({
            paymentId: "p3", status: "FAILED",
            itemId: "batch_b1", amount: 100, createdAt: Date.now()
        });

        const result = await getCreatorAnalytics("creator1", {});
        assert.strictEqual(result.totalBatches, 2);
        assert.strictEqual(result.totalTests, 2);
        assert.strictEqual(result.totalAttempts, 40);
        assert.strictEqual(result.totalRevenue, 1500 + 99);
        // topTests sorted descending by attemptCount.
        assert.strictEqual(result.topTests[0].testId, "t1");
        assert.strictEqual(result.topTests[0].attemptCount, 30);
        assert.strictEqual(result.topTests[1].testId, "t2");
    });
});


describe("createRazorpayOrder handler", () => {
    const {
        installRazorpayMock,
        setRazorpayTestConfig
    } = require("./test_helpers/razorpay_mock");
    let mockRef;

    before(() => {
        // Razorpay creds + mock module must be installed BEFORE the
        // payments handler is required for the first time. The mock
        // helper deletes the cached payments module entry too.
        setRazorpayTestConfig();
        mockRef = installRazorpayMock();
    });

    function loadHandler() {
        return require("../functions/handlers/payments").createRazorpayOrder;
    }

    it("rejects negative amount", async () => {
        const createRazorpayOrder = loadHandler();
        await assert.rejects(
            () => createRazorpayOrder("alice", { amount: -10, itemId: "batch_b1" }),
            /Amount must be a non-negative number/
        );
    });

    it("rejects missing itemId", async () => {
        const createRazorpayOrder = loadHandler();
        await assert.rejects(
            () => createRazorpayOrder("alice", { amount: 100 }),
            /Missing itemId/
        );
    });

    it("rejects malformed itemId without batch_/test_ prefix", async () => {
        const createRazorpayOrder = loadHandler();
        await assert.rejects(
            () => createRazorpayOrder("alice", { amount: 100, itemId: "garbage123" }),
            /batch_ or test_/
        );
    });

    it("rejects when item does not exist", async () => {
        const createRazorpayOrder = loadHandler();
        await assert.rejects(
            () => createRazorpayOrder("alice", { amount: 100, itemId: "batch_ghost" }),
            /Item not found/
        );
    });

    it("rejects amount mismatch with server-computed price", async () => {
        const fs = app.firestore();
        await fs.collection("batches").doc("b1").set({
            batchId: "b1", title: "B", price: 500, isPaid: true
        });
        const createRazorpayOrder = loadHandler();
        // Client says 200, server computes 500 → mismatch.
        await assert.rejects(
            () => createRazorpayOrder("alice", { amount: 200, itemId: "batch_b1" }),
            /Amount mismatch/
        );
    });

    it("rejects amounts that go to zero after discounts", async () => {
        const fs = app.firestore();
        await fs.collection("batches").doc("b1").set({
            batchId: "b1", title: "B", price: 100, isPaid: true
        });
        await fs.collection("coupons").doc("c1").set({
            couponId: "c1", code: "FREE100", isActive: true,
            discountType: "FLAT", discountValue: 100,
            usageLimit: 0, usedCount: 0, minAmount: 0
        });
        const createRazorpayOrder = loadHandler();
        await assert.rejects(
            () => createRazorpayOrder("alice", {
                amount: 0, itemId: "batch_b1", couponCode: "FREE100"
            }),
            /free-enrollment flow/
        );
    });

    it("creates a Razorpay order on the happy path", async () => {
        const fs = app.firestore();
        await fs.collection("batches").doc("b1").set({
            batchId: "b1", title: "B", price: 499, isPaid: true
        });
        const createRazorpayOrder = loadHandler();
        const result = await createRazorpayOrder("alice", {
            amount: 499, itemId: "batch_b1"
        });
        // Mock generates an id starting with "order_mock_".
        assert.ok(result.orderId.startsWith("order_mock_"),
            `Got orderId=${result.orderId}`);
        assert.strictEqual(result.finalPrice, 499);

        // Confirm the mock SDK saw amount in paise + the right notes.
        const inst = mockRef.getLastInstance();
        const created = inst.orders.created[inst.orders.created.length - 1];
        assert.strictEqual(created.amount, 49900);
        assert.strictEqual(created.currency, "INR");
        assert.strictEqual(created.notes.userId, "alice");
        assert.strictEqual(created.notes.itemId, "batch_b1");
    });
});

describe("verifyPayment handler", () => {
    const {
        installRazorpayMock,
        setRazorpayTestConfig
    } = require("./test_helpers/razorpay_mock");
    let mockRef;

    before(() => {
        setRazorpayTestConfig();
        mockRef = installRazorpayMock();
    });

    function loadHandler() {
        return require("../functions/handlers/payments").verifyPayment;
    }

    it("rejects calls with missing fields", async () => {
        const verifyPayment = loadHandler();
        await assert.rejects(
            () => verifyPayment("alice", { orderId: "o1" }),
            /Missing required fields/
        );
    });

    it("rejects bad HMAC signature", async () => {
        const verifyPayment = loadHandler();
        await assert.rejects(
            () => verifyPayment("alice", {
                orderId: "o1", paymentId: "p1",
                signature: "fakeSig", itemId: "batch_b1"
            }),
            /Payment verification failed/
        );
    });

    it("fulfills a captured order exactly once under concurrent confirmations", async () => {
        const fs = app.firestore();
        const { finalizeCapture } = require("../functions/handlers/payments");
        await fs.doc("batches/b1").set({ createdBy: "creator" });
        await fs.doc("payments/o1").set({ razorpayOrderId: "o1", paymentId: "o1", userId: "alice",
            itemId: "batch_b1", status: "PENDING", amount: 99, coinsUsed: 2 });
        const capture = { order_id: "o1", id: "p1", amount: 9900, currency: "INR", status: "captured" };
        const caller = { userId: "alice", itemId: "batch_b1" };
        await assert.rejects(finalizeCapture(capture, { ...caller, userId: "bob" }), /mismatch/);
        await assert.rejects(finalizeCapture({ ...capture, amount: 100 }), /mismatch/);
        await Promise.all([finalizeCapture(capture), finalizeCapture(capture, caller)]);
        assert.ok((await fs.doc("enrollments/alice_b1").get()).exists);
        assert.strictEqual((await fs.collection("earningsLedger").where("paymentId", "==", "o1").get()).size, 1);
        assert.match((await finalizeCapture(capture, caller)).message, /already processed/i);
    });

    it("does not fulfill when the item has been removed", async () => {
        const fs = app.firestore();
        await fs.doc("payments/o2").set({ razorpayOrderId: "o2", userId: "alice",
            itemId: "batch_ghost", amount: 1, status: "PENDING" });
        const { finalizeCapture } = require("../functions/handlers/payments");
        await assert.rejects(finalizeCapture({ order_id: "o2", id: "p2", amount: 100,
            status: "captured", currency: "INR" }), /Purchased item not found/);
    });
});

describe("processRefund handler", () => {
    const {
        installRazorpayMock,
        setRazorpayTestConfig
    } = require("./test_helpers/razorpay_mock");
    let mockRef;

    before(() => {
        setRazorpayTestConfig();
        mockRef = installRazorpayMock();
    });

    function loadHandler() {
        return require("../functions/handlers/payments").processRefund;
    }

    it("rejects non-OWNER callers", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("creator1").set({
            userId: "creator1", role: "CREATOR", isBlocked: false
        });
        const processRefund = loadHandler();
        await assert.rejects(
            () => processRefund("creator1", { refundRequestId: "r1", action: "APPROVE" }),
            /Account access unavailable/
        );
    });

    it("rejects calls with missing args", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("admin").set({ userId: "admin", role: "OWNER", isBlocked: false });
        const processRefund = loadHandler();
        await assert.rejects(
            () => processRefund("admin", {}),
            /Missing or invalid refundRequestId/
        );
    });

    it("rejects when refund request does not exist", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("admin").set({ userId: "admin", role: "OWNER", isBlocked: false });
        const processRefund = loadHandler();
        await assert.rejects(
            () => processRefund("admin", { refundRequestId: "ghost", action: "APPROVE" }),
            /Refund request not found/
        );
    });

    it("rejects refund requests already processed (not PENDING)", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("admin").set({ userId: "admin", role: "OWNER", isBlocked: false });
        await fs.collection("refundRequests").doc("r1").set({
            refundRequestId: "r1", status: "APPROVED",
            paymentId: "p1", userId: "alice", itemId: "batch_b1"
        });
        const processRefund = loadHandler();
        await assert.rejects(
            () => processRefund("admin", { refundRequestId: "r1", action: "APPROVE" }),
            /no longer pending/
        );
    });

    it("REJECT path marks request REJECTED + writes notification", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("admin").set({ userId: "admin", role: "OWNER", isBlocked: false });
        await fs.collection("refundRequests").doc("r1").set({
            refundRequestId: "r1", status: "PENDING",
            paymentId: "p1", userId: "alice", itemId: "batch_b1"
        });
        const processRefund = loadHandler();
        await processRefund("admin", { refundRequestId: "r1", action: "REJECT" });

        const after = (await fs.collection("refundRequests").doc("r1").get()).data();
        assert.strictEqual(after.status, "REJECTED");

        const notifs = await fs.collection("userNotifications")
            .where("userId", "==", "alice").get();
        assert.ok(notifs.size >= 1, "expected a rejection notification");
    });

    it("APPROVE path calls Razorpay refund + marks request APPROVED", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("admin").set({ userId: "admin", role: "OWNER", isBlocked: false });
        await fs.collection("payments").doc("p1").set({
            paymentId: "p1", userId: "alice", amount: 499,
            razorpayPaymentId: "pay_real_id", status: "SUCCESS"
        });
        await fs.collection("refundRequests").doc("r1").set({
            refundRequestId: "r1", status: "PENDING",
            paymentId: "p1", userId: "alice", itemId: "batch_b1"
        });
        const processRefund = loadHandler();
        await processRefund("admin", { refundRequestId: "r1", action: "APPROVE" });

        const after = (await fs.collection("refundRequests").doc("r1").get()).data();
        assert.strictEqual(after.status, "APPROVED");

        // Mock should have logged the refund call.
        const inst = mockRef.getLastInstance();
        assert.ok(inst.payments.refunds.length >= 1, "expected a refund call to Razorpay");
        const last = inst.payments.refunds[inst.payments.refunds.length - 1];
        assert.strictEqual(last.paymentId, "pay_real_id");
        assert.strictEqual(last.opts.amount, 49900); // paise
    });
});

describe("processPayoutApproval handler", () => {
    const { processPayoutApproval } = require("../functions/handlers/payouts");

    it("rejects non-OWNER callers", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("creator1").set({
            userId: "creator1", role: "CREATOR", isBlocked: false
        });
        await assert.rejects(
            () => processPayoutApproval("creator1", {
                requestId: "r1", decision: "APPROVED"
            }),
            /Account access unavailable/
        );
    });

    it("rejects malformed decision values", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("admin").set({ userId: "admin", role: "OWNER", isBlocked: false });
        await assert.rejects(
            () => processPayoutApproval("admin", {
                requestId: "r1", decision: "MAYBE"
            }),
            /APPROVED or REJECTED/
        );
    });

    it("rejects missing requestId", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("admin").set({ userId: "admin", role: "OWNER", isBlocked: false });
        await assert.rejects(
            () => processPayoutApproval("admin", { decision: "APPROVED" }),
            /Missing or invalid requestId/
        );
    });

    it("rejects when request is already processed", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("admin").set({ userId: "admin", role: "OWNER", isBlocked: false });
        await fs.collection("payoutRequests").doc("p1").set({
            requestId: "p1", creatorId: "creator1",
            amount: 500, status: "APPROVED"
        });
        await assert.rejects(
            () => processPayoutApproval("admin", {
                requestId: "p1", decision: "APPROVED"
            }),
            /already APPROVED/
        );
    });

    it("REJECTED path marks the request REJECTED + leaves earnings untouched", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("admin").set({ userId: "admin", role: "OWNER", isBlocked: false });
        await fs.collection("payoutRequests").doc("p1").set({
            requestId: "p1", creatorId: "creator1", amount: 500, status: "PENDING"
        });
        await fs.collection("earningsLedger").doc("e1").set({
            ledgerId: "e1", creatorId: "creator1",
            creatorShare: 800, status: "EARNED", createdAt: 1000
        });

        const result = await processPayoutApproval("admin", {
            requestId: "p1", decision: "REJECTED"
        });
        assert.strictEqual(result.decision, "REJECTED");

        const after = (await fs.collection("payoutRequests").doc("p1").get()).data();
        assert.strictEqual(after.status, "REJECTED");

        const ledger = (await fs.collection("earningsLedger").doc("e1").get()).data();
        assert.strictEqual(ledger.status, "EARNED",
            "REJECTED payout must not touch the ledger");
    });

    it("APPROVED path rejects when total earned is below request amount", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("admin").set({ userId: "admin", role: "OWNER", isBlocked: false });
        await fs.collection("payoutRequests").doc("p1").set({
            requestId: "p1", creatorId: "creator1", amount: 1000, status: "PENDING"
        });
        await fs.collection("earningsLedger").doc("e1").set({
            ledgerId: "e1", creatorId: "creator1",
            creatorShare: 200, status: "EARNED", createdAt: 1000
        });

        await assert.rejects(
            () => processPayoutApproval("admin", {
                requestId: "p1", decision: "APPROVED"
            }),
            /cannot pay out/
        );
    });
});

describe("handleRazorpayWebhook handler", () => {
    const {
        installRazorpayMock,
        setRazorpayTestConfig
    } = require("./test_helpers/razorpay_mock");
    before(() => {
        setRazorpayTestConfig();
        installRazorpayMock();
    });

    function loadHandler() {
        return require("../functions/handlers/payments").handleRazorpayWebhook;
    }

    function fakeRes() {
        const r = {
            statusCode: 200,
            body: null,
            status(c) { this.statusCode = c; return this; },
            send(b) { this.body = b; return this; }
        };
        return r;
    }

    function signedBody(secret, body) {
        const crypto = require("crypto");
        return crypto.createHmac("sha256", secret).update(body).digest("hex");
    }

    it("returns 400 on missing signature header", async () => {
        const handle = loadHandler();
        const req = {
            headers: {}, // no signature
            rawBody: Buffer.from(JSON.stringify({ event: "x" })),
            body: { event: "x" }
        };
        const res = fakeRes();
        await handle(req, res);
        assert.strictEqual(res.statusCode, 400);
        assert.match(res.body, /Missing signature/);
    });

    it("returns 400 on bad signature", async () => {
        const handle = loadHandler();
        const req = {
            headers: { "x-razorpay-signature": "totally-fake" },
            rawBody: Buffer.from(JSON.stringify({ event: "x" })),
            body: { event: "x" }
        };
        const res = fakeRes();
        await handle(req, res);
        assert.strictEqual(res.statusCode, 400);
        assert.match(res.body, /Invalid signature/);
    });

    it("payment.captured marks pending payment SUCCESS (idempotent)", async () => {
        const fs = app.firestore();
        await fs.doc("batches/b99").set({ createdBy: "creator" });
        await fs.collection("payments").doc("our-id").set({
            userId: "alice", itemId: "batch_b99", amount: 20,
            paymentId: "our-id",
            razorpayOrderId: "rzp_order_99",
            status: "PENDING"
        });

        const bodyObj = {
            event: "payment.captured",
            payload: {
                payment: {
                    entity: {
                        id: "rzp_pay_99",
                        order_id: "rzp_order_99", currency: "INR", status: "captured", amount: 2000
                    }
                }
            }
        };
        const rawBody = Buffer.from(JSON.stringify(bodyObj));
        const sig = signedBody("rzp_test_mock_webhook", rawBody);

        const handle = loadHandler();
        const req = {
            headers: { "x-razorpay-signature": sig },
            rawBody,
            body: bodyObj
        };
        const res = fakeRes();
        await handle(req, res);
        assert.strictEqual(res.statusCode, 200);

        const after = (await fs.collection("payments").doc("our-id").get()).data();
        assert.strictEqual(after.status, "SUCCESS");
        assert.strictEqual(after.razorpayPaymentId, "rzp_pay_99");

        // Replay should be a no-op (status already SUCCESS).
        const res2 = fakeRes();
        await handle(req, res2);
        assert.strictEqual(res2.statusCode, 200);
    });
});

describe("getAgoraToken handler", () => {
    const { getAgoraToken } = require("../functions/handlers/agora");

    before(() => {
        process.env.AGORA_APP_ID = "test_app_id";
        process.env.AGORA_APP_CERTIFICATE = "0123456789abcdef0123456789abcdef";
        const existing = process.env.CLOUD_RUNTIME_CONFIG
            ? JSON.parse(process.env.CLOUD_RUNTIME_CONFIG) : {};
        existing.agora = {
            app_id: "test_app_id",
            app_certificate: "0123456789abcdef0123456789abcdef" // 32-char hex
        };
        process.env.CLOUD_RUNTIME_CONFIG = JSON.stringify(existing);
    });

    it("rejects calls with missing contentId", async () => {
        await assert.rejects(
            () => getAgoraToken("alice", { role: "audience" }),
            /Missing contentId/
        );
    });

    it("rejects invalid role", async () => {
        await assert.rejects(
            () => getAgoraToken("alice", { contentId: "c1", role: "host" }),
            /publisher or audience/
        );
    });

    it("rejects when content does not exist", async () => {
        await assert.rejects(
            () => getAgoraToken("alice", { contentId: "ghost", role: "audience" }),
            /Content not found/
        );
    });

    it("rejects when content is not LIVE type", async () => {
        const fs = app.firestore();
        await fs.collection("contents").doc("c1").set({
            contentId: "c1", type: "VIDEO", videoUrl: "channel-1",
            createdBy: "creator1", chapterId: "ch1"
        });
        await assert.rejects(
            () => getAgoraToken("alice", { contentId: "c1", role: "audience" }),
            /not a live class/
        );
    });

    it("rejects publisher role for non-creator non-OWNER", async () => {
        const fs = app.firestore();
        await fs.collection("contents").doc("c1").set({
            contentId: "c1", type: "LIVE", videoUrl: "channel-1",
            createdBy: "creator1", chapterId: "ch1"
        });
        await fs.collection("users").doc("alice").set({
            userId: "alice", role: "STUDENT", isBlocked: false
        });
        await assert.rejects(
            () => getAgoraToken("alice", { contentId: "c1", role: "publisher" }),
            /Account access unavailable/
        );
    });

    it("rejects audience role when user is not enrolled in the parent batch", async () => {
        const fs = app.firestore();
        await fs.collection("contents").doc("c1").set({
            contentId: "c1", type: "LIVE", videoUrl: "channel-1",
            createdBy: "creator1", chapterId: "ch1"
        });
        await fs.collection("chapters").doc("ch1").set({
            chapterId: "ch1", subjectId: "sub1"
        });
        await fs.collection("subjects").doc("sub1").set({
            subjectId: "sub1", batchId: "b1"
        });
        await fs.collection("users").doc("alice").set({
            userId: "alice", role: "STUDENT", isBlocked: false
        });
        // No enrollment doc seeded → access denied.
        await assert.rejects(
            () => getAgoraToken("alice", { contentId: "c1", role: "audience" }),
            /Enrol in this batch/
        );
    });
});


describe("solveAIDoubt handler", () => {
    const {
        installGeminiMock,
        setGeminiTestConfig
    } = require("./test_helpers/gemini_mock");

    function loadHandler() {
        return require("../functions/handlers/ai").solveAIDoubt;
    }

    function unconfigure() {
        // Drop both env paths so getGenAI() throws "AI is not configured".
        delete process.env.GEMINI_API_KEY;
        const existing = process.env.CLOUD_RUNTIME_CONFIG
            ? JSON.parse(process.env.CLOUD_RUNTIME_CONFIG) : {};
        delete existing.gemini;
        process.env.CLOUD_RUNTIME_CONFIG = JSON.stringify(existing);
        // Also reset the handler module so its private _genAI cache
        // doesn't carry a stale instance from a previous describe.
        const aiPath = require.resolve("../functions/handlers/ai", {
            paths: [__dirname]
        });
        delete require.cache[aiPath];
    }

    it("rejects calls with missing userQuery", async () => {
        unconfigure();
        await assert.rejects(
            () => loadHandler()("alice", {}),
            /Missing userQuery/
        );
    });

    it("rejects empty userQuery", async () => {
        unconfigure();
        await assert.rejects(
            () => loadHandler()("alice", { userQuery: "   " }),
            /Missing userQuery/
        );
    });

    it("throws failed-precondition when AI key not configured", async () => {
        unconfigure();
        await assert.rejects(
            () => loadHandler()("alice", { userQuery: "explain photosynthesis" }),
            /AI is not configured/
        );
    });

    it("returns the Gemini response on the happy path", async () => {
        setGeminiTestConfig();
        const mockRef = installGeminiMock("Photosynthesis is...");
        const result = await loadHandler()("alice", {
            userQuery: "explain photosynthesis"
        });
        assert.strictEqual(result.text, "Photosynthesis is...");

        // Confirm the prompt was built and threaded through the mock.
        const model = mockRef.getLastModel();
        assert.ok(model, "expected a generative model to have been requested");
        assert.strictEqual(model.modelName, process.env.GEMINI_MODEL?.trim() || "gemini-flash-latest");
        assert.ok(model.calls.length === 1);
        const prompt = model.calls[0];
        assert.match(prompt, /explain photosynthesis/,
            "prompt must contain the user's query");
    });

    it("falls back to a friendly message when the model returns empty text", async () => {
        setGeminiTestConfig();
        installGeminiMock("");
        const result = await loadHandler()("alice", {
            userQuery: "what is the meaning of life"
        });
        assert.match(result.text, /trouble understanding|rephrase/i,
            "empty Gemini response should produce the canned fallback");
    });

    it("caps userQuery at 1000 chars before sending to Gemini", async () => {
        setGeminiTestConfig();
        const mockRef = installGeminiMock("ok");
        const longQuery = "x".repeat(2000);
        await loadHandler()("alice", { userQuery: longQuery });

        const prompt = mockRef.getLastModel().calls[0];
        // Prompt embeds the query inside a fixed template; the query
        // portion (between the quote marks) must be capped at 1000.
        const m = prompt.match(/Student's Doubt: "([^"]*)"/);
        assert.ok(m, "prompt should embed the query in the canonical position");
        assert.strictEqual(m[1].length, 1000,
            "long query must be truncated to 1000 chars");
    });
});

describe("generateAIQuestions handler", () => {
    const {
        installGeminiMock,
        setGeminiTestConfig
    } = require("./test_helpers/gemini_mock");

    function loadHandler() {
        return require("../functions/handlers/ai").generateAIQuestions;
    }

    function unconfigure() {
        delete process.env.GEMINI_API_KEY;
        const existing = process.env.CLOUD_RUNTIME_CONFIG
            ? JSON.parse(process.env.CLOUD_RUNTIME_CONFIG) : {};
        delete existing.gemini;
        process.env.CLOUD_RUNTIME_CONFIG = JSON.stringify(existing);
        const aiPath = require.resolve("../functions/handlers/ai", {
            paths: [__dirname]
        });
        delete require.cache[aiPath];
    }

    it("rejects non-CREATOR/OWNER callers", async () => {
        unconfigure();
        const fs = app.firestore();
        await fs.collection("users").doc("student1").set({
            userId: "student1", role: "STUDENT", isBlocked: false
        });
        await assert.rejects(
            () => loadHandler()("student1", { topic: "math" }),
            /Account access unavailable/
        );
    });

    it("rejects missing topic", async () => {
        unconfigure();
        const fs = app.firestore();
        await fs.collection("users").doc("creator1").set({
            userId: "creator1", role: "CREATOR", isBlocked: false
        });
        await assert.rejects(
            () => loadHandler()("creator1", {}),
            /Missing topic/
        );
    });

    it("throws failed-precondition when AI key not configured", async () => {
        unconfigure();
        const fs = app.firestore();
        await fs.collection("users").doc("creator1").set({
            userId: "creator1", role: "CREATOR", isBlocked: false
        });
        await assert.rejects(
            () => loadHandler()("creator1", { topic: "algebra", count: 3 }),
            /AI is not configured/
        );
    });

    it("returns rawText from Gemini on the happy path", async () => {
        setGeminiTestConfig();
        const mockRef = installGeminiMock(
            '[{"question":"2+2?","options":["3","4","5","6"],"correctIndex":1,"explanation":"basic"}]'
        );
        const fs = app.firestore();
        await fs.collection("users").doc("creator1").set({
            userId: "creator1", role: "CREATOR", isBlocked: false
        });
        const result = await loadHandler()("creator1", {
            topic: "algebra",
            count: 3,
            difficulty: "medium"
        });
        assert.match(result.rawText, /question.*2\+2/);

        const prompt = mockRef.getLastModel().calls[0];
        assert.match(prompt, /Generate 3 multiple-choice questions/);
        assert.match(prompt, /"medium" difficulty/);
        assert.match(prompt, /"algebra"/);
    });

    it("clamps count to [1, 50] before prompting Gemini", async () => {
        setGeminiTestConfig();
        const mockRef = installGeminiMock("[]");
        const fs = app.firestore();
        await fs.collection("users").doc("creator1").set({
            userId: "creator1", role: "CREATOR", isBlocked: false
        });
        await loadHandler()("creator1", { topic: "math", count: 999 });
        assert.match(
            mockRef.getLastModel().calls[0],
            /Generate 50 multiple-choice questions/,
            "count > 50 must be clamped to 50"
        );

        await loadHandler()("creator1", { topic: "math", count: 0 });
        assert.match(
            mockRef.getLastModel().calls[0],
            /Generate 1 multiple-choice questions/,
            "count <= 0 must be clamped to 1"
        );
    });

    it("normalises unrecognised difficulty to 'medium'", async () => {
        setGeminiTestConfig();
        const mockRef = installGeminiMock("[]");
        const fs = app.firestore();
        await fs.collection("users").doc("creator1").set({
            userId: "creator1", role: "CREATOR", isBlocked: false
        });
        await loadHandler()("creator1", {
            topic: "math",
            difficulty: "impossible"
        });
        assert.match(
            mockRef.getLastModel().calls[0],
            /"medium" difficulty/
        );
    });
});


describe('Creator application transactions', () => {
    it('serializes submissions and conflicting reviewers with matching projections', async function () {
        this.timeout(30000);
        const store = app.firestore();
        const api = require('../functions/handlers/roles');
        for (const uid of ['s', 'a', 'b']) {
            await store.doc(`users/${uid}`).set({ role: uid === 's' ? 'STUDENT' : 'OWNER', isBlocked: false });
        }
        const form = { displayName: 'Test', subjects: 'Math', experience: 'Teaching', bio: 'Plan' };
        const submissions = await Promise.allSettled(['s','s'].map(uid => api.submitCreatorRequest(uid, form)));
        assert.equal(submissions.filter(x => x.status === 'fulfilled').length, 1);
        assert.equal((await api.countPendingCreatorRequests('a')).count, 1);
        const [{ requestId }] = (await api.listCreatorRequests('b')).data;
        const outcomes = await Promise.allSettled(['a','b'].map(uid =>
            api.processCreatorRequest(uid, { requestId, approve: uid === 'a' })));
        assert.equal(outcomes.filter(x => x.status === 'fulfilled').length, 1);
        const profile = (await store.doc('users/s').get()).data();
        const status = (await api.getMyCreatorApplication('s')).status;
        assert.equal(profile.creatorRequestStatus, status);
        assert.equal(profile.role, status === 'APPROVED' ? 'CREATOR' : 'STUDENT');
        assert.equal((await store.collection('systemLogs').where('targetId', '==', requestId).get()).size, 2);
    });
});
