package com.studypur.quizx.student.quiz

import android.content.Context
import android.os.SystemClock
import com.studypur.quizx.offline.db.AppDatabase
import com.studypur.quizx.test_engine.AttemptStore
import com.studypur.quizx.test_engine.toRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.common.Analytics
import com.studypur.quizx.common.Logger
import com.studypur.quizx.common.NetworkUtils
import com.studypur.quizx.creator.questions.Question
import com.studypur.quizx.creator.quiz.TestModel
import com.studypur.quizx.data.test.QuestionRepository
import com.studypur.quizx.data.test.TestAttemptRepository
import com.studypur.quizx.data.test.TestRepository
import com.studypur.quizx.offline.CacheManager
import com.studypur.quizx.test_engine.SubmitTest
import com.studypur.quizx.test_engine.TestAttempt
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * State for the test-taking screen.
 *
 * Mutability lives in three buckets:
 *  - immutable load (test, questions, attempt) — written once on init
 *  - per-question state (selectedAnswers, markedForReview, currentIndex)
 *  - lifecycle state (isLoading, isSubmitting, cheatViolations,
 *    timeRemaining, error)
 *
 * The whole thing is one StateFlow so the screen recomposes from a
 * single source of truth.
 */
data class TakeQuizUiState(
    val isLoading: Boolean = true,
    val test: TestModel? = null,
    val questions: List<Question> = emptyList(),
    val attempt: TestAttempt? = null,
    val currentIndex: Int = 0,
    val selectedAnswers: Map<String, String> = emptyMap(),
    val markedForReview: Set<String> = emptySet(),
    val questionTimeMs: Map<String, Long> = emptyMap(),
    val isSubmitting: Boolean = false,
    val isPaused: Boolean = false,
    val cheatViolations: Int = 0,
    val error: Throwable? = null,
    /**
     * `null` while the timer hasn't started or after submit; otherwise
     * the seconds remaining as computed by [TimerManager.timeRemaining].
     * The screen wires the TimerManager directly because timer ticks are
     * UI-loop concerns; the VM only initialises duration.
     */
    val initialDurationSeconds: Long? = null
)

@HiltViewModel
class TakeQuizViewModel @Inject constructor(
    private val tests: TestRepository,
    private val questions: QuestionRepository,
    private val attempts: TestAttemptRepository,
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    private val _state = MutableStateFlow(TakeQuizUiState())
    val state: StateFlow<TakeQuizUiState> = _state.asStateFlow()

    private val dao by lazy { AppDatabase.getDatabase(appContext).appDao() }
    private val draftLock = Mutex()
    private var lastCloudSave = SystemClock.elapsedRealtime()
    private var deadline = 0L
    private var cloudDraft = false
    private var cloudWrites = 0

    fun remainingSeconds(): Long = ((deadline - SystemClock.elapsedRealtime() + 999) / 1000).coerceAtLeast(0)

    fun load(testId: String) {
        if (_state.value.attempt?.testId == testId) return
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val userId = GetSession.getUserId(appContext) ?: error("Not signed in")
                val isOnline = NetworkUtils.isNetworkAvailable(appContext)

                // Test + questions: prefer cache offline, server when online.
                val test: TestModel?
                val qList: List<Question>
                if (isOnline) {
                    test = tests.getTest(testId)
                    val server = questions.getQuestionsForTest(testId)
                    qList = server
                    // Background-cache the freshly-fetched data; failure is
                    // non-fatal because we already have what the user needs.
                    viewModelScope.launch(Dispatchers.IO) cache@{
                        try {
                            if (GetSession.getUserId(appContext) != userId) return@cache
                            if (test != null) CacheManager.saveTests(appContext, listOf(test))
                            CacheManager.saveQuestions(appContext, testId, server)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Logger.w("TakeQuizVM", "Offline cache update failed", e)
                        }
                    }
                } else {
                    test = withContext(Dispatchers.IO) {
                        CacheManager.getCachedTestById(appContext, testId)
                    }
                    qList = CacheManager.getCachedQuestions(appContext, testId)
                }

                if (test == null || qList.isEmpty()) {
                    _state.update { it.copy(isLoading = false, test = test, questions = qList) }
                    return@launch
                }

                val attempt = AttemptStore(dao, attempts).start(userId, testId, isOnline)
                cloudDraft = !attempt.attemptId.startsWith("offline_")
                Analytics.testStart(testId)

                val totalDurationMs = test.duration * 60 * 1000L
                val elapsedMs = elapsedAttemptMs(attempt, System.currentTimeMillis())
                deadline = SystemClock.elapsedRealtime() + (totalDurationMs - elapsedMs).coerceAtLeast(0L)
                val remainingSec = remainingSeconds()

                _state.update {
                    it.copy(
                        isLoading = false,
                        test = test,
                        questions = qList,
                        attempt = attempt,
                        currentIndex = attempt.currentIndex.coerceIn(0, (qList.size - 1).coerceAtLeast(0)),
                        selectedAnswers = attempt.answers,
                        markedForReview = attempt.markedForReview.toSet(),
                        questionTimeMs = attempt.questionTimeMs,
                        isPaused = attempt.status == "PAUSED",
                        initialDurationSeconds = remainingSec
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e("TakeQuizVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun setCurrentIndex(index: Int) {
        _state.update { it.copy(currentIndex = index.coerceIn(0, (it.questions.size - 1).coerceAtLeast(0))) }
        persistProgress()
    }

    fun nextQuestion() = setCurrentIndex(_state.value.currentIndex + 1)
    fun prevQuestion() = setCurrentIndex(_state.value.currentIndex - 1)

    /** Selects an answer for the given question and persists it server-side. */
    fun selectAnswer(questionId: String, optionKey: String) {
        _state.value.attempt ?: return
        _state.update { s -> s.copy(selectedAnswers = s.selectedAnswers + (questionId to optionKey)) }
        persistProgress()
    }

    fun clearAnswer(questionId: String) {
        _state.value.attempt ?: return
        _state.update { s -> s.copy(selectedAnswers = s.selectedAnswers - questionId) }
        persistProgress()
    }

    fun addQuestionTime(questionId: String, deltaMs: Long) {
        if (deltaMs <= 0L) return
        _state.update { s ->
            s.copy(questionTimeMs = s.questionTimeMs + (questionId to ((s.questionTimeMs[questionId] ?: 0L) + deltaMs)))
        }
        if (SystemClock.elapsedRealtime() - lastCloudSave >= 30_000L) persistProgress()
    }

    fun toggleMarkedForReview(questionId: String) {
        _state.update { s ->
            val next = if (s.markedForReview.contains(questionId)) s.markedForReview - questionId
                       else s.markedForReview + questionId
            s.copy(markedForReview = next)
        }
        persistProgress()
    }

    fun pause(remainingSeconds: Long) {
        val s = _state.value
        val attempt = s.attempt ?: return
        if (s.isPaused || s.isSubmitting) return
        _state.update {
            it.copy(
                isPaused = true,
                initialDurationSeconds = remainingSeconds,
                attempt = attempt.copy(
                    status = "PAUSED",
                    pausedAt = System.currentTimeMillis(),
                    answers = s.selectedAnswers,
                    currentIndex = s.currentIndex,
                    markedForReview = s.markedForReview.toList(),
                    questionTimeMs = s.questionTimeMs
                )
            )
        }
        persistProgress(forceCloud = true)
    }

    fun resume(remainingSeconds: Long) {
        val s = _state.value
        val attempt = s.attempt ?: return
        if (!s.isPaused || s.isSubmitting) return
        val pausedMs = if (attempt.pausedAt > 0) (System.currentTimeMillis() - attempt.pausedAt).coerceAtLeast(0) else 0
        deadline = SystemClock.elapsedRealtime() + remainingSeconds * 1000
        _state.update {
            it.copy(isPaused = false, initialDurationSeconds = remainingSeconds,
                attempt = attempt.copy(status = "IN_PROGRESS", pausedAt = 0L,
                    totalPausedMs = attempt.totalPausedMs + pausedMs))
        }
        persistProgress(forceCloud = true)
    }

    fun saveCurrentProgress() = persistProgress(forceCloud = true)

    /**
     * Records that the user backgrounded the app while a test was in
     * progress. Returns true if the cap was hit and the screen should
     * trigger an auto-submit.
     */
    fun recordCheatViolation(): Boolean {
        var hit = false
        _state.update { s ->
            val next = s.cheatViolations + 1
            hit = next >= MAX_CHEAT_VIOLATIONS && !s.isSubmitting && s.attempt != null
            s.copy(cheatViolations = next)
        }
        return hit
    }

    /**
     * Submits the test using the existing [SubmitTest] facade so the
     * online/offline branching stays in one place. We don't move that
     * logic into the repository because it depends on Room + Android
     * Context for offline persistence.
     */
    fun submit(onSuccess: (attemptId: String) -> Unit, onFailure: (Exception) -> Unit) {
        val s = _state.value
        val attempt = s.attempt ?: run {
            onFailure(IllegalStateException("No active attempt"))
            return
        }
        if (s.isSubmitting) return
        _state.update { it.copy(isSubmitting = true) }
        val finalAttempt = attempt.copy(
            answers = s.selectedAnswers,
            currentIndex = s.currentIndex,
            markedForReview = s.markedForReview.toList(),
            questionTimeMs = s.questionTimeMs
        )
        SubmitTest.submit(
            context = appContext,
            attempt = finalAttempt,
            onSuccess = { resultId ->
                if (resultId == null) com.studypur.quizx.offline.SyncManager.syncNow(appContext)
                Analytics.quizStorage(cloudWrites, resultId == null)
                Analytics.testSubmit(attempt.testId)
                onSuccess(attempt.attemptId)
            },
            onFailure = { e ->
                _state.update { it.copy(isSubmitting = false, error = e) }
                onFailure(e)
            }
        )
    }

    private companion object {
        const val MAX_CHEAT_VIOLATIONS = 3
    }

    private fun persistProgress(forceCloud: Boolean = false) {
        val s = _state.value
        val attempt = s.attempt ?: return
        if (s.isSubmitting) return
        val snapshot = attempt.copy(
            answers = s.selectedAnswers, currentIndex = s.currentIndex,
            markedForReview = s.markedForReview.toList(), questionTimeMs = s.questionTimeMs,
            lastSavedAt = System.currentTimeMillis()
        )
        val now = SystemClock.elapsedRealtime()
        val upload = forceCloud || now - lastCloudSave >= 30_000L
        if (upload) lastCloudSave = now
        com.studypur.quizx.common.AppScope.launch(Dispatchers.Main.immediate) {
            try {
                draftLock.withLock { dao.saveDraft(snapshot.toRow()) }
                if (cloudDraft && upload && GetSession.getUserId(appContext) == snapshot.userId &&
                    NetworkUtils.isNetworkAvailable(appContext)) {
                    attempts.saveProgress(snapshot)
                    cloudWrites++
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e("TakeQuizVM", "saveProgress failed", e)
                _state.update { it.copy(error = e) }
            }
        }
    }

    private fun elapsedAttemptMs(attempt: TestAttempt, now: Long): Long {
        val effectiveNow = if (attempt.status == "PAUSED" && attempt.pausedAt > 0L) {
            attempt.pausedAt
        } else {
            now
        }
        return (effectiveNow - attempt.startedAt - attempt.totalPausedMs).coerceAtLeast(0L)
    }
}
