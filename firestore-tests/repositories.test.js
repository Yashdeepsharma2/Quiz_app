/**
 * Repository query-shape tests.
 *
 * The Kotlin Repository classes (UserRepository, SubscriptionRepository,
 * SearchApi.getSuggestions, etc.) live on the Android side and can't
 * be exercised from Node directly, but the Firestore queries they
 * issue ARE language-agnostic. This file mirrors those exact queries
 * against the emulator so a schema regression — someone renames
 * `state` to `status` on subscriptionPlans, drops `title_lowercase`
 * on tests, etc. — fails CI before it ships.
 *
 * If you change a repo's query shape on the Android side, update the
 * matching test here so they stay in sync.
 *
 * Run via `npm test` from `firestore-tests/`.
 */
const assert = require("assert");
const admin = require("firebase-admin");

const PROJECT_ID = "demo-quizx";
let app;

before(function () {
    this.timeout(30000);
    process.env.FIRESTORE_EMULATOR_HOST = process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8080";
    process.env.GCLOUD_PROJECT = PROJECT_ID;
    app = admin.initializeApp({ projectId: PROJECT_ID }, `repos-test-${Date.now()}`);
});

after(async () => {
    if (app) await app.delete();
});

async function clearCollection(name) {
    const snap = await app.firestore().collection(name).get();
    const batch = app.firestore().batch();
    snap.docs.forEach(d => batch.delete(d.ref));
    if (snap.size > 0) await batch.commit();
}

describe("UserRepository query shapes", () => {

    afterEach(async () => { await clearCollection("users"); });

    it("getUser(uid) reads the right doc id", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("alice").set({
            userId: "alice",
            email: "alice@example.com",
            displayName: "Alice",
            avatarUrl: ""
        });
        const snap = await fs.collection("users").doc("alice").get();
        assert.strictEqual(snap.exists, true);
        assert.strictEqual(snap.data().email, "alice@example.com");
    });

    it("updateDisplayName partial update preserves other fields", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("alice").set({
            userId: "alice",
            email: "alice@example.com",
            displayName: "Alice",
            phone: "+919999999999"
        });
        // Mirrors UserRepository.updateDisplayName: a single-field
        // .update call. The schema rule allows this because
        // updateDisplayName only touches `displayName`.
        await fs.collection("users").doc("alice").update({ displayName: "Alice S." });
        const snap = await fs.collection("users").doc("alice").get();
        assert.strictEqual(snap.data().displayName, "Alice S.");
        assert.strictEqual(snap.data().phone, "+919999999999",
            "Other fields must be preserved by .update()");
    });

    it("updateAvatarUrl writes the avatarUrl field", async () => {
        const fs = app.firestore();
        await fs.collection("users").doc("alice").set({ userId: "alice", avatarUrl: "" });
        await fs.collection("users").doc("alice").update({ avatarUrl: "https://example.com/a.jpg" });
        const snap = await fs.collection("users").doc("alice").get();
        assert.strictEqual(snap.data().avatarUrl, "https://example.com/a.jpg");
    });
});

describe("SubscriptionRepository query shapes", () => {

    afterEach(async () => {
        await clearCollection("subscriptionPlans");
        await clearCollection("subscriptions");
    });

    it("observePublishedPlans filters state==PUBLISHED + orders by priceInr ASC", async () => {
        const fs = app.firestore();
        await fs.collection("subscriptionPlans").doc("p_draft").set({
            planId: "p_draft", state: "DRAFT", priceInr: 99, title: "Draft Plan"
        });
        await fs.collection("subscriptionPlans").doc("p_yearly").set({
            planId: "p_yearly", state: "PUBLISHED", priceInr: 999, title: "Yearly"
        });
        await fs.collection("subscriptionPlans").doc("p_monthly").set({
            planId: "p_monthly", state: "PUBLISHED", priceInr: 99, title: "Monthly"
        });
        await fs.collection("subscriptionPlans").doc("p_archived").set({
            planId: "p_archived", state: "ARCHIVED", priceInr: 49, title: "Archived"
        });

        const snap = await fs.collection("subscriptionPlans")
            .where("state", "==", "PUBLISHED")
            .orderBy("priceInr", "asc")
            .get();
        const titles = snap.docs.map(d => d.data().title);
        assert.deepStrictEqual(titles, ["Monthly", "Yearly"],
            "Only PUBLISHED plans must appear, ordered by priceInr ASC");
    });

    it("observeMySubscriptions filters by userId", async () => {
        const fs = app.firestore();
        await fs.collection("subscriptions").doc("alice_p1").set({
            userId: "alice", planId: "p1", status: "ACTIVE"
        });
        await fs.collection("subscriptions").doc("bob_p1").set({
            userId: "bob", planId: "p1", status: "ACTIVE"
        });

        const snap = await fs.collection("subscriptions")
            .where("userId", "==", "alice").get();
        assert.strictEqual(snap.size, 1);
        assert.strictEqual(snap.docs[0].data().userId, "alice");
    });

    it("doc id is deterministic userId_planId so client + CF agree", async () => {
        // The Kotlin side computes UserSubscription.docId(userId, planId)
        // as `${userId}_$planId`. Tests both writers (CF + client read)
        // resolve to the same doc id without a query.
        const fs = app.firestore();
        const docId = `alice_p1`;
        await fs.collection("subscriptions").doc(docId).set({
            userId: "alice", planId: "p1", status: "ACTIVE"
        });
        const got = await fs.collection("subscriptions").doc(docId).get();
        assert.strictEqual(got.exists, true);
    });
});

describe("SearchApi.getSuggestions query shapes", () => {

    afterEach(async () => {
        await clearCollection("batches");
        await clearCollection("tests");
    });

    it("prefix search via title_lowercase + startAt + endAt + \\uf8ff", async () => {
        const fs = app.firestore();
        await fs.collection("batches").doc("b1").set({
            batchId: "b1", title: "JEE Mains 2025", title_lowercase: "jee mains 2025"
        });
        await fs.collection("batches").doc("b2").set({
            batchId: "b2", title: "NEET 2025", title_lowercase: "neet 2025"
        });
        await fs.collection("batches").doc("b3").set({
            batchId: "b3", title: "Jee Advanced", title_lowercase: "jee advanced"
        });

        const prefix = "jee";
        const snap = await fs.collection("batches")
            .orderBy("title_lowercase")
            .startAt(prefix)
            .endAt(prefix + "\uf8ff")
            .limit(10)
            .get();
        const ids = snap.docs.map(d => d.id).sort();
        assert.deepStrictEqual(ids, ["b1", "b3"],
            "Both jee-prefixed docs must be returned; NEET must not.");
    });

    it("legacy docs without title_lowercase are skipped (no crash)", async () => {
        const fs = app.firestore();
        await fs.collection("batches").doc("legacy").set({
            batchId: "legacy", title: "Old batch"
            // no title_lowercase — simulates a doc written before the
            // denormalised field was added
        });
        await fs.collection("batches").doc("modern").set({
            batchId: "modern", title: "Modern", title_lowercase: "modern"
        });

        // Querying orderBy("title_lowercase") only returns docs that
        // have the field, so the legacy doc is correctly omitted
        // without a crash.
        const snap = await fs.collection("batches")
            .orderBy("title_lowercase")
            .startAt("m")
            .endAt("m\uf8ff")
            .limit(10)
            .get();
        const ids = snap.docs.map(d => d.id);
        assert.deepStrictEqual(ids, ["modern"]);
    });
});

describe("BatchRepository / TestRepository query shapes", () => {

    afterEach(async () => {
        await clearCollection("batches");
        await clearCollection("tests");
    });

    it("getTrending sorts batches by purchaseCount DESC", async () => {
        const fs = app.firestore();
        await fs.collection("batches").doc("a").set({ batchId: "a", purchaseCount: 5 });
        await fs.collection("batches").doc("b").set({ batchId: "b", purchaseCount: 50 });
        await fs.collection("batches").doc("c").set({ batchId: "c", purchaseCount: 25 });
        const snap = await fs.collection("batches")
            .orderBy("purchaseCount", "desc")
            .limit(5)
            .get();
        const ids = snap.docs.map(d => d.id);
        assert.deepStrictEqual(ids, ["b", "c", "a"]);
    });

    it("getPopular sorts tests by attemptCount DESC", async () => {
        const fs = app.firestore();
        await fs.collection("tests").doc("t1").set({ testId: "t1", attemptCount: 10 });
        await fs.collection("tests").doc("t2").set({ testId: "t2", attemptCount: 100 });
        const snap = await fs.collection("tests")
            .orderBy("attemptCount", "desc")
            .limit(5)
            .get();
        const ids = snap.docs.map(d => d.id);
        assert.deepStrictEqual(ids, ["t2", "t1"]);
    });

    it("getBatchesByIds whereIn caps at 30", async () => {
        // Mirrors BatchRepository.getBatchesByIds which slices its
        // input to 30 because Firestore's `whereIn` clause caps there.
        // Test the underlying query: a 30-element whereIn works; 31
        // would throw. We only validate the success case here; the
        // slicing logic lives in Kotlin.
        const fs = app.firestore();
        const batch = fs.batch();
        for (let i = 0; i < 30; i++) {
            batch.set(fs.collection("batches").doc(`b${i}`), { batchId: `b${i}` });
        }
        await batch.commit();
        const ids = Array.from({ length: 30 }, (_, i) => `b${i}`);
        const snap = await fs.collection("batches")
            .where("batchId", "in", ids)
            .get();
        assert.strictEqual(snap.size, 30);
    });
});
