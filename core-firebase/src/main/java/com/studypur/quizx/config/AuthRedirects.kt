package com.studypur.quizx.config

import android.net.Uri

object AuthRedirects {
    const val LOGIN_URL = "https://quizx.studypur.com/login"

    private val allowedHosts = setOf("quizx.studypur.com")
    private val allowedPaths = setOf("/login")

    fun isAllowed(url: String?): Boolean =
        runCatching { url?.let { Uri.parse(it) }?.let { isAllowed(it) } ?: false }
            .getOrDefault(false)

    fun isLoginLink(uri: Uri?): Boolean =
        isAllowed(uri) && uri?.path == "/login"

    private fun isAllowed(uri: Uri): Boolean {
        val scheme = uri.scheme ?: return false
        val host = uri.host ?: return false
        val path = uri.path ?: return false
        return scheme == "https" && host in allowedHosts && path in allowedPaths
    }
}
