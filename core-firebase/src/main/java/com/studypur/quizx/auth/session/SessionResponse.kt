package com.studypur.quizx.auth.session

/** Unlike display-only role parsing, an unrecognized server response is never a Student fallback. */
object SessionResponse {
    fun verifiedRole(raw: Any?): UserRole {
        val response = raw as? Map<*, *> ?: error("Missing account state")
        check(response["status"] == "ACTIVE")
        return UserRole.entries.single { it.name == response["role"] }
    }
}
