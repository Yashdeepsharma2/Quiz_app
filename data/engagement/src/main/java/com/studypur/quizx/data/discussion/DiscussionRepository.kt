package com.studypur.quizx.data.discussion

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.studypur.quizx.student.discussion.DiscussionComment
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await
import java.util.UUID

interface DiscussionRepository {
    suspend fun getComments(questionId: String): List<DiscussionComment>
    suspend fun postComment(comment: DiscussionComment)
    suspend fun deleteComment(commentId: String)
    suspend fun toggleLike(commentId: String, userId: String)
}

@Singleton
class DiscussionRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : DiscussionRepository {

    override suspend fun getComments(questionId: String): List<DiscussionComment> {
        return firestore.collection(COLLECTION)
            .whereEqualTo("questionId", questionId)
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .get()
            .await()
            .toObjects(DiscussionComment::class.java)
    }

    override suspend fun postComment(comment: DiscussionComment) {
        val id = if (comment.commentId.isBlank()) UUID.randomUUID().toString() else comment.commentId
        val toSave = comment.copy(commentId = id)
        firestore.collection(COLLECTION).document(id).set(toSave).await()
    }

    override suspend fun deleteComment(commentId: String) {
        firestore.collection(COLLECTION).document(commentId).delete().await()
    }

    override suspend fun toggleLike(commentId: String, userId: String) {
        val docRef = firestore.collection(COLLECTION).document(commentId)
        firestore.runTransaction { tx ->
            val snapshot = tx.get(docRef)
            if (snapshot.exists()) {
                val comment = snapshot.toObject(DiscussionComment::class.java)
                if (comment != null) {
                    val votedUsers = comment.votedUserIds.toMutableList()
                    val newLikesCount: Int
                    if (votedUsers.contains(userId)) {
                        votedUsers.remove(userId)
                        newLikesCount = comment.likesCount - 1
                    } else {
                        votedUsers.add(userId)
                        newLikesCount = comment.likesCount + 1
                    }
                    tx.update(docRef, "votedUserIds", votedUsers, "likesCount", newLikesCount)
                }
            }
        }.await()
    }

    companion object {
        const val COLLECTION = "discussions"
    }
}
