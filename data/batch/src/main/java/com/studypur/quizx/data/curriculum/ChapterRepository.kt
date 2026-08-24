package com.studypur.quizx.data.curriculum

import com.google.firebase.firestore.FirebaseFirestore
import com.studypur.quizx.common.DbHelper
import com.studypur.quizx.creator.batch.Chapter
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

interface ChapterRepository {
    suspend fun getChaptersForSubject(subjectId: String): List<Chapter>
    suspend fun addChapter(chapter: Chapter)
    suspend fun updateChapterOrder(chapters: List<Chapter>)
}

@Singleton
class ChapterRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : ChapterRepository {

    override suspend fun getChaptersForSubject(subjectId: String): List<Chapter> =
        firestore.collection(DbHelper.Collection.CHAPTERS)
            .whereEqualTo("subjectId", subjectId)
            .get()
            .await()
            .toObjects(Chapter::class.java)

    override suspend fun addChapter(chapter: Chapter) {
        firestore.collection(DbHelper.Collection.CHAPTERS)
            .document(chapter.chapterId)
            .set(chapter)
            .await()
    }

    override suspend fun updateChapterOrder(chapters: List<Chapter>) {
        if (chapters.isEmpty()) return
        val batch = firestore.batch()
        chapters.forEach { chapter ->
            val ref = firestore.collection(DbHelper.Collection.CHAPTERS).document(chapter.chapterId)
            batch.update(ref, "orderIndex", chapter.orderIndex)
        }
        batch.commit().await()
    }
}
