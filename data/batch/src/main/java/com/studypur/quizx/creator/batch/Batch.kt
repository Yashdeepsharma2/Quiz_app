package com.studypur.quizx.creator.batch

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

/**
 * `createdAt` uses [ServerTimestamp]: writes pass `null` and Firestore
 * stamps the server clock. The previous client-side
 * `System.currentTimeMillis()` default let creators backdate batches by
 * tweaking the local clock. `BatchRepositoryImpl.upsertBatch` preserves
 * the existing value on edits and only nulls it on first write.
 */
data class Batch(
    val batchId: String = "",
    val title: String = "",
    val description: String = "",
    val state: String = "",
    val examName: String = "",
    val price: Double = 0.0,
    val discountedPrice: Double = 0.0,
    val isPaid: Boolean = false,
    val thumbnailUrl: String = "",
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Date? = null,
    val title_lowercase: String = "",
    val examName_lowercase: String = "",
    val state_lowercase: String = "",
    val keywords: List<String> = emptyList(),
    val purchaseCount: Int = 0,
    val folder: String = "",
    val orderIndex: Int = 0,
    val isDemo: Boolean = false
)
