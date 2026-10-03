package com.studypur.quizx.data.banners

import com.google.firebase.firestore.FirebaseFirestore
import com.studypur.quizx.banner.HomepageBanner
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

/**
 * CRUD for owner-managed homepage promo banners.
 *
 * Two read paths exist:
 *  - [getAll]          -> the owner Management screen (wants rows regardless
 *                         of active flag / schedule so it can show + re-order).
 *  - [getAllActive]    -> the student home + public homepage (only
 *                         `isActive == true`, pre-sorted by [sortOrder];
 *                         window ("is it live right now") filtering stays in
 *                         the caller because it needs a "now" clock).
 *
 * Banner image bytes are uploaded to Cloud Storage from the UI layer
 * (see `ManageBanners`), then the resulting download URL is stored on
 * [HomepageBanner.imageUrl] here. Writes are OWNER-only via `firestore.rules`.
 */
interface HomepageBannerRepository {
    suspend fun getAll(): List<HomepageBanner>
    suspend fun getAllActive(): List<HomepageBanner>
    suspend fun upsert(banner: HomepageBanner)
    suspend fun setActive(bannerId: String, isActive: Boolean)
    suspend fun updateSortOrder(bannerId: String, sortOrder: Int)
    /** Atomically renumber visible carousel rows after an owner reorder. */
    suspend fun updateSortOrders(sortOrders: Map<String, Int>)
    suspend fun delete(bannerId: String)
}

@Singleton
class HomepageBannerRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : HomepageBannerRepository {

    override suspend fun getAll(): List<HomepageBanner> =
        firestore.collection(COLLECTION)
            .orderBy("sortOrder")
            .get()
            .await()
            .documents
            .mapNotNull { snapshot ->
                snapshot.toObject(HomepageBanner::class.java)?.copy(bannerId = snapshot.id)
            }
            .sortedWith(BANNER_ORDER)

    override suspend fun getAllActive(): List<HomepageBanner> =
        firestore.collection(COLLECTION)
            .whereEqualTo("isActive", true)
            .orderBy("sortOrder")
            .get()
            .await()
            .documents
            .mapNotNull { snapshot ->
                snapshot.toObject(HomepageBanner::class.java)?.copy(bannerId = snapshot.id)
            }
            .sortedWith(BANNER_ORDER)

    override suspend fun upsert(banner: HomepageBanner) {
        require(banner.bannerId.isNotBlank()) { "bannerId required" }
        val now = System.currentTimeMillis()
        // Map-based write so Firestore serialises cleanly and we control
        // updatedAt (server timestamps would complicate "did I touch it?").
        val payload = mapOf(
            "bannerId" to banner.bannerId,
            "title" to banner.title,
            "subtitle" to banner.subtitle,
            "imageUrl" to banner.imageUrl,
            "linkType" to banner.linkType,
            "linkValue" to banner.linkValue,
            "isActive" to banner.isActive,
            "sortOrder" to banner.sortOrder,
            "startsAt" to banner.startsAt,
            "endsAt" to banner.endsAt,
            "createdAt" to (if (banner.createdAt > 0L) banner.createdAt else now),
            "updatedAt" to now
        )
        firestore.collection(COLLECTION).document(banner.bannerId).set(payload).await()
    }

    override suspend fun setActive(bannerId: String, isActive: Boolean) {
        firestore.collection(COLLECTION)
            .document(bannerId)
            .update("isActive", isActive, "updatedAt", System.currentTimeMillis())
            .await()
    }

    override suspend fun updateSortOrder(bannerId: String, sortOrder: Int) {
        firestore.collection(COLLECTION)
            .document(bannerId)
            .update("sortOrder", sortOrder, "updatedAt", System.currentTimeMillis())
            .await()
    }

    override suspend fun updateSortOrders(sortOrders: Map<String, Int>) {
        if (sortOrders.isEmpty()) return
        // Firestore caps a WriteBatch at 500 operations. Leave headroom so
        // future metadata writes can be added without crossing that limit.
        sortOrders.entries.toList().chunked(MAX_BATCH_OPERATIONS).forEach { chunk ->
            val now = System.currentTimeMillis()
            val batch = firestore.batch()
            chunk.forEach { (bannerId, sortOrder) ->
                require(bannerId.isNotBlank()) { "bannerId required" }
                batch.update(
                    firestore.collection(COLLECTION).document(bannerId),
                    mapOf("sortOrder" to sortOrder, "updatedAt" to now)
                )
            }
            batch.commit().await()
        }
    }

    override suspend fun delete(bannerId: String) {
        firestore.collection(COLLECTION).document(bannerId).delete().await()
    }

    private companion object {
        const val COLLECTION = "homepage_banners"
        const val MAX_BATCH_OPERATIONS = 450
        val BANNER_ORDER = compareBy<HomepageBanner> { it.sortOrder }
            .thenBy { it.createdAt }
            .thenBy { it.bannerId }
    }
}
