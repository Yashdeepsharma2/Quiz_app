package com.studypur.quizx.auth.login

import android.app.Activity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.GoogleAuthProvider

object GoogleAuth {
    suspend fun credential(activity: Activity): AuthCredential {
        val resource = activity.resources.getIdentifier("default_web_client_id", "string", activity.packageName)
        check(resource != 0)
        val option = GetSignInWithGoogleOption.Builder(activity.getString(resource)).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val credential = CredentialManager.create(activity).getCredential(activity, request).credential
        check(credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
        val google = GoogleIdTokenCredential.createFrom(credential.data)
        return GoogleAuthProvider.getCredential(google.idToken, null)
    }
}
