package com.studypur.quizx.data.team

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.creator.questions.Question
import com.studypur.quizx.team.TeamActivity
import com.studypur.quizx.team.TeamMember
import com.studypur.quizx.team.TeamRoom
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

interface TeamQuizRepository {
    suspend fun createRoom(testId: String, displayName: String): TeamRoomResult
    suspend fun joinRoom(joinCode: String, displayName: String): String
    suspend fun leaveRoom(roomId: String)
    suspend fun removeMember(roomId: String, memberId: String)
    suspend fun startRoom(roomId: String)
    suspend fun submitSharedAnswer(roomId: String, questionIndex: Int, selectedAnswer: String)
    fun observeRoom(roomId: String): Flow<TeamRoom?>
    fun observeMembers(roomId: String): Flow<List<TeamMember>>
    fun observeActivity(roomId: String): Flow<List<TeamActivity>>
    suspend fun fetchQuestions(questionIds: List<String>): List<Question>
}

data class TeamRoomResult(val roomId: String, val joinCode: String)

@Singleton
class TeamQuizRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val functions: FirebaseFunctions
) : TeamQuizRepository {

    override suspend fun createRoom(testId: String, displayName: String): TeamRoomResult {
        val result = functions.getHttpsCallable("createTeamQuizRoom")
            .call(mapOf("testId" to testId, "displayName" to displayName))
            .await()
        @Suppress("UNCHECKED_CAST")
        val data = result.data as? Map<String, Any?> ?: emptyMap()
        return TeamRoomResult(
            roomId = data["roomId"] as? String ?: error("Missing roomId"),
            joinCode = data["joinCode"] as? String ?: error("Missing joinCode")
        )
    }

    override suspend fun joinRoom(joinCode: String, displayName: String): String {
        val result = functions.getHttpsCallable("joinTeamQuizRoom")
            .call(mapOf("joinCode" to joinCode, "displayName" to displayName))
            .await()
        @Suppress("UNCHECKED_CAST")
        val data = result.data as? Map<String, Any?> ?: emptyMap()
        return data["roomId"] as? String ?: error("Missing roomId")
    }

    override suspend fun leaveRoom(roomId: String) {
        functions.getHttpsCallable("leaveTeamQuizRoom")
            .call(mapOf("roomId" to roomId))
            .await()
    }

    override suspend fun removeMember(roomId: String, memberId: String) {
        functions.getHttpsCallable("removeTeamQuizMember")
            .call(mapOf("roomId" to roomId, "memberId" to memberId))
            .await()
    }

    override suspend fun startRoom(roomId: String) {
        functions.getHttpsCallable("startTeamQuizRoom")
            .call(mapOf("roomId" to roomId))
            .await()
    }

    override suspend fun submitSharedAnswer(roomId: String, questionIndex: Int, selectedAnswer: String) {
        functions.getHttpsCallable("submitTeamQuizAnswer")
            .call(
                mapOf(
                    "roomId" to roomId,
                    "questionIndex" to questionIndex,
                    "selectedAnswer" to selectedAnswer
                )
            )
            .await()
    }

    override fun observeRoom(roomId: String): Flow<TeamRoom?> = callbackFlow {
        var registration: ListenerRegistration? = null
        registration = firestore.collection(ROOMS).document(roomId)
            .addSnapshotListener { snap, err ->
                if (err != null) { close(err); return@addSnapshotListener }
                trySend(snap?.toObject(TeamRoom::class.java))
            }
        awaitClose { registration?.remove() }
    }

    override fun observeMembers(roomId: String): Flow<List<TeamMember>> = callbackFlow {
        var registration: ListenerRegistration? = null
        registration = firestore.collection(ROOMS).document(roomId)
            .collection(MEMBERS)
            .orderBy("joinedAt", Query.Direction.ASCENDING)
            .addSnapshotListener { snap, err ->
                if (err != null) { close(err); return@addSnapshotListener }
                trySend(snap?.toObjects(TeamMember::class.java).orEmpty())
            }
        awaitClose { registration?.remove() }
    }

    override fun observeActivity(roomId: String): Flow<List<TeamActivity>> = callbackFlow {
        var registration: ListenerRegistration? = null
        registration = firestore.collection(ROOMS).document(roomId)
            .collection(ACTIVITY)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(30)
            .addSnapshotListener { snap, err ->
                if (err != null) { close(err); return@addSnapshotListener }
                trySend(snap?.toObjects(TeamActivity::class.java).orEmpty())
            }
        awaitClose { registration?.remove() }
    }

    override suspend fun fetchQuestions(questionIds: List<String>): List<Question> {
        if (questionIds.isEmpty()) return emptyList()
        val byId = mutableMapOf<String, Question>()
        questionIds.chunked(30).forEach { chunk ->
            firestore.collection("questions")
                .whereIn("questionId", chunk)
                .get()
                .await()
                .toObjects(Question::class.java)
                .forEach { byId[it.questionId] = it }
        }
        return questionIds.mapNotNull { byId[it] }
    }

    private companion object {
        const val ROOMS = "teamQuizRooms"
        const val MEMBERS = "members"
        const val ACTIVITY = "activity"
    }
}
