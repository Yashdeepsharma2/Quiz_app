package com.studypur.quizx.owner.users

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.api.user.User
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.user.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ManageUsersUiState(
    val isLoading: Boolean = true,
    val users: List<User> = emptyList(),
    val error: Throwable? = null
)

@HiltViewModel
class ManageUsersViewModel @Inject constructor(
    private val users: UserRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ManageUsersUiState())
    val state: StateFlow<ManageUsersUiState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val rows = users.listRecent()
                _state.update { it.copy(isLoading = false, users = rows) }
            } catch (e: Exception) {
                Logger.e("ManageUsersVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }
}
