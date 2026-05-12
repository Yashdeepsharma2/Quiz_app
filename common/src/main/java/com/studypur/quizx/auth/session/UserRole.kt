package com.studypur.quizx.auth.session

/**
 * Authoritative enum for user roles. Firestore stores the role as the string
 * `name()`; everywhere else in the app you should pass [UserRole].
 *
 * Use [parse] at the boundary where a string comes in (Firestore read,
 * SharedPreferences read, callable function payload) — never compare raw
 * strings like `"OWNER"` from feature code.
 */
enum class UserRole {
    STUDENT, CREATOR, OWNER;

    /** Owner inherits all creator capabilities. */
    val isCreatorOrAbove: Boolean get() = this == CREATOR || this == OWNER
    val isOwner: Boolean get() = this == OWNER

    /**
     * The Compose nav route a user with this role lands on after login.
     * Centralised so adding a new role in future is a one-line change.
     */
    val homeRoute: String
        get() = when (this) {
            OWNER -> "owner_dashboard"
            CREATOR -> "creator_dashboard"
            STUDENT -> "dashboard"
        }

    companion object {
        fun parse(raw: String?): UserRole {
            val cleaned = raw?.trim()?.uppercase().orEmpty()
            return entries.firstOrNull { it.name == cleaned } ?: STUDENT
        }
    }
}
