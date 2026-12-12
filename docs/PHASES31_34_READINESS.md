# Phases 31–34: local readiness and migration assessment

**Decision: NO-GO for release.** This document does not certify parity, Rules, payment safety, attestation, encryption deployment, migration or Android builds. No production service, real-user data, backup, deployment or migration was accessed. Existing uncommitted work preserved. Branch `arena/d7ec6b80-quiz-app`, HEAD `367f8271d2a3f8f662c6d3f7ea4291794344c381`; app ID `com.studypur.quizx`.

## 31. Offline: current evidence and gaps

`data/cache/.../db/Entities.kt` has Room rows for batches, tests, questions, subjects, chapters, content and attempts. Content rows include file/video URLs, text and local file paths; question rows include prompt/options but no explicit answer field. `AppDatabase.kt` uses UID-scoped database names, `AppDao.kt` exposes unsynced submitted attempts, and `feature/quiz/.../offline/SyncManager.kt` schedules WorkManager. These facts do not prove encrypted local storage, entitlement revocation, safe downloads, snapshot stability or conflict handling. `app/src/androidTest/.../AttemptQueueTest.kt` exists but was not run. Prior Phase 11 found client-derived attempt time and no stable server question snapshot; official offline submission is not verified and must not be represented as secure or practice-only. Cached data/role/status/entitlements must not be trusted as current authorization. Server-authoritative attempts, revocation, cache content restrictions, retry/idempotency/conflict semantics, cleanup and user-visible state are blocking work. No offline code was changed in this phase.

## 32. Security and migration

### Confirmed code-level gaps

- `firestore.rules` permits any active authenticated account to read all `tests`, `batches` and `questions`; Creator-owned quiz/batch/question direct writes are broad. This fails draft/private/derived-field protections. `teamQuizRooms` root/member reads are also broad for active accounts. Do not deploy partial UI gates as security.
- Existing public homepage was locally narrowed for explicit published batch status; public quiz listings are suppressed while access-model work remains incomplete. Other endpoints and direct Rules are not fixed by that change.
- Attempt start/clock/state are not fully server-authoritative and grading reads current question data; account/entitlement and snapshot requirements are unresolved. See `PHASES11_13_PREFLIGHT.md`.
- `functions/key_envelope.js` is an unwired cryptographic building block, not production key persistence. KMS resource, IAM and review are missing; no plaintext fallback is authorized.
- Existing media parent-existence check and mocked tests do not establish Cloudinary private delivery or revoke signed URLs already issued. Payment signatures, webhook replay, support access, redaction and provider setup need end-to-end verification; this assessment does not assert they are broken or secure.
- `data/cache/.../Entities.kt` stores potentially protected material and attempt data locally; access revocation, device security and cleanup are not verified.

### Existing controls, with limits

`functions/access.js` and `handlers/auth.js` check canonical active status and role for protected callable flows; `functions/handlers/roles.js` contains transactional role/application operations. The code contains App Check configuration and rate limits, but Console enforcement, provider attestation and every endpoint's protection were not verified. Rules deny direct client writes to `enrollments`, `testAccess`, role logs, applications and staff grants; actual access/entitlement decisions still need emulator/integration tests. No secrets scan can prove absence of all credentials; a tracked-file name check found no matching `.env`, JKS, keystore or serviceAccount JSON paths. `app/google-services.json` is tracked Firebase client configuration, not an Admin service-account credential.

### Migration plan — execution blocked

No approved source schema/export, data ownership scope, mapping or production backup was supplied; no migration tool or run is claimed. Before tooling: (1) obtain explicit authorization, approved schema and synthetic fixtures; (2) inventory read-only source, classify credentials separately, and confirm retention/privacy and ownership; (3) map users/active statuses/roles and Creator history without elevating ambiguous accounts; (4) map quizzes, questions/private answers, sections, batches/membership with explicit `STANDALONE`/`BATCH_ONLY` and publication status; missing/unverified links or status stay unavailable for review, never auto-publish or grant access; (5) map purchases/entitlements, media and linked records without exposing secrets or deleting financial history; (6) approve idempotency keys, dry-run counts, duplicate/reject reports, checkpoints, rate limits and access controls; (7) create tested backup/restore and rollback runbook; (8) validate synthetic data and isolated emulator against approved mappings; (9) obtain separate written approval before any production read/write. Do not log raw records, tokens, keys or passwords. No destructive or live migration is authorized here.

## 33. QA matrix — evidence, not parity sign-off

| Area | State and evidence |
|---|---|
| Auth/session and roles | Node/unit and synthetic Auth emulator tests pass below. Android UI, providers, production App Check, Firestore Rules and device behavior unverified. |
| Profile and personal keys | Existing profile flows; public profile boundary and KMS-backed key management incomplete. `PROFILE_KEY_PHASE5.md`. |
| Discovery and authoring | Incomplete secure public catalog, access modes, Rules and server mutation migration. `DISCOVERY_PHASE6_AUDIT.md`, `SINGLE_QUIZ_PHASE7_AUDIT.md`. |
| Questions/import | Question privacy, authoring and import incomplete; strict parser is unwired and supports only tested subset. `QUESTION_EDITOR_PHASE8_AUDIT.md`, `QUESTION_PARSER_PHASE9.md`, `QUESTION_IMPORT_PHASE10_AUDIT.md`. |
| Attempts/results/batches | Security and snapshot gaps; incomplete. `PHASES11_13_PREFLIGHT.md`. |
| Purchases/live/chat/team/battle/materials/study | Partial existing code; acceptance and security unverified. `PHASES14_20_STATUS.md`. |
| Social/Creator/Admin/payment/media/AI/notifications | Partial existing code and targeted media fix; no full acceptance or provider verification. `PHASES21_30_STATUS.md`. |
| Offline/public web/release | Offline policy and revocation unverified; web visibility partial; release blocked. |
| Accessibility, device sizes, Hindi/English, performance/cost | Source string/class check only; no device, TalkBack, font scaling, UI or load tests. |

### Commands actually run in this turn

- `npm test --prefix functions`: **79 passed, 0 failed**. Node v22.22.3; mocked/unit tests, not deployed Functions or Rules proof.
- `bash /tmp/auth-emulator3.sh`: **2 passed, 0 failed**, synthetic Auth emulator on demo-quizx; not Firestore or provider verification.
- `bash /tmp/run-strict-parser.sh`: **5 methods passed**; `/tmp/run-role4.sh`: **3 passed**; `/tmp/run-auth3.sh`: **6 passed**. Temporary Kotlin 2.1.21 standalone runners strip JUnit annotations and invoke test methods; not Gradle/Android tests.
- `python3 scripts/check_android_sources.py`: **675 matching string keys, 443 unique class names**. `git diff --check`: passed. JDK 17.0.4.1.
- Firestore emulator JAR absent, Gradle 8.8 distribution partial and SDK missing in prior inspection. No Firestore/Storage Rules emulator, Functions emulator, Android unit/instrumentation, device, accessibility, payment, Cloudinary, KMS or production tests run in this turn.

## 34. Staged rollout and rollback plan — not executed

1. Close security and parity blockers in 32–33, run independent Firestore/Storage Rules and Functions emulators with synthetic users, and Android build/device tests. Approve visibility, access-mode/membership, question snapshots, payments, privacy and migration behavior. Inventory old-client compatibility; do not deploy Rules alone if they break supported clients or allow privileged bypasses.
2. Confirm approved isolated Firebase staging identifiers, app client config and project bindings. `staging` routes Auth/Firestore/Functions to emulators; debug/release are **not** proven safe sandboxes. Do not point staging tests to production. Confirm staging equivalents for Storage, App Check, payment/media mocks and IAM before testing.
3. Verify release signing and versioning using `app/build.gradle.kts` and `docs/RELEASE_SIGNING.md`: version name/code derived, release minified, release signing required except explicit unsigned CI build. No signed APK/AAB was generated or verified. Keep keystores and credentials out of Git/APK.
4. In an approved isolated environment, deploy reviewed indexes first, then coordinated version-compatible Functions/Rules and internal Android build according to the tested migration plan. This is a proposed sequence, not a production deployment instruction; actual backward compatibility and rollback ordering must be tested against concrete client versions. Verify Auth, active roles, entitlement, private media, notifications, offline failure and duplicate requests with synthetic accounts.
5. Test release Play Integrity attestation and provider configuration before any App Check enforcement. Debug provider must remain restricted to development; no Console configuration is asserted. Configure KMS CryptoKey and runtime identity/IAM only by separate approval.
6. Require verified backup/restore and migration dry-run, named owners, approvals and a release gate before any live rollout. Start with an internal track, then staged rollout with explicit stop thresholds approved by operators. Never claim any live URL/Cloudflare behavior or crawler policy is verified. Preserve existing hosting/security and `/llms.txt` policy; the file was not found in local `public/` during Phase 21–30 inspection.
7. Prepare versioned backend/Rules/index deployment artifacts, rollback compatibility and feature switches before rollout; reversing Rules can expose data and reversing schema/Functions can break newer clients. Restore data only from a verified backup under explicit approval. Android rollback requires halting rollout and releasing a compatible higher-version fix; installed APKs are not universally downgradable.
8. Assign support escalation and monitor crashes, function errors, Rules denials, payment reconciliation, media failure, notification retries, queue lag and usage/cost anomalies. Use aggregate thresholds and redact tokens, keys, sensitive search terms and personal/payment data. Monitoring configuration has not been verified.

**No-go checklist:** any unresolved broad reads/writes, attempt scoring or entitlement bypass; unverified migration/restore; missing release build/signing or Play Integrity tests; unverified KMS/media/payment setup; missing emulator/device/accessibility/security regression results; no approved staging and rollback. Do not deploy or publish based on this document.
