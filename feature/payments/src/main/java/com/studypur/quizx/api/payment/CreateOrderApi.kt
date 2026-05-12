package com.studypur.quizx.api.payment

import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.config.FirebaseConfig
import kotlinx.coroutines.tasks.await

/**
 * Result returned by [CreateOrderApi.createOrder]. The server resolves
 * coupon + coin discounts, so it returns the actually-applied numbers
 * (which may differ from what the client thought, e.g. if the coupon
 * expired between checkout-screen render and submit).
 */
data class CreateOrderResult(
    val orderId: String,
    val finalPrice: Double,
    val couponApplied: String?,
    val couponDiscount: Double,
    val coinsUsed: Int,
    val coinDiscount: Double
)

object CreateOrderApi {

    /**
     * Creates a Razorpay order. The server is the authority on the final
     * price — pass the price the client computed for parity-check only.
     * Coupon + coins are resolved server-side; you tell the server which
     * coupon code the user typed and how many coins they want to spend,
     * the server validates both.
     */
    suspend fun createOrder(
        amount: Double,
        itemId: String,
        couponCode: String? = null,
        coinsToUse: Int? = null
    ): Result<CreateOrderResult> {
        return try {
            val functions = FirebaseFunctions.getInstance()
            val data = hashMapOf<String, Any?>(
                "amount" to amount,
                "itemId" to itemId
            )
            if (!couponCode.isNullOrBlank()) data["couponCode"] = couponCode
            if (coinsToUse != null && coinsToUse > 0) data["coinsToUse"] = coinsToUse

            // Trace the order-creation round-trip; lets the dashboard
            // show payment-flow latency separated from the front-end
            // animations of the checkout screen. Coupon attribute
            // helps debug "coupon evaluation slowed payments down"
            // reports.
            val result = com.studypur.quizx.common.PerfTracer.time(
                name = com.studypur.quizx.common.PerfTracer.Names.PAYMENT_CREATE_ORDER,
                attributes = mapOf(
                    "with_coupon" to (!couponCode.isNullOrBlank()).toString(),
                    "with_coins" to (coinsToUse != null && coinsToUse > 0).toString()
                )
            ) {
                functions
                    .getHttpsCallable(FirebaseConfig.Function.CREATE_RAZORPAY_ORDER)
                    .call(data)
                    .await()
            }

            @Suppress("UNCHECKED_CAST")
            val resultData = result.data as? Map<String, Any?>
                ?: return Result.failure(Exception("Backend returned no data."))
            val success = resultData["success"] as? Boolean ?: false
            if (!success) {
                val errorMsg = resultData["error"] as? String ?: "Unknown backend error"
                return Result.failure(Exception(errorMsg))
            }
            val orderId = resultData["orderId"] as? String ?: ""
            if (orderId.isBlank()) {
                return Result.failure(Exception("Backend returned empty Order ID."))
            }
            Result.success(
                CreateOrderResult(
                    orderId = orderId,
                    finalPrice = (resultData["finalPrice"] as? Number)?.toDouble() ?: amount,
                    couponApplied = resultData["couponApplied"] as? String,
                    couponDiscount = (resultData["couponDiscount"] as? Number)?.toDouble() ?: 0.0,
                    coinsUsed = (resultData["coinsUsed"] as? Number)?.toInt() ?: 0,
                    coinDiscount = (resultData["coinDiscount"] as? Number)?.toDouble() ?: 0.0
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
