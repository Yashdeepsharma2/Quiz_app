package com.studypur.quizx.auth.session

import android.content.Context
import com.studypur.quizx.common.AppScope
import com.studypur.quizx.common.SecurePrefs
import kotlinx.coroutines.launch

object SaveSession {
    private const val KEY_USER_ID = "user_id"
    private const val KEY_IS_LOGGED_IN = "is_logged_in"
    private const val KEY_USER_ROLE = "user_role"
    private const val KEY_REMEMBER_ME = "remember_me"
    private const val KEY_SESSION_EXPIRES_AT = "session_expires_at"
    private const val SESSION_ONLY_MILLIS = 12L * 60L * 60L * 1000L

    fun execute(
        context: Context,
        userId: String,
        role: UserRole = UserRole.STUDENT,
        rememberMe: Boolean? = null
    ) {
        val prefs = SecurePrefs.get(context)
        val resolvedRememberMe = rememberMe
            ?: prefs.getBoolean(KEY_REMEMBER_ME, true)
        val expiresAt = if (resolvedRememberMe) {
            Long.MAX_VALUE
        } else {
            System.currentTimeMillis() + SESSION_ONLY_MILLIS
        }
        prefs.edit().apply {
            putString(KEY_USER_ID, userId)
            putBoolean(KEY_IS_LOGGED_IN, true)
            putString(KEY_USER_ROLE, role.name)
            putBoolean(KEY_REMEMBER_ME, resolvedRememberMe)
            putLong(KEY_SESSION_EXPIRES_AT, expiresAt)
            apply()
        }

        // Stamp identity onto observability immediately so events that fire
        // right after login (e.g. login_success, screen_view) are attributed
        // to the right user.
        com.studypur.quizx.common.Logger.setUserId(userId)
        com.studypur.quizx.common.Logger.setKey("role", role.name)
        com.studypur.quizx.common.Analytics.setUserId(userId)
        com.studypur.quizx.common.Analytics.setUserProperty("role", role.name)

        val appContext = context.applicationContext
        AppScope.launch { SessionManager.registerSession(appContext, userId) }
    }

    /** Convenience overload for callers that have the role as a raw string. */
    fun execute(context: Context, userId: String, role: String, rememberMe: Boolean? = null) =
        execute(context, userId, UserRole.parse(role), rememberMe)
}
