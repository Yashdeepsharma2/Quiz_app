# Migration scripts

One-shot Node.js scripts run from a developer machine against a deployed
Firebase project. Not part of the deployed Cloud Functions code; nothing in
this directory is exposed to clients.

## Production run status

| Script | Tested | Production run |
|---|---|---|
| `migrate_questions_split.js` | ✓ via `firestore-tests/migrate_questions_split.test.js` | **PENDING** — needs operator with prod credentials |
| `migrate_battles_participants.js` | ✓ via `firestore-tests/migrate_battles_participants.test.js` | **PENDING** — needs operator with prod credentials |

Both scripts are code-complete and tested against the local Firestore
emulator. Running them against the live project requires a service-account
JSON with Firestore admin permissions on the production Firebase project,
which is outside the codebase repository for security reasons.

### Operator runbook (applies to both scripts)

Same procedure for either script — substitute the script name in step 3.

```bash
# 1. Confirm tests pass against the local emulator first.
cd firestore-tests
npm install
npm run test:migration

# 2. Take a Firestore export as a backup. The bucket must already exist.
gcloud firestore export gs://<your-backup-bucket>/pre-migration-$(date +%Y%m%d-%H%M)

# 3. Dry-run against production so you can see expected counts.
cd ../functions
GOOGLE_APPLICATION_CREDENTIALS=/path/to/prod-service-account.json \
    node scripts/migrate_questions_split.js --dry-run
# OR
GOOGLE_APPLICATION_CREDENTIALS=/path/to/prod-service-account.json \
    node scripts/migrate_battles_participants.js --dry-run

# 4. If the dry-run output looks sane (counts match expectations,
#    no unexpected "malformed" entries), run for real.
GOOGLE_APPLICATION_CREDENTIALS=/path/to/prod-service-account.json \
    node scripts/migrate_questions_split.js
```

### What "looks sane" means in step 3

- `migrate_questions_split.js` dry-run: `migrated` count should match
  the number of pre-migration questions you know exist with inline
  `correctAnswer`. Should match approximately the count of `questions`
  documents created before the schema split landed.

- `migrate_battles_participants.js` dry-run: `migrated` count should
  match the number of `battles/*` docs that exist. The
  `alreadyHadField` count should be exactly the number of battles
  created AFTER the participantUserIds field shipped (i.e. recent
  battles). `malformed` should be 0 in production; non-zero indicates
  data corruption that needs investigation.

## migrate_questions_split.js

Splits legacy `questions/{id}` documents that carry `correctAnswer` and
`explanation` inline into the new schema:

- `questions/{id}` → public, no answer key
- `questionsPrivate/{id}` → server-only, holds `correctAnswer` + `explanation`

### Why

Earlier app versions stored the answer key inline on each public question
doc, which Firestore rules made readable by any authenticated client. The
current build splits the secret fields into a separate collection
(`questionsPrivate`) where rules deny client reads. Pre-existing data must
be migrated before old data leaks via cached SDK reads or via newer apps
that stop populating the inline fields.

### Prerequisites

1. A service-account JSON for the **target** Firebase project with
   Firestore admin permissions.
2. `npm install` already run inside `functions/` so `firebase-admin` is
   resolvable.

### Pre-run verification (mandatory)

An emulator integration test exercises this script end-to-end. **Run it
before invoking the script against production.** A failing test means
the migration is broken; do NOT run it.

```bash
cd firestore-tests
npm install
npm run test:migration
```

The test seeds legacy + already-split fixtures, runs the script in
dry-run and real modes, asserts counts and document shapes, and
verifies idempotency (re-running migrates nothing new).

### Run against production

From the `functions/` directory, after the test above passes:

```bash
# 1. ALWAYS take a backup first.
gcloud firestore export gs://<your-bucket>/pre-migration-$(date +%Y%m%d)

# 2. Dry run — reports counts without writing anything.
GOOGLE_APPLICATION_CREDENTIALS=/path/to/service-account.json \
    node scripts/migrate_questions_split.js --dry-run

# 3. Real run.
GOOGLE_APPLICATION_CREDENTIALS=/path/to/service-account.json \
    node scripts/migrate_questions_split.js
```

### Safety properties

- **Idempotent**: rerunning is safe. If `questionsPrivate/{id}` already
  exists, the script skips that question.
- **Resumable**: paginated cursor-based reads, so an interrupted run can
  simply be re-invoked.
- **Non-destructive on read failure**: the script never deletes a question
  document. The public doc is updated to `FieldValue.delete()` the secret
  fields only AFTER the private doc write is queued in the same batch.

### Verification after running

1. From the Firebase console, open `questions/<some-id>` and confirm
   neither `correctAnswer` nor `explanation` is present.

2. Open `questionsPrivate/<same-id>` and confirm both fields are populated.

3. Run a quick test attempt end-to-end on a real device: the
   `submitTestAttempt` Cloud Function reads from `questionsPrivate` to
   grade. If the migration was incomplete, scoring would silently drop to
   zero for un-migrated questions (since `priv.correctAnswer` would be
   empty). Verify the score on a known test matches expectations.

### Rollback

There is no automatic rollback. If you need to undo, restore the
`questions` collection from the export taken in step 1 above and delete
the `questionsPrivate` collection.

## migrate_battles_participants.js

Backfills `participantUserIds: [player1.userId, player2.userId]` on
every legacy `battles/{id}` document that's missing the field.

### Why

`BattleHistoryScreen` lists past battles via an `array-contains` query
against `participantUserIds`. Firestore can't OR across nested object
paths in a single query (`player1.userId == X || player2.userId == X`),
so we denormalise both ids into a top-level array. Battles created
before this field shipped don't appear in history until backfilled.

### Prerequisites

Same as the questions-split script — service-account JSON for the
target project plus `npm install` inside `functions/`.

### Pre-run verification

```bash
cd firestore-tests
npm run test:migration
```

The integration test covers dry-run, real-run, idempotency, partial-run
healing (empty-array case), and a self-battle edge case where both
players share the same `userId`.

### Run against production

```bash
# 1. Backup.
gcloud firestore export gs://<your-bucket>/pre-battles-migration-$(date +%Y%m%d)

# 2. Dry run.
GOOGLE_APPLICATION_CREDENTIALS=/path/to/service-account.json \
    node scripts/migrate_battles_participants.js --dry-run

# 3. Real run.
GOOGLE_APPLICATION_CREDENTIALS=/path/to/service-account.json \
    node scripts/migrate_battles_participants.js
```

### Safety properties

- **Idempotent**: a doc that already has a non-empty `participantUserIds`
  array is skipped. An empty array (`[]`) is treated as
  not-yet-migrated so the script heals partial runs.
- **Resumable**: paginated cursor reads, same as the questions-split
  script.
- **Non-destructive**: the script only adds the new field. It never
  modifies `player1`, `player2`, `score`, or any other existing data.
- **Skips malformed docs**: a battle with no `player2.userId` (or
  `player1.userId`) is logged as malformed and left untouched rather
  than crashing the run. Real matchmaking always writes both, so this
  only matters for very old test fixtures.

### Rollback

Delete the `participantUserIds` field on every battle doc, or restore
from the export. The field is purely additive — removing it returns the
collection to its pre-migration state without affecting any other
battle data.
