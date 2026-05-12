package com.studypur.quizx.auth.session

import android.content.Context
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.common.Logger
import com.studypur.quizx.common.SecurePrefs
import java.util.UUID
import kotlinx.coroutines.tasks.await

object SessionManager {
    private const val KEY_SESSION_ID = "session_id"

    suspend fun registerSession(context: Context, userId: String): Result<String> {
        return try {
            val prefs = SecurePrefs.get(context)

            var sessionId = prefs.getString(KEY_SESSION_ID, null)
            if (sessionId == null) {
                sessionId = UUID.randomUUID().toString()
                prefs.edit().putString(KEY_SESSION_ID, sessionId).apply()
            }

            val functions = FirebaseFunctions.getInstance()
            val data = hashMapOf("sessionId" to sessionId)

            functions.getHttpsCallable("registerSession").call(data).await()

            Result.success(sessionId)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun validateSession(context: Context, userId: String): Boolean {
        return try {
            val db = FirebaseFirestore.getInstance()
            val currentSessionId = SecurePrefs.get(context).getString(KEY_SESSION_ID, null)
                ?: return false

            val userRef = db.collection("users").document(userId)
            val snapshot = userRef.get().await()

            if (snapshot.exists()) {
                val sessions = snapshot.get("activeSessions") as? List<String> ?: emptyList()
                sessions.contains(currentSessionId)
            } else {
                false
            }
        } catch (e: Exception) {
            // Assume valid on network failure to avoid logging out users offline.
            Logger.w("SessionManager", "validateSession network failure (treating as valid)", e)
            true
        }
    }

    suspend fun removeSession(context: Context, userId: String) {
        try {
            val db = FirebaseFirestore.getInstance()
            val currentSessionId = SecurePrefs.get(context).getString(KEY_SESSION_ID, null)
            if (currentSessionId != null) {
                val userRef = db.collection("users").document(userId)
                userRef.update("activeSessions", FieldValue.arrayRemove(currentSessionId)).await()
            }
        } catch (e: Exception) {
            // Ignore failure on logout — local prefs are cleared regardless.
            Logger.w("SessionManager", "removeSession failed (local prefs cleared anyway)", e)
        }
    }
}
