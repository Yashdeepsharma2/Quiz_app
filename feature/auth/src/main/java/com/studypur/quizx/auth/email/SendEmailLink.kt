package com.studypur.quizx.auth.email

import android.content.Context
import kotlinx.coroutines.tasks.await
import com.google.firebase.auth.ActionCodeSettings
import com.google.firebase.auth.FirebaseAuth
import com.studypur.quizx.common.SecurePrefs
import com.studypur.quizx.config.AuthRedirects

object SendEmailLink {

    private const val KEY_PENDING_EMAIL = "pending_email"
    private const val KEY_PENDING_REMEMBER_ME = "pending_remember_me"

    suspend fun send(context: Context, email: String, rememberMe: Boolean) {
        val auth = FirebaseAuth.getInstance()

        val actionCodeSettings = ActionCodeSettings.newBuilder()
            .setUrl(AuthRedirects.LOGIN_URL)
            .setLinkDomain(AuthRedirects.HOST)
            .setHandleCodeInApp(true)
            .setAndroidPackageName(
                context.packageName,
                true, /* installIfNotAvailable */
                "1"    /* minimumVersion */
            )
            .build()

        auth.sendSignInLinkToEmail(email, actionCodeSettings).await()
        savePendingEmail(context, email, rememberMe)
    }

    private fun savePendingEmail(context: Context, email: String, rememberMe: Boolean) {
        SecurePrefs.get(context).edit()
            .putString(KEY_PENDING_EMAIL, email)
            .putBoolean(KEY_PENDING_REMEMBER_ME, rememberMe)
            .apply()
    }

    fun getPendingEmail(context: Context): String? =
        SecurePrefs.get(context).getString(KEY_PENDING_EMAIL, null)

    fun getPendingRememberMe(context: Context): Boolean =
        SecurePrefs.get(context).getBoolean(KEY_PENDING_REMEMBER_ME, true)

    fun clearPendingEmail(context: Context) {
        SecurePrefs.get(context).edit()
            .remove(KEY_PENDING_EMAIL)
            .remove(KEY_PENDING_REMEMBER_ME)
            .apply()
    }
}
