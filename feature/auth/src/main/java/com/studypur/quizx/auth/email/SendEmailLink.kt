package com.studypur.quizx.auth.email

import android.content.Context
import com.google.firebase.auth.ActionCodeSettings
import com.google.firebase.auth.FirebaseAuth
import com.studypur.quizx.common.SecurePrefs
import com.studypur.quizx.config.AuthRedirects

object SendEmailLink {

    private const val KEY_PENDING_EMAIL = "pending_email"
    private const val KEY_PENDING_REMEMBER_ME = "pending_remember_me"

    fun execute(
        context: Context,
        email: String,
        rememberMe: Boolean = true,
        onSuccess: () -> Unit,
        onError: (Exception) -> Unit
    ) {
        val auth = FirebaseAuth.getInstance()

        val actionCodeSettings = ActionCodeSettings.newBuilder()
            .setUrl(AuthRedirects.LOGIN_URL)
            .setHandleCodeInApp(true)
            .setAndroidPackageName(
                context.packageName,
                true, /* installIfNotAvailable */
                "12"    /* minimumVersion */
            )
            .build()

        auth.sendSignInLinkToEmail(email, actionCodeSettings)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    savePendingEmail(context, email, rememberMe)
                    onSuccess()
                } else {
                    onError(task.exception ?: Exception("Failed to send magic link"))
                }
            }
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
