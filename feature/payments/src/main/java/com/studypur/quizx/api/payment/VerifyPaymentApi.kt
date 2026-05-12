package com.studypur.quizx.api.payment

import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await

object VerifyPaymentApi {

    suspend fun verifyPayment(orderId: String, paymentId: String, signature: String, itemId: String, amount: Double): Result<Boolean> {
        return try {
            val functions = FirebaseFunctions.getInstance()
            val data = hashMapOf(
                "orderId" to orderId,
                "paymentId" to paymentId,
                "signature" to signature,
                "itemId" to itemId,
                "amount" to amount
            )

            val result = functions
                .getHttpsCallable("verifyPayment")
                .call(data)
                .await()

            val resultData = result.data as? Map<*, *>
            val success = resultData?.get("success") as? Boolean ?: false

            Result.success(success)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
