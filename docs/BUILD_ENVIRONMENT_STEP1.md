# Step 1 — build and test environment

Local preflight on branch `arena/d7ec6b80-quiz-app`; no deployment or production data access. Use `python3 scripts/check_build_environment.py` for a read-only availability check. A present binary is not verified merely by that check; obtain official artifacts and validate their checksum through approved channels. It never prints the contents of local settings or credentials. It honors `GRADLE_USER_HOME`, `ANDROID_HOME`, `ANDROID_SDK_ROOT`, `FIREBASE_EMULATORS_PATH`, and `local.properties`' `sdk.dir`. It checks only the standard paths, platform 35, cached Gradle distribution, emulator JAR presence and isolated staging client's project/package—not all dependencies, build tools, licenses, network connectivity, integrity or runtime compatibility.

## Current blockers

- JDK 17 and Node 22 are present. Official Gradle 8.8 wrapper download from `services.gradle.org` fails TLS in this sandbox; GitHub release redirects to `objects.githubusercontent.com`, which is also unreachable. Wrapper cache contains partial files only. `google()`/`mavenCentral()` dependency repositories may remain inaccessible even if the distribution is supplied.
- Android SDK platform 35 was not found. Install the official Android SDK platform 35 and matching tools in an environment with approved network access and configure `ANDROID_HOME` or ignored `local.properties` (`sdk.dir`). Do not commit SDK or machine-specific config.
- Firebase CLI 13.35.1 expects official Firestore emulator **1.19.8** under `$HOME/.cache/firebase/emulators/` (or `FIREBASE_EMULATORS_PATH`). It is missing and its Google Storage download host is unavailable here. Supply the verified official artifact through an approved channel; a third-party emulator is not proof of Firestore Rules compatibility.
- `app/src/staging/google-services.json` is absent and ignored. The app requires an explicitly approved `demo-quizx` client configuration for `com.studypur.quizx`; do not insert a real project/client file, credentials or service-account key. `staging` routes only Auth, Firestore and Functions to emulators; it does not sandbox every SDK or third-party network request. Debug and release are not safe sandboxes.

## Verification after environment is available

1. `python3 scripts/check_build_environment.py`; verify SDK tools/licenses, official artifact integrity and approved staging config separately.
2. `./gradlew :app:assembleStaging :app:lintStaging --no-daemon` using disposable demo-only data. `:app:assembleDebug` does not imply isolated Firebase; do not run it against live services. Compile/test tasks alone do not deploy.
3. In a clean isolated environment, run `CI=true FIREBASE_CLI_DISABLE_UPDATE_CHECK=true npm run test:rules --prefix firestore-tests`, then `npm run test:handlers --prefix firestore-tests` under the same isolated environment. Review the tests and dependencies first: emulators do not automatically sandbox external HTTP calls. Never run against production or real provider keys.
4. Run Android unit/instrumentation tests and document device/API, language, App Check/provider and results. No device/emulator visual verification is implied by host tests.

## Checks completed locally

- `npm test --prefix functions`: 79/79 passed; unit/mocked tests only.
- `env -i PATH="$PATH" HOME="$HOME" CI=true FIREBASE_CLI_DISABLE_UPDATE_CHECK=true npm run test:auth --prefix firestore-tests`: 2/2 passed on Auth emulator demo-quizx, not Firestore/Functions emulator.
- `bash scripts/run_pure_kotlin_tests.sh`: 14 pure Kotlin methods passed. Set `KOTLINC_HOME` to Kotlin 2.1.21 with coroutines; default is a temporary installation that may disappear. Script copies tests to a temporary directory, removes JUnit annotations and invokes selected methods; this is **not** a Gradle, JUnit, Compose or Android run.
- `python3 -m unittest discover -s scripts/tests -p 'test_theme_contrast.py' -v`: 2 passed. `python3 scripts/check_android_sources.py`: 676 matching string keys / 444 unique class names; `git diff --check`: passed.

The Android build, lint, Firestore/Storage Rules and Functions emulator suites remain unrun here. All existing worktree changes were preserved. This step is **not complete** until the missing environment is available and these tests actually run.

## Supplying the Firestore emulator without network access

If an authorized network can fetch the **official** `cloud-firestore-emulator-v1.19.8.jar`, provide that file to this workspace and run:

```bash
python3 scripts/install_firestore_emulator.py /path/to/cloud-firestore-emulator-v1.19.8.jar
python3 scripts/check_build_environment.py
```

The local installer performs no network request and does not execute the JAR. It checks the 63,634,791-byte size, JAR format and MD5 `9b43a6daa590678de9b7df6d68260395` specified in the locally installed Firebase CLI 13.35.1, then copies atomically without overwriting a different cached file. MD5/size are compatibility checks, **not** a publisher signature; obtain the file from an official trusted channel. It honors `FIREBASE_EMULATORS_PATH`; cache files outside the workspace may not survive a sandbox reset. Do not commit the binary. After installation, use the isolated demo test commands above and report actual outcomes; no data is migrated or deployed.

## Firestore emulator available — follow-up

The user supplied the JAR in chunks. The reassembled file matched the Firebase CLI 13.35.1 expected 63,634,791 bytes and MD5 `9b43a6daa590678de9b7df6d68260395`, and was installed in the local emulator cache; MD5 is not a publisher signature. The cache is outside the persistent workspace and may need to be restored after a sandbox reset. This supersedes the missing Firestore JAR blocker above for the current sandbox.

With an empty environment except PATH, HOME, CI and Firebase CLI update check settings, `npm run test:foundation --prefix firestore-tests` passed **8/8** on the `demo-quizx` Firestore emulator. The suite loads both `firestore.rules` and the deny-all foundation rules for specific tests, not a complete security audit.

`npm run test:rules --prefix firestore-tests` produced **69 passing, 2 failing**. At `firestore-tests/rules.test.js:234`, an expected-denial assertion uses the earlier `reportRef` rather than a reference bound to `otherDb` (line 233); the result alone cannot establish a report access vulnerability. At line 682, a non-host student successfully read another live session participant despite a denial expectation; investigate the live session Rules and intended policy before changing code. No Rules or tests were changed as part of emulator setup. No production calls or deployment were performed. Functions emulator and Storage Rules remain unverified, as do Android build and lint.

## Follow-up: two failing Rules tests

The report test now constructs the creator and other-student document references using their respective authenticated Firestore clients. Live participant reads now require an existing parent session and either self access, host access, or active membership (only host/active membership may list); this preserves the existing student and host leaderboard query for active members while denying non-members, departed-member listing and orphan rows. Emulator tests cover the existing ordered leaderboard query, non-member, departed member, host, self and missing parent. Participant documents remain fully visible to active members and hosts, not a separate sanitized projection; root session documents remain broadly readable, and overall live-session security has not been audited or fixed by this change.

Retest: `test:rules` **73 passing**, `test:foundation` **8 passing**, Node Functions unit/mocked suite **79 passing**. Android SDK/build remains unavailable, so the Android leaderboard integration was inspected but not built or device-tested. Rules changes are local only; nothing has been deployed.

## Demo staging client — follow-up

A local ignored `app/src/staging/google-services.json` has been created with synthetic `demo-quizx` metadata and a deliberately non-functional placeholder API key, for `com.studypur.quizx`. The read-only preflight recognizes the project/package. This supersedes the missing-client blocker above in the current workspace. It contains no live Firebase project credentials, does not register a project or make a network call, and must not be used for production. Ignored files may not persist across environment resets and must be recreated locally if missing. A preflight match does not validate Google Services plugin processing, actual app startup or emulator connectivity; Gradle/SDK blockers prevent those checks. Staging routes only Auth, Firestore and Functions to emulators; Storage and other services/SDKs are not fully sandboxed. Continue using disposable devices and no provider operations.
