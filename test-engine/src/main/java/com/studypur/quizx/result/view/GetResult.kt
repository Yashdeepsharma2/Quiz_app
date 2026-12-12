package com.studypur.quizx.result.view

import com.google.firebase.firestore.FirebaseFirestore
import com.studypur.quizx.result.ResultModel
import kotlinx.coroutines.tasks.await

object GetResult {
    suspend fun getResult(attemptId: String): ResultModel? {
        val db = FirebaseFirestore.getInstance()
        val snapshot = db.collection("results").whereEqualTo("userId", requireNotNull(com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid))
            .whereEqualTo("attemptId", attemptId).get().await()
        return snapshot.documents.firstOrNull()?.toObject(ResultModel::class.java)
    }
}
