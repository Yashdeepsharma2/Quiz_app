package com.studypur.quizx.payment

data class Coupon(
    val couponId: String = "",
    val code: String = "",
    val discountType: String = "", // PERCENT / FLAT
    val discountValue: Double = 0.0,
    val maxDiscount: Double = 0.0,
    val minAmount: Double = 0.0,
    val expiryDate: Long = 0L,
    val usageLimit: Int = 0,
    val usedCount: Int = 0,
    val isActive: Boolean = true,
    val scope: String = "GLOBAL", // GLOBAL, BATCH, TEST
    val targetId: String = ""
)

/**
 * Pure helper for the client-side coupon preview math. Mirrors the
 * server-side logic in `functions/handlers/payments.js#resolveDiscount`
 * — keep them in sync. Server is the source of truth for billing; this
 * helper is for showing the user the expected discounted price before
 * they tap Pay.
 *
 * The function is intentionally side-effect free so it's covered by a
 * JVM unit test (`CouponMathTest`) without any Firestore mocking.
 */
object CouponMath {

    /**
     * Outcome of evaluating a [Coupon] against a candidate cart total.
     *
     * - [valid] is `true` only when the coupon is currently usable AND
     *   the cart meets the minimum amount.
     * - [reason] is non-null when [valid] is false; UI can show it
     *   directly.
     * - [finalPrice] is the price the user would pay after discount,
     *   floored at zero. When [valid] is false, [finalPrice] equals
     *   the input [currentPrice] (no discount applied).
     */
    data class Result(
        val valid: Boolean,
        val reason: String?,
        val finalPrice: Double
    )

    /**
     * Reasons returned in [Result.reason] when [valid] is false. Stable
     * keys (English) so the test can assert exactly which path the
     * input took. UI translates to localized copy at the call site.
     */
    object Reason {
        const val INACTIVE = "Coupon is inactive."
        const val EXPIRED = "Coupon has expired."
        const val USAGE_LIMIT = "Coupon usage limit reached."
        const val MIN_AMOUNT_NOT_MET = "Minimum purchase amount not met."
        const val INVALID_DISCOUNT_TYPE = "Coupon has an unrecognised discount type."
        const val INVALID_SCOPE = "Coupon is not valid for this item."
    }

    fun apply(
        coupon: Coupon,
        currentPrice: Double,
        cartScope: String = "GLOBAL",
        cartTargetId: String = "",
        now: Long = System.currentTimeMillis()
    ): Result {
        if (!coupon.isActive) {
            return Result(false, Reason.INACTIVE, currentPrice)
        }
        if (coupon.expiryDate > 0L && now > coupon.expiryDate) {
            return Result(false, Reason.EXPIRED, currentPrice)
        }
        if (coupon.usageLimit > 0 && coupon.usedCount >= coupon.usageLimit) {
            return Result(false, Reason.USAGE_LIMIT, currentPrice)
        }
        if (currentPrice < coupon.minAmount) {
            return Result(false, Reason.MIN_AMOUNT_NOT_MET, currentPrice)
        }
        if (coupon.scope != "GLOBAL") {
            if (coupon.scope != cartScope || coupon.targetId != cartTargetId) {
                return Result(false, Reason.INVALID_SCOPE, currentPrice)
            }
        }

        val discount = when (coupon.discountType) {
            "PERCENT" -> {
                val pct = currentPrice * (coupon.discountValue / 100.0)
                if (coupon.maxDiscount > 0.0 && pct > coupon.maxDiscount) coupon.maxDiscount
                else pct
            }
            "FLAT" -> coupon.discountValue
            else -> return Result(false, Reason.INVALID_DISCOUNT_TYPE, currentPrice)
        }

        val finalPrice = (currentPrice - discount).coerceAtLeast(0.0)
        return Result(true, null, finalPrice)
    }
}
