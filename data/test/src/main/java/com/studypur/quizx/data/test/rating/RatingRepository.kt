package com.studypur.quizx.data.test.rating

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.studypur.quizx.creator.quiz.QuizRating
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

interface RatingRepository {
    suspend fun submitRating(
        quizId: String,
        userId: String,
        userName: String,
        stars: Int,
        reviewText: String
    )

    suspend fun getRatingsForQuiz(quizId: String, limit: Long = 50): List<QuizRating>

    suspend fun getUserRatingForQuiz(quizId: String, userId: String): QuizRating?
}

@Singleton
class RatingRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : RatingRepository {

    // Store ratings per quiz to easily query and aggregate
    override suspend fun submitRating(
        quizId: String,
        userId: String,
        userName: String,
        stars: Int,
        reviewText: String
    ) {
        val ratingRef = firestore.collection("quizzes").document(quizId)
            .collection("ratings").document(userId) // use userId as document ID to enforce 1 rating per user per quiz

        val rating = QuizRating(
            ratingId = userId,
            quizId = quizId,
            userId = userId,
            userName = userName,
            stars = stars,
            reviewText = reviewText,
            timestamp = System.currentTimeMillis()
        )

        ratingRef.set(rating).await()
    }

    override suspend fun getRatingsForQuiz(quizId: String, limit: Long): List<QuizRating> {
        return firestore.collection("quizzes").document(quizId)
            .collection("ratings")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(limit)
            .get()
            .await()
            .toObjects(QuizRating::class.java)
    }

    override suspend fun getUserRatingForQuiz(quizId: String, userId: String): QuizRating? {
        val doc = firestore.collection("quizzes").document(quizId)
            .collection("ratings").document(userId)
            .get()
            .await()
        return if (doc.exists()) doc.toObject(QuizRating::class.java) else null
    }
}
