package com.studypur.quizx.data.test.pool

import com.google.firebase.firestore.FirebaseFirestore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await
import java.util.UUID

interface TargetExamPoolRepository {
    suspend fun getExams(): List<TargetExamPool>
    suspend fun addExam(name: String)
    suspend fun toggleExam(examId: String, isEnabled: Boolean)
    suspend fun deleteExam(examId: String)
}

@Singleton
class TargetExamPoolRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : TargetExamPoolRepository {

    private val col = firestore.collection("targetExamPool")

    override suspend fun getExams(): List<TargetExamPool> {
        val snap = col.orderBy("name").get().await()
        return snap.documents.mapNotNull { it.toObject(TargetExamPool::class.java) }
    }

    override suspend fun addExam(name: String) {
        val id = UUID.randomUUID().toString()
        col.document(id).set(TargetExamPool(examId = id, name = name, isEnabled = true)).await()
    }

    override suspend fun toggleExam(examId: String, isEnabled: Boolean) {
        col.document(examId).update("isEnabled", isEnabled).await()
    }

    override suspend fun deleteExam(examId: String) {
        col.document(examId).delete().await()
    }
}
