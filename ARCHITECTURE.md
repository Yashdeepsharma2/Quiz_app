# Architecture migration

The codebase is moving from "Compose talks to Firestore directly" to a standard
layered architecture: UI → ViewModel → Repository → Firebase. The foundation is
in place; remaining screens migrate incrementally without breaking what already
works.

## Canonical reference

`student/dashboard/BatchList.kt` + `BatchListViewModel.kt` + `data/batch/BatchRepository.kt`.
Read those three files together to see the full pattern in ~120 lines.

## Layers

1. **DI (Hilt)**
   - `QuizXApplication` — `@HiltAndroidApp`
   - `MainActivity` — `@AndroidEntryPoint`
   - `di/FirebaseModule.kt` — provides `FirebaseFirestore`, `FirebaseAuth`,
     `FirebaseFunctions`, and `@ApplicationScope CoroutineScope` as singletons.
   - `di/RepositoryModule.kt` — `@Binds` interfaces to impls.

2. **Repository (`data/<feature>/...Repository.kt`)**
   - Interface (what the rest of the app sees) + Hilt-bound impl (which talks
     to Firestore + offline cache).
   - Returns plain models (`Batch`, `User`, …). Never leaks `DocumentSnapshot`,
     `Task<T>`, or `QuerySnapshot` upwards.
   - Suspend functions only; no `addOnSuccessListener` chains.

3. **ViewModel (`<feature>/...ViewModel.kt`)**
   - `@HiltViewModel`, constructor-injected repository.
   - Owns one `MutableStateFlow<<Screen>UiState>` exposed as `StateFlow`.
   - Uses `viewModelScope` for everything UI-bound.
   - Provides `load()`, `retry()`, etc. as functions the screen can call.

4. **Screen (Composable)**
   - Receives `viewModel: FooViewModel = hiltViewModel()`.
   - `val state by viewModel.state.collectAsStateWithLifecycle()`.
   - Renders a `when (...)` over the state. No remembered Firestore state.

## Coroutine scopes

| Scope | When |
|---|---|
| `viewModelScope` | Anything tied to a screen. Cancels on VM clear. |
| `@ApplicationScope CoroutineScope` (Hilt) | Fire-and-forget that must outlive a VM but lives with the process. Inject into singletons like a NotificationHandler. |
| `common/AppScope.kt` | Same intent as `@ApplicationScope` but for the legacy `object` singletons (`Logout`, `SaveSession`) that aren't Hilt-managed yet. Replace with the injected scope when those move into proper classes. |
| `GlobalScope` | **Never.** Fails review. |

## Migrating an existing screen

Pick one screen, do these in order:

1. Move every `db.collection(...).get().await()` / `addOnSuccessListener` into
   a method on a Repository. If a Repository for that domain doesn't exist, add
   one in `data/<feature>/` and bind it in `di/RepositoryModule.kt`.
2. Define `<Screen>UiState` (single data class, not 6 separate `var x by remember`).
3. Add a `@HiltViewModel class <Screen>ViewModel` that exposes `state: StateFlow<UiState>`
   and a `load()` (or domain-specific functions like `submit()`).
4. Strip the screen down: replace the local `LaunchedEffect { ... } / remember { ... }`
   with `state by viewModel.state.collectAsStateWithLifecycle()` and a single
   `when` block.
5. Pass user actions back through `viewModel::someFunction` references — never
   call repositories from the screen directly.

After migration the screen file should contain zero `FirebaseFirestore`, zero
`addOnSuccessListener`, and zero `remember { mutableStateOf(...) }` for remote
data (local UI state like "is dialog open" stays in the screen).

## Versioning

The user-facing version lives in **one** place: `version.properties` at the
repo root. Edit `major` / `minor` / `patch` by hand using semver. Gradle reads
this file and derives:

- `versionName` = `"<major>.<minor>.<patch>"`
- `versionCode` = `(major - 1) * 1_000_000 + minor * 10_000 + patch * 100 + buildOffset + 1`
  (v1.0.0 derives **1**; 1.0.1 → 101; 1.1.0 → 10001; 2.0.0 → 1000001)

`buildOffset` is for hot-fix re-uploads under the same semver release (Play
Store requires a strictly increasing `versionCode` even for re-uploads). Reset
it to `0` whenever you bump major/minor/patch.

Both values are exposed at runtime via the
`com.studypur.quizx.config.AppConfig` facade in `:common`
(`AppConfig.versionName`, `AppConfig.versionCode`, `AppConfig.buildLabel`)
and stamped onto every Crashlytics report through
`Logger.setKey("app_version", AppConfig.buildLabel)` in
`MainActivity.onCreate`. `:common` reads `version.properties` itself
so feature modules can resolve the version through the existing
`:common` dep without depending on `:app`.

## Observability

### Crashes — Logger + Crashlytics

`com/studypur/quizx/common/Logger.kt` is the only logging entry point. It
forwards `i/w/e` calls to Crashlytics breadcrumbs and `recordException` for
non-fatal errors. The release config strips `Log.d`/`Log.v` via R8 — see
`proguard-rules.pro`.

Custom keys attached to every Crashlytics report:

| Key | Source |
|---|---|
| `userId` | `Logger.setUserId` from `MainActivity` + `SaveSession`/`Logout` |
| `role` | `Logger.setKey("role", ...)` |
| `app_version` | `BuildConfig.APP_VERSION_{NAME,CODE}` |
| `debug_build` | `BuildConfig.DEBUG` |
| `is_offline` | live, kept in sync via `LaunchedEffect(isOffline)` in `MainActivity` |
| `screen` | live, kept in sync via `Navigation.kt` destination listener calling `Logger.setScreen` |

Mapping file upload is wired automatically by the Crashlytics Gradle plugin for
release builds; see the `buildTypes { release { ... } }` block where it's
declared explicitly.

### Analytics — Analytics wrapper

`com/studypur/quizx/common/Analytics.kt` is the only Analytics entry point.
**Do not call `FirebaseAnalytics` directly from feature code.** All event
names live as `Analytics.Event.*` constants and parameter keys as
`Analytics.Param.*` constants.

Currently instrumented events:

| Event | Where |
|---|---|
| `screen_view` | `Navigation.kt` destination listener (every route change) |
| `login_start` / `login_success` / `login_failure` | `LoginScreen` + `OtpScreen` + `LoginScreen` auto-retrieval path |
| `batch_view` | `BatchDetail` after successful load |
| `batch_enroll_free` | `EnrollBatch.enroll` after Cloud Function success |
| `batch_purchase_start` | `PaymentScreen` just before Razorpay checkout opens |
| `purchase_success` / `purchase_failure` | `PaymentHandler` callbacks (verifyPayment cloud function result + Razorpay error path) |
| `test_start` | `TakeQuiz` after `StartTest.initializeAttempt` succeeds |
| `test_submit` | `TakeQuiz` at all 3 submit paths (manual, time-up auto, cheating-violation auto) |
| `content_open` | `ContentScreen` after content document loads |
| `search` | `SearchScreen` performSearch (initial query, not load-more) |

User identity for Analytics is set in lockstep with Crashlytics in
`MainActivity.onCreate`, `SaveSession.execute`, and `Logout.execute`.

Add a new event by extending `Analytics.Event`/`Param` and writing a typed
helper (`fun mySpecificEvent(...)`) so call sites stay readable.

## Status snapshot

Migrated:
- `BatchList` (canonical reference)

Pending (still talk to Firestore directly — safe to migrate one at a time):
- Dashboard, Materials, BatchDetail, MyCoursesScreen, QuizHistory, QuizList,
  QuizResult, QuizReview, TakeQuiz, Profile, LeaderboardScreen,
  CreateBatch/AddSubject/AddChapter/UploadContent/AddQuestion/ManageBatches/
  ManageQuiz/ManageContent/ReviewReports, MyEarnings, RequestPayout,
  AddPayoutDetails, OwnerDashboard, ModerateContent, ManageCoupons, Payouts,
  Transactions, NotificationsList, NotificationScreen, CreateAnnouncement,
  CreatorRequestScreen, ReferralScreen, ContentScreen, SearchScreen,
  DiscoveryScreen.

The above screens still build and run; migration is opt-in per screen.
