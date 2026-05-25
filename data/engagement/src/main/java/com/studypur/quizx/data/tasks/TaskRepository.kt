package com.studypur.quizx.data.tasks

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.studypur.quizx.student.tasks.Task
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

interface TaskRepository {
    suspend fun getTasks(userId: String): List<Task>
    suspend fun upsert(task: Task)
    suspend fun delete(taskId: String)
}

@Singleton
class TaskRepositoryImpl @Inject constructor() : TaskRepository {
    private val db = FirebaseFirestore.getInstance()

    override suspend fun getTasks(userId: String): List<Task> {
        if (userId.isBlank()) return emptyList()
        val snapshot = db.collection("tasks")
            .whereEqualTo("userId", userId)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .get()
            .await()
        return snapshot.toObjects(Task::class.java)
    }

    override suspend fun upsert(task: Task) {
        if (task.userId.isBlank()) return
        if (task.taskId.isNotBlank()) {
            db.collection("tasks").document(task.taskId)
                .update(
                    "title", task.title,
                    "description", task.description,
                    "isCompleted", task.isCompleted,
                    "dueDate", task.dueDate,
                    "updatedAt", com.google.firebase.firestore.FieldValue.serverTimestamp()
                ).await()
        } else {
            val docRef = db.collection("tasks").document()
            val finalTask = task.copy(taskId = docRef.id)
            docRef.set(finalTask).await()
        }
    }

    override suspend fun delete(taskId: String) {
        if (taskId.isBlank()) return
        db.collection("tasks").document(taskId).delete().await()
    }
}
