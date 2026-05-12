package com.studypur.quizx.creator.earnings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.earnings.EarningsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AddPayoutDetailsUiState(
    val isLoading: Boolean = true,
    val name: String = "",
    val upiId: String = "",
    val isSaving: Boolean = false,
    val error: Throwable? = null
)

@HiltViewModel
class AddPayoutDetailsViewModel @Inject constructor(
    private val earnings: EarningsRepository
) : ViewModel() {

    private val _state = MutableStateFlow(AddPayoutDetailsUiState())
    val state: StateFlow<AddPayoutDetailsUiState> = _state.asStateFlow()

    fun load(creatorId: String) {
        if (creatorId.isBlank()) {
            _state.update { it.copy(isLoading = false) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val existing = earnings.getPayoutDetails(creatorId)
                _state.update {
                    it.copy(
                        isLoading = false,
                        name = existing?.name.orEmpty(),
                        upiId = existing?.upiId.orEmpty()
                    )
                }
            } catch (e: Exception) {
                Logger.e("AddPayoutDetailsVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun setName(value: String) = _state.update { it.copy(name = value) }
    fun setUpiId(value: String) = _state.update { it.copy(upiId = value) }

    fun save(creatorId: String, onSaved: () -> Unit) {
        if (_state.value.isSaving) return
        _state.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                earnings.setPayoutDetails(
                    CreatorPayoutDetails(
                        creatorId = creatorId,
                        name = _state.value.name,
                        upiId = _state.value.upiId
                    )
                )
                _state.update { it.copy(isSaving = false) }
                onSaved()
            } catch (e: Exception) {
                Logger.e("AddPayoutDetailsVM", "save failed", e)
                _state.update { it.copy(isSaving = false, error = e) }
            }
        }
    }
}
