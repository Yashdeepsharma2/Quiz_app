package com.studypur.quizx.creator.quiz

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.creator.batch.Batch
import com.studypur.quizx.data.batch.BatchRepository
import com.studypur.quizx.data.test.TestRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CreateQuizUiState(
    val isSaving: Boolean = false,
    val isLoadingBatches: Boolean = true,
    val availableBatches: List<Batch> = emptyList()
)

/**
 * Used by `CreateQuiz` (new) and via `EditQuizViewModel` for the
 * existing-test write path. Recomputes the search-related denormalised
 * fields (`title_lowercase`, `examName_lowercase`, `state_lowercase`,
 * `keywords`) on every save so search results stay accurate after edits.
 */
@HiltViewModel
class CreateQuizViewModel @Inject constructor(
    private val tests: TestRepository,
    private val batches: BatchRepository
) : ViewModel() {

    private val _state = MutableStateFlow(CreateQuizUiState())
    val state: StateFlow<CreateQuizUiState> = _state.asStateFlow()

    fun loadBatches(userId: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoadingBatches = true) }
            try {
                val userBatches = batches.getBatchesCreatedBy(userId)
                _state.update { it.copy(isLoadingBatches = false, availableBatches = userBatches) }
            } catch (e: Exception) {
                Logger.e("CreateQuizVM", "loadBatches failed", e)
                _state.update { it.copy(isLoadingBatches = false) }
            }
        }
    }

    /**
     * Creates a quiz and optionally places copies in additional batches.
     *
     * @param batchIds list of batch IDs to place the quiz in. The first
     *        batch gets the primary quiz; additional batches get independent
     *        clones via [TestRepository.duplicateTestToBatch].
     */
    fun submit(
        creatorId: String,
        existingTestId: String?,
        batchIds: List<String>,
        title: String,
        thumbnailUrl: String = "",
        description: String,
        stateField: String,
        examName: String,
        duration: Int,
        totalQuestions: Int,
        totalMarks: Double,
        negativeMarking: Double,
        isPaid: Boolean,
        price: Double,
        discountedPrice: Double,
        medium: String,
        baseLanguage: String,
        targetExams: List<String>,
        isDemo: Boolean,
        folder: String = "",
        onSaved: () -> Unit,
        onError: (Throwable) -> Unit
    ) {
        if (_state.value.isSaving) return

        if (isPaid && price <= 0.0) {
            onError(IllegalArgumentException("Paid quizzes must have a price greater than 0"))
            return
        }

        val primaryBatchId = batchIds.firstOrNull()
        if (primaryBatchId.isNullOrBlank()) {
            onError(IllegalArgumentException("At least one batch must be selected"))
            return
        }

        _state.update { it.copy(isSaving = true) }
        val testId = existingTestId ?: UUID.randomUUID().toString()
        val keywords = (title.lowercase().split(Regex("\\W+")) +
                description.lowercase().split(Regex("\\W+")))
            .filter { it.isNotBlank() && it.length > 2 }
            .distinct()
        val test = TestModel(
            testId = testId,
            title = title,
            thumbnailUrl = thumbnailUrl,
            description = description,
            batchId = primaryBatchId,
            state = stateField,
            examName = examName,
            duration = duration,
            totalQuestions = totalQuestions,
            totalMarks = totalMarks,
            negativeMarking = negativeMarking,
            isPaid = isPaid,
            price = price,
            discountedPrice = discountedPrice,
            createdBy = creatorId,
            title_lowercase = title.lowercase(),
            examName_lowercase = examName.lowercase(),
            state_lowercase = stateField.lowercase(),
            keywords = keywords,
            medium = medium,
            baseLanguage = baseLanguage,
            targetExams = targetExams,
            isDemo = isDemo,
            folder = folder
        )
        viewModelScope.launch {
            try {
                tests.upsertTest(test)

                // Clone to additional batches (if any)
                val extraBatchIds = batchIds.drop(1)
                for (extraBatchId in extraBatchIds) {
                    tests.duplicateTestToBatch(testId, extraBatchId, creatorId)
                }

                onSaved()
            } catch (e: Exception) {
                Logger.e("CreateQuizVM", "submit failed", e)
                onError(e)
            } finally {
                _state.update { it.copy(isSaving = false) }
            }
        }
    }
}
