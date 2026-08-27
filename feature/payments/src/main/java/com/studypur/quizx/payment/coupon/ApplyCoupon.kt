package com.studypur.quizx.payment.coupon

import com.google.firebase.firestore.FirebaseFirestore
import com.studypur.quizx.common.Logger
import com.studypur.quizx.payment.Coupon
import com.studypur.quizx.payment.CouponMath
import kotlinx.coroutines.tasks.await

data class CouponResult(
    val isValid: Boolean,
    val message: String,
    val finalPrice: Double,
    val coupon: Coupon? = null
)

/**
 * Client-side coupon **preview**. The authoritative coupon application
 * happens server-side in `createRazorpayOrder` + `verifyPayment` (see
 * `functions/index.js#resolveDiscount`). This preview is for showing
 * the user what the discounted price will be before they hit Pay; the
 * server may reject the same coupon if e.g. it expired between preview
 * and submit, in which case `createRazorpayOrder` returns a different
 * `finalPrice` and the client refuses the parity check.
 *
 * Do NOT use this function as the source of truth for billing. The
 * server math owns that.
 */
object ApplyCoupon {
    suspend fun apply(code: String, currentPrice: Double, cartScope: String = "GLOBAL", cartTargetId: String = ""): CouponResult {
        val db = FirebaseFirestore.getInstance()

        return try {
            val snapshot = db.collection("coupons")
                .whereEqualTo("code", code)
                .whereEqualTo("isActive", true)
                .get()
                .await()

            if (snapshot.isEmpty) {
                return CouponResult(false, "Invalid or inactive coupon code.", currentPrice)
            }

            val coupon = snapshot.documents.first().toObject(Coupon::class.java)
                ?: return CouponResult(false, "Coupon details could not be parsed.", currentPrice)

            // Discount math lives in `:data:payment#CouponMath` — pure
            // function so it has its own JVM unit test, and the server-side
            // `resolveDiscount` mirror keeps the same shape.
            val math = CouponMath.apply(coupon, currentPrice, cartScope, cartTargetId)
            if (math.valid) {
                CouponResult(true, "Coupon applied successfully!", math.finalPrice, coupon)
            } else {
                val msg = when (math.reason) {
                    CouponMath.Reason.MIN_AMOUNT_NOT_MET ->
                        "Minimum purchase amount required: ₹${coupon.minAmount}"
                    else -> math.reason ?: "Coupon could not be applied."
                }
                CouponResult(false, msg, currentPrice)
            }

        } catch (e: Exception) {
            Logger.e("ApplyCoupon", "preview failed for code=$code", e)
            CouponResult(false, "Error applying coupon: ${e.message}", currentPrice)
        }
    }
}
