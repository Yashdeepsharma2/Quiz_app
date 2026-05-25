package com.studypur.quizx.student.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.tasks.TaskRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Date
import javax.inject.Inject

data class TasksUiState(
    val isLoading: Boolean = true,
    val tasks: List<Task> = emptyList(),
    val currentUserId: String = "",
    val error: Throwable? = null
)

@HiltViewModel
class TasksViewModel @Inject constructor(
    private val repository: TaskRepository
) : ViewModel() {

    private val _state = MutableStateFlow(TasksUiState())
    val state: StateFlow<TasksUiState> = _state.asStateFlow()

    fun bind(userId: String) {
        if (_state.value.currentUserId == userId) return
        _state.update { it.copy(currentUserId = userId) }
        loadTasks()
    }

    private fun loadTasks() {
        val userId = _state.value.currentUserId
        if (userId.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val list = repository.getTasks(userId)
                _state.update { it.copy(isLoading = false, tasks = list) }
            } catch (e: Exception) {
                Logger.e("TasksVM", "loadTasks failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun upsert(taskId: String?, title: String, description: String, dueDate: Date?, isCompleted: Boolean) {
        val userId = _state.value.currentUserId
        if (userId.isBlank() || title.isBlank()) return
        viewModelScope.launch {
            try {
                repository.upsert(
                    Task(
                        taskId = taskId.orEmpty(),
                        userId = userId,
                        title = title,
                        description = description,
                        isCompleted = isCompleted,
                        dueDate = dueDate
                    )
                )
                loadTasks()
            } catch (e: Exception) {
                Logger.e("TasksVM", "upsert failed", e)
            }
        }
    }

    fun delete(taskId: String) {
        viewModelScope.launch {
            try {
                repository.delete(taskId)
                loadTasks()
            } catch (e: Exception) {
                Logger.e("TasksVM", "delete failed", e)
            }
        }
    }
}
