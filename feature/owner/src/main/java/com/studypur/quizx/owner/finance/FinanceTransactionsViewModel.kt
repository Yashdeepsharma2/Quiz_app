package com.studypur.quizx.owner.finance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.finance.FinanceRepository
import com.studypur.quizx.data.finance.FinanceTransaction
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FinanceTransactionsUiState(
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val rows: List<FinanceTransaction> = emptyList(),
    val status: String = "ALL",
    val hasMore: Boolean = false,
    val nextCursor: String? = null,
    val error: Throwable? = null
)

@HiltViewModel
class FinanceTransactionsViewModel @Inject constructor(
    private val finance: FinanceRepository
) : ViewModel() {

    private val _state = MutableStateFlow(FinanceTransactionsUiState())
    val state: StateFlow<FinanceTransactionsUiState> = _state.asStateFlow()

    init { load() }

    fun setStatus(status: String) {
        if (_state.value.status == status) return
        _state.update { it.copy(status = status, rows = emptyList(), nextCursor = null, hasMore = false, error = null) }
        load()
    }

    fun load() {
        val status = _state.value.status
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val page = finance.getTransactions(status = status, pageSize = PAGE_SIZE)
                _state.update {
                    it.copy(
                        isLoading = false,
                        rows = page.rows,
                        hasMore = page.hasMore,
                        nextCursor = page.nextCursor
                    )
                }
            } catch (error: Exception) {
                Logger.e("FinanceTransactionsVM", "load failed", error)
                _state.update { it.copy(isLoading = false, error = error) }
            }
        }
    }

    fun loadMore() {
        val current = _state.value
        if (!current.hasMore || current.isLoadingMore || current.nextCursor == null) return
        viewModelScope.launch {
            _state.update { it.copy(isLoadingMore = true, error = null) }
            try {
                val page = finance.getTransactions(
                    status = current.status,
                    pageSize = PAGE_SIZE,
                    cursorId = current.nextCursor
                )
                _state.update {
                    it.copy(
                        isLoadingMore = false,
                        rows = it.rows + page.rows,
                        hasMore = page.hasMore,
                        nextCursor = page.nextCursor
                    )
                }
            } catch (error: Exception) {
                Logger.e("FinanceTransactionsVM", "load more failed", error)
                _state.update { it.copy(isLoadingMore = false, error = error) }
            }
        }
    }

    private companion object { const val PAGE_SIZE = 50 }
}
