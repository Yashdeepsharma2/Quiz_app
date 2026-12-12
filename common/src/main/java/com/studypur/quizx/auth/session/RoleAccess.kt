package com.studypur.quizx.auth.session

/** UI routing only. Each privileged destination still requires server authorization. */
enum class RoleAccess {
    STUDENT, PUBLISHER, ADMIN;

    fun allows(role: UserRole?): Boolean = when (this) {
        STUDENT -> role == UserRole.STUDENT
        PUBLISHER -> role?.isCreatorOrAbove == true
        ADMIN -> role == UserRole.OWNER
    }
}

enum class CreatorStatus { PENDING, APPROVED, REJECTED }
