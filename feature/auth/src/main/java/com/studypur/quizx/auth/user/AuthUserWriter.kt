package com.studypur.quizx.auth.user

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions

/** Compatibility bridge for older Auth SDK callback helpers. No client profile writes. */
object AuthUserWriter {
    fun ensureUser(userId: String, onSuccess: (String) -> Unit, onError: (Exception) -> Unit) {
        FirebaseFunctions.getInstance().getHttpsCallable("bootstrapUser").call()
            .addOnCompleteListener { result ->
                if (result.isSuccessful && FirebaseAuth.getInstance().currentUser?.uid == userId &&
                    (result.result.data as? Map<*, *>)?.get("status") == "ACTIVE") onSuccess(userId)
                else onError(IllegalStateException("Account check unavailable"))
            }
    }
}
