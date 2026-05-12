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

data class ManageContentUiState(
    val isLoading: Boolean = true,
    val contents: List<Content> = emptyList(),
    val error: Throwable? = null
)

@HiltViewModel
class ManageContentViewModel @Inject constructor(
    private val repo: ContentRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ManageContentUiState())
    val state: StateFlow<ManageContentUiState> = _state.asStateFlow()

    private var lastChapterId: String = ""

    fun load(chapterId: String) {
        lastChapterId = chapterId
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val rows = repo.getContentsForChapter(chapterId)
                _state.update { it.copy(isLoading = false, contents = rows) }
            } catch (e: Exception) {
                Logger.e("ManageContentVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun delete(contentId: String) {
        viewModelScope.launch {
            try {
                repo.deleteContent(contentId)
                _state.update { s -> s.copy(contents = s.contents.filter { it.contentId != contentId }) }
            } catch (e: Exception) {
                Logger.e("ManageContentVM", "delete failed", e)
                _state.update { it.copy(error = e) }
            }
        }
    }
}
