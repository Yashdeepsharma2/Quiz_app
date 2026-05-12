package com.studypur.quizx.student.battle

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.battle.BattleRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BattleHistoryUiState(
    val isLoading: Boolean = true,
    val battles: List<Battle> = emptyList(),
    val error: Throwable? = null
)

@HiltViewModel
class BattleHistoryViewModel @Inject constructor(
    private val repo: BattleRepository
) : ViewModel() {

    private val _state = MutableStateFlow(BattleHistoryUiState())
    val state: StateFlow<BattleHistoryUiState> = _state.asStateFlow()

    fun load(userId: String) {
        if (userId.isBlank()) {
            _state.update { it.copy(isLoading = false) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val rows = repo.getMyBattleHistory(userId)
                _state.update { it.copy(isLoading = false, battles = rows) }
            } catch (e: Exception) {
                Logger.e("BattleHistoryVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }
}
