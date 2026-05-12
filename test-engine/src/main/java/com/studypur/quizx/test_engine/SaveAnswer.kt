package com.studypur.quizx.test_engine

import android.content.Context
import com.studypur.quizx.common.AppScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.common.NetworkUtils
import com.studypur.quizx.data.test.TestAttemptRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object SaveAnswer {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface SaveAnswerEntryPoint {
        fun testAttemptRepository(): TestAttemptRepository
    }

    fun save(
        context: Context,
        attemptId: String,
        questionId: String,
        selectedOption: String, // A, B, C, or D
        onSuccess: () -> Unit = {},
        onFailure: (Exception) -> Unit = {}
    ) {
        // Offline: in-memory state is the source of truth; SubmitTest flushes
        // everything to Firestore when the test ends, so we no-op here.
        if (!NetworkUtils.isNetworkAvailable(context)) {
            onSuccess()
            return
        }

        val repo = EntryPointAccessors
            .fromApplication(context.applicationContext, SaveAnswerEntryPoint::class.java)
            .testAttemptRepository()

        AppScope.launch(Dispatchers.IO) {
            try {
                repo.saveAnswer(attemptId, questionId, selectedOption)
                withContext(Dispatchers.Main) { onSuccess() }
            } catch (e: Exception) {
                Logger.e("SaveAnswer", "save answer failed", e)
                withContext(Dispatchers.Main) { onFailure(e) }
            }
        }
    }
}
