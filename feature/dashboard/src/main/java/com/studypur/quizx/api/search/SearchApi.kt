package com.studypur.quizx.api.search

import com.studypur.quizx.common.Logger
import com.studypur.quizx.creator.batch.Batch
import com.studypur.quizx.creator.content.Content
import com.studypur.quizx.creator.quiz.TestModel
import com.studypur.quizx.api.user.User
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await

object SearchApi {
    private val db = FirebaseFirestore.getInstance()

    suspend fun searchBatches(
        queryText: String,
        stateFilter: String?,
        examFilter: String?,
        isPaidFilter: Boolean?,
        sortBy: String, // "latest", "popular", "price_asc", "price_desc"
        limit: Long = 10,
        lastVisible: DocumentSnapshot? = null
    ): Pair<List<Batch>, DocumentSnapshot?> {
        var query: Query = db.collection("batches")

        if (stateFilter != null && stateFilter.isNotBlank()) {
            query = query.whereEqualTo("state", stateFilter)
        }
        if (examFilter != null && examFilter.isNotBlank()) {
            query = query.whereEqualTo("examName", examFilter)
        }
        if (isPaidFilter != null) {
            query = query.whereEqualTo("isPaid", isPaidFilter)
        }

        if (queryText.isNotBlank()) {
            val tokens = queryText.lowercase().split(Regex("\\W+"))
                .filter { it.isNotBlank() }
                .take(10) // array-contains-any limits to 10 elements
            if (tokens.isNotEmpty()) {
                query = query.whereArrayContainsAny("keywords", tokens)
            }
        }

        query = when (sortBy) {
            "popular" -> query.orderBy("purchaseCount", Query.Direction.DESCENDING)
            "price_asc" -> query.orderBy("price", Query.Direction.ASCENDING)
            "price_desc" -> query.orderBy("price", Query.Direction.DESCENDING)
            else -> query.orderBy("createdAt", Query.Direction.DESCENDING) // latest
        }

        query = query.limit(limit)
        if (lastVisible != null) {
            query = query.startAfter(lastVisible)
        }

        return try {
            val snapshot = query.get().await()
            val batches = snapshot.toObjects(Batch::class.java)
            val nextVisible = if (snapshot.documents.isNotEmpty()) snapshot.documents.last() else null
            Pair(batches, nextVisible)
        } catch (e: Exception) {
            Logger.e("SearchApi", "searchBatches failed", e)
            Pair(emptyList(), null)
        }
    }

    /**
     * Returns short title strings that begin with [prefix], drawn from
     * batches and tests in popularity order. Used by [SearchScreen]
     * to render an inline suggestion list as the user types.
     *
     * Implementation: Firestore prefix search via `orderBy(title) +
     * startAt(prefix) + endAt(prefix + "\uf8ff")` — the standard
     * pattern, no extra index needed beyond the existing single-field
     * index on `title`. Case-insensitive isn't supported natively, so
     * we lowercase the prefix and rely on the new `title_lowercase`
     * field that creators stamp at write time. Falls back gracefully
     * if `title_lowercase` is missing on legacy docs (those won't
     * appear in suggestions until they're re-saved by their creator).
     *
     * Returns at most [limit] suggestions, deduplicated.
     */
    suspend fun getSuggestions(prefix: String, limit: Long = 6): List<SearchSuggestion> {
        val cleaned = prefix.trim().lowercase()
        if (cleaned.isBlank() || cleaned.length < 2) return emptyList()

        val end = cleaned + "\uf8ff"
        return try {
            // Trace lets us watch suggestion-query latency separately
            // from the heavier full-search query. Attribute records
            // prefix-length so we can spot performance differences
            // between 2-char prefixes (broader scan) and longer ones.
            com.studypur.quizx.common.PerfTracer.time(
                name = com.studypur.quizx.common.PerfTracer.Names.SEARCH_SUGGESTIONS,
                attributes = mapOf("prefix_len" to cleaned.length.toString())
            ) {
                runSuggestionQueries(cleaned, end, limit)
            }
        } catch (e: Exception) {
            Logger.e("SearchApi", "getSuggestions failed", e)
            emptyList()
        }
    }

    private suspend fun runSuggestionQueries(
        cleaned: String,
        end: String,
        limit: Long
    ): List<SearchSuggestion> {
        val batchesAsync = db.collection("batches")
            .orderBy("title_lowercase")
            .startAt(cleaned)
            .endAt(end)
            .limit(limit)
            .get()
            .await()
        val testsAsync = db.collection("tests")
            .orderBy("title_lowercase")
            .startAt(cleaned)
            .endAt(end)
            .limit(limit)
            .get()
            .await()
        val creatorsAsync = db.collection("users")
            .whereIn("role", listOf("CREATOR", "OWNER"))
            .limit(20)
            .get()
            .await()
        val contentsAsync = db.collection("contents")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(20)
            .get()
            .await()

        val out = mutableListOf<SearchSuggestion>()
        val seen = mutableSetOf<String>()
        batchesAsync.toObjects(Batch::class.java).forEach { b ->
            val key = "BATCH_${b.batchId}"
            if (seen.add(key)) {
                out += SearchSuggestion(
                    id = b.batchId,
                    title = b.title,
                    kind = SearchSuggestionKind.BATCH
                )
            }
        }
        testsAsync.toObjects(TestModel::class.java).forEach { t ->
            val key = "TEST_${t.testId}"
            if (seen.add(key)) {
                out += SearchSuggestion(
                    id = t.testId,
                    title = t.title,
                    kind = SearchSuggestionKind.TEST
                )
            }
        }
        contentsAsync.toObjects(Content::class.java)
            .filter { it.title.lowercase().startsWith(cleaned) }
            .forEach { content ->
                val key = "CONTENT_${content.contentId}"
                if (seen.add(key)) {
                    out += SearchSuggestion(
                        id = content.contentId,
                        title = content.title,
                        kind = SearchSuggestionKind.CONTENT
                    )
                }
            }
        creatorsAsync.toObjects(User::class.java)
            .filter { creator ->
                val label = creator.displayName.ifBlank { creator.userId }
                label.lowercase().startsWith(cleaned)
            }
            .forEach { creator ->
                val key = "CREATOR_${creator.userId}"
                if (seen.add(key)) {
                    out += SearchSuggestion(
                        id = creator.userId,
                        title = creator.displayName.ifBlank { creator.userId },
                        kind = SearchSuggestionKind.CREATOR
                    )
                }
            }
        // Stable order: batches first, then tests; client renders
        // in this order which mirrors how the full result list
        // groups them.
        return out.take(limit.toInt())
    }

    suspend fun searchTests(
        queryText: String,
        stateFilter: String?,
        examFilter: String?,
        isPaidFilter: Boolean?,
        sortBy: String,
        limit: Long = 10,
        lastVisible: DocumentSnapshot? = null
    ): Pair<List<TestModel>, DocumentSnapshot?> {
        var query: Query = db.collection("tests")

        if (stateFilter != null && stateFilter.isNotBlank()) {
            query = query.whereEqualTo("state", stateFilter)
        }
        if (examFilter != null && examFilter.isNotBlank()) {
            query = query.whereEqualTo("examName", examFilter)
        }
        if (isPaidFilter != null) {
            query = query.whereEqualTo("isPaid", isPaidFilter)
        }

        if (queryText.isNotBlank()) {
            val tokens = queryText.lowercase().split(Regex("\\W+"))
                .filter { it.isNotBlank() }
                .take(10)
            if (tokens.isNotEmpty()) {
                query = query.whereArrayContainsAny("keywords", tokens)
            }
        }

        query = when (sortBy) {
            "popular" -> query.orderBy("attemptCount", Query.Direction.DESCENDING)
            else -> query.orderBy("createdAt", Query.Direction.DESCENDING) // latest
        }

        query = query.limit(limit)
        if (lastVisible != null) {
            query = query.startAfter(lastVisible)
        }

        return try {
            val snapshot = query.get().await()
            val tests = snapshot.toObjects(TestModel::class.java)
            val nextVisible = if (snapshot.documents.isNotEmpty()) snapshot.documents.last() else null
            Pair(tests, nextVisible)
        } catch (e: Exception) {
            Logger.e("SearchApi", "searchTests failed", e)
            Pair(emptyList(), null)
        }
    }

    suspend fun searchCreators(queryText: String, limit: Long = 20): List<User> {
        val cleaned = queryText.trim().lowercase()
        return try {
            val snapshot = db.collection("users")
                .whereIn("role", listOf("CREATOR", "OWNER"))
                .limit(limit)
                .get()
                .await()
            val creators = snapshot.toObjects(User::class.java)
            if (cleaned.isBlank()) {
                creators
            } else {
                creators.filter { user ->
                    user.userId.contains(cleaned, ignoreCase = true) ||
                        user.displayName.contains(cleaned, ignoreCase = true) ||
                        user.email.contains(cleaned, ignoreCase = true)
                }
            }
        } catch (e: Exception) {
            Logger.e("SearchApi", "searchCreators failed", e)
            emptyList()
        }
    }

    suspend fun searchContents(queryText: String, limit: Long = 20): List<Content> {
        val cleaned = queryText.trim().lowercase()
        if (cleaned.isBlank()) return emptyList()
        return try {
            db.collection("contents")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(limit)
                .get()
                .await()
                .toObjects(Content::class.java)
                .filter { content ->
                    content.title.contains(cleaned, ignoreCase = true) ||
                        content.description.contains(cleaned, ignoreCase = true) ||
                        content.type.contains(cleaned, ignoreCase = true)
                }
        } catch (e: Exception) {
            Logger.e("SearchApi", "searchContents failed", e)
            emptyList()
        }
    }

    suspend fun isFollowingCreator(userId: String, creatorId: String): Boolean {
        if (userId.isBlank() || creatorId.isBlank() || userId == creatorId) return false
        return try {
            db.collection(CREATOR_FOLLOWS)
                .document(followId(userId, creatorId))
                .get()
                .await()
                .exists()
        } catch (e: Exception) {
            Logger.e("SearchApi", "isFollowingCreator failed", e)
            false
        }
    }

    suspend fun getFollowersCount(creatorId: String): Int {
        if (creatorId.isBlank()) return 0
        return try {
            val snapshot = db.collection(CREATOR_FOLLOWS)
                .whereEqualTo("creatorId", creatorId)
                .count()
                .get(com.google.firebase.firestore.AggregateSource.SERVER)
                .await()
            snapshot.count.toInt()
        } catch (e: Exception) {
            Logger.e("SearchApi", "getFollowersCount failed", e)
            0
        }
    }

    suspend fun getFollowingCount(userId: String): Int {
        if (userId.isBlank()) return 0
        return try {
            val snapshot = db.collection(CREATOR_FOLLOWS)
                .whereEqualTo("userId", userId)
                .count()
                .get(com.google.firebase.firestore.AggregateSource.SERVER)
                .await()
            snapshot.count.toInt()
        } catch (e: Exception) {
            Logger.e("SearchApi", "getFollowingCount failed", e)
            0
        }
    }

    suspend fun setCreatorFollow(userId: String, creatorId: String, follow: Boolean): Boolean {
        if (userId.isBlank() || creatorId.isBlank() || userId == creatorId) return false
        return try {
            val ref = db.collection(CREATOR_FOLLOWS).document(followId(userId, creatorId))
            if (follow) {
                ref.set(
                    mapOf(
                        "followId" to ref.id,
                        "userId" to userId,
                        "creatorId" to creatorId,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.delete().await()
            }
            true
        } catch (e: Exception) {
            Logger.e("SearchApi", "setCreatorFollow failed", e)
            false
        }
    }

    private fun followId(userId: String, creatorId: String): String =
        "${userId}_${creatorId}"

    private const val CREATOR_FOLLOWS = "creatorFollows"
}
