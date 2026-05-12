/**
 * One-shot migration: splits legacy `questions/{id}` documents that still
 * carry `correctAnswer` and `explanation` inline into:
 *
 *   - `questions/{id}`         (public — answer key removed)
 *   - `questionsPrivate/{id}`  (server-only — answer key + explanation)
 *
 * Why this is needed: in earlier builds the public question doc also held
 * the answer key, which meant any authenticated client could read it via the
 * Firestore SDK. The current schema (and Firestore rules) split the two so
 * the answer key lives in `questionsPrivate` with `read: if false`. Existing
 * data must be migrated before old apps are forced to upgrade.
 *
 * Idempotency: if `questionsPrivate/{id}` already exists, the script skips
 * that question entirely — safe to re-run, safe to interrupt and resume.
 *
 * Usage:
 *   1. Set `GOOGLE_APPLICATION_CREDENTIALS` to a service-account JSON for the
 *      target project (the same one you'd use to deploy functions).
 *   2. From the `functions/` directory:
 *        node scripts/migrate_questions_split.js [--dry-run]
 *   3. With `--dry-run` the script reports what it would do without writing.
 *
 * The script auto-paginates with cursor-based reads so it scales past
 * Firestore's per-query limit, and uses 200-op write batches well under the
 * 500 cap.
 */
const admin = require("firebase-admin");

const args = new Set(process.argv.slice(2));
const DRY_RUN = args.has("--dry-run");
const PAGE_SIZE = 500;
const WRITE_BATCH_SIZE = 200; // each migrated question = 2 ops (set private + update public)

admin.initializeApp();
const db = admin.firestore();

async function main() {
    let lastDoc = null;
    let totalScanned = 0;
    let migrated = 0;
    let skippedAlreadySplit = 0;
    let skippedNoAnswer = 0;
    let failed = 0;

    console.log(`[migrate] starting ${DRY_RUN ? "DRY-RUN " : ""}migration`);

    while (true) {
        let q = db.collection("questions").orderBy(admin.firestore.FieldPath.documentId()).limit(PAGE_SIZE);
        if (lastDoc) q = q.startAfter(lastDoc);
        const snap = await q.get();
        if (snap.empty) break;

        const toSplit = [];
        snap.forEach((doc) => {
            totalScanned += 1;
            const data = doc.data();
            const hasInlineAnswer =
                Object.prototype.hasOwnProperty.call(data, "correctAnswer") ||
                Object.prototype.hasOwnProperty.call(data, "explanation");
            if (!hasInlineAnswer) {
                skippedNoAnswer += 1;
                return;
            }
            toSplit.push({ id: doc.id, data });
        });

        // For each candidate, check whether its private doc already exists.
        // Doing this as parallel reads keeps the script reasonable on large
        // catalogues. We don't transact across the read+write because the
        // overall migration is idempotent: a stray double-write is harmless.
        const privateRefs = toSplit.map((q) => db.collection("questionsPrivate").doc(q.id));
        const privateSnaps = privateRefs.length
            ? await db.getAll(...privateRefs)
            : [];

        const writes = []; // { type: "split", id, publicUpdate, privatePayload }
        for (let i = 0; i < toSplit.length; i++) {
            const candidate = toSplit[i];
            const priv = privateSnaps[i];
            if (priv && priv.exists) {
                skippedAlreadySplit += 1;
                continue;
            }
            const data = candidate.data;
            const correctAnswer = data.correctAnswer || "";
            const explanation = data.explanation || "";
            const testId = data.testId || "";

            const privatePayload = {
                questionId: candidate.id,
                testId,
                correctAnswer,
                explanation
            };
            // Use FieldValue.delete() so the public doc loses the secret
            // fields rather than retaining them as empty strings.
            const publicUpdate = {
                correctAnswer: admin.firestore.FieldValue.delete(),
                explanation: admin.firestore.FieldValue.delete()
            };
            writes.push({ id: candidate.id, publicUpdate, privatePayload });
        }

        // Commit in batches of WRITE_BATCH_SIZE (each entry is 2 writes).
        for (let i = 0; i < writes.length; i += WRITE_BATCH_SIZE) {
            const slice = writes.slice(i, i + WRITE_BATCH_SIZE);
            if (DRY_RUN) {
                migrated += slice.length;
                continue;
            }
            const batch = db.batch();
            for (const w of slice) {
                batch.set(db.collection("questionsPrivate").doc(w.id), w.privatePayload, { merge: true });
                batch.update(db.collection("questions").doc(w.id), w.publicUpdate);
            }
            try {
                await batch.commit();
                migrated += slice.length;
            } catch (e) {
                failed += slice.length;
                console.error(`[migrate] batch failed for ${slice.length} docs (first id=${slice[0].id}):`, e.message);
            }
        }

        lastDoc = snap.docs[snap.docs.length - 1];
        console.log(`[migrate] page complete; scanned=${totalScanned}, migrated=${migrated}, alreadySplit=${skippedAlreadySplit}, noAnswer=${skippedNoAnswer}, failed=${failed}`);
        if (snap.size < PAGE_SIZE) break;
    }

    console.log("");
    console.log(`[migrate] DONE${DRY_RUN ? " (dry-run, no writes)" : ""}`);
    console.log(`[migrate] scanned         : ${totalScanned}`);
    console.log(`[migrate] migrated        : ${migrated}`);
    console.log(`[migrate] already split   : ${skippedAlreadySplit}`);
    console.log(`[migrate] no answer field : ${skippedNoAnswer}`);
    console.log(`[migrate] failed          : ${failed}`);
    process.exit(failed > 0 ? 1 : 0);
}

main().catch((e) => {
    console.error("[migrate] fatal:", e);
    process.exit(2);
});
