package com.studypur.quizx.data.series

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.studypur.quizx.common.DbHelper
import com.studypur.quizx.creator.series.SeriesModel
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

interface SeriesRepository {
    suspend fun getSeriesCreatedBy(userId: String): List<SeriesModel>
    suspend fun upsertSeries(series: SeriesModel)
    suspend fun deleteSeries(seriesId: String)

    /** Atomically appends [testId] to the series' `testIds` array. */
    suspend fun addTestToSeries(seriesId: String, testId: String)
}

@Singleton
class SeriesRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : SeriesRepository {

    override suspend fun getSeriesCreatedBy(userId: String): List<SeriesModel> =
        firestore.collection(DbHelper.Collection.SERIES)
            .whereEqualTo(DbHelper.Field.CREATED_BY, userId)
            .get()
            .await()
            .toObjects(SeriesModel::class.java)

    override suspend fun upsertSeries(series: SeriesModel) {
        require(series.seriesId.isNotBlank()) { "seriesId required" }

        val ref = firestore.collection(DbHelper.Collection.SERIES).document(series.seriesId)
        val isCreate = !ref.get().await().exists()
        val payload = mutableMapOf<String, Any?>(
            "seriesId" to series.seriesId,
            "title" to series.title,
            "description" to series.description,
            "testIds" to series.testIds,
            "createdBy" to series.createdBy,
            "price" to series.price,
            "discountedPrice" to series.discountedPrice,
            "isPaid" to series.isPaid,
            "title_lowercase" to series.title_lowercase,
            "keywords" to series.keywords
        )
        if (isCreate) {
            payload["createdAt"] = FieldValue.serverTimestamp()
        }
        ref.set(payload, SetOptions.merge()).await()
    }

    override suspend fun deleteSeries(seriesId: String) {
        firestore.collection(DbHelper.Collection.SERIES).document(seriesId).delete().await()
    }

    override suspend fun addTestToSeries(seriesId: String, testId: String) {
        firestore.collection(DbHelper.Collection.SERIES).document(seriesId)
            .update("testIds", FieldValue.arrayUnion(testId))
            .await()
    }
}
