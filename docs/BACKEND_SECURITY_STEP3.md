# Step 3 — backend security (in progress)

## Local fix

Firestore does not delete subcollections when a room is deleted. Previously `teamQuizRooms/{roomId}/activity` trusted an active-looking membership even if the parent room no longer existed, leaving orphaned activity/attachment references readable. The rule now requires both an existing room and an active membership, while preserving the current Android `orderBy(createdAt desc)` activity query for members of an existing room. Rules test checks missing room, active member, outsider, forbidden client write, departed member, and parent deletion with an orphaned membership. The parent-existence constraint matches the previously added server-side media checks, but does not revoke previously issued signed URLs.

## Evidence

- Firestore `test:rules` on `demo-quizx`: **73 passing**.
- Firestore `test:foundation` on `demo-quizx`: **8 passing**.
- Functions Node mocked/unit suite: **79 passing**; `git diff --check` passed.
- No Android build/device test: Gradle and Android SDK are missing. No deployment or production data/services.

## Security remains incomplete — NO-GO

Root and membership reads for team rooms remain broad for authenticated users. Tests/batches/questions also have broad reads and Creator direct writes; draft/publication, explicit access mode, entitlements, attempts, and server-owned field protections require coordinated Android/callable/Rules work and verified migrations, not piecemeal tightening. Other paths and emulator provider behavior remain unverified, including Storage Rules (emulator binary unavailable), complete Functions emulator/App Check, and Cloudinary delivery/URL revocation. The test suite passing does not certify the application. See `PHASES31_34_READINESS.md`, `DISCOVERY_PHASE6_AUDIT.md` and `PHASES11_13_PREFLIGHT.md`.
