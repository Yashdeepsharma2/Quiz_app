package com.studypur.quizx.student.quiz

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.common.Logger
import com.studypur.quizx.common.NetworkUtils
import com.studypur.quizx.creator.quiz.TestModel
import com.studypur.quizx.data.batch.BatchRepository
import com.studypur.quizx.data.bookmarks.BookmarkRepository
import com.studypur.quizx.data.enrollments.EnrollmentRepository
import com.studypur.quizx.data.test.TestRepository
import com.studypur.quizx.offline.CacheManager
import com.studypur.quizx.student.bookmarks.Bookmark
import com.studypur.quizx.student.bookmarks.BookmarkType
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

data class QuizListUiState(
    val isLoading: Boolean = true,
    val tests: List<TestModel> = emptyList(),
    val accessedTestIds: Set<String> = emptySet(),
    val bookmarkedTestIds: Set<String> = emptySet(),
    val error: Throwable? = null
)

@HiltViewModel
class QuizListViewModel @Inject constructor(
    private val tests: TestRepository,
    private val enrollments: EnrollmentRepository,
    private val bookmarks: BookmarkRepository,
    private val batchRepo: BatchRepository,
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    private val _state = MutableStateFlow(QuizListUiState())
    val state: StateFlow<QuizListUiState> = _state.asStateFlow()

    fun load(batchId: String?) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }

            // Offline-first: hydrate the list from cache so the user sees
            // something immediately while we go to the network.
            val cachedTests = if (batchId != null) {
                withContext(Dispatchers.IO) { CacheManager.getCachedTests(appContext, batchId) }
            } else emptyList()
            if (cachedTests.isNotEmpty()) {
                val uid = GetSession.getUserId(appContext)
                val cachedAccess = uid?.let {
                    appContext.getSharedPreferences("quiz_access", Context.MODE_PRIVATE).getStringSet(it, emptySet())
                }.orEmpty()
                _state.update { it.copy(tests = cachedTests, accessedTestIds = cachedAccess, isLoading = false) }
            }

            if (!NetworkUtils.isNetworkAvailable(appContext)) {
                _state.update { it.copy(isLoading = false) }
                return@launch
            }

            try {
                val serverTests = if (batchId != null) {
                    tests.getTestsForBatch(batchId)
                } else {
                    tests.getAllTests()
                }
                val userId = GetSession.getUserId(appContext)
                val batch = batchId?.let { runCatching { batchRepo.getBatch(it) }.getOrNull() }
                val processedTests = if (batch?.isDemo == true) {
                    serverTests.map { it.copy(isDemo = true) }
                } else serverTests

                val accessIds = if (userId != null) {
                    runCatching { enrollments.getAccessedTestIds(userId) }
                        .getOrDefault(emptyList())
                        .toSet()
                } else emptySet()

                if (batchId != null && userId != null && GetSession.getUserId(appContext) == userId) {
                    try {
                        CacheManager.saveTests(appContext, processedTests, batchId)
                        appContext.getSharedPreferences("quiz_access", Context.MODE_PRIVATE).edit()
                            .putStringSet(userId, accessIds).apply()
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Logger.w("QuizListVM", "Could not refresh offline tests", e)
                    }
                }
                val bookmarkedIds = if (userId != null) {
                    runCatching {
                        bookmarks.getBookmarkedItemIds(
                            userId = userId,
                            type = BookmarkType.QUIZ,
                            itemIds = processedTests.map { it.testId }
                        )
                    }.getOrDefault(emptySet())
                } else emptySet()

                _state.update {
                    it.copy(
                        isLoading = false,
                        tests = processedTests,
                        accessedTestIds = accessIds,
                        bookmarkedTestIds = bookmarkedIds
                    )
                }
            } catch (e: Exception) {
                Logger.e("QuizListVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun toggleBookmark(test: TestModel) {
        val userId = GetSession.getUserId(appContext) ?: return
        val isBookmarked = _state.value.bookmarkedTestIds.contains(test.testId)
        _state.update { state ->
            val next = if (isBookmarked) state.bookmarkedTestIds - test.testId
                       else state.bookmarkedTestIds + test.testId
            state.copy(bookmarkedTestIds = next)
        }
        viewModelScope.launch {
            try {
                if (isBookmarked) {
                    bookmarks.removeItem(userId, BookmarkType.QUIZ, test.testId)
                } else {
                    bookmarks.add(
                        Bookmark(
                            userId = userId,
                            bookmarkType = BookmarkType.QUIZ.name,
                            itemId = test.testId,
                            testId = test.testId,
                            testTitle = test.title,
                            title = test.title
                        )
                    )
                }
            } catch (e: Exception) {
                Logger.e("QuizListVM", "toggleBookmark failed", e)
                _state.update { state ->
                    val rolled = if (isBookmarked) state.bookmarkedTestIds + test.testId
                                 else state.bookmarkedTestIds - test.testId
                    state.copy(bookmarkedTestIds = rolled)
                }
            }
        }
    }
}
