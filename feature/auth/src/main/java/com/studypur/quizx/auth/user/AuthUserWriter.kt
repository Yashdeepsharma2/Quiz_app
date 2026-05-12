package com.studypur.quizx.auth.user

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.studypur.quizx.api.user.User
import com.studypur.quizx.auth.session.UserRole

object AuthUserWriter {
    fun ensureUser(
        userId: String,
        phoneNumber: String? = null,
        email: String? = null,
        displayName: String? = null,
        avatarUrl: String? = null,
        onSuccess: (userId: String) -> Unit,
        onError: (Exception) -> Unit
    ) {
        val userRef = FirebaseFirestore.getInstance().collection("users").document(userId)
        userRef.get()
            .addOnSuccessListener { document ->
                if (!document.exists()) {
                    val userData = mutableMapOf<String, Any>(
                        "userId" to userId,
                        "phone" to phoneNumber.orEmpty(),
                        "email" to email.orEmpty(),
                        "role" to UserRole.STUDENT.name,
                        "referralCode" to User.referralCodeFor(userId),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                    displayName?.takeIf { it.isNotBlank() }?.let { userData["displayName"] = it }
                    avatarUrl?.takeIf { it.isNotBlank() }?.let { userData["avatarUrl"] = it }

                    userRef.set(userData)
                        .addOnSuccessListener { onSuccess(userId) }
                        .addOnFailureListener { e -> onError(e) }
                    return@addOnSuccessListener
                }

                val updates = mutableMapOf<String, Any>()
                phoneNumber?.takeIf { it.isNotBlank() && document.getString("phone").isNullOrEmpty() }
                    ?.let { updates["phone"] = it }
                email?.takeIf { it.isNotBlank() && document.getString("email").isNullOrEmpty() }
                    ?.let { updates["email"] = it }
                displayName?.takeIf { it.isNotBlank() && document.getString("displayName").isNullOrEmpty() }
                    ?.let { updates["displayName"] = it }
                avatarUrl?.takeIf { it.isNotBlank() && document.getString("avatarUrl").isNullOrEmpty() }
                    ?.let { updates["avatarUrl"] = it }
                if (!document.contains("referralCode")) {
                    updates["referralCode"] = User.referralCodeFor(userId)
                }

                if (updates.isEmpty()) {
                    onSuccess(userId)
                } else {
                    userRef.update(updates)
                        .addOnSuccessListener { onSuccess(userId) }
                        .addOnFailureListener { e -> onError(e) }
                }
            }
            .addOnFailureListener { e -> onError(e) }
    }
}
