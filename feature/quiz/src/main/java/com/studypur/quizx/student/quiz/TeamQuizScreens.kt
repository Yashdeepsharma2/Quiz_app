package com.studypur.quizx.student.quiz

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.creator.questions.Question
import com.studypur.quizx.data.team.TeamQuizRepository
import com.studypur.quizx.team.TeamActivity
import com.studypur.quizx.team.TeamMember
import com.studypur.quizx.team.TeamRoom
import com.studypur.quizx.team.TeamRoomStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TeamQuizUiState(
    val isWorking: Boolean = false,
    val room: TeamRoom? = null,
    val members: List<TeamMember> = emptyList(),
    val activity: List<TeamActivity> = emptyList(),
    val questions: List<Question> = emptyList(),
    val error: String? = null
) {
    val currentQuestion: Question?
        get() = questions.getOrNull(room?.currentQuestionIndex ?: -1)
}

@HiltViewModel
class TeamQuizViewModel @Inject constructor(
    private val repo: TeamQuizRepository
) : ViewModel() {
    private val _state = MutableStateFlow(TeamQuizUiState())
    val state: StateFlow<TeamQuizUiState> = _state.asStateFlow()

    private var roomJob: Job? = null
    private var membersJob: Job? = null
    private var activityJob: Job? = null
    private var boundRoomId: String? = null

    fun create(testId: String, displayName: String, onCreated: (String) -> Unit) {
        if (_state.value.isWorking) return
        _state.update { it.copy(isWorking = true, error = null) }
        viewModelScope.launch {
            try {
                val result = repo.createRoom(testId, displayName)
                onCreated(result.roomId)
            } catch (e: Exception) {
                _state.update { it.copy(error = e.message ?: "Failed to create team room") }
            } finally {
                _state.update { it.copy(isWorking = false) }
            }
        }
    }

    fun join(joinCode: String, displayName: String, onJoined: (String) -> Unit) {
        if (_state.value.isWorking) return
        _state.update { it.copy(isWorking = true, error = null) }
        viewModelScope.launch {
            try {
                onJoined(repo.joinRoom(joinCode, displayName))
            } catch (e: Exception) {
                _state.update { it.copy(error = e.message ?: "Failed to join team room") }
            } finally {
                _state.update { it.copy(isWorking = false) }
            }
        }
    }

    fun bind(roomId: String) {
        if (boundRoomId == roomId) return
        boundRoomId = roomId
        roomJob?.cancel()
        membersJob?.cancel()
        activityJob?.cancel()
        roomJob = viewModelScope.launch {
            repo.observeRoom(roomId).collect { room ->
                _state.update { it.copy(room = room) }
                if (room != null && _state.value.questions.isEmpty() && room.questionIds.isNotEmpty()) {
                    runCatching { repo.fetchQuestions(room.questionIds) }
                        .onSuccess { questions -> _state.update { it.copy(questions = questions) } }
                        .onFailure { e -> _state.update { it.copy(error = e.message ?: "Failed to load questions") } }
                }
            }
        }
        membersJob = viewModelScope.launch {
            repo.observeMembers(roomId).collect { rows ->
                _state.update { it.copy(members = rows.filter { member -> !member.left }) }
            }
        }
        activityJob = viewModelScope.launch {
            repo.observeActivity(roomId).collect { rows ->
                _state.update { it.copy(activity = rows) }
            }
        }
    }

    fun start() = call { repo.startRoom(requireRoomId()) }

    fun submit(option: String) {
        val room = _state.value.room ?: return
        call { repo.submitSharedAnswer(room.roomId, room.currentQuestionIndex, option) }
    }

    fun leave(onDone: () -> Unit) {
        val roomId = boundRoomId ?: return
        viewModelScope.launch {
            runCatching { repo.leaveRoom(roomId) }
            onDone()
        }
    }

    fun removeMember(memberId: String) = call { repo.removeMember(requireRoomId(), memberId) }

    private fun call(block: suspend () -> Unit) {
        if (_state.value.isWorking) return
        _state.update { it.copy(isWorking = true, error = null) }
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                _state.update { it.copy(error = e.message ?: "Team quiz action failed") }
            } finally {
                _state.update { it.copy(isWorking = false) }
            }
        }
    }

    private fun requireRoomId(): String = boundRoomId ?: error("Room not bound")

    override fun onCleared() {
        roomJob?.cancel()
        membersJob?.cancel()
        activityJob?.cancel()
        super.onCleared()
    }
}

@Composable
fun TeamQuizCreateScreen(
    testId: String,
    onCreated: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: TeamQuizViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()
    val displayName = rememberDisplayName(context)
    TeamEntryScaffold(
        title = "Create Team Quiz",
        description = "Create a shared room for this quiz and invite teammates with a join code.",
        primaryLabel = if (state.isWorking) "Creating..." else "Create room",
        error = state.error,
        isWorking = state.isWorking,
        onPrimary = { viewModel.create(testId, displayName, onCreated) },
        onBack = onBack
    )
}

@Composable
fun TeamQuizJoinScreen(
    onJoined: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: TeamQuizViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()
    val displayName = rememberDisplayName(context)
    var code by remember { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text(stringResource(R.string.ui_join_team_quiz), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.ui_enter_the_six_character_team_room_code))
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = code,
            onValueChange = { code = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(6) },
            label = { Text(stringResource(R.string.ui_room_code)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        Button(
            enabled = code.length == 6 && !state.isWorking,
            onClick = { viewModel.join(code, displayName, onJoined) },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (state.isWorking) "Joining..." else "Join room") }
        TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_back)) }
        state.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
fun TeamQuizRoomScreen(
    roomId: String,
    onClose: () -> Unit,
    viewModel: TeamQuizViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val currentUserId = GetSession.getUserId(context).orEmpty()
    LaunchedEffect(roomId) { viewModel.bind(roomId) }
    val state by viewModel.state.collectAsState()
    val room = state.room
    if (room == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(room.testTitle.ifBlank { "Team Quiz" }, style = MaterialTheme.typography.headlineSmall)
        Text("Code: ${room.joinCode}", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))
        when (room.statusEnum) {
            TeamRoomStatus.LOBBY -> TeamLobby(room, state, currentUserId, viewModel)
            TeamRoomStatus.IN_PROGRESS -> TeamAttempt(state, viewModel)
            TeamRoomStatus.ENDED -> TeamEnded(room, onClose)
        }
        Spacer(Modifier.height(12.dp))
        TeamActivityFeed(roomId, state.activity)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { viewModel.leave(onClose) },
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.ui_leave_room)) }
    }
}

@Composable
private fun TeamEntryScaffold(
    title: String,
    description: String,
    primaryLabel: String,
    error: String?,
    isWorking: Boolean,
    onPrimary: () -> Unit,
    onBack: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(description)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onPrimary, enabled = !isWorking, modifier = Modifier.fillMaxWidth()) {
            Text(primaryLabel)
        }
        TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_back)) }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun TeamLobby(
    room: TeamRoom,
    state: TeamQuizUiState,
    currentUserId: String,
    viewModel: TeamQuizViewModel
) {
    val isOwner = room.ownerId == currentUserId
    Text(stringResource(R.string.ui_waiting_room), style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(8.dp))
    TeamMembers(
        members = state.members,
        currentUserId = currentUserId,
        isOwner = isOwner,
        ownerId = room.ownerId,
        onRemove = viewModel::removeMember
    )
    Spacer(Modifier.height(12.dp))
    Button(
        enabled = isOwner && !state.isWorking && state.members.isNotEmpty(),
        onClick = viewModel::start,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(if (isOwner) "Start shared attempt" else "Waiting for owner")
    }
}

@Composable
private fun TeamAttempt(state: TeamQuizUiState, viewModel: TeamQuizViewModel) {
    val room = state.room ?: return
    val question = state.currentQuestion
    Text("Question ${room.currentQuestionIndex + 1}/${room.questionIds.size}")
    Spacer(Modifier.height(8.dp))
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            QuizImage(question?.imageUrl.orEmpty(), "Question")
            Text(question?.questionText.orEmpty(), style = MaterialTheme.typography.titleMedium)
        }
    }
    Spacer(Modifier.height(8.dp))
    listOf(
        "A" to question?.optionA.orEmpty(),
        "B" to question?.optionB.orEmpty(),
        "C" to question?.optionC.orEmpty(),
        "D" to question?.optionD.orEmpty()
    ).forEach { (key, text) ->
        Button(
            enabled = (text.isNotBlank() || !question?.optionImage(key).isNullOrBlank()) && !state.isWorking,
            onClick = { viewModel.submit(key) },
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
        ) {
            Text("$key. $text")
            QuizImage(question?.optionImage(key).orEmpty(), key)
        }
    }
    Text("Team score: ${room.score.toInt()}", style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun TeamEnded(room: TeamRoom, onClose: () -> Unit) {
    Text(stringResource(R.string.ui_team_quiz_completed), style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(8.dp))
    Text("Final team score: ${room.score.toInt()}")
    Spacer(Modifier.height(12.dp))
    Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.quiz_done)) }
}

@Composable
private fun TeamMembers(
    members: List<TeamMember>,
    currentUserId: String,
    isOwner: Boolean,
    ownerId: String,
    onRemove: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxWidth().height(160.dp),
        contentPadding = PaddingValues(vertical = 4.dp)
    ) {
        items(members, key = { it.userId }) { member ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (member.avatarUrl.isNotBlank()) coil.compose.AsyncImage(member.avatarUrl, null, Modifier.size(36.dp))
                Column {
                    Text(
                        (member.displayName.ifBlank { member.userId.take(8) }) +
                            if (member.userId == currentUserId) " (you)" else "",
                        fontWeight = if (member.userId == ownerId) FontWeight.Bold else FontWeight.Normal
                    )
                    Text(member.role, style = MaterialTheme.typography.labelSmall)
                }
                if (isOwner && member.userId != ownerId) {
                    OutlinedButton(onClick = { onRemove(member.userId) }) {
                        Text(stringResource(R.string.ui_remove))
                    }
                }
            }
        }
    }
}

@Composable
private fun TeamActivityFeed(roomId: String, activity: List<TeamActivity>) {
    AttachRoomImage(roomId)
    Text(stringResource(R.string.ui_live_activity), style = MaterialTheme.typography.titleMedium)
    LazyColumn(modifier = Modifier.fillMaxWidth().height(150.dp)) {
        items(activity, key = { it.activityId }) { item ->
            Text("${item.displayName.ifBlank { item.userId.take(8) }} ${item.message}")
            if (item.attachment.isNotBlank()) PrivateImage("chat", roomId, item.activityId)
        }
    }
}

@Composable
private fun rememberDisplayName(context: Context): String =
    remember(context) { GetSession.getUserId(context).orEmpty().take(8).ifBlank { "Student" } }
