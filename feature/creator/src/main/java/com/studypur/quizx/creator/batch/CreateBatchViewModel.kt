package com.studypur.quizx.creator.batch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.batch.BatchRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CreateBatchUiState(
    val isSaving: Boolean = false,
    val error: Throwable? = null
)

/**
 * Used by both `CreateBatch` (new) and `EditBatch` (existing) screens.
 * The batch model carries denormalised search keys (`title_lowercase`,
 * `examName_lowercase`, `state_lowercase`, `keywords`) — those are
 * computed here so the screens can stay focused on form rendering.
 */
@HiltViewModel
class CreateBatchViewModel @Inject constructor(
    private val batches: BatchRepository
) : ViewModel() {

    private val _state = MutableStateFlow(CreateBatchUiState())
    val state: StateFlow<CreateBatchUiState> = _state.asStateFlow()

    fun submit(
        creatorId: String,
        existingBatchId: String?,
        title: String,
        thumbnailUrl: String = "",
        description: String,
        stateField: String,
        examName: String,
        price: Double,
        discountedPrice: Double,
        isDemo: Boolean = false,
        onSaved: () -> Unit,
        onError: (Throwable) -> Unit
    ) {
        if (_state.value.isSaving) return
        _state.update { it.copy(isSaving = true, error = null) }
        val batchId = existingBatchId ?: UUID.randomUUID().toString()
        val keywords = (title.lowercase().split(Regex("\\W+")) +
                description.lowercase().split(Regex("\\W+")))
            .filter { it.isNotBlank() && it.length > 2 }
            .distinct()

        val batch = Batch(
            batchId = batchId,
            title = title,
            thumbnailUrl = thumbnailUrl,
            description = description,
            state = stateField,
            examName = examName,
            price = price,
            discountedPrice = discountedPrice,
            isPaid = price > 0,
            createdBy = creatorId,
            title_lowercase = title.lowercase(),
            examName_lowercase = examName.lowercase(),
            state_lowercase = stateField.lowercase(),
            keywords = keywords,
            folder = "",
            orderIndex = 0,
            isDemo = isDemo
        )

        viewModelScope.launch {
            try {
                batches.upsertBatch(batch)
                _state.update { it.copy(isSaving = false) }
                onSaved()
            } catch (e: Exception) {
                Logger.e("CreateBatchVM", "submit failed", e)
                _state.update { it.copy(isSaving = false, error = e) }
                onError(e)
            }
        }
    }
}
