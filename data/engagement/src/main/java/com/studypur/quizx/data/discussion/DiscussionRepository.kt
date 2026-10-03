package com.studypur.quizx.data.discussion

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.FieldValue
import com.studypur.quizx.student.discussion.DiscussionComment
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

interface DiscussionRepository {
    suspend fun getComments(questionId: String): List<DiscussionComment>
    suspend fun getCommentsByIds(commentIds: List<String>): List<DiscussionComment>
    suspend fun postComment(comment: DiscussionComment)
    suspend fun deleteComment(commentId: String)
    suspend fun toggleLike(commentId: String, userId: String)
}

@Singleton
class DiscussionRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : DiscussionRepository {

    private val coll = firestore.collection("discussion_comments")

    override suspend fun getComments(questionId: String): List<DiscussionComment> {
        return coll.whereEqualTo("questionId", questionId)
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .get().await()
            .toObjects(DiscussionComment::class.java)
    }

    override suspend fun getCommentsByIds(commentIds: List<String>): List<DiscussionComment> {
        if (commentIds.isEmpty()) return emptyList()
        val byId = mutableMapOf<String, DiscussionComment>()
        commentIds.distinct().chunked(30).forEach { chunk ->
            val snapshot = coll.whereIn("commentId", chunk).get().await()
            snapshot.toObjects(DiscussionComment::class.java).forEach { byId[it.commentId] = it }
        }
        return commentIds.mapNotNull { byId[it] }
    }

    override suspend fun postComment(comment: DiscussionComment) {
        val ref = coll.document()
        val c = comment.copy(commentId = ref.id, timestamp = System.currentTimeMillis())
        ref.set(c).await()
    }

    override suspend fun deleteComment(commentId: String) {
        coll.document(commentId).delete().await()
    }

    override suspend fun toggleLike(commentId: String, userId: String) {
        val ref = coll.document(commentId)
        firestore.runTransaction { transaction ->
            val snapshot = transaction.get(ref)
            if (snapshot.exists()) {
                val voted = snapshot.get("votedUserIds") as? List<String> ?: emptyList()
                if (voted.contains(userId)) {
                    transaction.update(ref, "votedUserIds", FieldValue.arrayRemove(userId))
                    transaction.update(ref, "likesCount", FieldValue.increment(-1))
                } else {
                    transaction.update(ref, "votedUserIds", FieldValue.arrayUnion(userId))
                    transaction.update(ref, "likesCount", FieldValue.increment(1))
                }
            }
        }.await()
    }
}
