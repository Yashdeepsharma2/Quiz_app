package com.studypur.quizx.creator.batch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.batch.BatchRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ManageBatchesUiState(
    val isLoading: Boolean = true,
    val batches: List<Batch> = emptyList(),
    val error: Throwable? = null
)

@HiltViewModel
class ManageBatchesViewModel @Inject constructor(
    private val repo: BatchRepository,
    private val testRepo: com.studypur.quizx.data.test.TestRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ManageBatchesUiState())
    val state: StateFlow<ManageBatchesUiState> = _state.asStateFlow()

    private var lastUserId: String? = null

    // For Quiz Add Modal
    private val _userTests = MutableStateFlow<List<com.studypur.quizx.creator.quiz.TestModel>>(emptyList())
    val userTests: StateFlow<List<com.studypur.quizx.creator.quiz.TestModel>> = _userTests.asStateFlow()

    private val _isAddingQuizzes = MutableStateFlow(false)
    val isAddingQuizzes: StateFlow<Boolean> = _isAddingQuizzes.asStateFlow()

    fun load(userId: String) {
        if (userId.isBlank()) {
            _state.update { it.copy(isLoading = false) }
            return
        }
        lastUserId = userId
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val rows = repo.getBatchesCreatedBy(userId)
                _state.update { it.copy(isLoading = false, batches = rows.sortedBy { it.orderIndex }) }
            } catch (e: Exception) {
                Logger.e("ManageBatchesVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun updateBatchFolder(batchId: String, newFolder: String) {
        viewModelScope.launch {
            val batch = _state.value.batches.find { it.batchId == batchId } ?: return@launch
            val updated = batch.copy(folder = newFolder)
            try {
                repo.upsertBatch(updated)
                _state.update { s -> s.copy(batches = s.batches.map { if (it.batchId == batchId) updated else it }.sortedBy { it.orderIndex }) }
            } catch (e: Exception) {
                Logger.e("ManageBatchesVM", "updateBatchFolder failed", e)
            }
        }
    }

    fun renameFolder(oldFolder: String, newFolder: String) {
        viewModelScope.launch {
            try {
                val batchesToUpdate = _state.value.batches.filter { it.folder == oldFolder }
                batchesToUpdate.forEach { batch ->
                    repo.upsertBatch(batch.copy(folder = newFolder))
                }
                _state.update { s ->
                    s.copy(batches = s.batches.map { if (it.folder == oldFolder) it.copy(folder = newFolder) else it })
                }
            } catch (e: Exception) {
                Logger.e("ManageBatchesVM", "renameFolder failed", e)
            }
        }
    }

    fun moveBatch(batchId: String, moveUp: Boolean) {
        _state.update { s ->
            val list = s.batches.toMutableList()
            val index = list.indexOfFirst { it.batchId == batchId }
            if (index == -1) return@update s

            val currentBatch = list[index]
            val folderList = list.filter { it.folder == currentBatch.folder }
            val folderIndex = folderList.indexOfFirst { it.batchId == batchId }

            if (moveUp && folderIndex > 0) {
                val prevBatch = folderList[folderIndex - 1]
                val prevIndex = list.indexOfFirst { it.batchId == prevBatch.batchId }

                val currentOrder = currentBatch.orderIndex
                val prevOrder = prevBatch.orderIndex

                val newCurrent = currentBatch.copy(orderIndex = prevOrder)
                val newPrev = prevBatch.copy(orderIndex = currentOrder)

                list[index] = newPrev
                list[prevIndex] = newCurrent

                viewModelScope.launch {
                    try {
                        repo.upsertBatch(newCurrent)
                        repo.upsertBatch(newPrev)
                    } catch (e: Exception) {
                        Logger.e("ManageBatchesVM", "order update failed", e)
                    }
                }
            } else if (!moveUp && folderIndex < folderList.size - 1) {
                val nextBatch = folderList[folderIndex + 1]
                val nextIndex = list.indexOfFirst { it.batchId == nextBatch.batchId }

                val currentOrder = currentBatch.orderIndex
                val nextOrder = nextBatch.orderIndex

                val newCurrent = currentBatch.copy(orderIndex = nextOrder)
                val newNext = nextBatch.copy(orderIndex = currentOrder)

                list[index] = newNext
                list[nextIndex] = newCurrent

                viewModelScope.launch {
                    try {
                        repo.upsertBatch(newCurrent)
                        repo.upsertBatch(newNext)
                    } catch (e: Exception) {
                        Logger.e("ManageBatchesVM", "order update failed", e)
                    }
                }
            }

            s.copy(batches = list.sortedBy { it.orderIndex })
        }
    }

    fun loadUserTests(userId: String) {
        viewModelScope.launch {
            try {
                val tests = testRepo.getTestsCreatedBy(userId)
                _userTests.value = tests
            } catch (e: Exception) {
                Logger.e("ManageBatchesVM", "loadUserTests failed", e)
            }
        }
    }

    fun addQuizzesToBatch(batchId: String, testIds: Set<String>, creatorId: String, onComplete: () -> Unit) {
        viewModelScope.launch {
            _isAddingQuizzes.value = true
            try {
                testIds.forEach { testId ->
                    val srcTest = testRepo.getTest(testId)
                    if (srcTest != null) {
                        val newTestId = testRepo.duplicateTest(testId, creatorId)
                        val updatedTest = srcTest.copy(testId = newTestId, batchId = batchId, createdAt = null, attemptCount = 0)
                        testRepo.upsertTest(updatedTest)
                    }
                }
            } catch (e: Exception) {
                Logger.e("ManageBatchesVM", "addQuizzesToBatch failed", e)
            } finally {
                _isAddingQuizzes.value = false
                onComplete()
            }
        }
    }

    fun delete(batchId: String) {
        viewModelScope.launch {
            try {
                repo.deleteBatch(batchId)
                // Optimistically remove from the in-memory list rather than
                // refetching to keep the UI snappy.
                _state.update { s -> s.copy(batches = s.batches.filter { it.batchId != batchId }) }
            } catch (e: Exception) {
                Logger.e("ManageBatchesVM", "delete failed", e)
                _state.update { it.copy(error = e) }
            }
        }
    }
}
