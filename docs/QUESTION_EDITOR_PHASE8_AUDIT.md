# Phase 8 question authoring — prerequisite audit (blocked)

This is a source inventory, not a completed implementation or PHP-reference audit. Project `/home/user/Quiz_app`, application ID `com.studypur.quizx`, active branch `arena/d7ec6b80-quiz-app`, HEAD `367f827`. Existing uncommitted work is preserved. No production data was accessed.

## Existing types and model

`data/test/src/main/java/com/studypur/quizx/creator/questions/Question.kt` defines `Question` in `questions` and `QuestionPrivate` in `questionsPrivate`. Public-side fields include question text, four fixed text options A–D, separate question/option image references, marks, negativeMarks, subject, topic, type, matchPairs, statements, a free-text section and orderIndex. Private-side fields include correctAnswer, explanation and explanationImage, plus duplicated type, section and order. The split is a data-model intention, not a complete privacy guarantee.

`feature/creator/.../components/QuestionBuilderForm.kt` lists `MULTIPLE_CHOICE`, `COLUMN_MATCH`, `STATEMENT`, `TRUE_FALSE`. It has fields for A/B and, for MULTIPLE_CHOICE, C/D; TRUE_FALSE fixes its first two labels; match pairs and statements have their own UI; correctAnswer is a free-text string uppercased before saving; explanation is optional. This confirms available UI variants, **not** authoritative option counts, exact answer grammar, range/length limits, or correctness rules for every type. No numerical, descriptive, partial-credit or tolerance behavior was established by this inspection. The form supports image references and existing upload/AI features; no new upload or AI work is authorized here.

`Question.kt` stores `matchPairs` as a map of left-to-right values in the broadly readable question document. Depending on semantics this may directly reveal matching solutions; this must be treated as sensitive until proven otherwise. Existing rich-text image handling also needs safe-media review. Historical rows may contain private material in public-side fields; no data audit or migration was performed.

## Sections and passages

`section` is an optional string on both question documents; `ManageQuestions.kt` derives section names from current questions, filters by name and supports bulk moves. This is not evidence of independent section documents, timing or deletion semantics. `QuestionRepository.bulkUpdateOrder` and bulk section changes operate in write-batch chunks of 250 paired questions; each chunk is atomic, but a multi-chunk operation is not atomic as a whole. No supported passage model or relationship was established by the inspected question paths. Do not invent an independent section/passages schema.

## Security and prerequisites

Phase 7 is incomplete: `tests` documents can be read by any active authenticated account and Creator-owned test writes are direct and broadly permitted. The Phase 7 access-mode policy helpers are unwired. `firestore.rules` permits any active authenticated user to read `questions`; Creator owners can directly create/update/delete them, and the public question update rule checks the old parent but does not preserve the new `testId`. `questionsPrivate` has owner-only Rules (including OWNER only where OWNER is the actual owner), not the approved cross-owner Admin behavior. Its write path and schema are not server-validated. Generic client data can be placed into broad question fields. Thus no verified server-enforced authoring boundary currently exists.

`QuestionRepository.kt` writes pairs directly from Android; add/delete use a batch, but updates and chunked bulk operations lack a documented version/conflict or idempotency protocol. Rules cannot sanitize extra fields from an otherwise-readable Firestore document. Existing `functions/handlers/test_attempts.js` fetches current question and answer documents when grading; safe edits and historical attempt consistency need investigation before modifying authoring data. Phase 8 must not alter attempts or invent version-history semantics. Existing attempts, live/team functions, parser/AI imports, reports and question consumers all need a coordinated compatibility analysis before Rules are tightened.

`firestore-tests/rules.test.js` contains existing question-private owner/student tests. The Firestore emulator JAR is not cached; Android Gradle 8.8 is still only partially downloaded. Product emulator config in `firebase.json` uses Auth 9099, Firestore 8080 and Functions 5001. Tests are configured for disposable demo projects in `firestore-tests/package.json`. No emulator or Android test was run in this audit.

## Work required before implementation

1. Complete Phase 7's transactionally checked owner/Admin quiz authoring boundary, identity/status enforcement, access modes, private/public reads, direct-writer migration and Rules/Functions coverage. Do not add partial question callables while old direct writes still bypass them or tighten Rules alone and silently break the editor.
2. Establish per-type answer representation, counts, required content, marks and negative-mark rules, sensible approved lengths, whether matched pairs reveal answers, and media reference rules. Confirm the reference-supported behavior of section removal and any passage relationships. Do not infer these from UI text alone.
3. Map historical attempt snapshots and grading/versioning constraints; define safe editing or block unsafe changes rather than rewrite existing attempts. Plan migration of sensitive legacy question fields before broad access is removed, plus all existing consumers. No data migration is performed here.
4. Implement authorized reads and paired mutations with transaction-time owner/Admin/active checks, explicit server allowlists, idempotency and conflict handling; enforce direct-write restrictions and privacy in Rules. Reorder or moves spanning multiple documents must be atomic or reject the operation safely. Handle Admin cross-owner authorization consistently.
5. Verify the Android UI, Rules, Functions and Firestore emulator using synthetic data. Do not claim these controls exist until deployed code paths and tests cover them together.

No question/section implementation, Rules, Function, index, Android or test files were changed during this preflight. No PHP code or production call was made. Phase 8 is blocked and incomplete.
