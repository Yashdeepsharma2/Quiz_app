package com.studypur.quizx.notification.receive

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.notifications.NotificationRepository
import com.studypur.quizx.notification.UserNotification
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NotificationsUiState(
    val isLoading: Boolean = true,
    val notifications: List<UserNotification> = emptyList(),
    val error: Throwable? = null,
    val isMarkingAllRead: Boolean = false,
    val markAllResultTick: Int = 0,
    val markAllResultCount: Int = 0,
    val markAllError: String? = null
) {
    val unreadCount: Int get() = notifications.count { !it.isRead }
}

/**
 * Shared by both NotificationsList (real-time) and NotificationScreen
 * (one-shot fetch). They differ only in surface treatment; the data
 * pipeline is identical so we DRY it up.
 */
@HiltViewModel
class NotificationsViewModel @Inject constructor(
    private val repo: NotificationRepository
) : ViewModel() {

    private val _state = MutableStateFlow(NotificationsUiState())
    val state: StateFlow<NotificationsUiState> = _state.asStateFlow()

    /**
     * Real-time subscription. Use from NotificationsList where snappy
     * updates matter.
     */
    fun observe(userId: String) {
        if (userId.isBlank()) {
            _state.update { it.copy(isLoading = false) }
            return
        }
        viewModelScope.launch {
            repo.observeForUser(userId)
                .catch { e ->
                    Logger.e("NotificationsVM", "observe failed", e)
                    _state.update { it.copy(isLoading = false, error = e) }
                }
                .collect { rows ->
                    _state.update { it.copy(isLoading = false, notifications = rows) }
                }
        }
    }

    /** One-shot fetch. Use from NotificationScreen. */
    fun load(userId: String) {
        if (userId.isBlank()) {
            _state.update { it.copy(isLoading = false) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val rows = repo.getForUser(userId)
                _state.update { it.copy(isLoading = false, notifications = rows) }
            } catch (e: Exception) {
                Logger.e("NotificationsVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun markAsRead(notificationId: String) {
        // Optimistic UI update so the dot disappears instantly.
        _state.update { s ->
            s.copy(notifications = s.notifications.map {
                if (it.notificationId == notificationId) it.copy(isRead = true) else it
            })
        }
        viewModelScope.launch {
            try {
                repo.markAsRead(notificationId)
            } catch (e: Exception) {
                Logger.e("NotificationsVM", "markAsRead failed", e)
            }
        }
    }

    /**
     * Flips every visible unread notification to read. Optimistic so
     * the badge clears instantly; the snapshot listener (when bound
     * via `observe`) will reconcile if the server write fails.
     */
    fun markAllAsRead(userId: String) {
        if (userId.isBlank()) return
        if (_state.value.isMarkingAllRead) return
        val before = _state.value.notifications
        _state.update { s ->
            s.copy(
                isMarkingAllRead = true,
                notifications = s.notifications.map { it.copy(isRead = true) },
                markAllError = null
            )
        }
        viewModelScope.launch {
            try {
                val count = repo.markAllAsRead(userId)
                _state.update {
                    it.copy(
                        isMarkingAllRead = false,
                        markAllResultTick = it.markAllResultTick + 1,
                        markAllResultCount = count
                    )
                }
            } catch (e: Exception) {
                Logger.e("NotificationsVM", "markAllAsRead failed", e)
                _state.update {
                    it.copy(
                        isMarkingAllRead = false,
                        notifications = before,
                        markAllError = e.message ?: "failed"
                    )
                }
            }
        }
    }

    fun clearMarkAllError() {
        _state.update { it.copy(markAllError = null) }
    }
}
