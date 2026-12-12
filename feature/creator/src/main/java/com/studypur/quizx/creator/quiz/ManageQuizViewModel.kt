package com.studypur.quizx.creator.quiz

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.creator.questions.AIGenerator
import com.studypur.quizx.creator.questions.ParsedQuestion
import com.studypur.quizx.creator.series.SeriesModel
import com.studypur.quizx.data.series.SeriesRepository
import com.studypur.quizx.data.test.QuestionRepository
import com.studypur.quizx.data.test.TestRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Filter chips available on the ManageQuiz screen. */
enum class QuizFilter { DEMO, PAID, PINNED }

data class ManageQuizUiState(
    val isLoading: Boolean = true,
    val tests: List<TestModel> = emptyList(),
    val error: Throwable? = null,
    /** Test currently being deleted/duplicated, null otherwise. */
    val workingOn: String? = null,
    val searchQuery: String = "",
    val selectedTestIds: Set<String> = emptySet(),
    val isBulkDeleting: Boolean = false,
    val sortOrder: String = "Newest", // "Newest", "A-Z", "Most Attempts", "Least Attempts"
    val activeFilters: Set<QuizFilter> = emptySet(),
    val availableSeries: List<SeriesModel> = emptyList()
)

@HiltViewModel
class ManageQuizViewModel @Inject constructor(
    private val repo: TestRepository,
    private val questionRepo: QuestionRepository,
    private val seriesRepo: SeriesRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ManageQuizUiState())
    val state: StateFlow<ManageQuizUiState> = _state.asStateFlow()

    private var batchId: String = ""

    fun load(batchId: String) {
        this.batchId = batchId
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val rows = repo.getTestsForBatch(batchId)
                _state.update { it.copy(isLoading = false, tests = rows) }
            } catch (e: Exception) {
                Logger.e("ManageQuizVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun renameFolder(oldFolder: String, newFolder: String) {
        viewModelScope.launch {
            try {
                val testsToUpdate = _state.value.tests.filter { it.folder == oldFolder }
                testsToUpdate.forEach { test ->
                    repo.updateTestFolder(test.testId, newFolder)
                }
                _state.update { s ->
                    s.copy(tests = s.tests.map { if (it.folder == oldFolder) it.copy(folder = newFolder) else it })
                }
            } catch (e: Exception) {
                Logger.e("ManageQuizVM", "renameFolder failed", e)
            }
        }
    }

    fun updateTestFolder(testId: String, newFolder: String) {
        viewModelScope.launch {
            try {
                repo.updateTestFolder(testId, newFolder)
                _state.update { s ->
                    s.copy(tests = s.tests.map { if (it.testId == testId) it.copy(folder = newFolder) else it })
                }
            } catch (e: Exception) {
                Logger.e("ManageQuizVM", "updateTestFolder failed", e)
            }
        }
    }

    /** Loads the creator's series list for the "Clone to Series" menu. */
    fun loadSeries(userId: String) {
        viewModelScope.launch {
            try {
                val series = seriesRepo.getSeriesCreatedBy(userId)
                _state.update { it.copy(availableSeries = series) }
            } catch (e: Exception) {
                Logger.e("ManageQuizVM", "loadSeries failed", e)
            }
        }
    }

    /** Reload the test list — called after duplicate/delete completes. */
    fun refresh() = load(batchId)

    fun updateSearchQuery(query: String) {
        _state.update { it.copy(searchQuery = query) }
    }

    fun updateSortOrder(sortOrder: String) {
        _state.update { it.copy(sortOrder = sortOrder) }
    }

    fun toggleTestSelection(testId: String) {
        _state.update {
            val currentSelected = it.selectedTestIds
            val newSelected = if (currentSelected.contains(testId)) {
                currentSelected - testId
            } else {
                currentSelected + testId
            }
            it.copy(selectedTestIds = newSelected)
        }
    }

    /** Selects all currently visible (filtered) test IDs. */
    fun selectAll(visibleTestIds: List<String>) {
        _state.update { it.copy(selectedTestIds = visibleTestIds.toSet()) }
    }

    /** Deselects all tests. */
    fun deselectAll() {
        _state.update { it.copy(selectedTestIds = emptySet()) }
    }

    fun toggleFilter(filter: QuizFilter) {
        _state.update {
            val current = it.activeFilters
            val next = if (current.contains(filter)) current - filter else current + filter
            it.copy(activeFilters = next)
        }
    }

    fun togglePin(testId: String, isPinned: Boolean) {
        viewModelScope.launch {
            try {
                repo.updateTestPinnedStatus(testId, isPinned)
                refresh()
            } catch (e: Exception) {
                Logger.e("ManageQuizVM", "togglePin failed", e)
            }
        }
    }

    fun toggleDemo(testId: String, isDemo: Boolean) {
        viewModelScope.launch {
            try {
                repo.updateTestDemoStatus(testId, isDemo)
                refresh()
            } catch (e: Exception) {
                Logger.e("ManageQuizVM", "toggleDemo failed", e)
            }
        }
    }

    fun bulkDeleteSelected() {
        val idsToDelete = _state.value.selectedTestIds.toList()
        if (idsToDelete.isEmpty()) return

        _state.update { it.copy(isBulkDeleting = true) }
        viewModelScope.launch {
            try {
                repo.bulkDeleteTests(idsToDelete)
                _state.update { it.copy(selectedTestIds = emptySet(), isBulkDeleting = false) }
            } catch (e: Exception) {
                Logger.e("ManageQuizVM", "bulk delete failed", e)
                _state.update { it.copy(isBulkDeleting = false, error = e) }
            } finally {
                refresh()
            }
        }
    }

    /** Cascade-deletes the test + its question docs. */
    fun delete(testId: String) {
        runAction(testId) {
            repo.deleteTestWithQuestions(testId)
            com.studypur.quizx.common.Analytics.quizDeleted(testId)
        }
    }

    /**
     * Clones the test under a new id with the given creator.
     * @param customTitle optional override — defaults to "<original> (Copy)".
     */
    fun duplicate(sourceTestId: String, callerUserId: String, customTitle: String? = null) {
        runAction(sourceTestId) {
            val newId = repo.duplicateTest(sourceTestId, callerUserId, customTitle)
            com.studypur.quizx.common.Analytics.quizDuplicated(sourceTestId, newId)
        }
    }

    /** Clones a quiz and places the clone into the given series. */
    fun cloneToSeries(sourceTestId: String, seriesId: String, callerUserId: String) {
        runAction(sourceTestId) {
            val newId = repo.cloneTestToSeries(sourceTestId, seriesId, callerUserId)
            com.studypur.quizx.common.Analytics.quizClonedToSeries(sourceTestId, newId, seriesId)
        }
    }

    /**
     * Translates a full test by duplicating it, fetching all its public and private
     * questions, translating them via AI, and resaving them in bulk.
     */
    fun translateQuiz(sourceTestId: String, callerUserId: String, targetLanguage: String) {
        runAction(sourceTestId) {
            val srcTest = repo.getTest(sourceTestId) ?: return@runAction

            // 1. Create a translated stub test document
            val newId = java.util.UUID.randomUUID().toString()
            val newTitle = "${srcTest.title} ($targetLanguage)"
            val translatedTest = srcTest.copy(
                testId = newId,
                title = newTitle,
                baseLanguage = targetLanguage,
                medium = targetLanguage,
                createdBy = callerUserId,
                createdAt = null,
                attemptCount = 0,
                title_lowercase = newTitle.lowercase()
            )
            repo.upsertTest(translatedTest)

            // 2. Fetch and merge public & private questions into ParsedQuestion
            val publicQs = questionRepo.getQuestionsForTest(sourceTestId)
            val privateQs = questionRepo.getPrivateQuestionsForTest(sourceTestId)
            val privByQid = privateQs.associateBy { it.questionId }

            val parsedQuestions = publicQs.map { pub ->
                val priv = privByQid[pub.questionId]
                ParsedQuestion(
                    questionId = pub.questionId, // Will be overridden in chunk loop with new ID
                    testId = newId,
                    questionText = pub.questionText,
                    optionA = pub.optionA,
                    optionB = pub.optionB,
                    optionC = pub.optionC,
                    optionD = pub.optionD,
                    correctAnswer = priv?.correctAnswer ?: "",
                    explanation = priv?.explanation ?: "",
                    explanationImage = priv?.explanationImage.orEmpty(),
                    imageUrl = pub.imageUrl,
                    optionAImageUrl = pub.optionAImageUrl,
                    optionBImageUrl = pub.optionBImageUrl,
                    optionCImageUrl = pub.optionCImageUrl,
                    optionDImageUrl = pub.optionDImageUrl,
                    marks = pub.marks,
                    negativeMarks = pub.negativeMarks,
                    subject = pub.subject,
                    topic = pub.topic,
                    type = pub.type,
                    matchPairs = pub.matchPairs,
                    statements = pub.statements
                )
            }

            // 3. Send them to AI one-by-one (or in small batches) for translation
            // In a real app we might batch them in the AI call, but the simplest
            // and safest approach with Gemini context windows is mapping over them.
            val translatedQs = mutableListOf<ParsedQuestion>()
            for (pq in parsedQuestions) {
                try {
                    val translatedPq = AIGenerator.translateQuestion(pq, targetLanguage)
                    // Ensure IDs match the new test
                    translatedQs.add(translatedPq.copy(
                        questionId = java.util.UUID.randomUUID().toString(),
                        testId = newId
                    ))
                } catch (e: Exception) {
                    Logger.e("ManageQuizVM", "Question translation failed, keeping original", e)
                    // Fallback to original text if AI fails
                    translatedQs.add(pq.copy(
                        questionId = java.util.UUID.randomUUID().toString(),
                        testId = newId
                    ))
                }
            }

            // 4. Bulk save
            questionRepo.bulkAddParsed(newId, translatedQs)
        }
    }

    /**
     * Internal: gates a long-running action behind the `workingOn` flag
     * and schedules a refresh on completion. Public callers use the
     * typed `delete` / `duplicate` methods above.
     */
    private fun runAction(testId: String, block: suspend () -> Unit) {
        if (_state.value.workingOn != null) return
        _state.update { it.copy(workingOn = testId) }
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                Logger.e("ManageQuizVM", "action failed", e)
                _state.update { it.copy(error = e) }
            } finally {
                _state.update { it.copy(workingOn = null) }
                refresh()
            }
        }
    }
}
