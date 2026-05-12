package com.studypur.quizx.data.bookmarks

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.studypur.quizx.student.bookmarks.Bookmark
import com.studypur.quizx.student.bookmarks.BookmarkType
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

interface BookmarkRepository {
    suspend fun add(bookmark: Bookmark)
    suspend fun remove(userId: String, questionId: String)
    suspend fun removeItem(userId: String, type: BookmarkType, itemId: String)
    suspend fun isBookmarked(userId: String, questionId: String): Boolean
    suspend fun isItemBookmarked(userId: String, type: BookmarkType, itemId: String): Boolean

    /**
     * Live feed of the most-recent [pageSize] bookmarks for the user. Capped
     * because users with thousands of bookmarks would otherwise force a
     * full-collection snapshot listener which is expensive on both the
     * Firestore quota AND the client memory side. Older bookmarks load
     * via [loadOlder].
     */
    fun observeMine(userId: String, pageSize: Int = DEFAULT_PAGE_SIZE): Flow<List<Bookmark>>

    /**
     * One-shot fetch of bookmarks created BEFORE [beforeBookmarkId] for the
     * "Load older" pagination. Returns up to [pageSize] items. Empty list
     * means we reached the end. Use the last [Bookmark.bookmarkId] in the
     * previous page as [beforeBookmarkId].
     */
    suspend fun loadOlder(
        userId: String,
        beforeBookmarkId: String,
        pageSize: Int = DEFAULT_PAGE_SIZE
    ): List<Bookmark>

    /**
     * Returns the subset of [questionIds] that the user has bookmarked.
     * Issues `whereIn` queries chunked to Firestore's 30-id cap.
     */
    suspend fun getBookmarkedQuestionIds(userId: String, questionIds: List<String>): Set<String>
    suspend fun getRevisionQuestionIds(userId: String, questionIds: List<String>): Set<String>
    suspend fun getBookmarkedItemIds(
        userId: String,
        type: BookmarkType,
        itemIds: List<String>
    ): Set<String>
    suspend fun setQuestionRevision(bookmark: Bookmark, inRevisionSet: Boolean)

    companion object {
        const val DEFAULT_PAGE_SIZE: Int = 50
    }
}

@Singleton
class BookmarkRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : BookmarkRepository {

    override suspend fun add(bookmark: Bookmark) {
        val type = bookmark.typeEnum
        val resolvedItemId = bookmark.effectiveItemId
        val id = docId(bookmark.userId, type, resolvedItemId)
        // createdAt = null tells Firestore's @ServerTimestamp adapter to fill
        // in the server clock. Never let the client choose this value.
        val toSave = bookmark.copy(
            bookmarkId = id,
            bookmarkType = type.name,
            itemId = resolvedItemId,
            createdAt = null
        )
        firestore.collection(COLLECTION).document(id).set(toSave).await()
    }

    override suspend fun remove(userId: String, questionId: String) {
        removeItem(userId, BookmarkType.QUESTION, questionId)
    }

    override suspend fun removeItem(userId: String, type: BookmarkType, itemId: String) {
        firestore.collection(COLLECTION).document(docId(userId, type, itemId)).delete().await()
    }

    override suspend fun isBookmarked(userId: String, questionId: String): Boolean {
        val snap = firestore.collection(COLLECTION)
            .document(docId(userId, BookmarkType.QUESTION, questionId))
            .get()
            .await()
        return snap.exists()
    }

    override suspend fun isItemBookmarked(userId: String, type: BookmarkType, itemId: String): Boolean {
        val snap = firestore.collection(COLLECTION).document(docId(userId, type, itemId)).get().await()
        return snap.exists()
    }

    override suspend fun getBookmarkedQuestionIds(
        userId: String,
        questionIds: List<String>
    ): Set<String> {
        if (questionIds.isEmpty()) return emptySet()
        val docKeys = questionIds.map { docId(userId, BookmarkType.QUESTION, it) }
        val out = mutableSetOf<String>()
        // Firestore caps `whereIn` at 30 ids per query; chunk to be safe.
        // The set we return is keyed by questionId (not bookmarkId) so the
        // caller doesn't have to know about the doc-id format.
        docKeys.chunked(30).forEach { chunk ->
            val snap = firestore.collection(COLLECTION)
                .whereIn("bookmarkId", chunk)
                .get()
                .await()
            snap.documents.forEach { d ->
                d.getString("questionId")?.let { out += it }
            }
        }
        return out
    }

    override suspend fun getRevisionQuestionIds(
        userId: String,
        questionIds: List<String>
    ): Set<String> {
        if (questionIds.isEmpty()) return emptySet()
        val docKeys = questionIds.map { docId(userId, BookmarkType.QUESTION, it) }
        val out = mutableSetOf<String>()
        docKeys.chunked(30).forEach { chunk ->
            val snap = firestore.collection(COLLECTION)
                .whereIn("bookmarkId", chunk)
                .get()
                .await()
            snap.documents.forEach { d ->
                if (d.getBoolean("inRevisionSet") == true) {
                    d.getString("questionId")?.let { out += it }
                }
            }
        }
        return out
    }

    override suspend fun getBookmarkedItemIds(
        userId: String,
        type: BookmarkType,
        itemIds: List<String>
    ): Set<String> {
        if (itemIds.isEmpty()) return emptySet()
        val docKeys = itemIds.map { docId(userId, type, it) }
        val out = mutableSetOf<String>()
        docKeys.chunked(30).forEach { chunk ->
            val snap = firestore.collection(COLLECTION)
                .whereIn("bookmarkId", chunk)
                .get()
                .await()
            snap.documents.forEach { d ->
                d.getString("itemId")?.let { out += it }
            }
        }
        return out
    }

    override suspend fun setQuestionRevision(bookmark: Bookmark, inRevisionSet: Boolean) {
        val id = docId(bookmark.userId, BookmarkType.QUESTION, bookmark.questionId)
        val ref = firestore.collection(COLLECTION).document(id)
        if (ref.get().await().exists()) {
            ref.update("inRevisionSet", inRevisionSet).await()
        } else if (inRevisionSet) {
            add(bookmark.copy(inRevisionSet = true))
        }
    }

    override fun observeMine(userId: String, pageSize: Int): Flow<List<Bookmark>> = callbackFlow {
        var registration: ListenerRegistration? = null
        registration = firestore.collection(COLLECTION)
            .whereEqualTo("userId", userId)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(pageSize.toLong())
            .addSnapshotListener { snap, err ->
                if (err != null) { close(err); return@addSnapshotListener }
                trySend(snap?.toObjects(Bookmark::class.java).orEmpty())
            }
        awaitClose { registration?.remove() }
    }

    override suspend fun loadOlder(
        userId: String,
        beforeBookmarkId: String,
        pageSize: Int
    ): List<Bookmark> {
        // Anchor the cursor by re-fetching the boundary doc; passing a
        // DocumentSnapshot to startAfter() is cheaper than tracking timestamps
        // on the client side because Firestore's index already covers it.
        val boundary = firestore.collection(COLLECTION).document(beforeBookmarkId).get().await()
        if (!boundary.exists()) return emptyList()
        val snap = firestore.collection(COLLECTION)
            .whereEqualTo("userId", userId)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .startAfter(boundary)
            .limit(pageSize.toLong())
            .get()
            .await()
        return snap.toObjects(Bookmark::class.java)
    }

    private fun docId(userId: String, type: BookmarkType, itemId: String): String =
        when (type) {
            BookmarkType.QUESTION -> "${userId}_${itemId}"
            BookmarkType.QUIZ -> "${userId}_quiz_${itemId}"
            BookmarkType.BATCH -> "${userId}_batch_${itemId}"
        }

    private companion object {
        const val COLLECTION = "bookmarks"
    }
}
