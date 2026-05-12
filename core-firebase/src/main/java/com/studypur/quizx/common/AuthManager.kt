package com.studypur.quizx.common

import android.content.Context
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.auth.session.Logout
import com.studypur.quizx.auth.session.SaveSession
import com.studypur.quizx.auth.session.UserRole

/**
 * Convenience facade that bundles the auth + session helpers under a single
 * import. Useful when a feature needs to read identity, sign in, or sign out
 * without pulling in three separate objects.
 *
 * The underlying `GetSession` / `SaveSession` / `Logout` objects remain the
 * canonical source of truth — this facade just delegates.
 */
object AuthManager {

    fun isLoggedIn(context: Context): Boolean = GetSession.isLoggedIn(context)

    fun userId(context: Context): String? = GetSession.getUserId(context)

    fun role(context: Context): UserRole = GetSession.getUserRole(context)

    fun isOwner(context: Context): Boolean = role(context).isOwner

    fun isCreatorOrAbove(context: Context): Boolean = role(context).isCreatorOrAbove

    /** Persist the session locally and register it with the backend. */
    fun saveSession(context: Context, userId: String, role: UserRole = UserRole.STUDENT) {
        SaveSession.execute(context, userId, role)
    }

    /**
     * Sign out: clear local prefs, sign Firebase out, drop server
     * session. Suspending — callers MUST await before navigating to
     * the login screen so [Logout.execute]'s teardown can't race
     * against the login screen's auto-login effect. See
     * [Logout.execute] for the race details.
     */
    suspend fun logout(context: Context) {
        Logout.execute(context)
    }

    /**
     * Fire-and-forget logout for non-suspending callers (Java code,
     * receivers, etc). Returns immediately; do NOT navigate to the
     * login screen until you have other reason to believe the
     * teardown completed.
     */
    fun logoutAsync(context: Context) {
        Logout.executeAsync(context)
    }
}
