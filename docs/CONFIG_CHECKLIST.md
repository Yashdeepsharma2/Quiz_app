# Quiz-X configuration checklist

Run `python3 scripts/setup_local_config.py` after cloning. It creates missing files only and never overwrites local settings. The generated files are ignored by Git. Templates contain no credentials.

## Local files

- `.env` is the private local input. After editing it, run `node scripts/sync_local_env.js` with Node 22. Non-empty credentials replace the corresponding emulator settings; only the public Razorpay test ID goes into Android. Blank entries do not erase prior values. Do not source this file in a shell.
- `.firebaserc` defaults to `demo-quizx` for testing. The `android` alias references the project in `app/google-services.json` when available. This does not redirect Android to emulators. Always select the intended project explicitly for deployment.
- `functions/.env` holds optional public site settings and the `GEMINI_MODEL` override. `functions/.env.local` overrides them in the Functions emulator.
- `functions/.secret.local` holds private emulator overrides. Never commit it.
- `local.properties` is the Android build configuration, not a backend credentials file.

## Android

- [x] `app/google-services.json`, `local.properties.example`, `gradle.properties`, `version.properties` are present.
- [ ] For local checkout testing, set `RAZORPAY_KEY_ID` to the public **test** key ID. The CI debug workflow does not inject it. An empty ID prevents checkout, not debug packaging.
- [ ] For a **new** upload identity only, run `bash scripts/create_upload_key.sh` interactively on a trusted computer and back up the key. For a local signed release only, configure `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Use the existing upload key if applicable. Debug signing needs none of them.

## Firebase Functions

- [x] `firebase.json`, `firestore.rules`, `firestore.indexes.json`, `storage.rules` are present.
- [ ] The following names are bound in `functions/index.js`. Use `.secret.local` for local Functions emulator overrides and Firebase Secret Manager for deployment. Remote values have not been verified.
  - Razorpay orders, verification, refunds and subscriptions: `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`.
  - Signed payment events: `RAZORPAY_WEBHOOK_SECRET`.
  - Gemini: `GEMINI_API_KEY`.
  - Cloudinary: `CLOUDINARY_URL1` through `CLOUDINARY_URL7` (see below).
  - Optional Agora live classes: `AGORA_APP_ID`, `AGORA_APP_CERTIFICATE`.
- Optional: `QUIZX_PUBLIC_ORIGIN` or `PUBLIC_SITE_URL` optionally sets the public URL. `GCLOUD_PROJECT` / `GCP_PROJECT` normally come from the runtime. `.firebaserc` is optional when passing `--project` explicitly.

## GitHub Actions — verify in Settings, not confirmed missing

The integration cannot list repository secrets (HTTP 403). Check **Settings → Secrets and variables → Actions** and any deployment environments.

- Release workflow: `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`, `RAZORPAY_KEY_ID`.
- Firebase deployment: `FIREBASE_PROJECT_ID_STAGING`, `FIREBASE_SERVICE_ACCOUNT_STAGING`, `FIREBASE_PROJECT_ID_PROD`, `FIREBASE_SERVICE_ACCOUNT_PROD`.

## Recovery and safety

Check the original development machine's hidden files, IDE Local History, backups, password manager and Firebase Secret Manager. GitHub Actions secrets cannot be read back as plaintext. Do not paste secrets into chat or commit them. Before creating local environment files, ensure `.env`, `.env.*`, `.secret.local` and `.runtimeconfig.json` are ignored. Keep secret values out of Android builds and example files.

## Cloudinary image routing

Set seven independent backend secrets in the local `.env` and run `node scripts/sync_local_env.js`.
This updates the emulator only. Do not add Cloudinary credentials to any Android build or `functions/.env`.
For a real Firebase project, set each name separately using the interactive `firebase functions:secrets:set NAME --project PROJECT` prompt. Deploy the Firestore rules, `uploadMediaImage`, `getPrivateImage`, grading and room/participant functions before distributing the updated Android app. Rotate shared keys before rollout.

| URL suffix | Media | Delivery |
|---|---|---|
| 1 | Team room activity image attachment | Authenticated; active members only |
| 2 | Question diagram | Public URL |
| 3 | Options A, C | Public URL |
| 4 | Options B, D | Public URL |
| 5 | Explanation / solution | Authenticated; student review after grading |
| 6 | Quiz, batch, study material and externally generated AI thumbnails | Public URL |
| 7 | Profile and participant avatar | Public URL |

Uploads accept JPEG, PNG and WebP up to 5 MiB. File bytes pass through an App Check protected Firebase callable. ZIP import looks for a filename in the corresponding question, option or explanation text (24 MiB expanded archive limit). The app does not generate AI images itself. Existing URL fields remain usable; no migration or deletion of old storage objects is automatic. Removing a URL does not delete its Cloudinary asset. Public URLs are shareable, even on paid quizzes. Do not use them for answer keys. Private download links expire after 90 seconds; access checks occur at issuance. Signed links must not be logged or stored in Firestore.

## Google Drive PDF materials

Upload an actual PDF to Drive, enable **Anyone with the link → Viewer** and allow downloading. Paste the file share link (not a folder) into **Upload Content → PDF**. This is link-based hosting, not an OAuth upload. The app streams up to 100 MiB into a temporary file for rendering or saves an account-scoped offline copy. Drive may refuse downloads due to quota, permissions or a required confirmation page. The app rejects HTML instead of caching it as a PDF. Existing direct HTTPS PDF links remain readable.

Deploy the `drivePdfs` Firestore rules before publishing new materials. The catalog stores only `drive:pdf`; authenticated previews, enrolled students, the author and owner can retrieve the link. This does not make a Drive share link confidential: anyone with the actual URL can redistribute it. Removing content does not delete the original Drive file or existing offline copies.
