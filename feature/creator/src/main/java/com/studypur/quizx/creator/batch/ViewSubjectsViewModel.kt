package com.studypur.quizx.creator.batch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.curriculum.ChapterRepository
import com.studypur.quizx.data.curriculum.SubjectRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ViewSubjectsUiState(
    val isLoading: Boolean = true,
    val subjects: List<Subject> = emptyList(),
    /** Chapters keyed by subjectId, each list pre-sorted by orderIndex. */
    val chaptersBySubject: Map<String, List<Chapter>> = emptyMap(),
    val error: Throwable? = null
)

@HiltViewModel
class ViewSubjectsViewModel @Inject constructor(
    private val subjectRepo: SubjectRepository,
    private val chapterRepo: ChapterRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ViewSubjectsUiState())
    val state: StateFlow<ViewSubjectsUiState> = _state.asStateFlow()

    fun load(batchId: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val subjects = subjectRepo.getSubjectsForBatch(batchId).sortedBy { it.orderIndex }

                // Fetch all subjects' chapters in parallel rather than the
                // serial loop the original screen had. For a batch with 8
                // subjects this turns 8 sequential round-trips into 1
                // wall-clock round-trip.
                val chapterMap = coroutineScope {
                    subjects.map { s ->
                        async {
                            s.subjectId to chapterRepo
                                .getChaptersForSubject(s.subjectId)
                                .sortedBy { it.orderIndex }
                        }
                    }.awaitAll().toMap()
                }

                _state.update {
                    it.copy(isLoading = false, subjects = subjects, chaptersBySubject = chapterMap)
                }
            } catch (e: Exception) {
                Logger.e("ViewSubjectsVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun moveChapter(subjectId: String, chapterId: String, moveUp: Boolean) {
        val chapters = _state.value.chaptersBySubject[subjectId]?.toMutableList() ?: return
        val index = chapters.indexOfFirst { it.chapterId == chapterId }
        if (index == -1) return

        if (moveUp && index > 0) {
            val prev = chapters[index - 1]
            val currentOrder = chapters[index].orderIndex
            chapters[index - 1] = chapters[index].copy(orderIndex = prev.orderIndex)
            chapters[index] = prev.copy(orderIndex = currentOrder)
        } else if (!moveUp && index < chapters.size - 1) {
            val next = chapters[index + 1]
            val currentOrder = chapters[index].orderIndex
            chapters[index + 1] = chapters[index].copy(orderIndex = next.orderIndex)
            chapters[index] = next.copy(orderIndex = currentOrder)
        } else {
            return
        }

        viewModelScope.launch {
            try {
                chapterRepo.updateChapterOrder(chapters)
            } catch (e: Exception) {
                Logger.e("ViewSubjectsVM", "updateChapterOrder failed", e)
            }
        }

        val updatedMap = _state.value.chaptersBySubject.toMutableMap()
        updatedMap[subjectId] = chapters.sortedBy { it.orderIndex }
        _state.update { it.copy(chaptersBySubject = updatedMap) }
    }
}
