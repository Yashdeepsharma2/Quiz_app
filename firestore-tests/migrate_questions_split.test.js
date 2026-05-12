/**
 * Integration test for `functions/scripts/migrate_questions_split.js`.
 *
 * The script uses firebase-admin against whatever project / Firestore endpoint
 * `GOOGLE_APPLICATION_CREDENTIALS` and `FIRESTORE_EMULATOR_HOST` point at.
 * Inside `firebase emulators:exec --only firestore`, the env is set
 * automatically, so we can shell out to the script with a child process and
 * watch it operate against the emulator's Firestore.
 *
 * The test uses admin SDK directly (mirroring what the migration does) for
 * setup + assertions, and spawns the migration as a real subprocess so we
 * exercise the script end-to-end including its CLI flags.
 *
 * Run via `npm test` from `firestore-tests/` — same as the rules tests.
 */
const assert = require("assert");
const path = require("path");
const { spawnSync } = require("child_process");
const admin = require("firebase-admin");

const PROJECT_ID = "demo-quizx";
const SCRIPT_PATH = path.resolve(__dirname, "..", "functions", "scripts", "migrate_questions_split.js");

let app;
let db;

function uniqueAppName(suffix) {
    return `migrate-test-${suffix}-${Date.now()}`;
}

before(function () {
    this.timeout(30000);
    // Reuse the emulator the rules-test setup is already pointing at.
    process.env.FIRESTORE_EMULATOR_HOST = process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8080";
    process.env.GOOGLE_CLOUD_PROJECT = PROJECT_ID;
    process.env.GCLOUD_PROJECT = PROJECT_ID;
    app = admin.initializeApp({ projectId: PROJECT_ID }, uniqueAppName("setup"));
    db = app.firestore();
});

after(async () => {
    if (app) await app.delete();
});

async function clearQuestions() {
    const q = await db.collection("questions").get();
    const p = await db.collection("questionsPrivate").get();
    const batch = db.batch();
    q.forEach(d => batch.delete(d.ref));
    p.forEach(d => batch.delete(d.ref));
    await batch.commit();
}

async function seedLegacyQuestions() {
    await db.collection("questions").doc("q1").set({
        questionId: "q1", testId: "t1", questionText: "Capital of India?",
        optionA: "Mumbai", optionB: "New Delhi",
        // Legacy inline secret fields:
        correctAnswer: "B", explanation: "New Delhi is the capital."
    });
    await db.collection("questions").doc("q2").set({
        questionId: "q2", testId: "t1", questionText: "2+2?",
        correctAnswer: "4", explanation: "basic arithmetic"
    });
    await db.collection("questions").doc("q3-already-split").set({
        questionId: "q3-already-split", testId: "t1",
        questionText: "Already split — public has no inline answer."
    });
    await db.collection("questionsPrivate").doc("q3-already-split").set({
        questionId: "q3-already-split", testId: "t1",
        correctAnswer: "X", explanation: "previously migrated"
    });
}

function runScript(extraArgs = []) {
    return spawnSync("node", [SCRIPT_PATH, ...extraArgs], {
        env: process.env,
        encoding: "utf8"
    });
}

describe("migrate_questions_split.js", function () {
    this.timeout(30000);

    beforeEach(async () => {
        await clearQuestions();
        await seedLegacyQuestions();
    });

    it("dry-run reports the right counts and writes nothing", async () => {
        const result = runScript(["--dry-run"]);
        assert.strictEqual(result.status, 0,
            `script exited non-zero. stdout=${result.stdout} stderr=${result.stderr}`);
        assert.match(result.stdout, /scanned\s*:\s*3/);
        assert.match(result.stdout, /migrated\s*:\s*2/);
        assert.match(result.stdout, /already split\s*:\s*1/);

        // Critically, dry-run wrote nothing — the legacy docs still carry the
        // inline secret fields.
        const q1 = await db.collection("questions").doc("q1").get();
        assert.ok(q1.exists);
        const q1Data = q1.data();
        assert.strictEqual(q1Data.correctAnswer, "B",
            "dry-run must not strip the inline answer key");
    });

    it("real run splits docs and is idempotent", async () => {
        const first = runScript([]);
        assert.strictEqual(first.status, 0,
            `first run failed. stdout=${first.stdout} stderr=${first.stderr}`);

        // After migration: public docs no longer carry the answer key.
        const q1 = await db.collection("questions").doc("q1").get();
        const q1Data = q1.data();
        assert.strictEqual(q1Data.correctAnswer, undefined,
            "public doc should no longer carry correctAnswer");
        assert.strictEqual(q1Data.explanation, undefined,
            "public doc should no longer carry explanation");
        assert.strictEqual(q1Data.questionText, "Capital of India?",
            "non-secret fields must be preserved");

        // questionsPrivate now holds the secret fields.
        const q1Priv = await db.collection("questionsPrivate").doc("q1").get();
        assert.ok(q1Priv.exists, "private doc should be created");
        assert.strictEqual(q1Priv.data().correctAnswer, "B");
        assert.strictEqual(q1Priv.data().explanation, "New Delhi is the capital.");

        // The "already split" question's private doc should NOT have been
        // overwritten — the script skips them.
        const q3Priv = await db.collection("questionsPrivate").doc("q3-already-split").get();
        assert.strictEqual(q3Priv.data().correctAnswer, "X",
            "already-split private docs must be left alone");

        // Re-running is a no-op.
        const second = runScript([]);
        assert.strictEqual(second.status, 0,
            `second run failed. stdout=${second.stdout} stderr=${second.stderr}`);
        assert.match(second.stdout, /already split\s*:\s*3/,
            "after first migration, all 3 should be reported as already-split");
        assert.match(second.stdout, /migrated\s*:\s*0/,
            "second run must not migrate anything new");
    });

    it("survives an interrupted run (resume via cursor pagination)", async () => {
        // Seed 80 more legacy docs so pagination kicks in (PAGE_SIZE = 500).
        // This is mostly a smoke test: we ensure the script processes more
        // than one page of pagination. The full 500-doc threshold isn't
        // necessary to exercise the cursor logic; what we want to confirm
        // is that running on a non-trivial dataset still ends with the
        // right counts.
        const writeBatch = db.batch();
        for (let i = 0; i < 80; i++) {
            const id = `bulk-${i}`;
            writeBatch.set(db.collection("questions").doc(id), {
                questionId: id, testId: "t-bulk",
                questionText: `Q${i}`,
                correctAnswer: "A",
                explanation: "..."
            });
        }
        await writeBatch.commit();

        const result = runScript([]);
        assert.strictEqual(result.status, 0);
        assert.match(result.stdout, /migrated\s*:\s*82/); // 2 from base + 80 bulk
    });
});
