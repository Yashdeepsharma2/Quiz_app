package com.studypur.quizx.data.admin

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

interface AdminRepository {
    suspend fun getSystemLogs(limit: Int = 100): List<SystemLog>
    suspend fun getStaffPermissions(): List<StaffProfile>
    suspend fun getMyStaffPermissions(): StaffProfile
    suspend fun updateStaffPermissions(userId: String, permissions: List<String>)
}

@Singleton
class AdminRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val functions: FirebaseFunctions
) : AdminRepository {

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

        val data = (result.data as? Map<*, *>)?.get("data") as? List<Map<*, *>> ?: emptyList()
        return data.map {
            StaffProfile(
                userId = it["userId"] as? String ?: "",
                permissions = (it["permissions"] as? List<String>) ?: emptyList()
            )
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
        functions.getHttpsCallable("updateStaffPermissions")
            .call(mapOf("targetUserId" to userId, "permissions" to permissions))
            .await()
    }
}
