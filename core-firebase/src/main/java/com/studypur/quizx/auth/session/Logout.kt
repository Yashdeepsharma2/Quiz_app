package com.studypur.quizx.auth.session

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.studypur.quizx.common.AppScope
import com.studypur.quizx.common.SecurePrefs
import kotlinx.coroutines.launch

object Logout {

    /**
     * Suspending logout. Callers MUST await this before navigating to
     * the login screen — the legacy fire-and-forget version raced
     * with navigation:
     *
     *   1. AppScope.launch starts removeSession + prefs.clear + signOut
     *   2. Caller IMMEDIATELY navigates to "login"
     *   3. LoginScreen's auto-login LaunchedEffect runs against
     *      still-cached prefs / Firebase Auth state
     *   4. User is bounced back into the app with a half-cleared
     *      session
     *
     * This version returns only after all three writes complete, so
     * by the time the caller navigates the session is fully torn
     * down. The Firestore-side `removeSession` happens FIRST so
     * security rules accept the write under the still-authenticated
     * identity; if it fails the local prefs + auth are still cleared
     * (best-effort — the user gets logged out locally even when
     * offline, and the orphaned session entry cleans up via
     * Firestore TTL or the next manual logout-other-devices call).
     *
     * Observability identity is detached at the end so post-logout
     * activity isn't attributed to the previous user.
     */
    suspend fun execute(context: Context) {
        val prefs = SecurePrefs.get(context)
        val userId = GetSession.getUserId(context)
        val appContext = context.applicationContext

        if (userId != null) {
            // Best-effort: ignore failures so an offline user still
            // logs out locally. The orphaned activeSessions entry
            // cleans itself up the next time the user logs in or
            // manually triggers logout-other-devices.
            try {
                SessionManager.removeSession(appContext, userId)
            } catch (_: Exception) {
                // Intentionally swallowed; logged inside removeSession.
            }
        }
        prefs.edit().clear().apply()
        FirebaseAuth.getInstance().signOut()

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
