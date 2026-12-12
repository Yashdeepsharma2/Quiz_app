// Dry run by default. Run with GCLOUD_PROJECT set to an explicit project.
const { db } = require('../bootstrap');
const { searchPatch } = require('../handlers/maintenance');
const { entryId, bestEntry } = require('../handlers/leaderboard');

async function backfill(apply) {
    if (!process.env.GCLOUD_PROJECT) throw new Error('Set GCLOUD_PROJECT explicitly');
    for (const collection of ['results', 'users', 'contents']) {
        let scanned = 0;
        for await (const row of db.collection(collection).stream()) {
            scanned++;
            const data = row.data();
            if (collection === 'results') {
                if (!bestEntry(data)) continue;
                const ref = db.collection('leaderboard').doc(entryId(data.testId, data.userId));
                if (apply) await db.runTransaction(async tx => {
                    const entry = bestEntry(data, (await tx.get(ref)).data());
                    if (entry) tx.set(ref, entry);
                });
            } else {
                const patch = searchPatch(collection, row.id, data);
                if (apply && patch) await row.ref.update(patch, { lastUpdateTime: row.updateTime });
            }
        }
        console.log({ project: process.env.GCLOUD_PROJECT, collection, scanned, apply });
    }
}
backfill(process.argv.includes('--apply')).catch(e => { console.error(e); process.exitCode = 1; });
