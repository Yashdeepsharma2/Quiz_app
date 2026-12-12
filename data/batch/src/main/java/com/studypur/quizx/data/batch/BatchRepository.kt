package com.studypur.quizx.data.batch

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.studypur.quizx.creator.batch.Batch
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

/**
 * Read/write access to the `batches` collection. The offline-cache
 * read-then-fetch pattern previously baked in here moved to the
 * caller (`BatchListViewModel`) when this module became its own
 * Gradle module — `CacheManager` lives in `:app/offline/` and the
 * data module shouldn't depend on it. Callers that want the cached
 * fast-path call `CacheManager.getCachedBatches()` themselves before
 * (or alongside) `fetchBatches()`.
 */
interface BatchRepository {
    suspend fun fetchBatches(): List<Batch>
    suspend fun getBatch(batchId: String): Batch?
    suspend fun getBatchesCreatedBy(userId: String): List<Batch>
    suspend fun deleteBatch(batchId: String)
    suspend fun getBatchesByIds(batchIds: List<String>): List<Batch>
    suspend fun getTrending(limit: Long = 5): List<Batch>
    suspend fun upsertBatch(batch: Batch)
}

@Singleton
class BatchRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : BatchRepository {

    override suspend fun fetchBatches(): List<Batch> {
        val snapshot = firestore.collection(COLLECTION).get().await()
        return snapshot.toObjects(Batch::class.java)
    }

    override suspend fun getBatch(batchId: String): Batch? {
        val doc = firestore.collection(COLLECTION).document(batchId).get().await()
        return if (doc.exists()) doc.toObject(Batch::class.java) else null
    }

    override suspend fun getBatchesCreatedBy(userId: String): List<Batch> =
        firestore.collection(COLLECTION)
            .whereEqualTo("createdBy", userId)
            .get()
            .await()
            .toObjects(Batch::class.java)

    override suspend fun deleteBatch(batchId: String) {
        firestore.collection(COLLECTION).document(batchId).delete().await()
    }

    override suspend fun getBatchesByIds(batchIds: List<String>): List<Batch> {
        if (batchIds.isEmpty()) return emptyList()
        val byId = mutableMapOf<String, Batch>()
        batchIds.chunked(30).forEach { chunk ->
            val snap = firestore.collection(COLLECTION)
                .whereIn("batchId", chunk)
                .get()
                .await()
            snap.toObjects(Batch::class.java).forEach { byId[it.batchId] = it }
        }
        return batchIds.mapNotNull { byId[it] }
    }

    override suspend fun getTrending(limit: Long): List<Batch> =
        firestore.collection(COLLECTION)
            .orderBy("purchaseCount", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .limit(limit)
            .get()
            .await()
            .toObjects(Batch::class.java)

    override suspend fun upsertBatch(batch: Batch) {
        require(batch.batchId.isNotBlank()) { "batchId required" }
        // Map-based write so we can stamp `createdAt` server-side on first
        // create AND avoid clobbering it on edit. The model has
        // @ServerTimestamp on `createdAt`, but a `set(batch)` call would
        // re-stamp on every update because `batch.createdAt == null`. By
        // omitting the field on update we preserve whatever the doc already
        // has; on create the merge sees no existing doc, the field gets the
        // serverTimestamp() sentinel, and Firestore writes the server clock.
        val ref = firestore.collection(COLLECTION).document(batch.batchId)
        val payload = mutableMapOf<String, Any?>(
            "batchId" to batch.batchId,
            "title" to batch.title,
            "description" to batch.description,
            "state" to batch.state,
            "examName" to batch.examName,
            "price" to batch.price,
            "discountedPrice" to batch.discountedPrice,
            "isPaid" to batch.isPaid,
            "thumbnailUrl" to batch.thumbnailUrl,
            "createdBy" to batch.createdBy,
            "title_lowercase" to batch.title_lowercase,
            "examName_lowercase" to batch.examName_lowercase,
            "state_lowercase" to batch.state_lowercase,
            "keywords" to batch.keywords,
            "purchaseCount" to batch.purchaseCount,
            "folder" to batch.folder,
            "orderIndex" to batch.orderIndex,
            "isDemo" to batch.isDemo
        )
        firestore.runTransaction { transaction ->
            // Read and create together so a concurrent create or moderation
            // cannot cause an edit to reset the status to published.
            val write = payload.toMutableMap()
            if (!transaction.get(ref).exists()) {
                write["status"] = "published"
                write["createdAt"] = FieldValue.serverTimestamp()
            }
            transaction.set(ref, write, SetOptions.merge())
            null
        }.await()
    }

    private companion object {
        const val COLLECTION = "batches"
    }
}
