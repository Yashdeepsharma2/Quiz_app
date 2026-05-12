package com.studypur.quizx.data.gamification

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.studypur.quizx.common.DbHelper
import com.studypur.quizx.student.gamification.GamificationData
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

interface GamificationRepository {
    suspend fun getForUser(userId: String): GamificationData?
    suspend fun addCoins(userId: String, delta: Int)
    suspend fun spendCoins(userId: String, amount: Int)
    suspend fun upsert(data: GamificationData)
}

@Singleton
class GamificationRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : GamificationRepository {

    override suspend fun getForUser(userId: String): GamificationData? {
        val snap = firestore.collection(DbHelper.Collection.GAMIFICATION).document(userId).get().await()
        return if (snap.exists()) snap.toObject(GamificationData::class.java) else null
    }

    override suspend fun addCoins(userId: String, delta: Int) {
        firestore.collection(DbHelper.Collection.GAMIFICATION).document(userId)
            .set(
                mapOf(
                    "userId" to userId,
                    "totalCoins" to FieldValue.increment(delta.toLong())
                ),
                com.google.firebase.firestore.SetOptions.merge()
            )
            .await()
    }

    override suspend fun spendCoins(userId: String, amount: Int) {
        require(amount > 0) { "amount must be positive" }
        // Decrement via increment(-N). For atomic-with-balance-check semantics
        // (refuse if user doesn't have enough), use a transaction in the
        // calling site or move the spend to a Cloud Function.
        addCoins(userId, -amount)
    }

    override suspend fun upsert(data: GamificationData) {
        firestore.collection(DbHelper.Collection.GAMIFICATION).document(data.userId).set(data).await()
    }
}
