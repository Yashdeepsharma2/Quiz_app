package com.studypur.quizx.data.live

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.creator.questions.Question
import com.studypur.quizx.live.LiveParticipant
import com.studypur.quizx.live.LiveSession
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

interface LiveSessionRepository {
    suspend fun createSession(testId: String, hostDisplayName: String, perQuestionSeconds: Int?): CreateSessionResult
    suspend fun joinSession(joinCode: String, displayName: String): String
    suspend fun startSession(sessionId: String)
    suspend fun advanceSession(sessionId: String)
    suspend fun endSession(sessionId: String)
    suspend fun submitAnswer(sessionId: String, questionIndex: Int, selectedAnswer: String?)
    suspend fun leaveSession(sessionId: String)
    fun observeSession(sessionId: String): Flow<LiveSession?>
    fun observeMyParticipant(sessionId: String, userId: String): Flow<LiveParticipant?>
    fun observeLeaderboard(sessionId: String, limit: Int = 50): Flow<List<LiveParticipant>>
    suspend fun fetchQuestions(questionIds: List<String>): List<Question>

    /**
     * Server-side check for "is this user mid-session somewhere?" — returns
     * the [LiveSession] doc the user can resume into, or null if they
     * aren't an active participant of any non-ended session. Used by the
     * dashboard to surface a "Resume live class?" prompt on app start.
     */
    suspend fun findActiveSessionForCurrentUser(): LiveSession?
}

data class CreateSessionResult(val sessionId: String, val joinCode: String)

@Singleton
class LiveSessionRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val functions: FirebaseFunctions
) : LiveSessionRepository {

    override suspend fun createSession(
        testId: String,
        hostDisplayName: String,
        perQuestionSeconds: Int?
    ): CreateSessionResult {
        val payload = buildMap<String, Any?> {
            put("testId", testId)
            put("hostDisplayName", hostDisplayName)
            if (perQuestionSeconds != null) put("perQuestionSeconds", perQuestionSeconds)
        }
        val result = functions.getHttpsCallable("createLiveSession").call(payload).await()
        @Suppress("UNCHECKED_CAST")
        val data = result.data as? Map<String, Any?> ?: error("Empty response")
        return CreateSessionResult(
            sessionId = data["sessionId"] as String,
            joinCode = data["joinCode"] as String
        )
    }

    override suspend fun joinSession(joinCode: String, displayName: String): String {
        val payload = mapOf("joinCode" to joinCode, "displayName" to displayName)
        val result = functions.getHttpsCallable("joinLiveSession").call(payload).await()
        @Suppress("UNCHECKED_CAST")
        val data = result.data as? Map<String, Any?> ?: error("Empty response")
        return data["sessionId"] as String
    }

    override suspend fun startSession(sessionId: String) {
        functions.getHttpsCallable("startLiveSession")
            .call(mapOf("sessionId" to sessionId)).await()
    }

    override suspend fun advanceSession(sessionId: String) {
        functions.getHttpsCallable("advanceLiveSession")
            .call(mapOf("sessionId" to sessionId)).await()
    }

    override suspend fun endSession(sessionId: String) {
        functions.getHttpsCallable("endLiveSession")
            .call(mapOf("sessionId" to sessionId)).await()
    }

    override suspend fun submitAnswer(sessionId: String, questionIndex: Int, selectedAnswer: String?) {
        functions.getHttpsCallable("submitLiveAnswer").call(mapOf(
            "sessionId" to sessionId,
            "questionIndex" to questionIndex,
            "selectedAnswer" to (selectedAnswer ?: "")
        )).await()
    }

    override suspend fun leaveSession(sessionId: String) {
        functions.getHttpsCallable("leaveLiveSession")
            .call(mapOf("sessionId" to sessionId)).await()
    }

    override fun observeSession(sessionId: String): Flow<LiveSession?> = callbackFlow {
        var registration: ListenerRegistration? = null
        registration = firestore.collection(SESSIONS).document(sessionId)
            .addSnapshotListener { snap, err ->
                if (err != null) { close(err); return@addSnapshotListener }
                trySend(snap?.toObject(LiveSession::class.java))
            }
        awaitClose { registration?.remove() }
    }

    override fun observeMyParticipant(sessionId: String, userId: String): Flow<LiveParticipant?> = callbackFlow {
        var registration: ListenerRegistration? = null
        registration = firestore.collection(SESSIONS).document(sessionId)
            .collection(PARTICIPANTS).document(userId)
            .addSnapshotListener { snap, err ->
                if (err != null) { close(err); return@addSnapshotListener }
                trySend(snap?.toObject(LiveParticipant::class.java))
            }
        awaitClose { registration?.remove() }
    }

    override fun observeLeaderboard(sessionId: String, limit: Int): Flow<List<LiveParticipant>> = callbackFlow {
        var registration: ListenerRegistration? = null
        registration = firestore.collection(SESSIONS).document(sessionId)
            .collection(PARTICIPANTS)
            .orderBy("score", Query.Direction.DESCENDING)
            .limit(limit.toLong())
            .addSnapshotListener { snap, err ->
                if (err != null) { close(err); return@addSnapshotListener }
                val rows = snap?.toObjects(LiveParticipant::class.java).orEmpty()
                trySend(rows)
            }
        awaitClose { registration?.remove() }
    }

    override suspend fun fetchQuestions(questionIds: List<String>): List<Question> {
        if (questionIds.isEmpty()) return emptyList()
        val byId = mutableMapOf<String, Question>()
        questionIds.chunked(30).forEach { chunk ->
            val snap = firestore.collection("questions")
                .whereIn("questionId", chunk)
                .get()
                .await()
            snap.toObjects(Question::class.java).forEach { byId[it.questionId] = it }
        }
        return questionIds.mapNotNull { byId[it] }
    }

    override suspend fun findActiveSessionForCurrentUser(): LiveSession? {
        // findActiveLiveSession is a CF that does a collectionGroup query
        // server-side (admin SDK bypasses rules; client can't issue the
        // same query without a per-user collectionGroup rule).
        val result = functions.getHttpsCallable("findActiveLiveSession")
            .call(emptyMap<String, Any?>()).await()
        @Suppress("UNCHECKED_CAST")
        val data = result.data as? Map<String, Any?> ?: return null
        @Suppress("UNCHECKED_CAST")
        val sessionMap = data["session"] as? Map<String, Any?> ?: return null
        // Reconstruct the LiveSession from the response. Field names match
        // the Firestore doc; using a manual map-to-data-class translation
        // because the CF callable returns plain Map, not a Firestore
        // DocumentSnapshot we could `toObject` from.
        return LiveSession(
            sessionId = sessionMap["sessionId"] as? String ?: "",
            testId = sessionMap["testId"] as? String ?: "",
            testTitle = sessionMap["testTitle"] as? String ?: "",
            hostId = sessionMap["hostId"] as? String ?: "",
            hostDisplayName = sessionMap["hostDisplayName"] as? String ?: "",
            joinCode = sessionMap["joinCode"] as? String ?: "",
            @Suppress("UNCHECKED_CAST")
            questionIds = (sessionMap["questionIds"] as? List<String>).orEmpty(),
            totalQuestions = (sessionMap["totalQuestions"] as? Number)?.toInt() ?: 0,
            perQuestionSeconds = (sessionMap["perQuestionSeconds"] as? Number)?.toInt() ?: 30,
            currentQuestionIndex = (sessionMap["currentQuestionIndex"] as? Number)?.toInt() ?: -1,
            currentQuestionStartedAt = (sessionMap["currentQuestionStartedAt"] as? Number)?.toLong() ?: 0L,
            currentQuestionEndsAt = (sessionMap["currentQuestionEndsAt"] as? Number)?.toLong() ?: 0L,
            status = sessionMap["status"] as? String ?: "LOBBY",
            participantCount = (sessionMap["participantCount"] as? Number)?.toInt() ?: 0,
            createdAt = (sessionMap["createdAt"] as? Number)?.toLong() ?: 0L,
            startedAt = (sessionMap["startedAt"] as? Number)?.toLong() ?: 0L,
            endedAt = (sessionMap["endedAt"] as? Number)?.toLong() ?: 0L
        )
    }

    private companion object {
        const val SESSIONS = "liveSessions"
        const val PARTICIPANTS = "participants"
    }
}
