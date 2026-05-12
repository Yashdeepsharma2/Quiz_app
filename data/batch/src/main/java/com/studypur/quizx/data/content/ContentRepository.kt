package com.studypur.quizx.data.content

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.studypur.quizx.common.DbHelper
import com.studypur.quizx.creator.content.Content
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

interface ContentRepository {
    suspend fun getContent(contentId: String): Content?
    suspend fun getContentsForChapter(chapterId: String): List<Content>
    suspend fun getContentsCreatedBy(userId: String): List<Content>
    suspend fun deleteContent(contentId: String); suspend fun upsertContent(content: Content)
}

@Singleton
class ContentRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : ContentRepository {

    override suspend fun getContent(contentId: String): Content? {
        val snap = firestore.collection(DbHelper.Collection.CONTENTS).document(contentId).get().await()
        return if (snap.exists()) snap.toObject(Content::class.java) else null
    }

    override suspend fun getContentsForChapter(chapterId: String): List<Content> =
        firestore.collection(DbHelper.Collection.CONTENTS)
            .whereEqualTo("chapterId", chapterId)
            .get()
            .await()
            .toObjects(Content::class.java)

    override suspend fun getContentsCreatedBy(userId: String): List<Content> =
        firestore.collection(DbHelper.Collection.CONTENTS)
            .whereEqualTo(DbHelper.Field.CREATED_BY, userId)
            .get()
            .await()
            .toObjects(Content::class.java)

    override suspend fun deleteContent(contentId: String) {
        firestore.collection(DbHelper.Collection.CONTENTS).document(contentId).delete().await()
    }

    override suspend fun upsertContent(content: Content) {
        require(content.contentId.isNotBlank()) { "contentId required" }
        // Map-based write so `createdAt` is server-stamped on first create
        // and untouched on edit. See `BatchRepositoryImpl.upsertBatch` for
        // why a plain `.set(content)` would re-stamp the field every time.
        val ref = firestore.collection(DbHelper.Collection.CONTENTS).document(content.contentId)
        val isCreate = !ref.get().await().exists()
        val payload = mutableMapOf<String, Any?>(
            "contentId" to content.contentId,
            "chapterId" to content.chapterId,
            "type" to content.type,
            "title" to content.title,
            "description" to content.description,
            "fileUrl" to content.fileUrl,
            "videoUrl" to content.videoUrl,
            "drmLicenseUrl" to content.drmLicenseUrl,
            "textData" to content.textData,
            "isFreePreview" to content.isFreePreview,
            "createdBy" to content.createdBy
        )
        if (isCreate) {
            payload["createdAt"] = FieldValue.serverTimestamp()
        }
        ref.set(payload, SetOptions.merge()).await()
    }
}
