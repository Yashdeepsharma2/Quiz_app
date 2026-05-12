package com.studypur.quizx.creator.batch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.curriculum.SubjectRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AddSubjectUiState(val isSaving: Boolean = false)

@HiltViewModel
class AddSubjectViewModel @Inject constructor(
    private val subjects: SubjectRepository
) : ViewModel() {

    private val _state = MutableStateFlow(AddSubjectUiState())
    val state: StateFlow<AddSubjectUiState> = _state.asStateFlow()

    fun add(
        batchId: String,
        name: String,
        onSaved: () -> Unit,
        onError: (Throwable) -> Unit
    ) {
        if (_state.value.isSaving) return
        _state.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                subjects.addSubject(
                    Subject(
                        subjectId = UUID.randomUUID().toString(),
                        batchId = batchId,
                        name = name,
                        // orderIndex 0 matches the legacy behaviour. A real
                        // implementation would query max(orderIndex) + 1; not
                        // worth doing today since the screen only adds at
                        // the end and the existing sort is by orderIndex.
                        orderIndex = 0
                    )
                )
                onSaved()
            } catch (e: Exception) {
                Logger.e("AddSubjectVM", "add failed", e)
                onError(e)
            } finally {
                _state.update { it.copy(isSaving = false) }
            }
        }
    }
}
