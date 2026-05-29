package com.studypur.quizx.payment

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.gamification.GamificationRepository
import com.studypur.quizx.data.user.UserRepository
import com.studypur.quizx.data.coupons.CouponRepository
import com.studypur.quizx.payment.Coupon
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CheckoutPrefill(
    val userCoins: Int = 0,
    /** Email and phone for the Razorpay checkout prefill. */
    val email: String = "student@quizx.com",
    val phone: String = "0000000000"
)

data class PaymentScreenUiState(
    val isLoading: Boolean = true,
    val prefill: CheckoutPrefill = CheckoutPrefill(),
    val activeCoupons: List<Coupon> = emptyList()
)

@HiltViewModel
class PaymentScreenViewModel @Inject constructor(
    private val users: UserRepository,
    private val gamification: GamificationRepository,
    private val coupons: CouponRepository
) : ViewModel() {

    private val _state = MutableStateFlow(PaymentScreenUiState())
    val state: StateFlow<PaymentScreenUiState> = _state.asStateFlow()

    fun load(userId: String) {
        if (userId.isBlank()) {
            _state.update { it.copy(isLoading = false) }
            return
        }
        viewModelScope.launch {
            try {
                // Both fetches are independent; run in parallel so the
                // checkout button's prefill is ready as soon as possible.
                val (user, gami, activeCouponsList) = coroutineScope {
                    val userAsync = async { runCatching { users.getUser(userId) }.getOrNull() }
                    val gamiAsync = async { runCatching { gamification.getForUser(userId) }.getOrNull() }
                    val couponsAsync = async { runCatching { coupons.getActiveCoupons() }.getOrNull() }
                    Triple(userAsync.await(), gamiAsync.await(), couponsAsync.await())
                }
                _state.update {
                    it.copy(
                        isLoading = false,
                        prefill = CheckoutPrefill(
                            userCoins = gami?.totalCoins ?: 0,
                            email = user?.email?.takeIf { it.isNotBlank() } ?: "student@quizx.com",
                            phone = user?.phone?.takeIf { it.isNotBlank() } ?: "0000000000"
                        ),
                        activeCoupons = activeCouponsList ?: emptyList()
                    )
                }
            } catch (e: Exception) {
                Logger.e("PaymentScreenVM", "load failed", e)
                _state.update { it.copy(isLoading = false) }
            }
        }
    }
}
