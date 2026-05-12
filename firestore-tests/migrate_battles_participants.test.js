/**
 * Integration test for `functions/scripts/migrate_battles_participants.js`.
 *
 * The script uses firebase-admin against whatever project / Firestore endpoint
 * `GOOGLE_APPLICATION_CREDENTIALS` and `FIRESTORE_EMULATOR_HOST` point at.
 * Inside `firebase emulators:exec --only firestore`, the env is set
 * automatically, so we can shell out to the script with a child process and
 * watch it operate against the emulator's Firestore.
 *
 * Mirrors the structure of `migrate_questions_split.test.js` — same setup
 * pattern, same admin-SDK seeding, same spawnSync invocation.
 */
const assert = require("assert");
const path = require("path");
const { spawnSync } = require("child_process");
const admin = require("firebase-admin");

const PROJECT_ID = "demo-quizx";
const SCRIPT_PATH = path.resolve(
    __dirname, "..", "functions", "scripts", "migrate_battles_participants.js"
);

let app;
let db;

function uniqueAppName(suffix) {
    return `migrate-battles-${suffix}-${Date.now()}`;
}

before(function () {
    this.timeout(30000);
    process.env.FIRESTORE_EMULATOR_HOST = process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8080";
    process.env.GOOGLE_CLOUD_PROJECT = PROJECT_ID;
    process.env.GCLOUD_PROJECT = PROJECT_ID;
    app = admin.initializeApp({ projectId: PROJECT_ID }, uniqueAppName("setup"));
    db = app.firestore();
});

after(async () => {
    if (app) await app.delete();
});

async function clearBattles() {
    const snap = await db.collection("battles").get();
    if (snap.empty) return;
    const batch = db.batch();
    snap.forEach(d => batch.delete(d.ref));
    await batch.commit();
}

async function seedLegacyBattles() {
    // Two legacy battles WITHOUT the participantUserIds field — these
    // are the migration target.
    await db.collection("battles").doc("legacy-1").set({
        battleId: "legacy-1",
        testId: "t1",
        player1: { userId: "alice", displayName: "Alice", score: 30 },
        player2: { userId: "bob", displayName: "Bob", score: 20 },
        status: "COMPLETED",
        createdAt: 1000,
        completedAt: 2000,
        outcomeForPlayer1: "WIN"
    });
    await db.collection("battles").doc("legacy-2").set({
        battleId: "legacy-2",
        testId: "t1",
        player1: { userId: "carol", displayName: "Carol", score: 10 },
        player2: { userId: "dave", displayName: "Dave", score: 40 },
        status: "COMPLETED",
        createdAt: 1500,
        completedAt: 2500,
        outcomeForPlayer1: "LOSS"
    });

    // One already-migrated battle — must be left untouched.
    await db.collection("battles").doc("modern-1").set({
        battleId: "modern-1",
        testId: "t1",
        participantUserIds: ["eve", "frank"],
        player1: { userId: "eve", displayName: "Eve", score: 0 },
        player2: { userId: "frank", displayName: "Frank", score: 0 },
        status: "IN_PROGRESS",
        createdAt: 3000
    });

    // One malformed battle (missing player2.userId) — should be skipped
    // not crashed on. Real-world this only happens for very old test
    // fixtures, but the script must handle it gracefully.
    await db.collection("battles").doc("malformed-1").set({
        battleId: "malformed-1",
        testId: "t1",
        player1: { userId: "ghost1" },
        player2: {}, // missing userId
        status: "CANCELLED",
        createdAt: 500
    });
}

function runScript(extraArgs = []) {
    return spawnSync("node", [SCRIPT_PATH, ...extraArgs], {
        env: process.env,
        encoding: "utf8"
    });
}

describe("migrate_battles_participants.js", function () {
    this.timeout(30000);

    beforeEach(async () => {
        await clearBattles();
        await seedLegacyBattles();
    });

    it("dry-run reports the right counts and writes nothing", async () => {
        const result = runScript(["--dry-run"]);
        assert.strictEqual(result.status, 0,
            `script exited non-zero. stdout=${result.stdout} stderr=${result.stderr}`);
        assert.match(result.stdout, /scanned\s*:\s*4/);
        assert.match(result.stdout, /migrated\s*:\s*2/);
        assert.match(result.stdout, /already had field\s*:\s*1/);
        assert.match(result.stdout, /malformed \(skipped\)\s*:\s*1/);

        // Critically, dry-run wrote nothing — legacy docs still missing
        // participantUserIds.
        const legacy1 = await db.collection("battles").doc("legacy-1").get();
        assert.strictEqual(legacy1.data().participantUserIds, undefined,
            "dry-run must not write the field");
    });

    it("real run backfills the field and is idempotent", async () => {
        const first = runScript([]);
        assert.strictEqual(first.status, 0,
            `first run failed. stdout=${first.stdout} stderr=${first.stderr}`);

        // Both legacy battles now carry the denormalised array.
        const legacy1 = await db.collection("battles").doc("legacy-1").get();
        assert.deepStrictEqual(legacy1.data().participantUserIds, ["alice", "bob"]);

        const legacy2 = await db.collection("battles").doc("legacy-2").get();
        assert.deepStrictEqual(legacy2.data().participantUserIds, ["carol", "dave"]);

        // The pre-existing modern-1 battle is left exactly as-was.
        const modern = await db.collection("battles").doc("modern-1").get();
        assert.deepStrictEqual(modern.data().participantUserIds, ["eve", "frank"],
            "already-migrated docs must be left alone");

        // The malformed doc is still missing the field.
        const malformed = await db.collection("battles").doc("malformed-1").get();
        assert.strictEqual(malformed.data().participantUserIds, undefined,
            "malformed doc with no player2.userId must be skipped");

        // Re-running is a no-op.
        const second = runScript([]);
        assert.strictEqual(second.status, 0,
            `second run failed. stdout=${second.stdout} stderr=${second.stderr}`);
        assert.match(second.stdout, /already had field\s*:\s*3/,
            "after first migration, all valid docs should be already-migrated");
        assert.match(second.stdout, /migrated\s*:\s*0/,
            "second run must not migrate anything new");
    });

    it("treats an empty participantUserIds array as not-yet-migrated (heals partial run)", async () => {
        // Simulate a partial earlier run that wrote `participantUserIds: []`
        // somehow (manual repair, aborted batch, etc.). The script should
        // re-run the backfill on this doc rather than skip it.
        await db.collection("battles").doc("legacy-1").update({
            participantUserIds: []
        });

        const result = runScript([]);
        assert.strictEqual(result.status, 0);

        const legacy1 = await db.collection("battles").doc("legacy-1").get();
        assert.deepStrictEqual(legacy1.data().participantUserIds, ["alice", "bob"],
            "empty array should have been backfilled");
    });

    it("survives a self-battle test fixture (same userId in both slots)", async () => {
        // Synthetic fixture some old smoke tests created — both players
        // are the same user. Real matchmaking prevents this, but the
        // script must not crash on it.
        await db.collection("battles").doc("self-1").set({
            battleId: "self-1",
            testId: "t1",
            player1: { userId: "selfuser", displayName: "Self" },
            player2: { userId: "selfuser", displayName: "Self" },
            status: "COMPLETED",
            createdAt: 4000
        });

        const result = runScript([]);
        assert.strictEqual(result.status, 0);

        const self = await db.collection("battles").doc("self-1").get();
        assert.deepStrictEqual(self.data().participantUserIds, ["selfuser"],
            "duplicate ids should be deduplicated to a single-element array");
    });
});
