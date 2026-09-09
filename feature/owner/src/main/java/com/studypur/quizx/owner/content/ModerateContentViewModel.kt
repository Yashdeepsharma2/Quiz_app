package com.studypur.quizx.owner.content

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.common.Logger
import com.studypur.quizx.creator.batch.Batch
import com.studypur.quizx.creator.quiz.TestModel
import com.studypur.quizx.data.batch.BatchRepository
import com.studypur.quizx.data.test.TestRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class ModerateContentUiState(
    val isLoading: Boolean = true,
    val batches: List<Batch> = emptyList(),
    val tests: List<TestModel> = emptyList(),
    val selectedTab: Int = 0,
    val error: Throwable? = null
)

@HiltViewModel
class ModerateContentViewModel @Inject constructor(
    private val batches: BatchRepository,
    private val tests: TestRepository,
    private val functions: FirebaseFunctions
) : ViewModel() {

    private val _state = MutableStateFlow(ModerateContentUiState())
    val state: StateFlow<ModerateContentUiState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val batchRows = batches.fetchBatches()
                val testRows = tests.getAllTests()
                _state.update { it.copy(isLoading = false, batches = batchRows, tests = testRows) }
            } catch (e: Exception) {
                Logger.e("ModerateContentVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun selectTab(index: Int) {
        _state.update { it.copy(selectedTab = index) }
    }

    fun deleteBatch(batchId: String) {
        val before = _state.value.batches
        _state.update { s -> s.copy(batches = s.batches.filter { it.batchId != batchId }) }
        viewModelScope.launch {
            try {
                functions.getHttpsCallable("adminDeleteBatch")
                    .call(mapOf("batchId" to batchId))
                    .await()
            } catch (e: Exception) {
                Logger.e("ModerateContentVM", "delete batch failed", e)
                _state.update { it.copy(batches = before) }
            }
        }
    }

    fun deleteTest(testId: String) {
        val before = _state.value.tests
        _state.update { s -> s.copy(tests = s.tests.filter { it.testId != testId }) }
        viewModelScope.launch {
            try {
                functions.getHttpsCallable("adminDeleteTest")
                    .call(mapOf("testId" to testId))
                    .await()
            } catch (e: Exception) {
                Logger.e("ModerateContentVM", "delete test failed", e)
                _state.update { it.copy(tests = before) }
            }
        }
    }
}
