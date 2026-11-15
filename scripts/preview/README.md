# Local preview (demo database)

Interactive preview of the **public web surface** (the `homepage` Cloud
Function: banner slider, catalogue search, share cards) using the production
rendering code path, backed by an in-memory demo database — no Firebase
project or emulator required.

```bash
node scripts/preview/preview-server.js     # http://0.0.0.0:4173
PORT=8080 node scripts/preview/preview-server.js
```

Demo data lives in `seed-demo.js` (banners / batches / tests, including the
`title_lowercase` / `examName_lowercase` prefix-search fields the search
queries). Edit it freely to change what the preview renders.

This is **not** the Android app and **not** a Firestore emulator. For the
real backend use `firebase emulators:start` (needs Java + network access to
the emulator jar) and for the Android app use a device/emulator with
`./gradlew :app:installDebug`.
