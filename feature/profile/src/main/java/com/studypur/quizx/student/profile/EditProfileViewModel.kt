package com.studypur.quizx.student.profile

import android.net.Uri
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

data class EditProfileUiState(
    val isLoading: Boolean = true,
    val user: User? = null,
    val displayNameDraft: String = "",
    val isUploadingAvatar: Boolean = false,
    val isSavingName: Boolean = false,
    val error: String? = null,
    val savedTick: Int = 0
)

@HiltViewModel
class EditProfileViewModel @Inject constructor(
    private val repo: UserRepository
) : ViewModel() {

    private val _state = MutableStateFlow(EditProfileUiState())
    val state: StateFlow<EditProfileUiState> = _state.asStateFlow()

    private var loadedUserId: String = ""

    fun load(userId: String) {
        if (userId.isBlank()) {
            _state.update { it.copy(isLoading = false) }
            return
        }
        loadedUserId = userId
        viewModelScope.launch {
            try {
                val user = repo.getUser(userId)
                _state.update {
                    it.copy(
                        isLoading = false,
                        user = user,
                        displayNameDraft = user?.displayName.orEmpty()
                    )
                }
            } catch (e: Exception) {
                Logger.e("EditProfileVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e.message) }
            }
        }
    }

    fun onDisplayNameChange(next: String) {
        _state.update {
            it.copy(displayNameDraft = next.take(UserRepository.MAX_DISPLAY_NAME_LEN))
        }
    }

    fun saveDisplayName() {
        val current = _state.value
        if (current.isSavingName || loadedUserId.isBlank()) return
        val trimmed = current.displayNameDraft.trim()
        // Disallow saving an empty display name — UI also disables the
        // button, but VM enforces in case of programmatic invocation.
        if (trimmed.isEmpty() || trimmed == current.user?.displayName) return
        _state.update { it.copy(isSavingName = true, error = null) }
        viewModelScope.launch {
            try {
                repo.updateDisplayName(loadedUserId, trimmed)
                _state.update {
                    it.copy(
                        isSavingName = false,
                        user = it.user?.copy(displayName = trimmed),
                        savedTick = it.savedTick + 1
                    )
                }
            } catch (e: Exception) {
                Logger.e("EditProfileVM", "saveDisplayName failed", e)
                _state.update { it.copy(isSavingName = false, error = e.message) }
            }
        }
    }

    fun uploadAvatar(uri: Uri) {
        if (_state.value.isUploadingAvatar || loadedUserId.isBlank()) return
        _state.update { it.copy(isUploadingAvatar = true, error = null) }
        viewModelScope.launch {
            try {
                val url = repo.uploadAvatar(loadedUserId, uri)
                _state.update {
                    it.copy(
                        isUploadingAvatar = false,
                        user = it.user?.copy(avatarUrl = url),
                        savedTick = it.savedTick + 1
                    )
                }
            } catch (e: Exception) {
                Logger.e("EditProfileVM", "uploadAvatar failed", e)
                _state.update { it.copy(isUploadingAvatar = false, error = e.message) }
            }
        }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }
}
