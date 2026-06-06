package com.studypur.quizx.creator.series

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.creator.quiz.TestModel
import com.studypur.quizx.data.series.SeriesRepository
import com.studypur.quizx.data.test.TestRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CreateSeriesUiState(
    val isSaving: Boolean = false,
    val isLoadingTests: Boolean = true,
    val availableTests: List<TestModel> = emptyList(),
    val loadError: Throwable? = null,
    val saveError: Throwable? = null
)

@HiltViewModel
class CreateSeriesViewModel @Inject constructor(
    private val seriesRepository: SeriesRepository,
    private val testRepository: TestRepository
) : ViewModel() {

    private val _state = MutableStateFlow(CreateSeriesUiState())
    val state: StateFlow<CreateSeriesUiState> = _state.asStateFlow()

    fun loadTests(userId: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoadingTests = true, loadError = null) }
            try {
                val tests = testRepository.getTestsCreatedBy(userId)
                _state.update { it.copy(isLoadingTests = false, availableTests = tests) }
            } catch (e: Exception) {
                Logger.e("CreateSeriesVM", "loadTests failed", e)
                _state.update { it.copy(isLoadingTests = false, loadError = e) }
            }
        }
    }

    fun submit(
        creatorId: String,
        title: String,
        description: String,
        selectedTestIds: List<String>,
        isPaid: Boolean,
        price: Double,
        discountedPrice: Double,
        onSaved: () -> Unit
    ) {
        if (_state.value.isSaving) return

        if (isPaid && price <= 0.0) {
            _state.update { it.copy(saveError = IllegalArgumentException("Paid series must have a price greater than 0")) }
            return
        }

        _state.update { it.copy(isSaving = true, saveError = null) }
        val seriesId = UUID.randomUUID().toString()
        val keywords = (title.lowercase().split(Regex("\\W+")) +
                description.lowercase().split(Regex("\\W+")))
            .filter { it.isNotBlank() && it.length > 2 }
            .distinct()

        val series = SeriesModel(
            seriesId = seriesId,
            title = title,
            description = description,
            testIds = selectedTestIds,
            createdBy = creatorId,
            isPaid = isPaid,
            price = price,
            discountedPrice = discountedPrice,
            title_lowercase = title.lowercase(),
            keywords = keywords
        )

        viewModelScope.launch {
            try {
                seriesRepository.upsertSeries(series)
                onSaved()
            } catch (e: Exception) {
                Logger.e("CreateSeriesVM", "submit failed", e)
                _state.update { it.copy(saveError = e) }
            } finally {
                _state.update { it.copy(isSaving = false) }
            }
        }
    }
}
