package com.studypur.quizx.auth.email

import com.google.firebase.auth.FirebaseAuth
import com.studypur.quizx.auth.user.AuthUserWriter

object EmailPasswordAuth {

    fun signInWithEmailAndPassword(
        email: String,
        password: String,
        onSuccess: (userId: String) -> Unit,
        onError: (Exception) -> Unit
    ) {
        FirebaseAuth.getInstance().signInWithEmailAndPassword(email, password)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val user = task.result?.user
                    if (user != null) {
                        // Ensure the user exists in our Firestore user registry
                        AuthUserWriter.ensureUser(
                            userId = user.uid,
                            email = user.email ?: email,
                            onSuccess = onSuccess,
                            onError = onError
                        )
                    } else {
                        onError(Exception("User is null after sign in"))
                    }
                } else {
                    onError(task.exception ?: Exception("Sign-in failed"))
                }
            }
    }

    fun createUserWithEmailAndPassword(
        email: String,
        password: String,
        displayName: String? = null,
        onSuccess: (userId: String) -> Unit,
        onError: (Exception) -> Unit
    ) {
        FirebaseAuth.getInstance().createUserWithEmailAndPassword(email, password)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val user = task.result?.user
                    if (user != null) {
                        // Ensure the user is written to Firestore
                        AuthUserWriter.ensureUser(
                            userId = user.uid,
                            email = user.email ?: email,
                            displayName = displayName,
                            onSuccess = onSuccess,
                            onError = onError
                        )
                    } else {
                        onError(Exception("User is null after registration"))
                    }
                } else {
                    onError(task.exception ?: Exception("Registration failed"))
                }
            }
    }
}
