package com.studypur.quizx.auth.email

import com.google.firebase.auth.FirebaseAuth

object SendPasswordResetEmail {
    fun execute(
        email: String,
        onSuccess: () -> Unit,
        onError: (Exception) -> Unit
    ) {
        FirebaseAuth.getInstance().sendPasswordResetEmail(email)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    onSuccess()
                } else {
                    onError(task.exception ?: Exception("Failed to send password reset email"))
                }
            }
    }
}
