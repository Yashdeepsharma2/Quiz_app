package com.studypur.quizx.api.agora

import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.common.ApiHelper
import com.studypur.quizx.config.FirebaseConfig
import kotlinx.coroutines.tasks.await

/**
 * Fetches a channel-scoped, role-scoped, time-limited Agora token from the
 * `getAgoraToken` Cloud Function. The function also returns the App ID and
 * the canonical channel name (derived server-side from the content doc) so
 * the client never has to hold them.
 *
 * Tokens last 2 hours; the client should refetch if the screen stays open
 * longer or if the SDK reports `onTokenPrivilegeWillExpire`.
 */
object AgoraTokenApi {

    enum class Role { PUBLISHER, AUDIENCE }

    data class Credentials(
        val appId: String,
        val token: String,
        val channelName: String,
        /** Epoch millis at which the token expires. */
        val expiresAt: Long,
        val role: Role
    )

    suspend fun fetch(contentId: String, role: Role): Result<Credentials> =
        ApiHelper.runApi("AgoraTokenApi") {
            val payload = mapOf(
                "contentId" to contentId,
                "role" to if (role == Role.PUBLISHER) "publisher" else "audience"
            )
            val result = FirebaseFunctions.getInstance()
                .getHttpsCallable(FirebaseConfig.Function.GET_AGORA_TOKEN)
                .call(payload)
                .await()
            @Suppress("UNCHECKED_CAST")
            val data = result.data as? Map<String, Any?>
                ?: error("Empty response from getAgoraToken")
            Credentials(
                appId = data["appId"] as String,
                token = data["token"] as String,
                channelName = data["channelName"] as String,
                expiresAt = (data["expiresAt"] as? Number)?.toLong() ?: 0L,
                role = if (data["role"] == "publisher") Role.PUBLISHER else Role.AUDIENCE
            )
        }
}
