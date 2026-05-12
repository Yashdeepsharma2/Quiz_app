# Repository pattern migration guide

This is the playbook for migrating the remaining Compose screens that
still call `FirebaseFirestore.getInstance()` directly. The reference
implementations are `student/quiz/QuizHistory.kt` (small) and
`student/quiz/TakeQuiz.kt` (large + complex). Open them side-by-side
with this guide.

## Why we're doing this

Direct Firestore calls in Composables couple UI to the data layer.
Specific problems we've hit:

- **Untestable**: you can't unit-test a Composable that references
  `FirebaseFirestore.getInstance()`. The Repository interface lets you
  bind a fake in tests.
- **Re-fetch on every recomposition** unless every call is wrapped in
  `LaunchedEffect`. Easy to forget.
- **Inconsistent error handling**: each screen rolls its own try/catch,
  loading state, and error message.
- **Hard to reuse**: same query (e.g. "list batches the user enrolled
  in") appears in 4 different screens with subtle variations.
- **Coroutine scope issues**: ad-hoc `CoroutineScope(Dispatchers.IO).launch`
  blocks leak. ViewModel's `viewModelScope` is the right home.

## Existing repositories — use these, don't duplicate

| Repository | Collections covered |
|---|---|
| `BatchRepository` | `batches` (incl. `getBatchesCreatedBy`, `deleteBatch`, `getBatchesByIds`) |
| `UserRepository` | `users` |
| `BattleRepository` | `battles`, `battleQueue`, `questions` (battle-side fetch only) |
| `LiveSessionRepository` | `liveSessions`, `liveSessions/*/participants` |
| `BookmarkRepository` | `bookmarks` |
| `NoteRepository` | `notes` |
| `TestRepository` | `tests` |
| `TestAttemptRepository` | `testAttempts` (incl. `startOrResumeAttempt`) |
| `QuestionRepository` | `questions`, `questionsPrivate` (creator writes) |
| `EnrollmentRepository` | `enrollments`, `testAccess` |
| `ResultRepository` | `results` |
| `ContentRepository` | `contents` |
| `SubjectRepository` | `subjects` |
| `ChapterRepository` | `chapters` |
| `NotificationRepository` | `userNotifications` |
| `GamificationRepository` | `gamification` |

If your screen needs a collection NOT listed here, add a new repository
under `data/<feature>/<Feature>Repository.kt` with both an `interface`
and an `Impl`, then add the `@Binds` line to `RepositoryModule.kt`.

## Migration recipe

For each screen the migration is mechanical:

### 1. Identify Firestore calls

Search the file for `FirebaseFirestore.getInstance()` or
`db.collection(...)`. Note which collections they touch.

### 2. Add or extend a repository

- If a repository in the table above already covers your query, use it.
- If a method is missing, ADD it to the existing repository — don't
  inline the Firestore call in the screen. Match the existing style
  (suspend, plain Kotlin types in/out).
- If no repository covers the collection, create one.

### 3. Create a ViewModel

For most screens create `<Screen>ViewModel.kt` next to the screen file.
The shape is always:

```kotlin
data class XxxUiState(
    val isLoading: Boolean = true,
    val data: List<...> = emptyList(),
    val error: Throwable? = null
)

@HiltViewModel
class XxxViewModel @Inject constructor(
    private val repo: SomeRepository
) : ViewModel() {

    private val _state = MutableStateFlow(XxxUiState())
    val state: StateFlow<XxxUiState> = _state.asStateFlow()

    fun load(...inputs...) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val rows = repo.someQuery(...)
                _state.update { it.copy(isLoading = false, data = rows) }
            } catch (e: Exception) {
                Logger.e("XxxVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }
}
```

For real-time data the load method becomes
`repo.observe(...).collect { ... }` — see `NotificationsViewModel` for
the pattern.

### 4. Refactor the Composable

```kotlin
@Composable
fun XxxScreen(
    onSomeAction: (String) -> Unit,
    viewModel: XxxViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    LaunchedEffect(...) { viewModel.load(...) }
    val state by viewModel.state.collectAsState()

    when {
        state.isLoading -> LoadingState()
        state.error != null -> ErrorState(
            isOffline = !NetworkUtils.isNetworkAvailable(context),
            onRetry = { viewModel.load(...) }
        )
        state.data.isEmpty() -> EmptyState(...)
        else -> { /* render state.data */ }
    }
}
```

The Composable should NOT:

- Hold its own list/loading/error `var x by remember { mutableStateOf(...) }`
  for data
- Call Firestore directly
- Wrap data loading in `coroutineScope.launch { ... }`

The Composable CAN:

- Use `remember { ... }` for ephemeral UI state (dialog open?, text
  input, palette toggle, per-screen instances like `TimerManager`)
- Use `LaunchedEffect(key)` to call VM methods when inputs change
- Use callback handlers (`onClick`, etc.) to call VM methods

### 5. Use the shared UiStates

`LoadingState` / `EmptyState` / `ErrorState` cover loading, empty, error.
Don't write per-screen variants of these.

## Migration progress

### Already migrated (45 screens) ✓

Migration of UI screens from direct-Firestore to Repo+VM is now
**effectively complete**. Remaining direct-Firestore touchpoints in
the `app/src/main/java/com/studypur/quizx` tree are limited to:

- The `data/` repositories themselves (the boundary layer)
- Auth user-creation in `auth/email/VerifyEmailLink.kt` and
  `auth/otp/VerifyOtp.kt` (server-stamps `referralCode` + `createdAt`
  via `FieldValue.serverTimestamp()`; safe)
- `auth/session/SessionManager.kt` (session list update)
- `notification/FCMService.kt` (token sync; framework callback)
- `student/purchases/CourseProgressTracker.kt` (cross-collection
  compute helper — independent refactor)
- `result/view/GetResult.kt` and `api/{discovery,quiz,search,user}` —
  these are API helpers acting AS the data boundary; they're called
  by repos / VMs and don't need migration
- `payment/coupon/ApplyCoupon.kt` — annotated as preview-only; server
  is the authority on billing
- `di/FirebaseModule.kt` — DI binding for FirebaseFirestore itself

Total UI screens migrated: 45+ across student, creator, and owner
surfaces. See git history for the per-screen progression.

### Remaining (deferred — independent tracks)

| Item | Why deferred |
|---|---|
| `CourseProgressTracker` refactor into a repo | Independent; the helper sits between Result + Content and is called from screens that are already migrated. Will be moved into a shared progress repository in its own turn. |
| Modularization Phases 2-5 | Multi-day refactor. Each phase needs its own turn with build verification. |
| Cloud Functions handler-extraction (`functions/index.js` → `handlers/<feature>.js`) | Independent track; one focused turn. |

**Repositories built (24 total)**: Batch, User, Battle, LiveSession,
Bookmark, Note, Test, TestAttempt, Question, Enrollment, Result,
Content, Subject, Chapter, Notification, Gamification,
ReportedQuestion, Announcement, Earnings, Coupon, CreatorRequest,
**LiveChat**, **OperationsReport**, plus the existing 21.

### Firestore indexes added during migration. Defined in `firestore.indexes.json`. Deploy via `firebase deploy --only firestore:indexes`.; ### Cloud Functions added during migration

| Function | Replaces | Why |
|---|---|---|
| `checkAndUpdateStreak` | client-side `GamificationManager.checkAndUpdateStreak` | server clock for streak math |
| `claimReferralBonus` | client-side cross-user gamification writes | rules block client writes to gamification; cross-user bonus needs transactional grant |
| `processPayoutApproval` | client-side approval + ledger settle in `Payouts.kt` | atomic settle-or-split inside a transaction; OWNER auth check server-side |

**Estimated remaining effort**: ~half a day for the creator-side write
screens (mostly mechanical — the repos already exist; just delete the
inline Firestore calls and route through repos).

## What NOT to do

- **Don't** mass-rewrite every screen at once. Do them in priority order
  with releases between batches so regressions surface quickly.
- **Don't** reach into Firestore from a Composable just because "it's
  one read." If the read is real, it deserves a repo method.
- **Don't** turn a repository into a god-object. If `BatchRepository`
  starts handling enrollments and refunds, split it.
- **Don't** create per-screen repositories. The repository represents a
  collection or a tightly-grouped feature, not a UI concern.
- **Don't** put business logic in the Composable. If a calculation
  combines two queries, do it in the VM.

## Common gotchas

1. **`whereIn` with > 30 ids**: Firestore caps `whereIn` at 30. Chunk
   the list — see `BookmarkRepository.observeMine` /
   `QuestionRepository.getQuestionsByIds`.
2. **Snapshot listeners that need cleanup**: use `callbackFlow` so
   `awaitClose { registration.remove() }` runs on flow cancellation —
   see `NotificationRepository.observeForUser`.
3. **Firestore `count()` aggregations**: cheaper than fetching docs
   just to count them. Available from Firestore SDK 24.7+.
4. **`@ServerTimestamp` fields**: write `null` and Firestore stamps the
   server clock — see `Bookmark.kt`. Don't pass
   `System.currentTimeMillis()` from the client.
5. **Hilt VMs need `@HiltViewModel + @Inject constructor`**. Without
   either annotation, Hilt won't construct it and runtime errors are
   obscure.
6. **`hiltViewModel()` import**: it's
   `androidx.hilt.navigation.compose.hiltViewModel`, not
   `androidx.lifecycle.viewmodel.compose.viewModel`.
7. **Field-name mismatch with Firestore writes**: see the `isRead` /
   `read` bug in `NotificationRepository`. The Firestore SDK mirrors
   Kotlin property names — `update("read", true)` updates a field
   called `read`, not `isRead`. When in doubt, write the same key the
   data class declares.

## When you're done with a screen

1. The screen file should not import `com.google.firebase.firestore.*`.
2. The screen should not call `FirebaseFirestore.getInstance()`.
3. The screen file should be smaller (often by 30-50%).
4. Loading / error / empty / success render correctly. The shared
   `LoadingState`, `ErrorState`, `EmptyState` components handle most
   of this.

## Reference implementations

- **Small/simple**: `student/quiz/QuizHistory.kt` +
  `QuizHistoryViewModel.kt`. Repo + VM + screen ~100 lines total.
- **Medium**: `student/dashboard/BatchDetail.kt` +
  `BatchDetailViewModel.kt`. Single fetch, error/empty handling.
- **Two screens, one VM**: `notification/receive/NotificationsList.kt`
  + `NotificationScreen.kt` share `NotificationsViewModel.kt` (one
  observes a Flow, the other does a one-shot fetch).
- **Action + reload pattern**: `creator/quiz/ManageQuiz.kt` —
  `runAction` helper for delete/duplicate with `workingOn` flag.
- **Parallel fetches**: `creator/batch/ViewSubjects.kt` — uses
  `coroutineScope { ... .map { async { ... } }.awaitAll() }` to fan out
  per-subject chapter fetches in parallel.
- **Large + complex**: `student/quiz/TakeQuiz.kt` +
  `TakeQuizViewModel.kt` — the VM owns answer state, cheating
  violations, attempt resume; the Composable owns the
  `TimerManager` instance. Use this as the template when migrating
  any screen that has > 5 pieces of mutable state.