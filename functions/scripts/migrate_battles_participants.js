/**
 * One-shot migration: backfills `participantUserIds: [player1.userId,
 * player2.userId]` on every `battles/{id}` document that's missing it.
 *
 * Why this is needed: BattleHistoryScreen drives its list off an
 * `array-contains` query against `participantUserIds`. Battles created
 * before that field shipped (see `functions/handlers/battles.js`
 * matchmaking write) don't have it, so they're invisible to the
 * history screen even though both players' ids exist nested inside
 * `player1.userId` / `player2.userId`. This script walks the
 * collection and writes the denormalised array on legacy docs.
 *
 * Idempotency: a doc that already has a non-empty `participantUserIds`
 * array is skipped. Safe to re-run, safe to interrupt and resume.
 *
 * Usage:
 *   1. Set `GOOGLE_APPLICATION_CREDENTIALS` to a service-account JSON for the
 *      target project (the same one you'd use to deploy functions).
 *   2. From the `functions/` directory:
 *        node scripts/migrate_battles_participants.js [--dry-run]
 *   3. With `--dry-run` the script reports what it would do without writing.
 *
 * The script auto-paginates with cursor-based reads so it scales past
 * Firestore's per-query limit, and uses 400-op write batches well under
 * the 500 cap (each migrated battle is exactly 1 op, unlike the
 * questions split which costs 2).
 */
const admin = require("firebase-admin");

const args = new Set(process.argv.slice(2));
const DRY_RUN = args.has("--dry-run");
const PAGE_SIZE = 500;
const WRITE_BATCH_SIZE = 400;

admin.initializeApp();
const db = admin.firestore();

async function main() {
    let lastDoc = null;
    let totalScanned = 0;
    let migrated = 0;
    let skippedAlreadyHasField = 0;
    let skippedMalformed = 0;
    let failed = 0;

    console.log(`[migrate] starting ${DRY_RUN ? "DRY-RUN " : ""}migration`);

    while (true) {
        let q = db.collection("battles")
            .orderBy(admin.firestore.FieldPath.documentId())
            .limit(PAGE_SIZE);
        if (lastDoc) q = q.startAfter(lastDoc);
        const snap = await q.get();
        if (snap.empty) break;

        const writes = []; // { id, payload }
        snap.forEach((doc) => {
            totalScanned += 1;
            const data = doc.data();

            // Idempotency: if the field already exists with at least one id
            // we treat it as migrated. A doc with `participantUserIds: []`
            // is treated as not-yet-migrated so we can heal a partial
            // earlier run that wrote an empty array.
            const existing = data.participantUserIds;
            if (Array.isArray(existing) && existing.length > 0) {
                skippedAlreadyHasField += 1;
                return;
            }

            const p1 = data.player1 && typeof data.player1 === "object" ? data.player1.userId : null;
            const p2 = data.player2 && typeof data.player2 === "object" ? data.player2.userId : null;
            if (!p1 || !p2) {
                // Defensive: the matchmaking handler always writes both
                // players, so a battle with a missing player.userId is
                // either a pre-launch test fixture or genuinely corrupt.
                // Either way, skip — `array-contains` against an empty
                // array would be useless and we don't want to invent ids.
                skippedMalformed += 1;
                return;
            }

            // De-duplicate just in case (a self-battle test fixture would
            // produce identical ids; array-contains works either way but
            // a single-element array reads cleaner in the UI debugger).
            const ids = p1 === p2 ? [p1] : [p1, p2];
            writes.push({
                id: doc.id,
                payload: { participantUserIds: ids }
            });
        });

        // Commit in batches well under the 500-op cap.
        for (let i = 0; i < writes.length; i += WRITE_BATCH_SIZE) {
            const slice = writes.slice(i, i + WRITE_BATCH_SIZE);
            if (DRY_RUN) {
                migrated += slice.length;
                continue;
            }
            const batch = db.batch();
            for (const w of slice) {
                batch.update(db.collection("battles").doc(w.id), w.payload);
            }
            try {
                await batch.commit();
                migrated += slice.length;
            } catch (e) {
                failed += slice.length;
                console.error(
                    `[migrate] batch failed for ${slice.length} docs ` +
                    `(first id=${slice[0].id}):`, e.message
                );
            }
        }

        lastDoc = snap.docs[snap.docs.length - 1];
        console.log(
            `[migrate] page complete; scanned=${totalScanned}, ` +
            `migrated=${migrated}, alreadyHasField=${skippedAlreadyHasField}, ` +
            `malformed=${skippedMalformed}, failed=${failed}`
        );
        if (snap.size < PAGE_SIZE) break;
    }

    console.log("");
    console.log(`[migrate] DONE${DRY_RUN ? " (dry-run, no writes)" : ""}`);
    console.log(`[migrate] scanned             : ${totalScanned}`);
    console.log(`[migrate] migrated            : ${migrated}`);
    console.log(`[migrate] already had field   : ${skippedAlreadyHasField}`);
    console.log(`[migrate] malformed (skipped) : ${skippedMalformed}`);
    console.log(`[migrate] failed              : ${failed}`);
    process.exit(failed > 0 ? 1 : 0);
}

main().catch((e) => {
    console.error("[migrate] fatal:", e);
    process.exit(2);
});
