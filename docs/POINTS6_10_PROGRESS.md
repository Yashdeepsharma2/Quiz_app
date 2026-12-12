# Points 6–10 — local progress, not complete

## 6. Quiz editing
The explicit standalone/batch-only model and published/draft rules are still unwired. Current Android authoring directly writes test documents; broad Creator Rules can bypass future callable validation. Do not deploy a unilateral Rules tightening or claim publish/preview/access safety. Existing public homepage suppresses quiz listings until safe visibility is available. See `SINGLE_QUIZ_PHASE7_AUDIT.md`.

## 7. Questions and sections
Local Firestore Rules now prevent changing/removing the `testId` of an existing public question. This closes a reparenting path and aligns with the existing private-question rule. Source inspection shows the normal editor preserves the ID and testId; copy paths create new IDs. Emulator regression covers author section edits, same/other test reparent denial, missing parent field, unrelated creator, replacement write and new-ID copy. **Android was not built or run**, so compatibility still requires device verification. This narrow fix does not provide paired-document integrity, complete answer privacy, admin moderation, schema validation or secure authoring, and does not justify release.

## 8. Parser and import
The 14-method host-only Kotlin runner passed, including five strict-parser methods. This is not Gradle, Android or UI testing. The parser is an **unwired partial preview**, not a replacement for the current import pipeline; full formats, validation, user review, authorization and atomic import are not implemented. Never treat parsing success as authorization. See `QUESTION_PARSER_PHASE9.md` and `QUESTION_IMPORT_PHASE10_AUDIT.md`.

## 9. Discovery
`node --test functions/test/homepage.test.js functions/test/quiz_access_policy.test.js`: **10 passed**, using fake Firestore/pure policy. Batch public filtering is partial, public quiz results are intentionally suppressed, and the explicit access-mode helpers are not wired. Guest Android, public profiles, direct Firestore access, pagination and catalog queries remain incomplete; no actual security guarantee from helper tests.

## 10. Attempts
Five existing targeted `submitTestAttempt` handler tests passed on demo Firestore emulator, including one-result idempotency and concurrent submission. They directly call extracted handler code, not HTTPS/App Check, and do not validate entitlement, server-side start/deadline, immutable question snapshots or overall attempt security. `TestAttemptRepository` and handler still rely on client-derived timestamps/current question docs. Do not describe attempts as secure. See `PHASES11_13_PREFLIGHT.md`.

## Test context
Firestore Rules suite: **75 passing** (including new question-parent case); host-only Kotlin: **14 selected methods passing**, not Android/JUnit; unit/pure homepage/access: **10 passing**; selected Firestore handler tests: **5 passing**. Synthetic data only, no production operations, provider calls or deployment. Gradle/SDK are unavailable, as documented in `BUILD_ENVIRONMENT_STEP1.md`. All five points remain incomplete and require coordinated client/backend/Rules changes and integration tests.
