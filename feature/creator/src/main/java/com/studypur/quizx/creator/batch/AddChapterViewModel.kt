package com.studypur.quizx.creator.batch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.curriculum.ChapterRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AddChapterUiState(val isSaving: Boolean = false)

@HiltViewModel
class AddChapterViewModel @Inject constructor(
    private val chapters: ChapterRepository
) : ViewModel() {

    private val _state = MutableStateFlow(AddChapterUiState())
    val state: StateFlow<AddChapterUiState> = _state.asStateFlow()

    fun add(
        subjectId: String,
        name: String,
        onSaved: () -> Unit,
        onError: (Throwable) -> Unit
    ) {
        if (_state.value.isSaving) return
        _state.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                chapters.addChapter(
                    Chapter(
                        chapterId = UUID.randomUUID().toString(),
                        subjectId = subjectId,
                        name = name,
                        orderIndex = 0
                    )
                )
                onSaved()
            } catch (e: Exception) {
                Logger.e("AddChapterVM", "add failed", e)
                onError(e)
            } finally {
                _state.update { it.copy(isSaving = false) }
            }
        }
    }
}
