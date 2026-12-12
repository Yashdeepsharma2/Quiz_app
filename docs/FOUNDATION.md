# Quiz-X | Foundation checks

This is the existing Gradle root, not a new app. Use the current wrapper (8.8), JDK 17 and Android SDK 35. `:app` is the only application, `com.studypur.quizx`. Keep the established API 24 minimum and API 35 compile/target levels; the application convention sets target and the common convention sets compile/min. AGP 8.6.1 supports API 35 and Kotlin 2.1.21. Both Gradle builds must agree on plugin versions. Kotlin's matching Compose plugin replaces the old compiler extension; KSP 2.1.21-2.0.1 processes Hilt 2.56.2 and Room 2.7.2. No schema change intended; check exported schemas before release.

Keep existing module boundaries: `:feature:*` Compose screens + ViewModels/StateFlow, `:data:*` repositories and Room (`:data:cache`), `:test-engine` domain, `:common` shared utilities and AppScope, `:core-ui` theme, LoadPhase and UI states, `:core-firebase` Hilt bindings, app scope (SupervisorJob + Dispatchers.Default), telemetry and SDKs. `:app` owns navigation. Use Kotlin Result or LoadPhase instead of introducing another wrapper. Compose BOM 2024.01.00 includes Material 3. Navigation Compose 2.7.7, coroutines 1.7.3, Coil 2.5.0, Media3 1.5.1, Firebase BoM 34.7.0. No new permissions. Existing features already declare additional permissions.

## Build vs run

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --no-daemon
python3 scripts/check_android_sources.py
```

JUnit 4.13.2 + coroutines-test, Android Lint and the repository's source checks; no new formatter. `FoundationTest` requires neither a device nor a signed-in user. Building is not a request to launch the product.

- **Debug** uses the debug App Check provider. **Release** uses Play Integrity; no emulator source or debug provider. Both use normal Google Services client configuration and **are not local sandboxes**. The existing tracked `app/google-services.json` is client metadata, not an Admin key. Do not add another tracked client file. Do not launch against real services as part of these checks. Never share debug tokens/logcat. App Check registration, enforcement and signing are separate, unverified steps.
- **Staging** is the emulator-only path for Auth, Firestore and Functions. Requires an independently approved local `app/src/staging/google-services.json` for `demo-quizx` and the existing package. This is an offline demo ID, not a project to create. No such file is supplied or generated here. Without it, skip staging; do not substitute live config. Gradle checks the file and startup checks the resolved project before initializing Firebase. No App Check bypass is added to server code. Analytics, performance, crash collection and FCM auto-init are disabled in this variant. Other product SDKs and explicit network calls are **not** emulated. Use disposable, clean device data (same application ID), no user accounts or provider operations.
- Android Virtual Device: `./gradlew :app:assembleStaging`; `10.0.2.2` routes to the workstation loopback. Physical USB device: run `adb reverse tcp:9099 tcp:9099`, `adb reverse tcp:8080 tcp:8080`, `adb reverse tcp:5001 tcp:5001` and build with `./gradlew :app:assembleStaging -Pquizx.emulatorHost=127.0.0.1`. Only these two hosts allow cleartext in staging. Never expose emulator ports to the public network.

## Backend and tests

Node 22, JavaScript CommonJS (`require`/`exports`), Functions SDK 7.2.5, Admin 13.8.0, Firebase CLI 13.35.1 from `firestore-tests`. Exact direct pins + both npm locks. `functions/index.js` retains existing exports; `functions/bootstrap.js` initializes Admin once using the runtime identity. Do not load provider credentials for baseline tests.

```sh
npm ci --prefix functions --ignore-scripts --no-audit --no-fund
npm ci --prefix firestore-tests --ignore-scripts --no-audit --no-fund
npm run test:foundation --prefix functions
npm test --prefix functions
node --check firestore-tests/foundation.test.js
npm run test:foundation --prefix firestore-tests
```

The last command requires Java and the Firebase CLI emulator JAR download/cache. Use a disposable Firestore emulator with port 8080 free. The test loads the existing rules and the baseline policy serially, seeds only synthetic documents with rules disabled, and checks denied get/list/create/update/delete for anonymous and ordinary authenticated contexts. Never target a persistent instance. Node `--check` is syntax validation, not ESLint.

For manual local Auth/Firestore testing **instead of** the automated test:

```sh
firestore-tests/node_modules/.bin/firebase emulators:start --config firebase.foundation.json --project demo-quizx --only auth,firestore
```

`firebase.foundation.json` uses `firestore-tests/foundation.rules` (deny every client path) and the existing indexes. It intentionally does not start product Functions or load their local environment. The existing `firebase.json` is a different integration profile: Auth 9099, Firestore 8080, Functions 5001 (`nodejs22`), with feature-specific grants and an unmatched-path deny. For later integration in a clean checkout with no real credentials, the CLI selector is `emulators:start --config firebase.json --project demo-quizx --only auth,firestore,functions`. Do not run both profiles together. A demo ID does **not** sandbox third-party HTTP requests. Admin bypasses client rules; authorization, entitlements, rule exceptions and App Check need feature-specific tests. Never deploy the foundation profile.

## Configuration boundaries

`functions/.env.example` and `.env.local.example` are nonsecret templates; `.secret.local.example` contains **empty slots**, not credentials. Keep them empty for baseline checks. Use runtime-managed identity for Admin, server-side Secret Manager bindings for future provider secrets and ignored emulator overrides with synthetic values only. No private keys in the repo, APK, resources, assets, logs or chat. Ignore rules do not remove already tracked files or stop Android packaging local assets. Release telemetry omits arbitrary log messages, exception details, user IDs, checkout parameters and free text; never pass secrets even to debug logging. Review merged manifests, APK contents and SDK telemetry independently before distribution.
