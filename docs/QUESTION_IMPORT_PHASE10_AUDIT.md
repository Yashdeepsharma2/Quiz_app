# Phase 10 question import — preflight, blocked

Local Kotlin/Firebase inspection only; no PHP or production data used. Working branch `arena/d7ec6b80-quiz-app`, base HEAD `367f827`. Existing uncommitted changes preserved.

## Existing evidence

- `feature/creator/.../questions/AddQuestion.kt` has a pasted-text tab that invokes the old `QuestionParser.parseBulkText` and calls `AddQuestionViewModel.bulkUpload` immediately, with no diagnostic preview or explicit partial-import confirmation. The old parser's invalid-answer fallback and permissive recovery are documented in `QUESTION_PARSER_PHASE9.md`.
- The same screen uses Android `ActivityResultContracts.GetContent()` to select a ZIP. `ZipParser.kt` reads ZIP entries ending in `.txt`, `.json`, `.csv` and selected image extensions, then runs the old parser and uploads matching images through `MediaApi` before committing questions. Recognizing a filename extension is not proof of a valid CSV grammar, PDF, folder-selection or figure-mapping format. The implementation has a 24 MiB cumulative extraction budget and per-entry `MediaApi.MAX_BYTES`; these are current code limits, not verified product requirements or complete server-side limits.
- ZIP image matching is based on matching filenames in parsed text and stripping directory paths; it is not a reliable reference mapping for every archive. Upload occurs before question validation and can leave uploaded assets if subsequent work fails. No new upload feature was added.
- `data/test/.../QuestionRepository.kt` writes public/private question pairs in Firestore batches of up to 250 questions. Multiple chunks commit independently, so a later error can leave a partially visible import. Existing direct Rules and ownership gaps are documented in `QUESTION_EDITOR_PHASE8_AUDIT.md`. No server-managed staged import, deduplication protocol, idempotency or recovery mechanism was verified.
- `StrictQuestionParser.kt` is a tested but **unwired partial preview parser** for two evidenced text formats. JSON and other formats remain unsupported; it cannot yet supply a complete import result. Existing question-editor security and Phase 7/8 authorization are incomplete. PDF viewing through `SecurePdfViewer.kt` is not evidence of supported PDF figure extraction or mapping; no OCR or extraction contract was established. No verified folder-selection behavior found in the question-import paths.

## Blockers

Do not connect either parser to persistence until Phase 8 supplies server-authorized question writes, correct-answer privacy and atomic conflict handling. Complete Phase 9 formats/diagnostics and approve source examples and limits first. A future import needs server-side ownership/account checks, bounded full validation, stable documented deduplication, explicit invalid-item handling, idempotency, cancellation/recovery and staged visibility (or a proven safe atomic limit). Ensure preview does not display sensitive answers to unauthorized users. Media staging/upload cleanup and trusted page/image mapping require a separate approved design; do not infer PDF/OCR behavior. Existing upload and direct-write flows are not made safe by this audit.

## Verification

No Phase 10 implementation or tests were run. Firestore emulator JAR remains absent and Android build prerequisites unavailable, as documented in prior phase reports. No external or production calls were made. Phase 10 remains incomplete.
