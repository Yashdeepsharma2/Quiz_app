package com.studypur.quizx.data.curriculum

import com.google.firebase.firestore.FirebaseFirestore
import com.studypur.quizx.common.DbHelper
import com.studypur.quizx.creator.batch.Subject
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

interface SubjectRepository {
    suspend fun getSubjectsForBatch(batchId: String): List<Subject>
    suspend fun addSubject(subject: Subject)
}

@Singleton
class SubjectRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : SubjectRepository {

    override suspend fun getSubjectsForBatch(batchId: String): List<Subject> =
        firestore.collection(DbHelper.Collection.SUBJECTS)
            .whereEqualTo(DbHelper.Field.BATCH_ID, batchId)
            .get()
            .await()
            .toObjects(Subject::class.java)

    override suspend fun addSubject(subject: Subject) {
        firestore.collection(DbHelper.Collection.SUBJECTS)
            .document(subject.subjectId)
            .set(subject)
            .await()
    }
}
