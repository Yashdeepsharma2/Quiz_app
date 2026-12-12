package com.studypur.quizx.student.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.auth.session.CreatorStatus
import com.studypur.quizx.core.ui.R
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.CancellationException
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
    val isLoading: Boolean = true,
    val status: CreatorStatus? = null,
    val error: Int? = null,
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

    private fun failure(e: Exception) {
        val message = when ((e as? FirebaseFunctionsException)?.code) {
            FirebaseFunctionsException.Code.PERMISSION_DENIED -> R.string.role_denied
            FirebaseFunctionsException.Code.ALREADY_EXISTS -> R.string.application_pending
            else -> R.string.role_retry
        }
        _state.update { it.copy(isLoading = false, isSubmitting = false, error = message) }
    }

    fun refresh() {
        if (_state.value.isSubmitting) return
        _state.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            try {
                val status = repo.myStatus()
                _state.update { it.copy(isLoading = false, status = status) }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { failure(e) }
        }
    }

    fun submit(onInvalid: () -> Unit) {
        val current = state.value
        if (current.isSubmitting || current.isLoading || current.error != null ||
            (current.status != null && current.status != CreatorStatus.REJECTED)) return
        if (current.displayName.isBlank() || current.subjects.isBlank() ||
            current.experience.isBlank() || current.bio.isBlank()) {
            onInvalid()
            return
        }
        _state.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            try {
                repo.submitRequest(CreatorApplication(current.displayName.trim(), current.subjects.trim(),
                    current.experience.trim(), current.portfolioUrl.trim(), current.bio.trim()))
                _state.value = CreatorRequestUiState(isLoading = false, status = CreatorStatus.PENDING)
            } catch (e: CancellationException) { throw e } catch (e: Exception) { failure(e) }
        }
    }

    private companion object {
        const val MAX_SHORT_FIELD = 120
        const val MAX_URL_FIELD = 300
        const val MAX_BIO_FIELD = 600
    }
}
