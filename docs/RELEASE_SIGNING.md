# Release signing

How to build a Play-Store-ready APK / AAB locally and from CI.

The `app/build.gradle.kts` release config is **tolerant of a missing
keystore** — when no `keystore.jks` is on disk the build script falls
back to the debug signing config, which is enough for CI to verify
that R8 + ProGuard succeed but produces an APK Play Store will reject.
For real releases you need the production keystore wired in.

## Generate the production keystore (one-time)

```bash
keytool -genkey -v \
  -keystore quizx-release.jks \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -alias quizx
```

You'll be prompted for two passwords (store + key) and your
organisation details. **Save the keystore + both passwords in 1Password
or equivalent**. Lose the keystore and you can never publish an
update to that Play Store listing again.

## Local signed builds

Drop the keystore into the repo root as `quizx-release.jks` (it's
gitignored) and add this to `local.properties` (also gitignored):

```properties
KEYSTORE_FILE=quizx-release.jks
KEYSTORE_PASSWORD=<store password>
KEY_ALIAS=quizx
KEY_PASSWORD=<key password>
```

Then:

```bash
./gradlew :app:assembleRelease           # signed APK at app/build/outputs/apk/release/
./gradlew :app:bundleRelease             # signed AAB at app/build/outputs/bundle/release/
```

The build script's `hasReleaseKeystore` flag (see
`app/build.gradle.kts`) detects the keystore + non-empty store
password and wires the real signing config; if either is missing it
silently falls back to debug signing.

## CI signed builds

The default CI workflow (`.github/workflows/ci.yml`) only verifies
that release builds compile + shrink — it doesn't have access to the
production keystore and the resulting APK is debug-signed (unusable
for distribution).

To produce real signed artifacts from CI, set these GitHub Actions
secrets in **Settings → Secrets and variables → Actions**:

| Secret | Value |
|---|---|
| `RELEASE_KEYSTORE_BASE64` | `base64 -w 0 quizx-release.jks` output |
| `RELEASE_KEYSTORE_PASSWORD` | store password from keystore generation |
| `RELEASE_KEY_ALIAS` | `quizx` (or your alias) |
| `RELEASE_KEY_PASSWORD` | key password from keystore generation |

The base64 trick is needed because GitHub Actions secrets must be
plain text — base64 lets us round-trip a binary keystore through that
constraint.

The `release.yml` workflow (manual + tag-triggered) decodes the
keystore, writes it to disk, populates `local.properties`, runs
`./gradlew :app:bundleRelease`, and uploads the signed AAB as a
workflow artifact. From there you can hand the AAB to Play Console
manually or wire a follow-up step that uploads via `gradle-play-publisher`.

## Rotating signing keys

You **cannot** rotate the upload key once a Play Store listing has
shipped. If the production keystore is compromised:

1. Use Play Console → Setup → App signing to request an upload-key
   reset (the app-signing key, which Play Store actually signs your
   APKs with, is separate from the upload key on Play App Signing-
   enabled apps; rotating the upload key is supported only on those).
2. Generate a new upload keystore (same `keytool` command above with
   a different filename).
3. Send Play the new public certificate (`keytool -export`).
4. Wait for Play approval (1-3 days).
5. Update `RELEASE_KEYSTORE_BASE64` + passwords in GitHub secrets.

If the app is NOT enrolled in Play App Signing, key rotation is
impossible — every future update must be signed with the original
keystore. **Enrol in Play App Signing the first time you publish.**

## Sanity checks

After a signed build, verify the APK signature:

```bash
$ANDROID_SDK_ROOT/build-tools/<latest>/apksigner verify --print-certs \
  app/build/outputs/apk/release/app-release.apk
```

The output must show your CN / OU values, NOT `Android Debug`. If it
shows `Android Debug` your `local.properties` isn't being read; check
that `KEYSTORE_FILE` resolves to a real file from the repo root.
