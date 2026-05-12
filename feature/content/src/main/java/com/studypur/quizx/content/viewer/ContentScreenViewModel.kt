package com.studypur.quizx.content.viewer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.api.user.GetUserApi
import com.studypur.quizx.common.Analytics
import com.studypur.quizx.common.Logger
import com.studypur.quizx.creator.content.Content
import com.studypur.quizx.data.content.ContentRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ContentScreenUiState(
    val isLoading: Boolean = true,
    val content: Content? = null,
    /** Phone-or-email for the watermark; falls back to userId. */
    val watermarkInfo: String = "",
    val error: Throwable? = null
)

@HiltViewModel
class ContentScreenViewModel @Inject constructor(
    private val contents: ContentRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ContentScreenUiState())
    val state: StateFlow<ContentScreenUiState> = _state.asStateFlow()

    fun load(userId: String, contentId: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null, watermarkInfo = userId) }
            try {
                // Content + user fetched in parallel — typical cold open
                // saves ~100ms over serial.
                val (content, watermark) = coroutineScope {
                    val contentAsync = async { contents.getContent(contentId) }
                    val userAsync = async {
                        runCatching { GetUserApi.getUser(userId) }.getOrNull()
                    }
                    val c = contentAsync.await()
                    val u = userAsync.await()
                    val mark = u?.phone?.takeIf { it.isNotBlank() }
                        ?: u?.email?.takeIf { it.isNotBlank() }
                        ?: userId
                    c to mark
                }
                if (content != null) {
                    Analytics.contentOpen(content.contentId, content.contentType.name)
                }
                _state.update {
                    it.copy(isLoading = false, content = content, watermarkInfo = watermark)
                }
            } catch (e: Exception) {
                Logger.e("ContentScreenVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }
}
