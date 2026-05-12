package com.studypur.quizx.payment

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Tests the pure response-interpretation helper extracted from
 * `PaymentHandler.handlePaymentSuccess`. The actual Cloud Function
 * call + Razorpay SDK integration is out of scope — it lives behind
 * Firebase APIs that need an emulator or instrumented test.
 */
class PaymentHandlerTest {

    @Test
    fun `success true on the response yields Success`() {
        val outcome = PaymentHandler.interpretVerifyResponse(
            mapOf("success" to true)
        )

        assertThat(outcome).isEqualTo(PaymentVerificationOutcome.Success)
    }

    @Test
    fun `success false with a server message surfaces that message verbatim`() {
        // The CF returns reason keys like `signature_mismatch` or
        // `amount_mismatch` so the user sees why; we MUST pass it
        // through instead of substituting a generic string.
        val outcome = PaymentHandler.interpretVerifyResponse(
            mapOf("success" to false, "message" to "signature_mismatch")
        )

        assertThat(outcome).isInstanceOf(PaymentVerificationOutcome.Failed::class.java)
        assertThat((outcome as PaymentVerificationOutcome.Failed).reason)
            .isEqualTo("signature_mismatch")
    }

    @Test
    fun `success false without a message falls back to a default reason`() {
        val outcome = PaymentHandler.interpretVerifyResponse(mapOf("success" to false))

        assertThat(outcome).isInstanceOf(PaymentVerificationOutcome.Failed::class.java)
        assertThat((outcome as PaymentVerificationOutcome.Failed).reason)
            .isEqualTo("Payment verification failed at backend.")
    }

    @Test
    fun `missing success field is treated as failure`() {
        // Defensive: Firebase callable could return an unexpected shape if
        // the CF is misdeployed. Treat absent / non-boolean success as
        // Failed instead of silently considering the payment verified.
        val outcome = PaymentHandler.interpretVerifyResponse(
            mapOf("unrelated" to "field")
        )

        assertThat(outcome).isInstanceOf(PaymentVerificationOutcome.Failed::class.java)
    }

    @Test
    fun `non-boolean success field is treated as failure`() {
        val outcome = PaymentHandler.interpretVerifyResponse(
            mapOf("success" to "yes") // String, not Boolean
        )

        assertThat(outcome).isInstanceOf(PaymentVerificationOutcome.Failed::class.java)
    }

    @Test
    fun `null response data yields Failed with empty-response reason`() {
        val outcome = PaymentHandler.interpretVerifyResponse(responseData = null)

        assertThat(outcome).isInstanceOf(PaymentVerificationOutcome.Failed::class.java)
        assertThat((outcome as PaymentVerificationOutcome.Failed).reason)
            .contains("Empty response")
    }

    @Test
    fun `error short-circuits to Failed without reading the response`() {
        // If the call itself threw (network failure, timeout, etc.), we
        // never have a valid response — only the exception. The error
        // path takes priority over the response interpretation.
        val outcome = PaymentHandler.interpretVerifyResponse(
            responseData = mapOf("success" to true), // would otherwise be Success
            error = RuntimeException("network unreachable")
        )

        assertThat(outcome).isInstanceOf(PaymentVerificationOutcome.Failed::class.java)
        assertThat((outcome as PaymentVerificationOutcome.Failed).reason)
            .contains("network unreachable")
    }

    @Test
    fun `error with null message produces a generic unknown-error string`() {
        val outcome = PaymentHandler.interpretVerifyResponse(
            responseData = null,
            error = RuntimeException(null as String?)
        )

        assertThat(outcome).isInstanceOf(PaymentVerificationOutcome.Failed::class.java)
        assertThat((outcome as PaymentVerificationOutcome.Failed).reason)
            .contains("unknown error")
    }
}
