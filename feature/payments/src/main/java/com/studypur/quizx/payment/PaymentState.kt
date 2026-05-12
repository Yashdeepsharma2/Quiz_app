package com.studypur.quizx.payment

/**
 * Identifies which Razorpay flow is currently in flight, so the
 * Activity-level `onPaymentSuccess` / `onPaymentError` callbacks know
 * how to interpret the result. One-time orders are verified via the
 * `verifyPayment` Cloud Function; subscriptions don't need a client
 * verify call (the Razorpay webhook flips the subscription doc on
 * `subscription.charged`), so the success path just shows confirmation.
 */
enum class PaymentMode { ORDER, SUBSCRIPTION }

/**
 * A simplified global state object to hold current transaction details
 * so the Razorpay Activity callbacks can access them. In a production app,
 * consider passing these through the Razorpay 'notes' payload or using a
 * more robust state management solution like ViewModel or SavedStateHandle.
 */
object PaymentState {
    var mode: PaymentMode = PaymentMode.ORDER
    var currentItemId: String = ""
    var currentAmount: Double = 0.0
    /** Set only in [PaymentMode.SUBSCRIPTION] flows. */
    var currentSubscriptionId: String = ""

    fun reset() {
        mode = PaymentMode.ORDER
        currentItemId = ""
        currentAmount = 0.0
        currentSubscriptionId = ""
    }
}
