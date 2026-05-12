package com.studypur.quizx.auth.otp

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.PhoneAuthCredential
import com.studypur.quizx.auth.user.AuthUserWriter

object VerifyOtp {

    fun execute(
        code: String,
        verificationId: String,
        phoneNumber: String,
        onSuccess: (userId: String) -> Unit,
        onError: (Exception) -> Unit
    ) {
        val credential = PhoneAuthProvider.getCredential(verificationId, code)
        signInWithCredential(credential, phoneNumber, onSuccess, onError)
    }

    fun signInWithCredential(
        credential: PhoneAuthCredential,
        phoneNumber: String,
        onSuccess: (userId: String) -> Unit,
        onError: (Exception) -> Unit
    ) {
        val auth = FirebaseAuth.getInstance()
        auth.signInWithCredential(credential)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val user = task.result?.user
                    if (user != null) {
                        AuthUserWriter.ensureUser(
                            userId = user.uid,
                            phoneNumber = phoneNumber,
                            onSuccess = onSuccess,
                            onError = onError
                        )
                    } else {
                        onError(Exception("User is null after successful sign in"))
                    }
                } else {
                    onError(task.exception ?: Exception("Sign in failed"))
                }
            }
    }
}
