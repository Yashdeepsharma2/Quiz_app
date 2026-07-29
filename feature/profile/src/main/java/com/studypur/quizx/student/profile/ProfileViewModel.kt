package com.studypur.quizx.student.profile

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.studypur.quizx.api.user.GetUserApi
import com.studypur.quizx.api.user.User
import com.studypur.quizx.auth.session.SaveSession
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.gamification.GamificationRepository
import com.studypur.quizx.student.gamification.GamificationData
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class ProfileUiState(
    val isLoading: Boolean = true,
    val user: User? = null,
    val gamification: GamificationData? = null,
    val error: Throwable? = null,
    /**
     * Mirrored from `FirebaseAuth.currentUser.isEmailVerified` at load
     * time. The Firestore `users` doc cannot be the source of truth
     * because Firebase Auth is — we'd have to round-trip through a CF
     * to keep them in sync. Reading directly from the Auth instance
     * keeps the logic simple and avoids a stale-state class.
     *
     * `null` when no email is linked or the auth state isn't ready;
     * `true`/`false` once we know.
     */
    val isEmailVerified: Boolean? = null,
    val isSendingVerification: Boolean = false,
    val verificationError: String? = null,
    val verificationSentTick: Int = 0,
    val followerCount: Int = 0,
    val followingCount: Int = 0
)

/**
 * Loads the user document + their gamification badges.
 *
 * `GetUserApi.getUser` is the existing fetch helper (kept for now —
 * a UserRepository.getUser exists but the screens still call the API
 * helper; consolidating happens in a follow-up turn). Gamification
 * goes through the new repository.
 */
@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val gamification: GamificationRepository,
    private val auth: FirebaseAuth,
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    private val _state = MutableStateFlow(ProfileUiState())
    val state: StateFlow<ProfileUiState> = _state.asStateFlow()

    fun load(userId: String) {
        if (userId.isBlank()) {
            _state.update { it.copy(isLoading = false) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val user = GetUserApi.getUser(userId)
                val gami = runCatching { gamification.getForUser(userId) }.getOrNull()

                // Refresh local session role so navigation guards stay in
                // sync with what server-side currently believes the role is.
                user?.role?.let { SaveSession.execute(appContext, userId, it) }

                // Firebase Auth: pull verification state. `reload()`
                // re-syncs the cached current-user with the server so
                // a fresh "Send link" → "click in inbox" → "open app"
                // flow shows the updated state without requiring sign-out.
                runCatching { auth.currentUser?.reload()?.await() }
                val current = auth.currentUser
                val verified = if (current?.email.isNullOrBlank()) null else current?.isEmailVerified

                val followers = com.studypur.quizx.api.search.SearchApi.getFollowersCount(userId)
                val following = com.studypur.quizx.api.search.SearchApi.getFollowingCount(userId)

                _state.update {
                    it.copy(
                        isLoading = false,
                        user = user,
                        gamification = gami,
                        isEmailVerified = verified,
                        followerCount = followers,
                        followingCount = following
                    )
                }
            } catch (e: Exception) {
                Logger.e("ProfileVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    /**
     * Triggers Firebase Auth's `sendEmailVerification`. The user must
     * already have an email linked; the UI gates this behind
     * `isEmailVerified == false`.
     */
    fun sendEmailVerification() {
        val current = auth.currentUser
        if (current == null || current.email.isNullOrBlank()) {
            _state.update {
                it.copy(verificationError = "no_email")
            }
            return
        }
        if (_state.value.isSendingVerification) return
        _state.update { it.copy(isSendingVerification = true, verificationError = null) }
        viewModelScope.launch {
            try {
                current.sendEmailVerification().await()
                _state.update {
                    it.copy(
                        isSendingVerification = false,
                        verificationSentTick = it.verificationSentTick + 1
                    )
                }
            } catch (e: Exception) {
                Logger.e("ProfileVM", "sendEmailVerification failed", e)
                _state.update {
                    it.copy(isSendingVerification = false, verificationError = e.message ?: "send_failed")
                }
            }
        }
    }

    fun clearVerificationError() {
        _state.update { it.copy(verificationError = null) }
    }
}
