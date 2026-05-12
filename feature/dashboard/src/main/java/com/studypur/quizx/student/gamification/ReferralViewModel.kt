package com.studypur.quizx.student.gamification

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.common.Logger
import com.studypur.quizx.config.FirebaseConfig
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class ReferralUiState(
    val isApplying: Boolean = false
)

@HiltViewModel
class ReferralViewModel @Inject constructor() : ViewModel() {

    private val _state = MutableStateFlow(ReferralUiState())
    val state: StateFlow<ReferralUiState> = _state.asStateFlow()

    /**
     * Calls the `claimReferralBonus` Cloud Function. The function does
     * all the validation: that the code points to a real user, that the
     * caller hasn't already redeemed, that the caller isn't trying to
     * use their own code. The 50-coin grant on both sides happens
     * inside a Firestore transaction so a half-applied bonus is impossible.
     */
    fun claim(code: String, onMessage: (String) -> Unit) {
        if (_state.value.isApplying) return
        _state.update { it.copy(isApplying = true) }
        viewModelScope.launch {
            try {
                FirebaseFunctions.getInstance()
                    .getHttpsCallable(FirebaseConfig.Function.CLAIM_REFERRAL_BONUS)
                    .call(mapOf("code" to code))
                    .await()
                onMessage("Code applied! 50 Coins added to your rewards.")
            } catch (e: Exception) {
                Logger.e("ReferralVM", "claim failed", e)
                onMessage(e.message ?: "Couldn't apply code.")
            } finally {
                _state.update { it.copy(isApplying = false) }
            }
        }
    }
}
