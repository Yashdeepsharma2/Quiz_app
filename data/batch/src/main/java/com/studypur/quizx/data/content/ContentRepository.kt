package com.studypur.quizx.data.content

import com.studypur.quizx.creator.content.DrivePdf
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.studypur.quizx.common.DbHelper
import com.studypur.quizx.creator.content.Content
import com.studypur.quizx.creator.content.ContentType
import com.studypur.quizx.creator.content.YouTubeLive
import com.google.firebase.firestore.Source
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

interface ContentRepository {
    suspend fun getContent(contentId: String): Content?
    suspend fun getContentsForChapter(chapterId: String): List<Content>
    suspend fun getContentsCreatedBy(userId: String): List<Content>
    suspend fun deleteContent(contentId: String)
    suspend fun upsertContent(content: Content)
}

@Singleton
class ContentRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : ContentRepository {

    override suspend fun getContent(contentId: String): Content? {
        val snap = firestore.collection(DbHelper.Collection.CONTENTS).document(contentId).get().await()
        val content = snap.toObject(Content::class.java) ?: return null
        if (content.contentType != ContentType.LIVE || content.videoUrl != YouTubeLive.MARKER) return content
        // Recheck access online, even when a previous account watched this class.
        val stream = firestore.collection("youtubeStreams").document(contentId).get(Source.SERVER).await()
        val id = requireNotNull(stream.getString("videoId"))
        return content.copy(videoUrl = YouTubeLive.watchUrl(id))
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
        val ref = firestore.collection(DbHelper.Collection.CONTENTS).document(contentId)
        val batch = firestore.batch()
        val previous = ref.get(Source.SERVER).await()
        if (previous.getString("fileUrl") == DrivePdf.MARKER) {
            batch.delete(firestore.collection("drivePdfs").document(contentId))
        }
        if (previous.getString("videoUrl") == YouTubeLive.MARKER) {
            batch.delete(firestore.collection("youtubeStreams").document(contentId))
        }
        batch.delete(ref).commit().await()
    }

    override suspend fun upsertContent(content: Content) {
        require(content.contentId.isNotBlank()) { "contentId required" }
        // Map-based write so `createdAt` is server-stamped on first create
        // and untouched on edit. See `BatchRepositoryImpl.upsertBatch` for
        // why a plain `.set(content)` would re-stamp the field every time.
        val ref = firestore.collection(DbHelper.Collection.CONTENTS).document(content.contentId)
        val previous = ref.get(Source.SERVER).await()
        val isCreate = !previous.exists()
        val driveUrl = if (content.contentType == ContentType.PDF) DrivePdf.downloadUrl(content.fileUrl) else null
        val youtubeId = if (content.contentType == ContentType.LIVE) YouTubeLive.videoId(content.videoUrl) else null
        val payload = mutableMapOf<String, Any?>(
            "contentId" to content.contentId,
            "chapterId" to content.chapterId,
            "type" to content.type,
            "title" to content.title,
            "thumbnailUrl" to content.thumbnailUrl,
            "title_lowercase" to content.title.trim().lowercase(),
            "description" to content.description,
            "fileUrl" to if (driveUrl != null) DrivePdf.MARKER else content.fileUrl,
            "videoUrl" to if (youtubeId != null) YouTubeLive.MARKER else content.videoUrl,
            "drmLicenseUrl" to content.drmLicenseUrl,
            "textData" to content.textData,
            "isFreePreview" to content.isFreePreview,
            "createdBy" to content.createdBy
        )
        if (isCreate) {
            payload["createdAt"] = FieldValue.serverTimestamp()
        }
        val batch = firestore.batch().set(ref, payload, SetOptions.merge())
        val pdf = firestore.collection("drivePdfs").document(content.contentId)
        if (driveUrl != null) {
            batch.set(pdf, mapOf("url" to driveUrl))
        } else if (previous.getString("fileUrl") == DrivePdf.MARKER && content.fileUrl != DrivePdf.MARKER) {
            batch.delete(pdf)
        }
        val stream = firestore.collection("youtubeStreams").document(content.contentId)
        if (youtubeId != null) {
            batch.set(stream, mapOf("videoId" to youtubeId))
        } else if (previous.getString("videoUrl") == YouTubeLive.MARKER && content.videoUrl != YouTubeLive.MARKER) {
            batch.delete(stream)
        }
        batch.commit().await()
    }
}
