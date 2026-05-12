package com.studypur.quizx.student.purchases

import android.content.Context
import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.common.AppScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.notification.NotificationHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

object EnrollBatch {
    /**
     * Free-batch enrollment via the `enrollFreeBatch` Cloud Function. The function
     * verifies that the batch is actually free; paid batches must go through the
     * payment flow which writes the enrollment server-side after verification.
     */
    fun enroll(
        context: Context,
        batchId: String,
        onSuccess: () -> Unit,
        onFailure: (Exception) -> Unit
    ) {
        val userId = GetSession.getUserId(context)
        if (userId == null) {
            onFailure(Exception("User not logged in"))
            return
        }

        AppScope.launch(Dispatchers.IO) {
            try {
                val payload = hashMapOf("batchId" to batchId)
                FirebaseFunctions.getInstance()
                    .getHttpsCallable("enrollFreeBatch")
                    .call(payload)
                    .await()

                NotificationHandler.subscribeToTopic("batch_$batchId")
                com.studypur.quizx.common.Analytics.batchEnrollFree(batchId)
                withContext(Dispatchers.Main) { onSuccess() }
            } catch (e: Exception) {
                Logger.e("EnrollBatch", "enroll failed", e)
                withContext(Dispatchers.Main) { onFailure(e) }
            }
        }
    }
}
