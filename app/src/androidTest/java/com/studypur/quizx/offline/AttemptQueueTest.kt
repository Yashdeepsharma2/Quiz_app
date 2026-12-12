package com.studypur.quizx.offline

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.studypur.quizx.offline.db.AppDatabase
import com.studypur.quizx.test_engine.TestAttempt
import com.studypur.quizx.test_engine.toAttempt
import com.studypur.quizx.test_engine.toRow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AttemptQueueTest {
    @Test fun draftsSurviveReopenAndLateSavesCannotOverwriteSubmissions() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "queue-test.db"
        context.deleteDatabase(name)
        fun open() = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        val draft = TestAttempt(
            userId = "alice", testId = "math", attemptId = "a1", answers = mapOf("q1" to "B"),
            markedForReview = listOf("q1"), status = "PAUSED", pausedAt = 3000, totalPausedMs = 1000,
            questionTimeMs = mapOf("q1" to 2000L), currentIndex = 1
        )
        val first = open()
        try {
            first.appDao().saveDraft(draft.toRow())
        } finally {
            first.close()
        }
        val reopened = open()
        try {
            val dao = reopened.appDao()
            assertEquals(draft, dao.getLocalInProgressAttempt("alice", "math")?.toAttempt())
            assertTrue(dao.getUnsyncedAttempts("alice").isEmpty())
            dao.insertTestAttempt(draft.copy(status = "SUBMITTED", submittedAt = 5000).toRow())
            dao.saveDraft(draft.copy(lastSavedAt = Long.MAX_VALUE).toRow())
            assertTrue(dao.getUnsyncedAttempts("bob").isEmpty())
            assertEquals("a1", dao.getUnsyncedAttempts("alice").single().attemptId)
            dao.markAttemptSynced("a1")
            assertTrue(dao.getUnsyncedAttempts("alice").isEmpty())
        } finally {
            reopened.close()
            context.deleteDatabase(name)
        }
    }
}
