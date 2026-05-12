# Cloud Functions security testing — notes for follow-up

The Cloud Functions in `index.js` mix infrastructure setup (admin.initializeApp,
config reads) with business logic, which makes them hard to unit-test today.
This file lists the test scenarios we'd want to cover and the refactor that
would make them practical.

## What's currently tested

- **Firestore security rules** are tested in `firestore-tests/rules.test.js`
  against the Firestore emulator. ~50 scenarios covering bookmarks, notes,
  battles, live sessions, creator requests, etc.
- **Migration script** has a real integration test in
  `firestore-tests/migrate_questions_split.test.js` that spawns the script
  end-to-end against the emulator.

## What's NOT tested yet

### Per-callable auth + role + rate-limit + input validation

For each of the 27 callables we'd want at least:

1. Reject when `context.auth` is null (unauthenticated).
2. Reject when caller's role doesn't meet the requirement (OWNER / CREATOR).
3. Reject when input fields are missing / wrong types / oversized.
4. Reject after the rate-limit window is exceeded.
5. Happy-path: returns the expected shape.

### Specific high-priority tests

- **getAgoraToken** — the only new auth path added in Phase 2:
  - Reject if caller is unauthenticated.
  - Reject if `contentId` doesn't exist or isn't `LIVE`.
  - Reject if `role === "publisher"` and caller is not `content.createdBy`
    or OWNER.
  - Reject if `role === "audience"` and caller has no enrollment in the
    parent batch.
  - Allow OWNER to audience-join any live class regardless of enrollment.
  - Allow `content.createdBy` to audience-join their own class for testing.
  - Token returned has the expected channel name (server-derived, not
    client-passed).

- **updateUserRole — last-OWNER guard**:
  - With 2 OWNERs, demoting one of them succeeds.
  - With 1 OWNER, demoting them returns `failed-precondition`.
  - With 1 OWNER, promoting another user to OWNER then demoting the
    original OWNER succeeds.

- **submitTestAttempt — input bounds**:
  - 500-key answers map: success.
  - 501-key answers map: rejected as `invalid-argument`.
  - Answer key length > 128: rejected.
  - Answer value length > 64: rejected.

- **enrollFreeBatch — race condition**:
  - Two concurrent calls for the same (userId, batchId) produce only one
    enrollment doc; the second returns `alreadyEnrolled: true`.

## Refactor required to make this practical

`functions/index.js` is one file with admin.initializeApp at module scope, so
every test invocation gets a real admin instance. To unit-test the handler
bodies you'd want:

1. Move `admin.initializeApp()` and helper construction into a separate
   `bootstrap.js`.
2. Move each callable's body into a named async function like
   `async function _enrollFreeBatch(userId, data) { ... }` exported from a
   `handlers/<feature>.js` module.
3. The `exports.X = callable.onCall(...)` lines become thin wrappers that
   pull `(data, context)`, validate auth, then call the named function with
   `userId + data`.
4. Tests then call the named function with a mock Firestore (or the
   Firestore emulator) — no need to spin up the Functions emulator at all.

This refactor is ~600 line moves; it should happen in a dedicated
follow-up turn, not folded into a feature-touching PR.

## Manual test plan for THIS turn's changes

While automated tests are deferred, the following must be hand-verified
against a Firebase project (production or staging) before considering
this Phase 2 work complete:

1. Confirm `firebase functions:config:set agora.app_id=... agora.app_certificate=...`
   is set; otherwise `getAgoraToken` returns `failed-precondition`.
2. Hit a live class as the broadcaster (`role=publisher`):
   - As the content's `createdBy` → success.
   - As an OWNER who didn't create it → success.
   - As another creator → `permission-denied`.
3. Hit a live class as audience (`role=audience`):
   - As an enrolled student → success.
   - As an unenrolled student → `permission-denied`.
   - As OWNER without enrollment → success.
4. Verify the rate-limit on `deleteMyAccount` (3/hour) stops a fourth attempt.
5. Verify `updateUserRole` cannot demote the last OWNER.
6. Verify `submitTestAttempt` with > 500 answers returns `invalid-argument`.
