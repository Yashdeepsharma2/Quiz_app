# Changelog

All notable changes to QuizX are documented here. Versions follow
[Semantic Versioning](https://semver.org/). The Android build reads
`version.properties` (single source of truth); Cloud Functions and the
rules-test suite carry their own `package.json` versions. All three are
released together and stay in sync at **v1.0.0**.

## [1.0.0] - 2026-11-15

First v1 release of QuizX.

### Android app (`com.studypur.quizx`)
- `versionName` "1.0.0", `versionCode` **1**, derived from `version.properties`
  (`(major - 1) * 1_000_000 + minor * 10_000 + patch * 100 + buildOffset + 1`);
  surfaced at runtime via `AppConfig.versionName` / `AppConfig.buildLabel`
  (`"1.0.0 (1)"`).
- Min SDK 24, target SDK 35. Encrypted on-device session storage
  (`EncryptedSharedPreferences`), App Check (Play Integrity) enforced,
  server-side scoring for every test / battle / live answer.
- Play-signed AAB pipeline via `.github/workflows/release.yml` (trigger:
  `v*` tag or manual dispatch).

### Backend
- Cloud Functions `1.0.0` — 25+ App-Check-enforced callables, Razorpay
  orders/verification/webhooks/payouts, AI doubt solver + question
  generator (Gemini, server-side), Agora token signing, FCM routing,
  rate-limit buckets, audit logging, public homepage + Open Graph
  share cards.
- Firestore rules + composite indexes deny-by-default; security-rules
  test suite (`firestore-tests`) is `1.0.0`.

### Tooling / repo hygiene
- Local demo-database preview server for the public web surface
  (`scripts/preview/`) — serves the real homepage handler with seeded
  demo banners/batches/tests, no Firebase project required.
- One-off codegen helpers moved from repo root to `scripts/codegen/`.
- `firestore-tests/node_modules/` and Firebase emulator debug logs are
  gitignored.
- `deploy-firebase.yml`: Node 18 → 22 (matches functions runtime
  `nodejs22`); service-account env expression collapsed to a single
  line (previously multi-line, which strict YAML parsers reject).

[1.0.0]: https://github.com/Yashdeepsharma2/Quiz_app/releases/tag/v1.0.0
