package com.studypur.quizx.student.notes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.notes.NoteRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NotesUiState(
    val isLoading: Boolean = true,
    val items: List<Note> = emptyList(),
    val error: Throwable? = null
)

@HiltViewModel
class NotesViewModel @Inject constructor(
    private val repo: NoteRepository
) : ViewModel() {

    private val _state = MutableStateFlow(NotesUiState())
    val state: StateFlow<NotesUiState> = _state.asStateFlow()

    private var userId: String = ""

    fun bind(userId: String) {
        if (this.userId == userId) return
        this.userId = userId
        viewModelScope.launch {
            try {
                repo.observeMine(userId).collect { rows ->
                    _state.update { it.copy(isLoading = false, items = rows) }
                }
            } catch (e: Exception) {
                Logger.e("NotesVM", "observe failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun upsert(noteId: String?, title: String, body: String, contentId: String = "", contentTitle: String = "") {
        if (title.isBlank() && body.isBlank()) return
        viewModelScope.launch {
            runCatching {
                val saved = repo.upsert(Note(
                    noteId = noteId.orEmpty(),
                    userId = userId,
                    title = title.trim(),
                    body = body.trim(),
                    contentId = contentId,
                    contentTitle = contentTitle
                ))
                if (noteId.isNullOrBlank()) {
                    com.studypur.quizx.common.Analytics.noteCreated(saved.noteId)
                }
            }.onFailure { Logger.e("NotesVM", "upsert failed", it) }
        }
    }

    fun delete(noteId: String) {
        viewModelScope.launch {
            runCatching { repo.delete(noteId) }
                .onSuccess { com.studypur.quizx.common.Analytics.noteDeleted(noteId) }
                .onFailure { Logger.e("NotesVM", "delete failed", it) }
        }
    }
}
