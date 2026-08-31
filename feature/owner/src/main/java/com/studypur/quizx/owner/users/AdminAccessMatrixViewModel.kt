package com.studypur.quizx.owner.users

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.data.admin.AdminRepository
import com.studypur.quizx.data.admin.StaffProfile
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AdminAccessMatrixUiState(
    val isLoading: Boolean = true,
    val staffProfiles: List<StaffProfile> = emptyList(),
    val error: Throwable? = null
)

@HiltViewModel
class AdminAccessMatrixViewModel @Inject constructor(
    private val adminRepo: AdminRepository
) : ViewModel() {

    private val _state = MutableStateFlow(AdminAccessMatrixUiState())
    val state: StateFlow<AdminAccessMatrixUiState> = _state.asStateFlow()

    init {
        load()
    }

    private fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val profiles = adminRepo.getStaffPermissions()
                _state.update { it.copy(isLoading = false, staffProfiles = profiles) }
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun togglePermission(userId: String, permission: String, isGranted: Boolean) {
        viewModelScope.launch {
            val profiles = _state.value.staffProfiles.toMutableList()
            val index = profiles.indexOfFirst { it.userId == userId }
            if (index == -1) return@launch

            val profile = profiles[index]
            val newPerms = if (isGranted) {
                if (!profile.permissions.contains(permission)) profile.permissions + permission else profile.permissions
            } else {
                profile.permissions - permission
            }

            profiles[index] = profile.copy(permissions = newPerms)
            _state.update { it.copy(staffProfiles = profiles) }

            try {
                adminRepo.updateStaffPermissions(userId, newPerms)
            } catch (e: Exception) {
                // Revert on failure
                load()
            }
        }
    }
}
