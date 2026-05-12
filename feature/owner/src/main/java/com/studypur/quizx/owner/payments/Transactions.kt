package com.studypur.quizx.owner.payments

import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await

object Transactions {

    suspend fun processRefund(refundRequestId: String, action: String): Result<String> {
        // action must be "APPROVE" or "REJECT"
        return try {
            val functions = FirebaseFunctions.getInstance()
            val data = hashMapOf(
                "refundRequestId" to refundRequestId,
                "action" to action
            )

            val result = functions
                .getHttpsCallable("processRefund")
                .call(data)
                .await()

            val resultData = result.data as? Map<*, *>
            val success = resultData?.get("success") as? Boolean ?: false
            val message = resultData?.get("message") as? String ?: "Unknown response"

            if (success) {
                Result.success(message)
            } else {
                Result.failure(Exception("Backend indicated failure: $message"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
