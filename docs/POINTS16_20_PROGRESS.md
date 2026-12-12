# Points 16–20 — local progress; not complete

## 16 Community/admin
`creatorFollows` create Rules now enforce the same `userId_creatorId` document ID used by the current Android `SearchApi`, reject empty creator IDs and preserve owner deletion of older differently keyed follows. This prevents creating further same-pair duplicates under arbitrary IDs, but does not repair legacy duplicates, prove that the target is an active Creator, change public profile privacy, or establish public follower counts (existing reads are restricted). The underscore-composed legacy ID is not an injective encoding for arbitrary IDs; collisions fail closed rather than granting writes and require a future migration design. New Firestore emulator regression passes. Android was inspected but not built/device-tested. Rules are local only.

## 17 Media/AI/notifications
Targeted existing Node tests for media, admin notifications and roles: **26 passed** using synthetic mock fixtures, not Cloudinary, AI, FCM or actual callable delivery. KMS-backed user-key persistence remains disabled; media delivery and signed URL revocation, provider authorization, retry/deduplication, notification preferences and emulator/provider integration remain unverified. No real provider call was made.

## 18 Offline
Inspected `SyncManager`: it selects pending rows for the current UID and retries individual failed submissions. This is not evidence of encrypted storage, safe user-switch race handling, revocation, server-authoritative time/snapshots or correct conflict resolution. No offline implementation is claimed complete and no unsafe offline attempt semantics were enabled. Room/WorkManager instrumentation and real-device tests remain blocked by the Android toolchain.

## 19 UI
Read-only source check reports **676 matching string keys and 444 unique class names**. Two theme contrast checks pass; they test selected hardcoded token pairs, not rendered screens or WCAG conformance of the whole app. No device, Compose preview, screen reader or large-font verification occurred. Existing partial visual changes are not app-wide completion.

## 20 Migration/QA
Five Python diagnostic/contrast unit tests and 14 host-only Kotlin methods passed; 81 Functions Node unit/mocked tests and 77 Firestore Rules emulator tests passed. This is not full QA, Android/Storage/Functions emulator or production testing. Existing source schema, mapping, backup and explicit production access authorization remain missing; no migration or production read/write was performed. Follow the staged migration and NO-GO checklist in `PHASES31_34_READINESS.md`.

No PHP, real users, credentials, provider calls or deployment. Points 16–20 remain incomplete; all existing worktree changes were preserved.
