package com.studypur.quizx.owner.logs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.data.admin.AdminRepository
import com.studypur.quizx.data.admin.SystemLog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SystemLogsUiState(
    val isLoading: Boolean = true,
    val logs: List<SystemLog> = emptyList(),
    val error: Throwable? = null
)

@HiltViewModel
class SystemLogsViewModel @Inject constructor(
    private val adminRepo: AdminRepository
) : ViewModel() {

    private val _state = MutableStateFlow(SystemLogsUiState())
    val state: StateFlow<SystemLogsUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val logs = adminRepo.getSystemLogs(limit = 200)
                _state.update { it.copy(isLoading = false, logs = logs) }
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }
}
