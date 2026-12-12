package com.studypur.quizx.data.creatorrequests

import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.auth.session.CreatorStatus
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

data class CreatorApplication(
    val displayName: String,
    val subjects: String,
    val experience: String,
    val portfolioUrl: String,
    val bio: String
)

interface CreatorRequestRepository {
    suspend fun myStatus(): CreatorStatus?
    suspend fun submitRequest(application: CreatorApplication)
}

@Singleton
class CreatorRequestRepositoryImpl @Inject constructor(
    private val functions: FirebaseFunctions
) : CreatorRequestRepository {
    override suspend fun myStatus(): CreatorStatus? {
        val result = functions.getHttpsCallable("getMyCreatorApplication").call().await().data as Map<*, *>
        check(result["success"] == true && result.containsKey("status"))
        return result["status"]?.let { CreatorStatus.valueOf(it as String) }
    }

    override suspend fun submitRequest(application: CreatorApplication) {
        val result = functions.getHttpsCallable("submitCreatorRequest").call(mapOf(
            "displayName" to application.displayName,
            "subjects" to application.subjects,
            "experience" to application.experience,
            "portfolioUrl" to application.portfolioUrl,
            "bio" to application.bio
        )).await().data as Map<*, *>
        check(result["success"] == true && result["status"] == CreatorStatus.PENDING.name)
    }
}
