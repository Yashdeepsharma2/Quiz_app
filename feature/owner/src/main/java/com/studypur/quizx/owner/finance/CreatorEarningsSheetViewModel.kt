package com.studypur.quizx.owner.finance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.finance.CreatorEarningsSheet
import com.studypur.quizx.data.finance.EarningsLedgerRow
import com.studypur.quizx.data.finance.FinanceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CreatorEarningsSheetUiState(
    val creatorId: String = "",
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val summary: CreatorEarningsSheet? = null,
    val rows: List<EarningsLedgerRow> = emptyList(),
    val hasMore: Boolean = false,
    val nextCursor: String? = null,
    val error: Throwable? = null
)

@HiltViewModel
class CreatorEarningsSheetViewModel @Inject constructor(
    private val finance: FinanceRepository
) : ViewModel() {
    private val _state = MutableStateFlow(CreatorEarningsSheetUiState())
    val state: StateFlow<CreatorEarningsSheetUiState> = _state.asStateFlow()

    fun load(creatorId: String) {
        _state.update { it.copy(creatorId = creatorId, isLoading = true, error = null, summary = null, rows = emptyList(), nextCursor = null, hasMore = false) }
        viewModelScope.launch {
            try {
                val page = finance.getCreatorEarningsSheet(creatorId, PAGE_SIZE)
                _state.update {
                    it.copy(isLoading = false, summary = page, rows = page.rows, hasMore = page.hasMore, nextCursor = page.nextCursor)
                }
            } catch (error: Exception) {
                Logger.e("CreatorEarningsSheetVM", "load failed", error)
                _state.update { it.copy(isLoading = false, error = error) }
            }
        }
    }

    fun loadMore() {
        val current = _state.value
        if (!current.hasMore || current.isLoadingMore || current.nextCursor == null || current.creatorId.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isLoadingMore = true, error = null) }
            try {
                val page = finance.getCreatorEarningsSheet(current.creatorId, PAGE_SIZE, current.nextCursor)
                _state.update {
                    it.copy(
                        isLoadingMore = false,
                        summary = page,
                        rows = it.rows + page.rows,
                        hasMore = page.hasMore,
                        nextCursor = page.nextCursor
                    )
                }
            } catch (error: Exception) {
                Logger.e("CreatorEarningsSheetVM", "load more failed", error)
                _state.update { it.copy(isLoadingMore = false, error = error) }
            }
        }
    }

    private companion object { const val PAGE_SIZE = 50 }
}
