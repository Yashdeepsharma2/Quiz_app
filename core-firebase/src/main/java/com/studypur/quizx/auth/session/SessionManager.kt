package com.studypur.quizx.auth.session

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.common.SecurePrefs
import kotlinx.coroutines.tasks.await

object SessionManager {
    class Expired : Exception()
    fun invalidate() { SaveSession.checked = null }
    fun prepare(context: Context, remember: Boolean) = SaveSession.prepare(context, remember)

    suspend fun verify(context: Context, uid: String): UserRole {
        invalidate()
        val prefs = SecurePrefs.get(context)
        val id = prefs.getString("session_id", null) ?: throw Expired()
        val pending = prefs.getBoolean("pending_login", false)
        if (!pending && (!prefs.getBoolean("is_logged_in", false) || prefs.getString("user_id", null) != uid)) throw Expired()
        fun checkIdentity() {
            if (FirebaseAuth.getInstance().currentUser?.uid != uid || prefs.getString("session_id", null) != id ||
                prefs.getLong("session_expires_at", 0L) <= System.currentTimeMillis()) throw Expired()
        }
        val functions = FirebaseFunctions.getInstance()
        val request = mapOf("sessionId" to id)
        checkIdentity()
        if (pending) {
            // Keep the same id through lost responses/process death. Never register again on restore.
            functions.getHttpsCallable("bootstrapUser").call().await()
            checkIdentity()
            functions.getHttpsCallable("registerSession").call(request).await()
            checkIdentity()
        }
        val role = checkMembership(id)
        checkIdentity()
        SaveSession.verified(context, uid, role)
        return role
    }

    suspend fun checkMembership(id: String): UserRole {
        val result = FirebaseFunctions.getInstance().getHttpsCallable("checkSession")
            .call(mapOf("sessionId" to id)).await().data
        return SessionResponse.verifiedRole(result)
    }

    suspend fun removeSession(context: Context, uid: String) {
        val id = SecurePrefs.get(context).getString("session_id", null) ?: return
        if (FirebaseAuth.getInstance().currentUser?.uid != uid) return
        FirebaseFunctions.getInstance().getHttpsCallable("removeSession").call(mapOf("sessionId" to id)).await()
    }
}
