package com.studypur.quizx.student.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.creatorrequests.CreatorApplication
import com.studypur.quizx.data.creatorrequests.CreatorRequestRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CreatorRequestUiState(
    val isSubmitting: Boolean = false,
    val displayName: String = "",
    val subjects: String = "",
    val experience: String = "",
    val portfolioUrl: String = "",
    val bio: String = ""
)

@HiltViewModel
class CreatorRequestViewModel @Inject constructor(
    private val repo: CreatorRequestRepository
) : ViewModel() {

    private val _state = MutableStateFlow(CreatorRequestUiState())
    val state: StateFlow<CreatorRequestUiState> = _state.asStateFlow()

    fun onDisplayNameChange(value: String) {
        _state.update { it.copy(displayName = value.take(MAX_SHORT_FIELD)) }
    }

    fun onSubjectsChange(value: String) {
        _state.update { it.copy(subjects = value.take(MAX_SHORT_FIELD)) }
    }

    fun onExperienceChange(value: String) {
        _state.update { it.copy(experience = value.take(MAX_SHORT_FIELD)) }
    }

    fun onPortfolioUrlChange(value: String) {
        _state.update { it.copy(portfolioUrl = value.take(MAX_URL_FIELD)) }
    }

    fun onBioChange(value: String) {
        _state.update { it.copy(bio = value.take(MAX_BIO_FIELD)) }
    }

    fun apply(
        userId: String,
        onSubmitted: () -> Unit,
        onMessage: (String) -> Unit
    ) {
        if (_state.value.isSubmitting) return
        if (userId.isBlank()) {
            onMessage("Sign in to apply.")
            return
        }
        val current = _state.value
        if (
            current.displayName.isBlank() ||
            current.subjects.isBlank() ||
            current.experience.isBlank() ||
            current.bio.isBlank()
        ) {
            onMessage("Please complete all required fields.")
            return
        }
        _state.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            try {
                if (repo.hasPendingRequest(userId)) {
                    onMessage("You already have a pending request.")
                } else {
                    repo.submitRequest(
                        CreatorApplication(
                            userId = userId,
                            displayName = current.displayName.trim(),
                            subjects = current.subjects.trim(),
                            experience = current.experience.trim(),
                            portfolioUrl = current.portfolioUrl.trim(),
                            bio = current.bio.trim()
                        )
                    )
                    onMessage("Request submitted.")
                    onSubmitted()
                }
            } catch (e: Exception) {
                Logger.e("CreatorRequestVM", "apply failed", e)
                onMessage("Failed to submit request: ${e.message ?: "unknown error"}")
            } finally {
                _state.update { it.copy(isSubmitting = false) }
            }
        }
    }

    private companion object {
        const val MAX_SHORT_FIELD = 120
        const val MAX_URL_FIELD = 300
        const val MAX_BIO_FIELD = 600
    }
}
