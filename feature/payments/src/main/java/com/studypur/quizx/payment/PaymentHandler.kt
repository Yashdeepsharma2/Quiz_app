package com.studypur.quizx.payment

import android.content.Context
import com.google.firebase.functions.FirebaseFunctions
import com.razorpay.PaymentData
import com.studypur.quizx.common.AppScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Outcome of interpreting a `verifyPayment` Cloud Function response.
 *
 * Pure data so the interpretation logic can be unit-tested without
 * standing up Firebase. Mirrors the wire format the CF returns:
 * `{"success": true|false, "message"?: string}`.
 */
sealed class PaymentVerificationOutcome {
    data object Success : PaymentVerificationOutcome()
    data class Failed(val reason: String) : PaymentVerificationOutcome()
}

object PaymentHandler {

    /**
     * Pure interpretation of the `verifyPayment` CF response. Public + side-
     * effect free so it has its own unit test (`PaymentHandlerTest`).
     *
     * Inputs:
     *  - [responseData]: the `result.data` payload returned by Firebase
     *    callable; we expect a `Map<*, *>` with at least a `success` boolean.
     *  - [error]: a non-null exception means the call itself threw before a
     *    response was available.
     *
     * Outputs `Failed` with a stable reason key the caller can route on; the
     * UI translates to user-friendly copy.
     */
    fun interpretVerifyResponse(
        responseData: Map<*, *>?,
        error: Throwable? = null
    ): PaymentVerificationOutcome {
        if (error != null) {
            return PaymentVerificationOutcome.Failed(
                "Error during payment verification: ${error.message ?: "unknown error"}"
            )
        }
        if (responseData == null) {
            return PaymentVerificationOutcome.Failed("Empty response from verifyPayment.")
        }
        val success = responseData["success"] as? Boolean ?: false
        if (!success) {
            // Surface server-provided message when present so the user sees
            // why (e.g. "signature_mismatch", "amount_mismatch").
            val message = (responseData["message"] as? String) ?: "Payment verification failed at backend."
            return PaymentVerificationOutcome.Failed(message)
        }
        return PaymentVerificationOutcome.Success
    }

    fun handlePaymentSuccess(
        context: Context,
        itemId: String, // format: "batch_<id>" or "test_<id>" to differentiate
        amount: Double,
        paymentData: PaymentData?,
        onSuccessCallback: () -> Unit,
        onFailureCallback: (String) -> Unit
    ) {
        if (paymentData == null) {
            onFailureCallback("Missing payment data from Razorpay.")
            return
        }

        val orderId = paymentData.orderId ?: ""
        val paymentId = paymentData.paymentId ?: ""
        val signature = paymentData.signature ?: ""

        // Verification MUST outlive the calling Activity. The user can swipe
        // away the app after Razorpay's success callback fires; we still need
        // verifyPayment to complete server-side. AppScope is process-lifetime.
        AppScope.launch(Dispatchers.IO) {
            val data = hashMapOf(
                "orderId" to orderId,
                "paymentId" to paymentId,
                "signature" to signature,
                "itemId" to itemId,
                "amount" to amount
            )

            val outcome = try {
                val result = FirebaseFunctions.getInstance()
                    .getHttpsCallable("verifyPayment")
                    .call(data)
                    .await()
                interpretVerifyResponse(result.data as? Map<*, *>)
            } catch (e: Exception) {
                interpretVerifyResponse(responseData = null, error = e)
            }

            withContext(Dispatchers.Main) {
                when (outcome) {
                    is PaymentVerificationOutcome.Success -> {
                        com.studypur.quizx.common.Analytics.purchaseSuccess(itemId, amount)
                        onSuccessCallback()
                    }
                    is PaymentVerificationOutcome.Failed -> {
                        com.studypur.quizx.common.Analytics.purchaseFailure(
                            itemId, amount, code = null, message = outcome.reason
                        )
                        onFailureCallback(outcome.reason)
                    }
                }
            }
        }
    }

    fun handlePaymentError(
        context: Context,
        itemId: String,
        amount: Double,
        code: Int,
        response: String?,
        onFailureCallback: (String) -> Unit
    ) {
        com.studypur.quizx.common.Analytics.purchaseFailure(itemId, amount, code, response)
        onFailureCallback("Payment failed (Code: $code): $response")
    }
}
