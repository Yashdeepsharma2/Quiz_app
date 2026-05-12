package com.studypur.quizx.student.purchases

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.subscriptions.SubscriptionRepository
import com.studypur.quizx.data.user.UserRepository
import com.studypur.quizx.payment.SubscriptionPlan
import com.studypur.quizx.payment.UserSubscription
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Razorpay Checkout handover envelope. Emitted once after the
 * createSubscription Cloud Function returns; the screen consumes it
 * by calling [SubscriptionsViewModel.consumeCheckoutLaunch] right
 * after handing it to RazorpayManager so it doesn't fire twice on
 * recomposition.
 */
data class CheckoutLaunch(
    val razorpaySubscriptionId: String,
    val planTitle: String,
    val userEmail: String,
    val userPhone: String
)

data class SubscriptionsUiState(
    val isLoading: Boolean = true,
    val plans: List<SubscriptionPlan> = emptyList(),
    /**
     * Active or in-grace subscription keyed by planId so the screen
     * can show "Active" / "Cancel" against the matching plan card
     * without re-querying.
     */
    val mySubscriptions: Map<String, UserSubscription> = emptyMap(),
    val isWorking: Boolean = false,
    val error: String? = null,
    /**
     * Set after a successful createSubscription call. The screen
     * handles this in a LaunchedEffect by launching Razorpay
     * Checkout, then immediately clears it. NOT a flow — single-shot
     * event semantics modelled as a nullable state.
     */
    val checkoutLaunch: CheckoutLaunch? = null,
    val cancelledTick: Int = 0
)

@HiltViewModel
class SubscriptionsViewModel @Inject constructor(
    private val repo: SubscriptionRepository,
    private val users: UserRepository
) : ViewModel() {

    private val _state = MutableStateFlow(SubscriptionsUiState())
    val state: StateFlow<SubscriptionsUiState> = _state.asStateFlow()

    fun bind(userId: String) {
        if (userId.isBlank()) {
            _state.update { it.copy(isLoading = false) }
            return
        }
        viewModelScope.launch {
            try {
                repo.observePublishedPlans()
                    .combine(repo.observeMySubscriptions(userId)) { plans, subs ->
                        plans to subs.associateBy { it.planId }
                    }
                    .collect { (plans, subsByPlan) ->
                        _state.update {
                            it.copy(
                                isLoading = false,
                                plans = plans,
                                mySubscriptions = subsByPlan
                            )
                        }
                    }
            } catch (e: Exception) {
                Logger.e("SubscriptionsVM", "bind failed", e)
                _state.update { it.copy(isLoading = false, error = e.message) }
            }
        }
    }

    fun subscribe(userId: String, planId: String) {
        if (_state.value.isWorking) return
        if (userId.isBlank()) {
            _state.update { it.copy(error = "not_signed_in") }
            return
        }
        val plan = _state.value.plans.firstOrNull { it.planId == planId }
        if (plan == null) {
            _state.update { it.copy(error = "plan_not_found") }
            return
        }
        _state.update { it.copy(isWorking = true, error = null) }
        viewModelScope.launch {
            try {
                // Two server calls run in parallel so the Checkout
                // sheet opens as fast as possible: createSubscription
                // (gets the razorpaySubscriptionId) + user fetch
                // (email + phone for Checkout prefill). The user
                // fetch is wrapped in runCatching because a missing
                // doc shouldn't block the subscribe — Checkout
                // accepts empty prefill values.
                val result = kotlinx.coroutines.coroutineScope {
                    val createDeferred = kotlinx.coroutines.async { repo.createSubscription(planId) }
                    val userDeferred = kotlinx.coroutines.async {
                        runCatching { users.getUser(userId) }.getOrNull()
                    }
                    Pair(createDeferred.await(), userDeferred.await())
                }
                val (created, user) = result
                _state.update {
                    it.copy(
                        isWorking = false,
                        checkoutLaunch = CheckoutLaunch(
                            razorpaySubscriptionId = created.razorpaySubscriptionId,
                            planTitle = plan.title,
                            userEmail = user?.email.orEmpty(),
                            userPhone = user?.phone.orEmpty()
                        )
                    )
                }
            } catch (e: Exception) {
                Logger.eStructured(
                    "SubscriptionsVM", "subscribe failed", e,
                    "planId" to planId,
                    "userId" to userId
                )
                _state.update { it.copy(isWorking = false, error = e.message ?: "subscribe_failed") }
            }
        }
    }

    fun cancel(subscriptionId: String) {
        if (_state.value.isWorking) return
        _state.update { it.copy(isWorking = true, error = null) }
        viewModelScope.launch {
            try {
                repo.cancelSubscription(subscriptionId)
                _state.update {
                    it.copy(isWorking = false, cancelledTick = it.cancelledTick + 1)
                }
            } catch (e: Exception) {
                Logger.eStructured(
                    "SubscriptionsVM", "cancel failed", e,
                    "subscriptionId" to subscriptionId
                )
                _state.update { it.copy(isWorking = false, error = e.message ?: "cancel_failed") }
            }
        }
    }

    fun consumeCheckoutLaunch() {
        _state.update { it.copy(checkoutLaunch = null) }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }
}
