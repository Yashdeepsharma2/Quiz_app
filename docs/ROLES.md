# Quiz-X · Phase 4 — role and application contract

Local implementation, not a deployment or migration. Read alongside `AUTH_SESSION.md` and `FOUNDATION.md`.

## 1. Reference and conflicts

The reference is the Kotlin app (`app/build.gradle.kts`, `com.studypur.quizx`) and Node Firebase backend (`functions/index.js`), not a PHP site. No PHP or SQL reference was found. `common/.../auth/session/UserRole.kt` defines STUDENT, CREATOR and OWNER, not ADMIN. `feature/profile/.../student/profile/Profile.kt` offers the form to Students. `CreatorRequestScreen.kt` and `CreatorRequestViewModel.kt` supply field limits. The previous `data/engagement/.../CreatorRequestRepository.kt` checked only for an existing pending row before a separate write. `feature/owner/.../creatorrequests/ManageCreatorRequests.kt` shows pending details inline with approve/reject, no internal notes, attachment or response composer. `ManageUsers.kt`, `UserDetails.kt` and `AdminAccessMatrixScreen.kt` evidence search, manual roles and grants.

The old direct client writes, delegated CHANGE_USER_ROLES / MANAGE_STAFF_PERMISSIONS, nontransactional review and unconditional approval promotion conflicted with the Admin-only and preservation requirements. These are intentionally not retained. Creator or Owner routing was also too broad for review. The existing matrix includes labels with no corresponding callable permission check; they do not imply supported access.

## 2. Matrix

| Current account | Permitted scope |
|---|---|
| Unauthenticated, blocked, deleted, missing or unknown status | No protected access. Bootstrap may create an absent profile only for a supported verified sign-in. Public resources remain public. |
| Active STUDENT | Student home, own application status, submit when eligible. No review or staff/role changes. |
| Active CREATOR | Creator home and publisher routes, ownership still required where applicable. Own status and own filtered grants. No Admin decisions. |
| Active OWNER (Admin) | Owner home, publisher routes, pending queue/count, directory/detail, review others, assign roles and staff, system logs. No self-role or self-review. |

No verified session means no protected graph. A grant is not a role or a ticket to the Admin dashboard. A blocked target can be reviewed without unblocking them. A blocked actor cannot perform any review.

## 3. Authority and freshness

`users/{uid}.role` is authoritative. `isBlocked` must be explicitly false; optional `accountStatus`, if present, must be ACTIVE. Deleted accounts are denied. `functions/handlers/auth.js` creates new profiles with STUDENT only, never repairs or resets existing ones. Literal legacy ADMIN is preserved, **not** a fourth recognized role. No custom claims are written, synchronized or relied upon. Caller UID comes from Firebase Auth. `activeApi` checks Admin Auth disabled state and auth_time against valid-after, then the profile. Privileged role operations re-read Firestore in the transaction. Old tokens cannot restore removed roles. Rules do not query Admin Auth; out-of-band disabled/revoked tokens may remain valid there until expiry unless Firestore also denies access. Session membership is a separate app session mechanism, not a per-request Rules check. App Check is configured on callables; remote setup was not verified.

Android uses the verified in-memory UID/role pair, not a stored role to unlock screens. Session verification, metadata-aware profile listener, reconnection retry and privileged activity restart checks handle change. Role change triggers re-verification and role-keyed navigation; offline, invalid or unconfirmed state hides protected navigation. Connectivity and snapshot detection are asynchronous, not instantaneous remote erasure. Callable reads do not rely on Firestore client cache. Already delivered data cannot be recalled. No custom-claim refresh/reconciliation is needed.

## 4. Application contract

`functions/handlers/roles.js` accepts only trimmed strings: required displayName, subjects, experience (120 each), bio (600), optional portfolioUrl (300). Limits are UTF-16 units before server trim. Portfolio is inert text. No URL fetching, upload, client status, applicant ID, timestamps, notes or reviewer fields. `submitCreatorRequest` creates `creatorRequests/{autoId}` with requestId, userId, form fields, PENDING, createdAt. New server-only `users.creatorRequestId` and `creatorRequestStatus` are projections for serialization and refresh; updatedAt is server time. No new collections. Status is not a privilege.

History query includes legacy auto IDs. Pending is not editable or duplicable. A rejected Student may create a new row, preserving history. This follows the former pending-only duplicate check, not a new waiting period. Approved history/approval flag prevents automatic reapplication; a demoted former approved Creator needs an explicit policy decision. `getMyCreatorApplication` accepts no target and returns only status or null, prioritizing pending, approved, rejected. Inconsistent projections and ambiguous multiple pending decisions fail closed. `listCreatorRequests` returns at most 100 pending details, without private fields. `countPendingCreatorRequests` supplies the existing report aggregate separately.

`processCreatorRequest` takes requestId and boolean approve. Read actor, pending request, target and history before writes. Set processedBy, processedAt and APPROVED/REJECTED, update the projection, and on approval set existing isCreatorApproved and promote only STUDENT to CREATOR. Rejection changes no role. Neither changes blocking. Delete obsolete grants on promotion. Audit and applicant in-app notification commit in the same transaction. Actor/profile reads serialize mutual demotions, concurrent review/role changes and duplicate submissions. Repeated decisions conflict rather than double-notify. If response is lost, refresh status/queue before retrying. Existing on-create Admin notification remains separate, deduplicated and best effort; no new email or push workflow.

## 5. Admin and delegation

`roleDirectory` projects UID, phone, email, role, approval/block/deleted flags only; no tokens or sessions. List bounded at 200, local search/filter, target lookup by UID. `updateUserRole` requires another active OWNER, clears grants on change, leaves approval/status separate. No-op is safe. Self-demotion, deleting/blocking an Owner and self-deleting an Owner cannot remove the last Admin via these handlers. This cannot protect against out-of-band Console/IAM/Auth changes. Staff matrix reads up to 200 Creator candidates, filters inactive accounts. `updateStaffPermissions` replaces grants only on an active Creator. Concurrent replacements are last-commit-wins. `getMyStaffPermissions` returns only the caller's filtered grants.

Delegable checks found in `functions/handlers/{content,finance,payouts,payments,notifications}.js`: MODERATE_QUIZZES, MODERATE_BATCHES, VIEW_TRANSACTIONS, VIEW_CREATOR_EARNINGS, EXPORT_FINANCIAL_REPORTS, MANAGE_PAYOUTS, MANAGE_SETTLEMENTS, BROADCAST_NOTIFICATIONS. All other keys are excluded from assignment and effective delegation, including old role/staff, logs, block/delete keys. Matrix does not add staff dashboards or override Rules. Review existing grants before rollout; subsequent replacement writes only the supported list.

## 6. Protection boundaries

`functions/access.js`, `bootstrap.js`, `index.js` enforce shared active/role/ownership checks and rate-limited role handlers. `firestore.rules` allows only active self profile get, no listing/client creation/deletion, and only displayName/searchName/avatarUrl/fcmTokens updates. Applications, staff and systemLogs are callable-only even for Owner. `storage.rules` also checks the profile. Logs use actor, action, target, server timestamp and limited decision/role/grant metadata, not application text. Immutability is against clients, not IAM administrators. Review and assignment are Firestore-only: no two-phase Auth claims operation. Existing Auth block/delete synchronization is separate from Firestore and can fail; reconcile both services before relying on an unblock or deletion. No guarantee is made about unrelated legacy flows.

## 7. Verification and remaining checks

- `npm test --prefix functions`: 68 passed, including 11 role tests. The transaction double retries conflicting snapshots; it is not Firestore. Callable `.run` checks unauthenticated rejection, not App Check enforcement on the wire.
- `env -i PATH="$PATH" HOME="$HOME" CI=true FIREBASE_CLI_DISABLE_UPDATE_CHECK=true npm run test:auth --prefix firestore-tests`: 2 passed on demo-quizx, synthetic Auth and fake profile storage.
- `bash /tmp/run-role4.sh` and `bash /tmp/run-auth3.sh`: 3 role and 6 auth tests passed. Temporary runners use Kotlin 2.1.21, strip JUnit annotations from temporary copies, and call the test methods directly. Not Android or Gradle builds. `python3 scripts/check_android_sources.py`, Kotlin syntax parsing, JS `node --check` and `git diff --check` passed.
- Pending: `CI=true FIREBASE_CLI_DISABLE_UPDATE_CHECK=true npm run test:rules --prefix firestore-tests` and the same command with `test:handlers`. Earlier fetch of cloud-firestore-emulator-v1.19.8.jar failed; still not cached. Storage Rules also unverified. Do not use production as fallback.
- Pending: `./gradlew :app:assembleDebug :app:testDebugUnitTest :feature:auth:testDebugUnitTest :app:lintDebug --no-daemon`. Gradle 8.8 distribution TLS failure in preceding check, partial download only, no Android SDK found. Test staging only with approved demo configuration. Verify session change in two devices, forged deep links, blocked/offline/retry, pending/rejection/resubmit, review conflicts, permission revocation and logout. No real credentials or production accounts.

## 8. Change map

- Android: `common` RoleAccess/AdminPermission; `core-firebase` SaveSession/GetSession/SessionManager; `feature/auth` AuthViewModel; `app` MainActivity/Navigation/FinanceGraph; `core-ui` values and values-hi roles.xml; `data/engagement` Gradle and CreatorRequestRepository; `data/user` AdminRepository; `data/gamification` OperationsReportRepository; `feature/profile` Profile/CreatorRequestScreen/ViewModel; `feature/owner` ManageCreatorRequests, ManageUsers, AdminAccessMatrix screens and ViewModels, UserDetails.
- Functions: access, bootstrap, index, handlers/{auth,users,roles,agora,report_management,admin_notifications}. Rules: firestore.rules, storage.rules.
- Tests: `functions/test/{roles,report_management,admin_notifications}.test.js`, `firestore-tests/{handlers,rules}.test.js`, `app/src/test/.../RoleAccessTest.kt`.

## 9. Before any rollout

Trusted, separately authorized, read-only inventory first: missing isBlocked or malformed roles/IDs/status, literal ADMIN, contradictory approval flags, legacy application IDs/duplicates, deleted profiles, legacy staff grants, and active Owner coverage. Preserve originals and history; obtain decisions on mappings, ambiguous reapplication, unsupported grants and review of incomplete legacy forms. Back up and dry-run proposed changes on isolated fixtures. Never default unknown records to active, assign an Admin at signup, or infer approval from a role. History scans and bounded lists may need pagination/index design at scale. Coordinate client, callable and Rules rollout: old direct-write clients will fail. Console work (App Check providers, Firebase clients, Auth providers, Storage cross-service permissions and trusted Admin provisioning) is separate. No migration, seeding or Console changes performed.

## 10. Scope

No PHP/MySQL changes, production deployment, real-user access, push or commit. This is a local change set, not a production readiness sign-off.

## 11. Auth/roles follow-up with local emulators

The earlier missing-Firestore-JAR note in section 7 is superseded for the current sandbox. In a clean environment with `demo-quizx`, Firestore emulator 1.19.8 and no production credentials, the targeted integration command below passed **9/9**: concurrent bootstrap/blocked account, registration/session eviction, logout of other devices, and conflicting Creator applications/reviews. These invoke extracted handlers with injected/fake identities, not HTTPS callable endpoints or live App Check. The metadata warning emitted by the Admin SDK was non-fatal; no real credential was supplied.

```sh
cd firestore-tests
env -i PATH="$PATH" HOME="$HOME" CI=true FIREBASE_CLI_DISABLE_UPDATE_CHECK=true \
  ./node_modules/.bin/firebase emulators:exec --only firestore --project demo-quizx \
  './node_modules/.bin/mocha --reporter spec --timeout 30000 handlers.test.js --grep "account bootstrap transaction|registerSession handler|logoutOtherDevices handler|Creator application transactions"'
```

Run Auth and Firestore emulator suites sequentially: simultaneous suites share the emulator hub ports. The standalone Auth emulator suite passed **2/2**, Node auth/roles tests **21/21**, and host-only Kotlin runner's 14 selected methods passed (not Android/JUnit). The complete Rules suite was separately retested **73/73**; it is not comprehensive proof of authorization. Android builds/device-provider tests, Firebase Storage Rules, real callable/App Check enforcement and migration checks remain outstanding. No deployment, production login or provider operation was performed.
