package com.studypur.quizx.content.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import kotlinx.coroutines.launch

@Composable
fun ChatroomScreen(
    roomId: String,
    roomCode: String,
    viewModel: ChatroomViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val userId = GetSession.getUserId(context) ?: "Guest_${System.currentTimeMillis() % 10000}"
    val userName = GetSession.getUserDetails(context)?.name ?: "Guest User"

    LaunchedEffect(roomId) {
        viewModel.joinRoom(roomId, roomCode)
    }

    val state by viewModel.state.collectAsState()

    if (state.isJoining) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else if (state.joinError != null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(text = "Error: ${state.joinError}", color = MaterialTheme.colorScheme.error)
        }
    } else if (state.hasJoined) {
        ChatroomUI(
            roomName = state.room?.name ?: "Chatroom",
            messages = state.messages,
            currentUserId = userId,
            currentUserName = userName,
            onSendText = { text ->
                viewModel.sendMessage(roomId, userId, userName, text)
            },
            onSendMedia = { url, type ->
                viewModel.sendMessage(roomId, userId, userName, "", mediaUrl = url, mediaType = type)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatroomUI(
    roomName: String,
    messages: List<ChatMessage>,
    currentUserId: String,
    currentUserName: String,
    onSendText: (String) -> Unit,
    onSendMedia: (String, String) -> Unit // (url, type)
) {
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var showAttachmentSheet by remember { mutableStateOf(false) }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            coroutineScope.launch {
                listState.animateScrollToItem(messages.size - 1)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(roomName) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(messages, key = { it.messageId }) { msg ->
                    val isMe = msg.senderId == currentUserId
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = if (isMe) Alignment.CenterEnd else Alignment.CenterStart
                    ) {
                        Column(
                            modifier = Modifier
                                .background(
                                    color = if (isMe) MaterialTheme.colorScheme.primaryContainer
                                             else MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .padding(8.dp)
                                .widthIn(max = 250.dp)
                        ) {
                            if (!isMe) {
                                Text(
                                    msg.senderName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }

                            if (msg.mediaUrl != null) {
                                // Media placeholder
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(150.dp)
                                        .background(Color.LightGray, RoundedCornerShape(4.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("[${msg.mediaType}] Media")
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                            }

                            if (msg.text.isNotBlank()) {
                                Text(
                                    msg.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { showAttachmentSheet = true }) {
                    Icon(Icons.Filled.AttachFile, contentDescription = "Attach Media")
                }

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Message") },
                    maxLines = 3
                )

                Spacer(modifier = Modifier.width(8.dp))

                if (inputText.isBlank()) {
                    // Voice note placeholder for Media Sending
                    IconButton(
                        onClick = {
                            // In a full implementation, this opens an Audio Recorder
                            // and uploads the resulting file to Firebase Storage.
                            // We use a predefined sample URL for functional demonstration.
                            onSendMedia("https://www.soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3", "VOICE")
                        },
                        modifier = Modifier.background(
                            MaterialTheme.colorScheme.tertiary,
                            shape = CircleShape
                        )
                    ) {
                        Icon(Icons.Filled.Mic, contentDescription = "Record Voice Note", tint = Color.White)
                    }
                } else {
                    IconButton(
                        onClick = {
                            onSendText(inputText)
                            inputText = ""
                        },
                        modifier = Modifier.background(
                            MaterialTheme.colorScheme.primary,
                            shape = CircleShape
                        )
                    ) {
                        Icon(Icons.Filled.Send, contentDescription = "Send", tint = Color.White)
                    }
                }
            }
        }
    }

    if (showAttachmentSheet) {
        ModalBottomSheet(onDismissRequest = { showAttachmentSheet = false }) {
            Column(modifier = Modifier.padding(16.dp).fillMaxWidth()) {
                Text("Share Media", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(16.dp))
                ListItem(
                    headlineContent = { Text("Image") },
                    modifier = Modifier.clickable {
                        // In a full implementation, this opens a PhotoPicker
                        // and uploads the file to Firebase Storage.
                        onSendMedia("https://picsum.photos/200/300", "IMAGE")
                        showAttachmentSheet = false
                    }
                )
                ListItem(
                    headlineContent = { Text("Document") },
                    modifier = Modifier.clickable {
                        // In a full implementation, this opens a DocumentPicker
                        // and uploads the file to Firebase Storage.
                        onSendMedia("https://www.w3.org/WAI/ER/tests/xhtml/testfiles/resources/pdf/sample.pdf", "DOCUMENT")
                        showAttachmentSheet = false
                    }
                )
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }
}
