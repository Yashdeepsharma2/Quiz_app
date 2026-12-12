package com.studypur.quizx.auth.session

import android.content.Context
import com.studypur.quizx.common.SecurePrefs
import java.util.UUID

/** Local routing hints only. No Firebase credentials and no server profile writes. */
internal object SaveSession {
    @Volatile var checked: Pair<String, UserRole>? = null

    fun prepare(context: Context, remember: Boolean) {
        checked = null
        SecurePrefs.get(context).edit()
            .remove("user_id").remove("user_role").putBoolean("is_logged_in", false)
            .putString("session_id", UUID.randomUUID().toString())
            .putBoolean("pending_login", true).putBoolean("remember_me", remember)
            .putLong("session_expires_at", if (remember) Long.MAX_VALUE else System.currentTimeMillis() + 43_200_000L)
            .apply()
    }

    fun verified(context: Context, uid: String, role: UserRole) {
        SecurePrefs.get(context).edit().putString("user_id", uid).putString("user_role", role.name)
            .putBoolean("is_logged_in", true).remove("pending_login").apply()
        checked = uid to role
    }
}
