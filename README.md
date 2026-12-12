# Quiz-X

**An Android quiz and learning app built with Kotlin, Jetpack Compose and Firebase.**

[Getting started](#getting-started) · [Testing](#testing) · [Project structure](#project-structure) · [Security & release](#security--release) · [Documentation](#documentation)

---

> **Status: work in progress — not release-ready.** Several authorization, entitlement, attempt and migration safeguards are incomplete. Some policies and the strict question parser are not yet connected to production flows. Passing unit tests is not a security or release certification. See [release readiness](docs/RELEASE_READINESS_POINT21.md).

## At a glance

| | |
|---|---|
| **Application ID** | `com.studypur.quizx` |
| **Android** | Minimum API 24 (Android 7.0); compile and target API 35 (Android 15) |
| **Client** | Kotlin, Jetpack Compose, Material 3, Hilt, Room and WorkManager |
| **Backend** | Node.js 22, Firebase Authentication, Firestore, Cloud Functions and Storage |
| **Build tools** | JDK 17, Gradle wrapper 8.8 and Android SDK platform 35 |

The repository contains student, creator and owner experiences for quizzes, batches, study tools and live sessions, plus integrations for payments, media and AI. **Their presence in the code does not mean every flow is complete or verified.** In particular, public discovery, access modes, user API-key storage, secure attempt timing and offline behavior need further work.

## Staging APK (emulator testing only)

A [staging APK build artifact](https://github.com/Yashdeepsharma2/Quiz_app/actions/runs/48964488810) is available from the run's **Artifacts** section until 19 December 2026. GitHub sign-in and repository access may be required; this is not a permanent universal download link.

This build uses a synthetic Firebase client and expects local emulators. It is not a production release or verified for normal phone use; Storage and other external SDKs are not fully sandboxed. Do not use real accounts or provider operations. See the staging setup below.

## Getting started

### 1. Prepare the tools

Install JDK 17, Node.js 22, Android SDK platform 35 and Android SDK build tools. The wrapper downloads Gradle 8.8 on first use and dependencies require access to the configured Gradle repositories. Set `ANDROID_HOME` or the SDK path in the ignored `local.properties` file.

```bash
python3 scripts/check_build_environment.py
```

This read-only preflight checks several local prerequisites; it does **not** verify all SDK tools, licenses, artifact integrity, network access or build compatibility. It exits nonzero if a checked prerequisite is missing. See [build environment notes](docs/BUILD_ENVIRONMENT_STEP1.md).

### 2. Use an isolated development environment

The project includes a `staging` build type intended for local emulator testing. It requires an ignored `app/src/staging/google-services.json` whose project ID is `demo-quizx` and package is `com.studypur.quizx`. The [staging APK workflow](.github/workflows/staging-apk.yml) shows the shape of a **synthetic, non-functional** demo client configuration. It is not a production Firebase project or a service-account key.

The staging app routes **Auth, Firestore and Functions** to local emulators. It does **not** sandbox Storage or every other SDK and external network request. Use disposable device data, no real user accounts and no real provider operations. Debug and release builds are not emulator sandboxes and can use the repository's normal Firebase client configuration.

For an Android Virtual Device, staging uses `10.0.2.2` to reach the host. For a physical USB device, configure `adb reverse` for the emulator ports and use `-Pquizx.emulatorHost=127.0.0.1`. See [foundation setup](docs/FOUNDATION.md) for details and limitations.

```bash
# Build only; does not start emulators or launch the app
./gradlew :app:assembleStaging :app:lintStaging --no-daemon
```

A successful build does not prove that the app or emulator connections work. Gradle and Android builds were not verified in the earlier restricted sandbox; run and inspect them in your own environment.

### 3. Configure credentials safely

- Never commit or share service-account JSON, private keys, passwords, API keys, signing keystores or real user data.
- Keep local configuration in ignored files. `scripts/setup_local_config.py` creates local files from templates without overwriting existing files; review the templates before use.
- Provider secrets belong in an appropriately configured backend secret store, not the Android APK. Do not supply production credentials to local tests.
- Personal AI-key persistence is **not enabled**: the envelope-encryption helper is unwired and needs approved KMS configuration, authorization and security review. There is no approved plaintext fallback.

## Testing

Install the two Node dependency sets in an environment with approved network access:

```bash
npm ci --prefix functions --ignore-scripts --no-audit --no-fund
npm ci --prefix firestore-tests --ignore-scripts --no-audit --no-fund
```

| Check | Command | Scope |
|---|---|---|
| Backend unit tests | `npm test --prefix functions` | Node tests, including mocked dependencies; not deployed Functions |
| Auth tests | `npm run test:auth --prefix firestore-tests` | Auth emulator and synthetic identities |
| Firestore Rules | `npm run test:rules --prefix firestore-tests` | Product Firestore Rules against the emulator |
| Foundation Rules | `npm run test:foundation --prefix firestore-tests` | Focused baseline Rules tests |
| Source consistency | `python3 scripts/check_android_sources.py` | String-key and class-name checks, not an Android build |
| Script tests | `python3 -m unittest discover -s scripts/tests -v` | Local diagnostics and selected contrast checks |

Run emulator suites **sequentially** to avoid port conflicts. The Firebase CLI uses demo project `demo-quizx`; Java and the official emulator downloads or a verified local cache are required. `firebase.foundation.json` binds Auth and Firestore to loopback and uses deny-all foundation Rules. The separate `firebase.json` profile includes product Rules and Functions configuration; emulators do not automatically isolate third-party HTTP calls. Review tests before running broader integration suites and keep real credentials out of the environment.

The Firestore Rules suite does not cover all access paths. Storage Rules, actual callable/App Check enforcement, Android device behavior, payments, media delivery and provider integrations require additional testing. The [release assessment](docs/RELEASE_READINESS_POINT21.md) and [progress reports](#documentation) distinguish completed checks from remaining work.

## Project structure

```text
app/                 Android application, navigation and build variants
common/              Shared models and utilities
core-ui/             Compose theme, reusable UI and localized resources
core-firebase/       Firebase bindings, authentication and session support
data/                Feature repositories and local cache
feature/             Student, creator and owner features
functions/           Firebase Cloud Functions handlers and Node tests
test-engine/         Quiz attempt and result components
firestore-tests/     Emulator-backed Rules and handler tests
firestore.rules      Product Firestore Rules
storage.rules        Product Storage Rules
docs/                Setup, audit and readiness notes
```

Client repositories still contain direct Firestore access in several areas. Callable checks, UI gates and isolated policy helpers must not be assumed to protect every direct read or write.

## Security & release

**Do not deploy, publish, migrate production data or run provider operations based on this README.** The current release decision is **NO-GO** until the outstanding access-control, attempt, provider, migration and device-test gates are resolved and separately approved.

The repository contains CI workflows for Android checks and APK builds, plus manually triggered deployment and signing workflows. Their configuration is not evidence of a successful run, and debug/staging artifacts are not Play Store releases. A signed release needs separately approved signing configuration and artifact verification; never replace an existing app's signing key without checking its Play signing setup.

## Documentation

- [Build environment and emulator setup](docs/BUILD_ENVIRONMENT_STEP1.md)
- [Foundation setup and configuration boundaries](docs/FOUNDATION.md)
- [Authentication and sessions](docs/AUTH_SESSION.md) · [Roles](docs/ROLES.md)
- [Profile and personal API keys](docs/PROFILE_KEY_PHASE5.md)
- [Quiz discovery and access audit](docs/DISCOVERY_PHASE6_AUDIT.md)
- [Points 6–10](docs/POINTS6_10_PROGRESS.md) · [11–15](docs/POINTS11_15_PROGRESS.md) · [16–20](docs/POINTS16_20_PROGRESS.md)
- [Release readiness](docs/RELEASE_READINESS_POINT21.md) · [Signing notes](docs/RELEASE_SIGNING.md)

Some documents record historical test runs and may describe earlier blockers before a follow-up section. Verify the current environment and latest results before relying on them.
