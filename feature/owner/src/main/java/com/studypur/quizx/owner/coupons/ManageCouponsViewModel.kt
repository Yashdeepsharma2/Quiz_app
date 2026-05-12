package com.studypur.quizx.owner.coupons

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

data class ManageCouponsUiState(
    val isLoading: Boolean = true,
    val coupons: List<Coupon> = emptyList(),
    val error: Throwable? = null
)

@HiltViewModel
class ManageCouponsViewModel @Inject constructor(
    private val repo: CouponRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ManageCouponsUiState())
    val state: StateFlow<ManageCouponsUiState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                // Sort active-first in the VM rather than at the index
                // level — coupons table is small (< 100 rows) and the
                // composite index for orderBy("isActive") wasn't worth
                // maintaining.
                val rows = repo.getAll().sortedByDescending { it.isActive }
                _state.update { it.copy(isLoading = false, coupons = rows) }
            } catch (e: Exception) {
                Logger.e("ManageCouponsVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun toggleActive(couponId: String, currentlyActive: Boolean) {
        // Optimistic toggle so the switch animation feels immediate.
        _state.update { s ->
            s.copy(coupons = s.coupons.map {
                if (it.couponId == couponId) it.copy(isActive = !currentlyActive) else it
            })
        }
        viewModelScope.launch {
            try {
                repo.setActive(couponId, !currentlyActive)
            } catch (e: Exception) {
                Logger.e("ManageCouponsVM", "toggleActive failed", e)
                // Roll back the optimistic update.
                _state.update { s ->
                    s.copy(coupons = s.coupons.map {
                        if (it.couponId == couponId) it.copy(isActive = currentlyActive) else it
                    })
                }
            }
        }
    }

    fun delete(couponId: String) {
        // Optimistic delete from the local list; reload on failure to
        // bring the row back.
        val before = _state.value.coupons
        _state.update { s -> s.copy(coupons = s.coupons.filter { it.couponId != couponId }) }
        viewModelScope.launch {
            try {
                repo.delete(couponId)
            } catch (e: Exception) {
                Logger.e("ManageCouponsVM", "delete failed", e)
                _state.update { it.copy(coupons = before) }
            }
        }
    }

    fun create(coupon: Coupon, onDone: () -> Unit) {
        viewModelScope.launch {
            try {
                repo.upsert(coupon)
                onDone()
                load()
            } catch (e: Exception) {
                Logger.e("ManageCouponsVM", "create failed", e)
                _state.update { it.copy(error = e) }
            }
        }
    }
}
