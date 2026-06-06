package com.studypur.quizx.creator.quiz

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.test.TestRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ManageQuizUiState(
    val isLoading: Boolean = true,
    val tests: List<TestModel> = emptyList(),
    val error: Throwable? = null,
    /** Test currently being deleted/duplicated, null otherwise. */
    val workingOn: String? = null,
    val searchQuery: String = "",
    val selectedTestIds: Set<String> = emptySet(),
    val isBulkDeleting: Boolean = false,
    val sortOrder: String = "Newest" // "Newest", "A-Z", "Most Attempts"
)

@HiltViewModel
class ManageQuizViewModel @Inject constructor(
    private val repo: TestRepository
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

    /** Clones the test under a new id with the given creator. */
    fun duplicate(sourceTestId: String, callerUserId: String) {
        runAction(sourceTestId) {
            val newId = repo.duplicateTest(sourceTestId, callerUserId)
            com.studypur.quizx.common.Analytics.quizDuplicated(sourceTestId, newId)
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
