package com.studypur.quizx.auth.session

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.studypur.quizx.common.SecurePrefs

object GetSession {
    private const val KEY_IS_LOGGED_IN = "is_logged_in"
    private const val KEY_USER_ID = "user_id"
    private const val KEY_SESSION_EXPIRES_AT = "session_expires_at"

    fun isLoggedIn(context: Context): Boolean {
        val prefs = SecurePrefs.get(context)
        if (!prefs.getBoolean(KEY_IS_LOGGED_IN, false)) return false
        val userId = prefs.getString(KEY_USER_ID, null) ?: return false
        val expiresAt = prefs.getLong(KEY_SESSION_EXPIRES_AT, Long.MAX_VALUE)
        if (expiresAt <= System.currentTimeMillis()) return false
        return SaveSession.checked?.first == userId && FirebaseAuth.getInstance().currentUser?.uid == userId
    }

    fun getUserId(context: Context): String? =
        SecurePrefs.get(context).getString(KEY_USER_ID, null)

    fun getUserRole(context: Context): UserRole =
        SaveSession.checked?.takeIf { it.first == getUserId(context) }?.second ?: UserRole.STUDENT
}
