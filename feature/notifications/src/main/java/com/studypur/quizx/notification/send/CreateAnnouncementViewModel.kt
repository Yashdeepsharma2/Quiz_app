package com.studypur.quizx.notification.send

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.common.Logger
import com.studypur.quizx.config.FirebaseConfig
import com.studypur.quizx.data.announcements.AnnouncementRepository
import com.studypur.quizx.notification.Announcement
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class CreateAnnouncementUiState(
    val isSubmitting: Boolean = false
)

@HiltViewModel
class CreateAnnouncementViewModel @Inject constructor(
    private val repo: AnnouncementRepository
) : ViewModel() {

    private val _state = MutableStateFlow(CreateAnnouncementUiState())
    val state: StateFlow<CreateAnnouncementUiState> = _state.asStateFlow()

    /**
     * Two-step publish:
     *  1. Persist the announcement doc — students who open the app while
     *     this exists pull it from `announcements`.
     *  2. Trigger an FCM topic broadcast via the existing
     *     `sendTopicNotification` Cloud Function.
     *
     * Step 2 failure is non-fatal; the message reports a partial-success.
     */
    fun publish(
        title: String,
        message: String,
        targetType: String,
        targetId: String,
        onPublished: () -> Unit,
        onMessage: (String) -> Unit
    ) {
        if (_state.value.isSubmitting) return
        _state.update { it.copy(isSubmitting = true) }
        val announcementId = UUID.randomUUID().toString()
        val finalTargetId = if (targetType == "ALL") "" else targetId
        val announcement = Announcement(
            announcementId = announcementId,
            title = title,
            message = message,
            targetType = targetType,
            targetId = finalTargetId
        )

        viewModelScope.launch {
            try {
                repo.create(announcement)

                val topic = if (targetType == "ALL") "all_users"
                            else "${targetType.lowercase()}_$finalTargetId"
                val data = hashMapOf(
                    "title" to title,
                    "message" to message,
                    "topic" to topic
                )
                runCatching {
                    FirebaseFunctions.getInstance()
                        .getHttpsCallable(FirebaseConfig.Function.SEND_TOPIC_NOTIFICATION)
                        .call(data)
                        .await()
                }.onFailure { e ->
                    Logger.e("CreateAnnouncementVM", "FCM trigger failed", e)
                    onMessage("Announcement saved, but FCM delivery failed: ${e.message}")
                }
                onPublished()
            } catch (e: Exception) {
                Logger.e("CreateAnnouncementVM", "publish failed", e)
                onMessage("Failed to publish: ${e.message}")
            } finally {
                _state.update { it.copy(isSubmitting = false) }
            }
        }
    }
}
