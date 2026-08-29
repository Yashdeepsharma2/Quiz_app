package com.studypur.quizx.creator.components

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.data.test.pool.TargetExamPool
import com.studypur.quizx.data.test.pool.TargetExamPoolRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class TargetExamPoolViewModel @Inject constructor(
    private val repo: TargetExamPoolRepository
) : ViewModel() {
    private val _exams = MutableStateFlow<List<TargetExamPool>>(emptyList())
    val exams: StateFlow<List<TargetExamPool>> = _exams.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            try {
                _exams.value = repo.getExams()
            } catch (e: Exception) { }
        }
    }

    fun addExam(name: String) {
        viewModelScope.launch {
            try {
                repo.addExam(name)
                load()
            } catch (e: Exception) { }
        }
    }

    fun toggleExam(examId: String, isEnabled: Boolean) {
        viewModelScope.launch {
            try {
                repo.toggleExam(examId, isEnabled)
                load()
            } catch (e: Exception) { }
        }
    }

    fun deleteExam(examId: String) {
        viewModelScope.launch {
            try {
                repo.deleteExam(examId)
                load()
            } catch (e: Exception) { }
        }
    }
}
