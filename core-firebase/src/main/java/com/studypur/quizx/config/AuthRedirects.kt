package com.studypur.quizx.config

import android.net.Uri

object AuthRedirects {
    const val LOGIN_URL = "https://quizx.studypur.com/login"

    const val HOST = "quizx.studypur.com"
    private val allowedPaths = setOf("/login", "/__/auth/links")

    fun isAllowed(url: String?): Boolean =
        runCatching { url?.let { Uri.parse(it) }?.let { isAllowed(it) } ?: false }
            .getOrDefault(false)

    fun isLoginLink(uri: Uri?): Boolean =
        uri != null && isAllowed(uri)

    private fun isAllowed(uri: Uri): Boolean {
        val scheme = uri.scheme ?: return false
        val host = uri.host ?: return false
        val path = uri.path ?: return false
        return scheme == "https" && host == HOST && uri.userInfo == null && uri.port in setOf(-1, 443) && path in allowedPaths
    }
}
