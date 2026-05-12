package com.studypur.quizx.auth.login

import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.studypur.quizx.auth.user.AuthUserWriter

object GoogleAuth {
    fun signInIntent(context: Context): Intent {
        val webClientId = context.webClientId()
        val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(webClientId)
            .requestEmail()
            .build()
        return GoogleSignIn.getClient(context, options).signInIntent
    }

    fun handleResult(
        data: Intent?,
        onSuccess: (userId: String) -> Unit,
        onError: (Exception) -> Unit
    ) {
        try {
            val account = GoogleSignIn.getSignedInAccountFromIntent(data)
                .getResult(ApiException::class.java)
            val idToken = account.idToken
            if (idToken.isNullOrBlank()) {
                onError(Exception("Google sign-in did not return an ID token"))
                return
            }

            val credential = GoogleAuthProvider.getCredential(idToken, null)
            FirebaseAuth.getInstance().signInWithCredential(credential)
                .addOnCompleteListener { task ->
                    if (!task.isSuccessful) {
                        onError(task.exception ?: Exception("Google sign-in failed"))
                        return@addOnCompleteListener
                    }

                    val user = task.result?.user
                    if (user == null) {
                        onError(Exception("User is null after Google sign-in"))
                        return@addOnCompleteListener
                    }

                    AuthUserWriter.ensureUser(
                        userId = user.uid,
                        email = user.email ?: account.email,
                        displayName = user.displayName ?: account.displayName,
                        avatarUrl = user.photoUrl?.toString() ?: account.photoUrl?.toString(),
                        onSuccess = onSuccess,
                        onError = onError
                    )
                }
        } catch (e: Exception) {
            onError(e)
        }
    }

    private fun Context.webClientId(): String {
        val resourceId = resources.getIdentifier(
            "default_web_client_id",
            "string",
            packageName
        )
        if (resourceId == 0) {
            throw IllegalStateException("Google OAuth web client ID is missing from google-services.json")
        }
        return getString(resourceId)
    }
}
