package com.studypur.quizx.student.offers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.coupons.CouponRepository
import com.studypur.quizx.payment.Coupon
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OffersUiState(
    val isLoading: Boolean = true,
    val offers: List<Coupon> = emptyList(),
    val error: Throwable? = null
)

@HiltViewModel
class OffersViewModel @Inject constructor(
    private val repo: CouponRepository
) : ViewModel() {

    private val _state = MutableStateFlow(OffersUiState())
    val state: StateFlow<OffersUiState> = _state.asStateFlow()

    init {
        loadOffers()
    }

    private fun loadOffers() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val activeCoupons = repo.getActiveGlobalCoupons()
                _state.update { it.copy(isLoading = false, offers = activeCoupons) }
            } catch (e: Exception) {
                Logger.e("OffersVM", "load offers failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }
}
