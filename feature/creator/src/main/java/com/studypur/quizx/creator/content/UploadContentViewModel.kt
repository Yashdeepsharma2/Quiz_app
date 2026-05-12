package com.studypur.quizx.creator.content

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.content.ContentRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class UploadContentUiState(val isSaving: Boolean = false)

@HiltViewModel
class UploadContentViewModel @Inject constructor(
    private val contents: ContentRepository
) : ViewModel() {

    private val _state = MutableStateFlow(UploadContentUiState())
    val state: StateFlow<UploadContentUiState> = _state.asStateFlow()

    fun upload(
        content: Content,
        onSaved: () -> Unit,
        onError: (Throwable) -> Unit
    ) {
        if (_state.value.isSaving) return
        _state.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                contents.upsertContent(content)
                onSaved()
            } catch (e: Exception) {
                Logger.e("UploadContentVM", "upload failed", e)
                onError(e)
            } finally {
                _state.update { it.copy(isSaving = false) }
            }
        }
    }
}
