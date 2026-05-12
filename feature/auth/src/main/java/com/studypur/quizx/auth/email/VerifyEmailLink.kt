package com.studypur.quizx.auth.email

import com.google.firebase.auth.FirebaseAuth
import com.studypur.quizx.auth.user.AuthUserWriter

object VerifyEmailLink {

    fun execute(
        email: String,
        emailLink: String,
        onSuccess: (userId: String) -> Unit,
        onError: (Exception) -> Unit
    ) {
        val auth = FirebaseAuth.getInstance()

        if (auth.isSignInWithEmailLink(emailLink)) {
            auth.signInWithEmailLink(email, emailLink)
                .addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        val user = task.result?.user
                        if (user != null) {
                            AuthUserWriter.ensureUser(
                                userId = user.uid,
                                email = email,
                                onSuccess = onSuccess,
                                onError = onError
                            )
                        } else {
                            onError(Exception("User is null after successful sign in"))
                        }
                    } else {
                        onError(task.exception ?: Exception("Sign in with email link failed"))
                    }
                }
        } else {
            onError(Exception("Invalid email link"))
        }
    }
}
