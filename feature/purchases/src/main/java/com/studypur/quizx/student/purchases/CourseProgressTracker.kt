package com.studypur.quizx.student.purchases

import android.content.Context
import com.studypur.quizx.data.enrollments.EnrollmentRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/**
 * Thin facade that lets per-LazyRow-item Composables fetch the
 * course-progress fraction without introducing a per-item ViewModel.
 *
 * The actual Firestore read lives in [EnrollmentRepository]; this
 * helper just resolves it through Hilt's [EntryPointAccessors] (same
 * pattern as `StartTest` / `SaveAnswer`). Inside a regular VM, prefer
 * injecting `EnrollmentRepository` directly.
 */
object CourseProgressTracker {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface CourseProgressEntryPoint {
        fun enrollmentRepository(): EnrollmentRepository
    }

    suspend fun getProgress(context: Context, userId: String, batchId: String): Float {
        if (userId.isBlank() || batchId.isBlank()) return 0f
        val repo = EntryPointAccessors
            .fromApplication(context.applicationContext, CourseProgressEntryPoint::class.java)
            .enrollmentRepository()
        return repo.getCourseProgress(userId, batchId)
    }
}
