package com.studypur.quizx.auth.session

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.studypur.quizx.common.AppScope
import com.studypur.quizx.common.SecurePrefs
import kotlinx.coroutines.launch

object Logout {

    /** Always finish local teardown, even when offline or the calling screen disappears. */
    suspend fun execute(context: Context) = kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
        SessionManager.invalidate()
        val prefs = SecurePrefs.get(context)
        val appContext = context.applicationContext
        val userId = GetSession.getUserId(context)
        if (userId != null) runCatching {
            kotlinx.coroutines.withTimeoutOrNull(2500) { SessionManager.removeSession(appContext, userId) }
        }
        prefs.edit().clear().apply()
        FirebaseAuth.getInstance().signOut()
        runCatching { com.studypur.quizx.widget.WidgetStateCache.write(appContext, 0, 0) }

        com.studypur.quizx.common.Logger.setUserId(null)
        com.studypur.quizx.common.Analytics.setUserId(null)
    }

    /**
     * Fire-and-forget legacy entry point. Callers that can't easily
     * become suspending (Java code, broadcast receivers, Activity
     * onCreate before setContent) can keep using this — but they
     * must NOT navigate to the login screen until the returned Job
     * completes, otherwise the same race that motivated the
     * suspending variant comes back.
     */
    fun executeAsync(context: Context) {
        AppScope.launch { execute(context) }
    }
}
