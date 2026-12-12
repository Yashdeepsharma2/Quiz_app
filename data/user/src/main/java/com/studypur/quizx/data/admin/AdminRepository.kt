package com.studypur.quizx.data.admin

import com.studypur.quizx.api.user.User
import com.studypur.quizx.auth.session.UserRole
import com.google.firebase.functions.FirebaseFunctions
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

interface AdminRepository {
    suspend fun roleDirectory(target: String? = null): List<User>
    suspend fun getSystemLogs(limit: Int = 100): List<SystemLog>
    suspend fun getStaffPermissions(): List<StaffProfile>
    suspend fun getMyStaffPermissions(): StaffProfile
    suspend fun updateStaffPermissions(userId: String, permissions: List<String>)
}

@Singleton
class AdminRepositoryImpl @Inject constructor(
    private val functions: FirebaseFunctions
) : AdminRepository {

    override suspend fun roleDirectory(target: String?): List<User> {
        val args = if (target == null) emptyMap() else mapOf("targetUserId" to target)
        val result = functions.getHttpsCallable("roleDirectory").call(args).await().data as Map<*, *>
        check(result["success"] == true)
        return (result["data"] as List<*>).map { raw ->
            val row = raw as Map<*, *>
            User(userId = row["userId"] as String, role = UserRole.valueOf(row["role"] as String).name,
                phone = row["phone"] as String, email = row["email"] as String,
                isCreatorApproved = row["isCreatorApproved"] as Boolean,
                isBlocked = row["isBlocked"] as Boolean, deleted = row["deleted"] as Boolean)
        }
    }

    override suspend fun getSystemLogs(limit: Int): List<SystemLog> {
        val result = functions.getHttpsCallable("getSystemLogs")
            .call(mapOf("limit" to limit))
            .await()

        val data = (result.data as? Map<*, *>)?.get("data") as? List<Map<*, *>> ?: emptyList()
        return data.map {
            SystemLog(
                id = it["id"] as? String ?: "",
                timestamp = (it["timestamp"] as? Number)?.toLong() ?: 0L,
                actorId = it["actorId"] as? String ?: "",
                actorRole = it["actorRole"] as? String ?: "",
                action = it["action"] as? String ?: "",
                targetType = it["targetType"] as? String ?: "",
                targetId = it["targetId"] as? String ?: "",
                description = it["description"] as? String ?: "",
                metadata = (it["metadata"] as? Map<String, Any>) ?: emptyMap()
            )
        }
    }

    override suspend fun getStaffPermissions(): List<StaffProfile> {
        val result = functions.getHttpsCallable("getStaffPermissions")
            .call()
            .await()

        val response = result.data as Map<*, *>
        check(response["success"] == true)
        return (response["data"] as List<*>).map { raw ->
            val row = raw as Map<*, *>
            StaffProfile(userId = row["userId"] as String,
                permissions = (row["permissions"] as List<*>).map { it as String })
        }
    }

    override suspend fun getMyStaffPermissions(): StaffProfile {
        val result = functions.getHttpsCallable("getMyStaffPermissions")
            .call()
            .await()

        val data = (result.data as? Map<*, *>)?.get("data") as? Map<*, *> ?: emptyMap<String, Any>()
        return StaffProfile(
            userId = "", // Not needed for self-check
            permissions = (data["permissions"] as? List<String>) ?: emptyList()
        )
    }

    override suspend fun updateStaffPermissions(userId: String, permissions: List<String>) {
        val result = functions.getHttpsCallable("updateStaffPermissions")
            .call(mapOf("targetUserId" to userId, "permissions" to permissions))
            .await().data as Map<*, *>
        check(result["success"] == true)
    }
}
