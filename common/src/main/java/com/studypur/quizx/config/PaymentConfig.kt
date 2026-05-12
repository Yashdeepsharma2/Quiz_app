package com.studypur.quizx.config

/**
 * Payment configuration constants used app-wide. The Razorpay public
 * key itself moved to `:feature:payments` (read from `local.properties`
 * via that module's BuildConfig); the constants here are
 * Razorpay-agnostic display + conversion helpers used by other
 * features (price formatting, coin redemption math).
 */
object PaymentConfig {

    /** Currency code passed to Razorpay's checkout. */
    const val CURRENCY: String = "INR"

    /** Symbol used by client UI for amounts. */
    const val CURRENCY_SYMBOL: String = "₹"

    /**
     * Razorpay accepts amounts in the smallest currency unit (paise for INR).
     * Helper to translate a rupee amount to that.
     */
    fun toPaise(rupees: Double): Int = (rupees * 100.0).toInt()

    /** Coin → rupee conversion used by the gamification redeem flow. */
    const val COINS_PER_RUPEE: Int = 10
}
