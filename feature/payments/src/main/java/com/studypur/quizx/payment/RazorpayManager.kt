package com.studypur.quizx.payment

import android.app.Activity
import com.razorpay.Checkout
import com.studypur.quizx.common.Logger
import com.studypur.quizx.feature.payments.BuildConfig
import org.json.JSONObject

/**
 * Outcome of attempting to launch Razorpay Checkout. The caller can
 * branch on it — typically `Failed` triggers a Snackbar with the
 * surfaced reason while `Started` means the SDK has taken over the
 * UI (success/failure flow back into the Activity callbacks).
 */
sealed class RazorpayLaunchResult {
    data object Started : RazorpayLaunchResult()
    data class Failed(val reason: String) : RazorpayLaunchResult()
}

object RazorpayManager {
    fun startPayment(
        activity: Activity,
        orderId: String,
        amount: Double,
        itemName: String,
        userEmail: String,
        userPhone: String
    ): RazorpayLaunchResult {
        if (BuildConfig.RAZORPAY_KEY_ID.isBlank()) return missingKeyResult()

        val checkout = Checkout()
        checkout.setKeyID(BuildConfig.RAZORPAY_KEY_ID)

        return try {
            val options = JSONObject()
            options.put("name", "Quiz-X")
            options.put("description", "Payment for $itemName")
            options.put("image", "https://s3.amazonaws.com/rzp-mobile/images/rzp.jpg")
            options.put("order_id", orderId)
            options.put("theme.color", "#3399cc")
            options.put("currency", "INR")
            options.put("amount", (amount * 100).toInt().toString()) // amount in subunits (paise)

            val prefill = JSONObject()
            prefill.put("email", userEmail)
            prefill.put("contact", userPhone)
            options.put("prefill", prefill)

            checkout.open(activity, options)
            RazorpayLaunchResult.Started
        } catch (e: Exception) {
            Logger.e("RazorpayManager", "checkout error", e)
            RazorpayLaunchResult.Failed(e.message ?: "Could not start Razorpay checkout.")
        }
    }

    /**
     * Subscription handover: opens Razorpay Checkout in
     * subscription mode using a pre-created Razorpay subscription id
     * (returned by the `createSubscription` Cloud Function). Razorpay
     * collects the user's mandate / first payment then fires the
     * usual `onPaymentSuccess` / `onPaymentError` Activity callbacks
     * — the `subscription_id` survives the round-trip via
     * `PaymentData.signature` validation server-side, so the client
     * doesn't need to verify anything separately. The subscription
     * status itself flips to ACTIVE through the Razorpay webhook
     * once the first charge completes.
     *
     * Differences from [startPayment]:
     *   - `subscription_id` instead of `order_id`
     *   - amount intentionally omitted (Razorpay reads it from the
     *     plan attached to the subscription)
     *   - `recurring` flag tells Checkout to render the mandate UI
     */
    fun startSubscription(
        activity: Activity,
        razorpaySubscriptionId: String,
        planTitle: String,
        userEmail: String,
        userPhone: String
    ): RazorpayLaunchResult {
        if (BuildConfig.RAZORPAY_KEY_ID.isBlank()) return missingKeyResult()
        if (razorpaySubscriptionId.isBlank()) {
            return RazorpayLaunchResult.Failed("Missing Razorpay subscription id.")
        }

        val checkout = Checkout()
        checkout.setKeyID(BuildConfig.RAZORPAY_KEY_ID)

        return try {
            val options = JSONObject()
            options.put("name", "Quiz-X")
            options.put("description", "Subscribe — $planTitle")
            options.put("image", "https://s3.amazonaws.com/rzp-mobile/images/rzp.jpg")
            options.put("subscription_id", razorpaySubscriptionId)
            options.put("recurring", "1")
            options.put("theme.color", "#3399cc")
            options.put("currency", "INR")

            val prefill = JSONObject()
            prefill.put("email", userEmail)
            prefill.put("contact", userPhone)
            options.put("prefill", prefill)

            checkout.open(activity, options)
            RazorpayLaunchResult.Started
        } catch (e: Exception) {
            Logger.e("RazorpayManager", "subscription checkout error", e)
            RazorpayLaunchResult.Failed(e.message ?: "Could not start Razorpay subscription checkout.")
        }
    }

    /**
     * Surfaced reason when no Razorpay key is configured. Shared by
     * payment + subscription paths so the caller sees identical copy
     * regardless of entry point.
     */
    private fun missingKeyResult(): RazorpayLaunchResult.Failed {
        val reason = "Razorpay key not configured. " +
            "Set RAZORPAY_KEY_ID in local.properties before running payments."
        Logger.e("RazorpayManager", reason)
        return RazorpayLaunchResult.Failed(reason)
    }
}
