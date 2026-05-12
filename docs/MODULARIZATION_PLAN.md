# Modularization plan

The repo is currently a single Gradle module (`:app`) holding ~190 Kotlin
files spanning auth, quiz engine, content viewers, payments, notifications,
live streaming, battles, and admin screens. Build times are growing,
test isolation is impossible, and feature teams (when there are any) will
step on each other's toes.

This document is the design for splitting it into a multi-module project.
**No code change in this turn** — the goal is for the team to pick this
up in a dedicated future turn (it's 2-3 focused days of plumbing work
that's risky to interleave with feature changes).

## Goals

1. **Faster incremental builds** — touching a feature module shouldn't
   re-compile the whole app.
2. **Enforced layering** — Gradle module dependencies are a hard wall.
   A feature module simply cannot import from another feature module
   if the build doesn't allow it.
3. **Test isolation** — running tests for one feature shouldn't drag in
   the dependencies of all other features.
4. **Future feature-team scaling** — different teams can own different
   modules with minimal merge contention.

## Non-goals

- Dynamic feature delivery (Play Asset Delivery / on-demand modules).
  We can add that later if size becomes an issue.
- Switching to KMP/multiplatform. Out of scope.
- Replacing Gradle with Bazel or anything exotic.

## Target module graph

```
                    +-----------------+
                    |     :app        |
                    +-----------------+
                          |
        +-----------------+------------------+
        |                 |                  |
+----------------+  +-------------+  +----------------+
| :feature:auth  |  | :feature:.. |  | :feature:owner |
+----------------+  +-------------+  +----------------+
        |                 |                  |
        +--------+--------+--------+---------+
                 |                 |
         +-------+--------+   +----+--------+
         |  :data         |   |  :ui-shared |
         +----------------+   +-------------+
                 |
         +-------+--------+
         |   :common      |
         |   :core-firebase|
         +----------------+
```

### Module list (proposed)

#### Foundation modules

- **`:common`** — `Logger`, `AppScope`, `NetworkUtils`, `SecurePrefs`,
  `Utils`, `Analytics`, `ApiHelper`, `DbHelper`, `AuthManager` facade,
  config classes. Pure Kotlin where possible (no Compose, no Firebase
  types in public API).
- **`:core-firebase`** — `FirebaseModule` (DI), `FirebaseConfig`
  constants, generic Firestore + Functions helpers. Depends only on
  `:common`. Provides typed wrappers for Firebase SDKs so feature
  modules don't import Firebase classes directly.
- **`:core-ui`** — `Theme.kt`, `Color.kt`, `UiStates`
  (Loading/Empty/Error), `SecureScreen`, `AppMessage` /
  `LocalAppSnackbarHost`. Depends on `:common`.

#### Data modules

- **`:data:user`** — `User`, `UserRepository`, `UserRole`, session
  helpers (`GetSession`, `SaveSession`, `Logout`, `SessionManager`).
- **`:data:batch`** — `Batch`, `Subject`, `Chapter`, `Content`,
  `BatchRepository`, `ContentRepository`, `SubjectRepository`,
  `ChapterRepository`.
- **`:data:test`** — `TestModel`, `Question`, `QuestionPrivate`,
  `TestAttempt`, `ResultModel`, `TestRepository`, `QuestionRepository`,
  `ResultRepository`, `EnrollmentRepository`, `test_engine`.
- **`:data:payment`** — `Payment`, `Coupon`, `ItemId`, `PaymentRepository`,
  `CouponRepository`, `RazorpayManager`, `PaymentHandler`.
- **`:data:gamification`** — `GamificationData`, `LeaderboardItem`,
  `GamificationManager`, `LeaderboardEngine`, `GamificationRepository`.
- **`:data:battle`** — already-self-contained (`Battle`, `BattleRepository`).
- **`:data:live`** — already-self-contained (`LiveSession`,
  `LiveSessionRepository`).
- **`:data:notification`** — `Announcement`, `UserNotification`,
  `NotificationRepository`, `NotificationHandler`, `FCMService`.

#### Feature modules

Each feature module owns its screens + ViewModels + nav routes.
Depends on `:core-ui` + the data modules it needs.

- **`:feature:auth`** — Login, OTP, email link, link-email screen.
- **`:feature:dashboard`** — Student dashboard, batch list, batch detail,
  my courses, content viewer host.
- **`:feature:quiz`** — TakeQuiz, QuizHistory, QuizResult, QuizReview,
  QuizList, AnalysisScreen.
- **`:feature:content`** — ContentScreen, SecurePdfViewer,
  SecureVideoPlayer, LiveStreamScreen, LiveChatPanel, AIChatbotPanel.
- **`:feature:battle`** — Matchmaking, Arena, Result.
- **`:feature:live-quiz`** — Create, Host, Join, Student.
- **`:feature:bookmarks`** — BookmarksScreen.
- **`:feature:notes`** — NotesScreen.
- **`:feature:profile`** — Profile, LinkEmail, CreatorRequest,
  DeleteAccount, ReferralScreen, LeaderboardScreen.
- **`:feature:notifications`** — NotificationsList, NotificationScreen,
  CreateAnnouncement.
- **`:feature:payments`** — PaymentScreen.
- **`:feature:purchases`** — MyCoursesScreen, EnrollBatch.
- **`:feature:legal`** — Privacy, Terms, Refund, account-deletion legal flow.
- **`:feature:creator`** — CreatorDashboard, ManageBatches, CreateBatch,
  EditBatch, ManageQuiz, CreateQuiz, EditQuiz, AddQuestion,
  ManageQuestions, UploadContent, ManageContent, MyEarnings,
  RequestPayout, AddPayoutDetails, ReviewReports, CreatorAnalyticsScreen.
- **`:feature:owner`** — OwnerDashboard, ModerateContent,
  ManageCoupons, ManageUsers, UserDetails, Payouts, Reports.

#### App module

- **`:app`** — `MainActivity`, `Navigation` (the central NavHost), DI
  graph wiring, Application class. Aggregates everything.

## Migration order

This is the order that minimises pain. Each step keeps the app shippable.

### Phase 0 — Convention plugins ✓ DONE

Implemented in `build-logic/` as an included build. The plugin ids:

- `quizx.android.application` — applied by `:app` (sets compileSdk 35,
  targetSdk 35, Java/Kotlin 17). Application-specific things
  (versionCode, signingConfigs, BuildConfig fields, applicationId)
  stay in `:app/build.gradle.kts`.
- `quizx.android.library` — base for every library module.
- `quizx.android.compose` — adds the Compose BOM + Material3 + tooling.
  Caller must apply application or library plugin first.
- `quizx.android.hilt` — adds KSP + Hilt + processor.
- `quizx.android.feature` — composes library + compose + hilt and
  adds Hilt-nav-compose so a feature module's build.gradle.kts can be
  one line: `plugins { id("quizx.android.feature") }`.

Versions (AGP 8.2.1, Kotlin 1.9.22, KSP 1.9.22-1.0.17, Hilt 2.51.1)
are pinned in `build-logic/convention/build.gradle.kts`. When you bump
any of them at the root project, also bump them there.

`:app/build.gradle.kts` was migrated to use these plugins in Phase 1.
— that's Phase 1 below. Migrating `:app` is low-risk (app keeps
building) but should be done in its own commit so it's easy to revert
if AGP / convention-plugin interaction surprises us.

### Phase 1 — Apply convention plugins to :app (DONE)

Move `common/`, `config/`, `ui/state/`, `ui/theme/` into the new module.
Keep the rest of the app pointing at the new module's package via
`implementation(project(":common"))`. No business-logic change.

Risk: low. Files are mostly self-contained; package names stay the
same (Kotlin allows package != module path).

### Phase 2 — Extract :common (PARTIAL — pure utilities moved)

Both are pure plumbing. `:core-firebase` only contains
`FirebaseModule` + `FirebaseConfig`; everything else stays in feature
modules. `:core-ui` is theme + shared composables.

### Phase 3 — Extract :core-firebase + :core-ui ✓ DONE

`:core-ui` (`core-ui/`) holds Theme, Color, UiStates (Loading / Empty /
Error), SecureScreen, AppMessage. Depends on `:common` for `UserRole`
which moved into `:common` so the role-aware theme can compile without
dragging in the auth/session package.

`:core-firebase` (`core-firebase/`) holds Logger (Crashlytics-backed),
Analytics (Firebase Analytics wrapper), FirebaseConfig (callable
function names + collection/field constants), and the FirebaseModule
Hilt provider. Has Firebase BoM as a transitive dep — that's why
this is a separate module from `:common`.

Both modules use `quizx.android.library` from build-logic. `:core-ui`
also applies `quizx.android.compose`. `:core-firebase` enables
BuildConfig generation so Logger can read `BuildConfig.DEBUG` from its
own namespace (each library module gets its own `BuildConfig`).

Package paths preserved (`com.studypur.quizx.common.*`,
`com.studypur.quizx.ui.*`, `com.studypur.quizx.config.*`,
`com.studypur.quizx.di.*`) so existing imports in `:app` continue to
work without modification. The `:app` module's
`build.gradle.kts` declares `implementation(project(":core-ui"))` and
`implementation(project(":core-firebase"))` alongside the existing
`:common` dependency.

### Phase 4 — Data modules ✓ DONE

Seven data modules carved out. Each owns the model classes for its
collections plus the corresponding repositories. Package paths
preserved across the move so existing imports in `:app` and the
`RepositoryModule` Hilt bindings keep resolving without modification.

| Module | Owns |
|---|---|
| `:data:user` | `User` data class + `UserRepository` (api/user, data/user) |
| `:data:batch` | `Batch`, `Subject`, `Chapter`, `Content` + Batch/Subject/Chapter/Content repositories |
| `:data:test` | `TestModel`, `Question` (with inner `QuestionPrivate`), `TestAttempt`, `ResultModel` + Test/Question/TestAttempt/Result/Enrollment repositories |
| `:data:payment` | `Coupon`, `EarningsLedger`, `PayoutRequest`, `CreatorPayoutDetails` + Coupon/Earnings repositories |
| `:data:gamification` | `GamificationData` + `GamificationManager` CF client, `ReportedQuestion`, plus Gamification/ReportedQuestion/OperationsReport repositories |
| `:data:engagement` | `Bookmark`, `Note`, `UserNotification`, `Announcement` + Bookmark/Note/Notification/Announcement/CreatorRequest repositories |
| `:data:realtime` | `Battle`, `LiveSession`/`LiveParticipant`, `ChatMessage`/`DoubtRequest` + Battle/LiveSession/LiveChat repositories. Has a transitive `:data:test` dep because Battle + LiveSession repos fetch Question rows. |

All `:data:*` modules apply `quizx.android.library` + `quizx.android.hilt`
and depend on `:common` + `:core-firebase` only (plus `:data:test` for
the realtime module).

`DbHelper` (constants for collection / field names) moved from
`:app/common/` to `:common/common/` so every data module can import
it through the `:common` dep.

`BatchRepository`'s inline cache calls were dropped during the move:
`getCachedBatches()` and the `CacheManager.saveBatches()` write inside
`fetchBatches()` are now the caller's responsibility.
`BatchListViewModel` reads/writes the cache directly via
`CacheManager` (which stays in `:app/offline/` because it depends on
Room entities). The other caller (`ModerateContentViewModel`) didn't
need cache and is unaffected.

### Phase 5 — Feature modules + :app cleanup ✓ COMPLETE

Fifteen feature modules extracted plus `:data:cache` and the shared
`:test-engine`:

| Module | Files | Notable deps |
|---|---|---|
| `:feature:legal` | 4 | `:core-ui` only |
| `:feature:bookmarks` | 2 | `:data:engagement` |
| `:feature:notes` | 2 | `:data:engagement` |
| `:feature:battle` | 5 | `:data:realtime`, `:data:test` |
| `:feature:live-quiz` | 7 | `:data:realtime`, `:data:test` |
| `:feature:auth` | 8 | `:data:user`, Firebase Auth + play-services-auth |
| `:feature:notifications` | 5 | `:data:engagement`. FCMService stays in `:app`. |
| `:feature:profile` | 6 | `:data:user`, `:data:engagement`, `:data:gamification` |
| `:feature:payments` | 9 | `:data:payment`, `:data:gamification`, `:data:user`, Razorpay SDK |
| `:feature:purchases` | 5 | `:data:batch`, `:data:test` |
| `:feature:quiz` | 14 | `:data:test`, `:data:engagement`, `:data:gamification`, `:data:payment`, `:data:cache`, `:test-engine`, WorkManager |
| `:feature:content` | 14 | `:data:user`, `:data:batch`, `:data:realtime`, Agora SDK, Media3, pdfium |
| `:feature:dashboard` | 23 | `:data:*` + `:feature:profile` + `:feature:purchases` + `:feature:quiz` (the navigation hub legitimately depends on other features) |
| `:feature:creator` | 40 | `:data:batch`, `:data:test`, `:data:payment`, `:data:gamification`. Includes AIGenerator (Gemini-via-CF), QuestionParser, ZipParser. |
| `:feature:owner` | 15 | `:data:user`, `:data:batch`, `:data:payment`, `:data:gamification` |

Total: ~159 files in feature modules, ~50 files in data + test-engine
modules.

`:app/src/main/java` now contains only 7 files in 3 directories:

```
app/         App.kt, LinkState.kt, MainActivity.kt, Navigation.kt, QuizXApplication.kt
di/          RepositoryModule.kt
notification/ FCMService.kt
```

`Navigation.kt` is the central NavHost — it imports composables from
every `:feature:*` module so it can wire the route graph. That's the
only place in the codebase with broad cross-feature imports, and it's
the right pattern.

Phase 5 design notes:
- `:test-engine` — `StartTest`, `SaveAnswer`, `SubmitTest`, `TimerManager`, `AnalysisEngine`, `GetResult`. Shared between `:feature:quiz` and any future feature that drives a test attempt.
- `:data:cache` — `CacheManager`, Room `AppDatabase` + DAO + Entities, `DownloadContent`.
- Cross-cutting helpers consolidated in `:core-firebase`: `GetSession` / `SaveSession` / `Logout` / `LogoutOtherDevices` / `SessionManager`, `AuthManager` facade, `SendOtp`, `NotificationHandler`, `ApiHelper`.
- `AppConfig`, `PaymentConfig`, `Utils` (formatRupees, formatMmSs etc.) all live in `:common` — features import them through the existing `:common` dep without touching `:app`.
- `:common` reads `version.properties` itself and exposes `APP_VERSION_NAME` + `APP_VERSION_CODE` BuildConfig fields, so `AppConfig.versionName` / `AppConfig.buildLabel` resolve from a single source of truth shared by every module.
- `:feature:payments` reads `RAZORPAY_KEY_ID` from `local.properties` via its own BuildConfig field.
- `ItemId` (typed batch/test purchasable id) lives in `:data:payment` so non-payment features (`:feature:quiz`) can reference it without depending on the payments feature.
- `:app/QuizXApplication.kt` implements `com.studypur.quizx.content.viewer.DownloadProvider` and delegates to a `DefaultDownloadProvider` instance in `:feature:content`. Media3 types reach `:app` via `:feature:content`'s `api(media3-exoplayer + media3-database)` declarations — `:app` itself declares zero Media3 deps.
- `:feature:dashboard` is the one feature module that legitimately depends on other `:feature:*` modules — it embeds Profile, MyCourses, QuizHistory composables in its bottom-nav. Anywhere else this would be a smell; for the navigation hub it is the right shape.

## Inter-module communication

Features communicate via:

1. **Shared data modules** — both features depend on `:data:user`,
   neither depends on the other.
2. **Navigation contracts** — feature modules expose composables and
   "navigate to me" route IDs as constants. The `:app` module wires
   them together in `Navigation.kt`. No feature module knows about
   another feature module's screens.
3. **Hilt entry points** — for things like "get the current user role"
   that any feature might need, use a Hilt `@EntryPoint` interface
   in `:common` or `:data:user`.

Avoid:

- Feature → feature compile-time dependencies. If `:feature:battle`
  needs to know about `:feature:quiz`, refactor — that means there's
  shared logic that should live in `:data` or `:core`.

## Build perf expectations

Today: clean build ~3 min, incremental change to one screen ~30s.

After modularization:

- Clean build: similar (~3 min — same total compilation).
- Incremental change to ONE screen: ~5s (only that feature module
  recompiles).
- Adding a new screen to an existing feature: ~10s.
- Touching `:common`: ~3 min (everything depends on it). Mitigation:
  keep `:common` stable.

## Risks

1. **DI ripple** — `@HiltViewModel` requires the Application class to
   be `@HiltAndroidApp`, and Hilt's component graph spans the whole
   app. Each feature module needs to expose its `@Module` to the app's
   component. This is solved by Hilt's design but requires care.
2. **R class fragmentation** — string resources will need to be
   namespaced per module (`R.string.feature_xxx_yyy`). Loose strings
   in the wrong module = compile error.
3. **Manifest merging** — each feature module ships a manifest stub.
   Permissions and queries declared per feature module merge into
   `:app/AndroidManifest.xml`. Watch for duplicates.
4. **KSP cross-module** — Hilt's KSP processor must run against each
   module that has `@HiltViewModel`. The convention plugins handle
   this via `id("com.google.devtools.ksp")` in `quizx.android.feature`.
5. **Compose preview tooling** — previews still work in feature
   modules, but each module needs the `ui-tooling` debug dep. Convention
   plugin handles this.

## When NOT to modularize

If any of the following are true, postpone:

- The team is one or two people. Module boundaries add friction without
  adding parallel dev capacity.
- Feature ownership isn't yet stable. Picking module names that match
  org structure prematurely creates churn.
- The Repository pattern migration (see `REPOSITORY_MIGRATION_GUIDE.md`)
  isn't done. Modularizing on top of inconsistent layering bakes the
  inconsistency into Gradle config.

Recommended: finish the Repository migration first, run for a release
or two, THEN modularize. By that point you'll know which features have
clear boundaries and which are still entangled.

## When you're ready to start

1. Read this doc + `REPOSITORY_MIGRATION_GUIDE.md`.
2. Cut a long-lived branch (`refactor/modularization`).
3. Phase 0 (convention plugins) on the branch. Open a small PR.
4. Phase 1-5 each as their own PR. Each PR must keep the app
   shippable on its own. Don't merge a half-extracted module.

The work is mechanical but voluminous. Plan for code review fatigue;
keep PRs small.

## Related deferred work

### Cloud Functions handler-extraction refactor ✓ COMPLETE

Documented in `functions/SECURITY_TESTING_NOTES.md`. The current
`functions/index.js` mixes infrastructure setup (`admin.initializeApp`,
config reads) with handler bodies, which makes per-callable unit
tests impossible without spinning up the Functions emulator.

Refactor sketch (~600 line moves):

1. Move `admin.initializeApp()` and helper construction into
   `functions/bootstrap.js`.
2. Move each callable's body into a named async function in
   `functions/handlers/<feature>.js`, e.g.
   `async function _enrollFreeBatch(userId, data) { ... }`.
3. The `exports.X = callable.onCall(...)` lines become thin wrappers
   that pull `(data, context)`, validate auth, then call the named
   function with `userId + data`.
4. Tests then call the named function directly with a mock Firestore
   (or the Firestore emulator) — no need for the Functions emulator.

Should happen in a dedicated turn, not interleaved with feature work.
Ordering relative to the Android modularization above: independent.
The two refactors don't touch the same code, so they can run in
parallel if you have separate Android + backend pairs.
