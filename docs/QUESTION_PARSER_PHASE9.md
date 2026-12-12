# Phase 9 parser — partial, not integrated

## Evidence and implemented subset

`app/src/test/java/com/studypur/quizx/creator/questions/QuestionParserTest.kt` contains existing numbered-question / lettered-option / explicit answer examples and a checkmark example. `feature/creator/.../questions/QuestionParser.kt` implements broader heuristic text and Gson JSON parsing. JSON examples exist in that test, but the new strict parser does not yet support JSON. There is no complete external format specification in the workspace.

New `feature/creator/.../questions/StrictQuestionParser.kt` is a pure, **unwired** parser for the tested subset: numbered English/Hindi-style question header; sequential A–D labelled option lines; explicit single A–D answer or a trailing ✅ on exactly one option; optional single-line explanation. Two to four nonempty options are required, matching existing two-option and four-option examples. It returns immutable normalized item data and diagnostics containing item ordinal, field, one-based source line and fixed error code, with no input excerpts. It normalizes CRLF/CR and trims line boundaries; supports UTF-8 text and leaves backslashes inert. It does not execute, open or render content. It conservatively rejects angle brackets, image markup, HTTP URLs, file/content/javascript schemes and math delimiters; no media/rich-content support is claimed. 200,000 UTF-16 code units per input and 4,000 per line are defensive local limits, not reference limits.

A malformed item is never returned as valid, and no answer is defaulted. Valid and invalid items may coexist in the result; callers must explicitly display diagnostics and obtain confirmation before any import. Blank input produces an empty result. Parser is deterministic (no random IDs), has no Firestore or Compose dependency, and has no persistence behavior. Golden synthetic examples: `app/src/test/resources/question_parser/{numbered,checkmark}.txt`, based on the existing tests. `StrictQuestionParserTest.kt` covers these, malformed inputs, unknown answers, conflicts, Unicode, CRLF, unsafe content, large input, mixed items and literal escaped punctuation. These are bounded examples, not full parity.

## Limits and safety warning

The new parser is **not used by any screen or import**. Existing `QuestionParser.parseBulkText` and all existing call sites remain unchanged: they use permissive fallbacks, including defaulting some invalid answers to A and falling back from malformed JSON to text. Do not use those paths as safe import validation; Phase 8 ownership/privacy and server validation are also incomplete. This change does not make the existing app's import path safe.

Not implemented or not verified: JSON strict parsing, inline/unlabelled/bulleted options, alternate answer markers, multi-line rich text, media markers, passages, sections, marks/negative values, other question types, full escaping grammar and per-type validation. The model supports more fields than this preview subset. Confirm format examples and rules before expanding; do not silently discard them. No parser result is connected to question persistence. Existing project build-variant/configuration and Gradle/SDK limitations remain as in `ROLES.md`.

## Verification

`bash /tmp/run-strict-parser.sh`: 5 test methods passed with Kotlin 2.1.21; temporary script strips JUnit annotations and invokes methods directly with resources on the classpath. Not a Gradle/JUnit or Android run. `python3 scripts/check_android_sources.py`: 675 matching string keys, 443 unique class names. `git diff --check` passed. No production service, PHP or provider was used.
