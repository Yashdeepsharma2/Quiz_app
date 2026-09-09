package com.studypur.quizx.student.dashboard

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.common.Logger
import com.studypur.quizx.creator.batch.Batch
import com.studypur.quizx.creator.quiz.TestModel
import com.studypur.quizx.api.discovery.DiscoveryApi
import com.studypur.quizx.banner.HomepageBanner
import com.studypur.quizx.data.announcements.AnnouncementRepository
import com.studypur.quizx.data.banners.HomepageBannerRepository
import com.studypur.quizx.data.batch.BatchRepository
import com.studypur.quizx.data.enrollments.EnrollmentRepository
import com.studypur.quizx.data.gamification.GamificationRepository
import com.studypur.quizx.data.live.LiveSessionRepository
import com.studypur.quizx.data.test.TestRepository
import com.studypur.quizx.live.LiveSession
import com.studypur.quizx.notification.Announcement
import com.studypur.quizx.student.gamification.GamificationData
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DashboardUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val announcements: List<Announcement> = emptyList(),
    /** Owner-curated promo banners, filtered to those live "right now". */
    val homepageBanners: List<HomepageBanner> = emptyList(),
    val recommendedBatches: List<Batch> = emptyList(),
    val popularTests: List<TestModel> = emptyList(),
    val enrolledBatches: List<Batch> = emptyList(),
    val gamification: GamificationData = GamificationData(),
    /**
     * Set to a non-null [LiveSession] when [DashboardViewModel.checkResumableLiveSession]
     * finds the user is mid-session somewhere. The screen renders a
     * "Resume live class?" dialog from this; cleared via [dismissResumePrompt]
     * when the user dismisses, or after the user navigates away into the
     * live screen.
     */
    val resumableLiveSession: LiveSession? = null,
    val error: Throwable? = null
)

/**
 * Dashboard fans out 5 independent reads (enrollments, recommended,
 * popular, announcements, gamification) in parallel via async/awaitAll.
 * The original code did them serially, which on a cold open was a
 * 5-round-trip latency budget; now it's 1 round-trip wall-clock.
 */
@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val batches: BatchRepository,
    private val tests: TestRepository,
    private val enrollments: EnrollmentRepository,
    private val announcements: AnnouncementRepository,
    private val homepageBanners: HomepageBannerRepository,
    private val gamification: GamificationRepository,
    private val liveSessions: LiveSessionRepository,
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    private val _state = MutableStateFlow(DashboardUiState())
    val state: StateFlow<DashboardUiState> = _state.asStateFlow()

    fun load() = doLoad(initial = true)

    fun refresh() = doLoad(initial = false)

    /**
     * One-shot check for "did the user close the app mid-live-class?"
     * Runs alongside the dashboard fetches; result populates
     * [DashboardUiState.resumableLiveSession]. Failure is silent — the
     * resume prompt is a courtesy feature, not load-blocking.
     */
    fun checkResumableLiveSession() {
        viewModelScope.launch {
            val resumable = runCatching { liveSessions.findActiveSessionForCurrentUser() }
                .onFailure { Logger.w("DashboardVM", "findActiveSession failed", it) }
                .getOrNull()
            if (resumable != null) {
                _state.update { it.copy(resumableLiveSession = resumable) }
            }
        }
    }

    /** Clears the resume prompt after the user dismisses it. */
    fun dismissResumePrompt() {
        _state.update { it.copy(resumableLiveSession = null) }
    }

    private fun doLoad(initial: Boolean) {
        viewModelScope.launch {
            _state.update {
                if (initial) it.copy(isLoading = true, error = null)
                else it.copy(isRefreshing = true, error = null)
            }
            val userId = GetSession.getUserId(appContext) ?: run {
                _state.update { it.copy(isLoading = false, isRefreshing = false) }
                return@launch
            }
            try {
                // Six independent fetches kicked off in parallel; the
                // whole block runs under a single PerfTracer trace so
                // we can see end-to-end dashboard load latency in the
                // Firebase Console (broken down by initial vs refresh
                // via the `mode` attribute).
                val results = com.studypur.quizx.common.PerfTracer.time(
                    name = com.studypur.quizx.common.PerfTracer.Names.DASHBOARD_LOAD,
                    attributes = mapOf("mode" to if (initial) "initial" else "refresh")
                ) {
                    coroutineScope {
                        val enrolledBatchIdsAsync = async { enrollments.getEnrolledBatchIds(userId) }
                        val recommendedAsync = async { DiscoveryApi.getRecommendedBatches(userId, limit = 5) }
                        val popularAsync = async { tests.getPopular(limit = 5) }
                        val announcementsAsync = async { announcements.getAll() }
                        val bannersAsync = async {
                            runCatching { homepageBanners.getAllActive() }
                                .getOrDefault(emptyList())
                        }
                        val gamiAsync = async {
                            runCatching { gamification.getForUser(userId) }
                                .getOrDefault(null) ?: GamificationData(userId = userId)
                        }

                        DashboardFetched(
                            batchIds = enrolledBatchIdsAsync.await(),
                            recommended = recommendedAsync.await(),
                            popular = popularAsync.await(),
                            rawAnnouncements = announcementsAsync.await(),
                            rawBanners = bannersAsync.await(),
                            gamification = gamiAsync.await()
                        )
                    }
                }

                // Hydrate enrolled-batch details (whereIn capped at 30 inside repo)
                val enrolledBatches = if (results.batchIds.isEmpty()) emptyList()
                else batches.getBatchesByIds(results.batchIds)

                // Filter announcements: ALL or BATCH-targeted at one of the
                // user's enrolled batches. Server doesn't pre-filter (saves
                // index pressure for small announcement counts).
                val visibleAnnouncements = results.rawAnnouncements
                    .filter {
                        it.targetType == "ALL" ||
                            (it.targetType == "BATCH" && results.batchIds.contains(it.targetId))
                    }
                    .sortedByDescending { it.createdAt }

                // Promo banners that are both owner-active AND inside their
                // scheduling window right now (see HomepageBanner.isLiveNow).
                val visibleBanners = results.rawBanners.filter { it.isLiveNow() }

                _state.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        announcements = visibleAnnouncements,
                        homepageBanners = visibleBanners,
                        recommendedBatches = results.recommended,
                        popularTests = results.popular,
                        enrolledBatches = enrolledBatches,
                        gamification = results.gamification
                    )
                }

                // Mirror gamification values into the home-screen
                // widget's SharedPrefs cache + tickle every installed
                // instance so it picks up the change immediately.
                // Wrapped in runCatching because the widget should
                // NEVER take down the dashboard load on a transient
                // BroadcastIntent failure.
                runCatching {
                    com.studypur.quizx.widget.WidgetStateCache.write(
                        appContext,
                        streak = results.gamification.currentStreak,
                        coins = results.gamification.totalCoins
                    )
                    com.studypur.quizx.widget.StreakWidgetProvider.requestUpdate(appContext)
                }
            } catch (e: Exception) {
                Logger.e("DashboardVM", "load failed", e)
                _state.update { it.copy(isLoading = false, isRefreshing = false, error = e) }
            }
        }
    }

    private data class DashboardFetched(
        val batchIds: List<String>,
        val recommended: List<Batch>,
        val popular: List<TestModel>,
        val rawAnnouncements: List<Announcement>,
        val rawBanners: List<HomepageBanner>,
        val gamification: GamificationData
    )
}
