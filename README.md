# Quiz-X

Android app for paid + free mock-test prep, built on Firebase. Students enroll in batches, take timed tests, watch lessons (PDF / video / live), compete in 1v1 quiz battles and host-paced live quizzes, and earn coins. Creators publish content and get paid out via Razorpay.

Package: `com.studypur.quizx`. Min SDK 24, target SDK 35.

---

## Quick start

### Prerequisites

- Android Studio (Koala or newer)
- JDK 17
- Firebase project with: Auth (Phone + Email link), Firestore, Cloud Functions, Cloud Storage, Cloud Messaging, App Check (Play Integrity), Crashlytics, Performance Monitoring, Analytics
- Razorpay merchant account (test + live keys)
- Agora.io account (for live streaming)
- Google AI Studio key (for the AI doubt solver and question generator)

### Set up local credentials

1. Copy the example file:
   ```
   cp local.properties.example local.properties
   ```
2. Fill in real values for `AI_API_KEY`, `RAZORPAY_KEY_ID`, `AGORA_APP_ID`, and the release-signing fields. The example file documents what each is for.
3. Place your Firebase config: `app/google-services.json` (download from the Firebase console).
4. Configure server-side Razorpay secrets (the secret + webhook secret are NOT bundled with the APK):
   ```
   firebase functions:config:set \
     razorpay.key_id="rzp_test_..." \
     razorpay.key_secret="..." \
     razorpay.webhook_secret="..."
   ```

### Build and run

```bash
./gradlew :app:assembleDebug                # build debug APK
./gradlew :app:installDebug                 # install on connected device
./gradlew :app:bundleRelease                # build signed AAB for Play
./gradlew :app:lintDebug                    # lint
./gradlew :app:testDebugUnitTest            # JVM unit tests
./gradlew :app:connectedDebugAndroidTest    # Compose UI smoke tests (needs device)
```

### Deploy backend

```bash
cd functions && npm install && cd ..
firebase deploy --only functions,firestore:rules,firestore:indexes
```

### Run Firestore security-rules tests

```bash
cd firestore-tests
npm install
npm test                                    # spins up the emulator + runs Mocha suite
```

---

## Architecture

```
┌────────────────────────────────────────────┐
│  Compose UI (feature/* screens)            │
└──────────────┬─────────────────────────────┘
               │ Hilt VM injection
┌──────────────▼─────────────────────────────┐
│  ViewModels (data/* repos as deps)         │
└──────────────┬─────────────────────────────┘
               │
┌──────────────▼─────────────────────────────┐
│  Repository layer (data/{batch,user,...})  │
│  • Firestore reads via snapshot listeners  │
│  • Cloud Function callables for writes     │
└──────────────┬─────────────────────────────┘
               │
        ┌──────┴───────┐
        ▼              ▼
   Firestore     Cloud Functions
                 (App-Check enforced,
                  rate-limited)
```

**Single source of truth for sensitive ops** = Cloud Functions. The client never grades a test, never decides who gets enrolled, never writes its own score. See `firestore.rules` for the deny-by-default surface and `functions/index.js` for callables.

**Hilt DI** is wired through `QuizXApplication` (`@HiltAndroidApp`) and `MainActivity` (`@AndroidEntryPoint`). All `@HiltViewModel`s get `Firestore` / `Functions` / repos via `di/FirebaseModule.kt` and `di/RepositoryModule.kt`.

**Encrypted on-device storage**: session prefs (userId, role, sessionId) live in `EncryptedSharedPreferences` via `common/SecurePrefs.kt`. First-call migration moves any legacy plaintext prefs into the encrypted store automatically.

---

## Project structure

```
app/src/main/java/com/studypur/quizx/
├── api/             Result-typed facades over canonical engines
├── app/             MainActivity, Navigation, QuizXApplication
├── auth/            Phone OTP, email link, session management
├── common/          Logger, Analytics, AppScope, NetworkUtils, helpers
├── config/          AppConfig, FirebaseConfig, PaymentConfig
├── content/viewer/  Secure PDF, video, live stream viewers
├── creator/         Batch / quiz / question / content / earnings creator-side
├── data/            Repository layer (batch, user, bookmarks, notes, battle, live)
├── di/              Hilt modules (FirebaseModule, RepositoryModule)
├── legal/           Privacy Policy, Terms of Service, Refund Policy
├── live/            Live (host-paced) quiz feature
├── notification/    FCM service + send/receive
├── offline/         Room cache + WorkManager sync
├── owner/           Owner-only: analytics, users, reports, payouts, coupons, content moderation
├── payment/         Razorpay flow + ItemId + verification
├── result/          Result model, view, analysis
├── student/         Battle, bookmarks, notes, dashboard, profile, gamification, etc.
├── test_engine/     StartTest, SubmitTest, TimerManager
└── ui/              Theme, state (Loading/Empty/Error), Snackbar host
```

```
functions/index.js   25+ App-Check-enforced callables + Razorpay webhook
firestore.rules      Deny-by-default + per-collection rules
firestore.indexes.json   Composite indexes for all queries the app issues
firestore-tests/     Mocha + @firebase/rules-unit-testing suite (~40 tests)
```

---

## Versioning

`version.properties` at the repo root is the single source of truth. Edit `major` / `minor` / `patch` by hand using semver. Gradle derives:

- `versionName` = `"<major>.<minor>.<patch>"`
- `versionCode` = `(major-1)*1_000_000 + minor*10_000 + patch*100 + buildOffset + 1` (starts at **1** for v1.0.0 and increases strictly per release; `major` must be >= 1)

`buildOffset` is for hot-fix re-uploads under the same semver release. Reset to 0 whenever you bump major/minor/patch. Released versions are tracked in [CHANGELOG.md](CHANGELOG.md) — current release is **v1.0.0**.

---

## Observability

- **Logger** (`common/Logger.kt`) — only logging entry point. Forwards `i/w/e` to Crashlytics (breadcrumbs + non-fatal exceptions). Strips `Log.d`/`Log.v` from release builds via R8.
- **Analytics** (`common/Analytics.kt`) — typed event facade. Use `Analytics.batchView(...)` etc., not `FirebaseAnalytics.logEvent("...")`.
- **Crash context keys** auto-attached: `userId`, `role`, `app_version`, `debug_build`, `is_offline`, `screen` (live).

---

## Security

- **App Check** (Play Integrity) enforced on every callable function via the shared `callable = functions.runWith({ enforceAppCheck: true }).https` constant
- **`questionsPrivate` collection** holds correct answers + explanations; rules deny client read; only `submitTestAttempt` (admin SDK) reads it
- **Server-side scoring** for every test, battle, and live answer
- **Rate-limit buckets** in `rateLimits/{action}__{userId}__{window}` keep abusive callers in check; clients can't read or write these
- **Session pinning** — `users/{uid}.activeSessions` tracks current device sessionIds; `SessionManager.validateSession` boots stale sessions
- **FLAG_SECURE** scoped to protected viewers only (PDF / video / live / take-quiz) — not global, so users can still screenshot referral codes and results

---

## Testing

- **Unit tests** (`app/src/test/...`) — UserRole / ItemId / ContentType / QuestionParser / Battle / Live / Utils
- **UI smoke tests** (`app/src/androidTest/...`) — Compose tests for `LoadingState` / `EmptyState` / `ErrorState`
- **Rules tests** (`firestore-tests/...`) — emulator-driven Mocha suite covering users / questionsPrivate / results / enrollments / coupons / payments / creatorRequests / bookmarks / notes / battles / battleQueue / liveSessions

---

## CI

`.github/workflows/ci.yml` runs three jobs on every push / PR to `main` and `dev`:

- **android** — lint + JVM unit tests, uploads reports as artifacts
- **firestore-rules** — boots the Firestore emulator, runs the Mocha suite
- **functions** — syntax-checks all Cloud Function JS files and runs the homepage handler unit tests (Node.js 22)

CI does NOT build a signed release APK (no keystore in CI by default). Add a separate manually-triggered workflow with secrets when you're ready to ship.

---

## Localization

Currently shipped: English (`values/`) + Hindi (`values-hi/`). `xml/locales_config.xml` declares the supported locales so Android's per-app language picker works.

Most strings are still inline in Composables; a meaningful subset (~70 strings) covering nav, auth, common actions, dashboard, profile, and notifications is extracted as a starting pattern. Migrating the rest is a follow-up sweep.

---

## Legal

User-facing legal screens live in `app/src/main/java/com/studypur/quizx/legal/`. The text is a **starting template only** — have counsel review for your jurisdiction before publishing. Account deletion (`Profile → Delete Account`) is wired end-to-end and required by Google Play policy.

---

## License

Proprietary. All rights reserved by Studypur. Unauthorised redistribution of the app or its content is prohibited.
