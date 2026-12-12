# Release signing

How to build a Play-Store-ready APK / AAB locally and from CI.

Release packaging requires a configured release keystore. CI can explicitly opt into unsigned R8 verification using `-PunsignedCiBuild=true`. There is no debug signing fallback.

## Generate the production keystore (one-time)

```bash
keytool -genkey -v \
  -keystore quizx-release.jks \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -alias quizx
```

You'll be prompted for two passwords (store + key) and your
organisation details. Store the keystore and passwords securely with an
approved backup and access policy. For an existing app, do not generate a
replacement blindly: confirm Play App Signing and the current upload-key
recovery process before changing keys.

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

## CI signed builds

The default CI workflow (`.github/workflows/ci.yml`) only verifies
that release builds compile + shrink — it doesn't have access to the
production keystore and the resulting APK is unsigned (unusable
for distribution).

To produce real signed artifacts from CI, set these GitHub Actions
secrets in **Settings → Secrets and variables → Actions**:

| Secret | Value |
|---|---|
| `RAZORPAY_KEY_ID` | Public checkout ID matching the backend environment |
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

For a Play App Signing-enabled app, an upload-key reset may be requested
through Play Console; the app-signing key is distinct. Confirm the current
Play policy and app-specific configuration before any change. If an upload
keystore is compromised:

1. Use Play Console → Setup → App signing to request an upload-key
   reset (the app-signing key, which Play Store actually signs your
   APKs with, is separate from the upload key on Play App Signing-
   enabled apps; rotating the upload key is supported only on those).
2. Generate a new upload keystore (same `keytool` command above with
   a different filename).
3. Send Play the new public certificate (`keytool -export`).
4. Wait for Play approval; timing is not guaranteed.
5. Update `RELEASE_KEYSTORE_BASE64` + passwords in GitHub secrets.

If the app is not enrolled in Play App Signing, update signing and key
rotation depend on the app's signing history and platform policies; verify
those before taking action. Never create or replace a live key as part of a
local test.

## Sanity checks

After a signed build, verify the APK signature:

```bash
$ANDROID_SDK_ROOT/build-tools/<latest>/apksigner verify --print-certs \
  app/build/outputs/apk/release/app-release.apk
```

The output must show your CN / OU values, NOT `Android Debug`. If it
shows `Android Debug` your `local.properties` isn't being read; check
that `KEYSTORE_FILE` resolves to a real file from the repo root.
