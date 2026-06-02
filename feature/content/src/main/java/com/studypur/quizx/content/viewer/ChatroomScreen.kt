package com.studypur.quizx.content.viewer

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.content.utils.MediaUtils
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
        viewModel.joinRoom(roomId, roomCode, userId)
    }

    DisposableEffect(roomId) {
        onDispose {
            viewModel.leaveRoom(roomId, userId)
        }
    }

    val state by viewModel.state.collectAsState()

    var activeMediaUrl by remember { mutableStateOf<String?>(null) }
    var activeMediaType by remember { mutableStateOf<String?>(null) }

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
            activeUserCount = state.room?.activeUsers?.size ?: 0,
            messages = state.messages,
            currentUserId = userId,
            currentUserName = userName,
            uploadProgress = state.uploadProgress,
            isSendingMedia = state.isSendingMedia,
            onSendText = { text ->
                viewModel.sendMessage(roomId, userId, userName, text)
            },
            onUploadMedia = { uri, type ->
                viewModel.uploadAndSendMedia(roomId, userId, userName, uri, type)
            },
            onMediaClick = { url, type ->
                activeMediaUrl = url
                activeMediaType = type
            }
        )

        if (activeMediaUrl != null && activeMediaType != null) {
            MediaLightbox(
                mediaUrl = activeMediaUrl!!,
                mediaType = activeMediaType!!,
                onDismiss = {
                    activeMediaUrl = null
                    activeMediaType = null
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatroomUI(
    roomName: String,
    activeUserCount: Int,
    messages: List<ChatMessage>,
    currentUserId: String,
    currentUserName: String,
    uploadProgress: Float?,
    isSendingMedia: Boolean,
    onSendText: (String) -> Unit,
    onUploadMedia: (Uri, String) -> Unit, // (uri, type)
    onMediaClick: (String, String) -> Unit
) {
    val context = LocalContext.current
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var showAttachmentSheet by remember { mutableStateOf(false) }

    val checkExtension = { uri: Uri, type: String ->
        val extension = context.contentResolver.getType(uri)?.substringAfterLast("/") ?: ""
        if (MediaUtils.isExtensionAllowed(extension) || extension.isBlank()) { // Allow if unknown, server validates
            onUploadMedia(uri, type)
        } else {
            // Usually we'd show a Toast here, falling back to ignoring
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { checkExtension(it, "IMAGE") }
    }
    val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { checkExtension(it, "DOCUMENT") }
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { checkExtension(it, "VOICE") }
    }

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
                title = {
                    Column {
                        Text(roomName)
                        Text(
                            "$activeUserCount Online",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        )
                    }
                },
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
            if (isSendingMedia) {
                LinearProgressIndicator(
                    progress = uploadProgress ?: 0f,
                    modifier = Modifier.fillMaxWidth().height(4.dp),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                messages.forEachIndexed { index, msg ->
                    val isMe = msg.senderId == currentUserId

                    // Date Separator logic
                    val currentMsgDate = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(Date(msg.timestamp))
                    val previousMsgDate = if (index > 0) {
                        SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(Date(messages[index - 1].timestamp))
                    } else null

                    if (currentMsgDate != previousMsgDate) {
                        item {
                            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Text(
                                        text = currentMsgDate,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    item(key = msg.messageId) {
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

                            if (msg.mediaUrl != null && msg.mediaType != null) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(150.dp)
                                        .background(Color.LightGray, RoundedCornerShape(4.dp))
                                        .clickable { onMediaClick(msg.mediaUrl, msg.mediaType) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (msg.mediaType == "IMAGE") {
                                        AsyncImage(
                                            model = msg.mediaUrl,
                                            contentDescription = "Image",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Icon(
                                                imageVector = if (msg.mediaType == "VOICE") Icons.Filled.Mic else Icons.Filled.AttachFile,
                                                contentDescription = msg.mediaType
                                            )
                                            if (msg.mediaType == "VOICE") {
                                                Text("Voice Note • " + MediaUtils.formatDuration(0L))
                                            } else {
                                                Text(msg.mediaType)
                                            }
                                        }
                                    }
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

                            // Read receipt for sender
                            if (isMe && msg.seenBy.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                    Icon(
                                        Icons.Filled.DoneAll,
                                        contentDescription = "Seen",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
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
                IconButton(onClick = { showAttachmentSheet = true }, enabled = !isSendingMedia) {
                    Icon(Icons.Filled.AttachFile, contentDescription = "Attach Media")
                }

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp, max = 150.dp), // Auto-resizes up to ~6 lines, then scrolls
                    placeholder = { Text("Message") },
                    maxLines = 6,
                    enabled = !isSendingMedia
                )

                Spacer(modifier = Modifier.width(8.dp))

                if (inputText.isBlank()) {
                    IconButton(
                        onClick = { audioPicker.launch("audio/*") },
                        enabled = !isSendingMedia,
                        modifier = Modifier.background(
                            if (!isSendingMedia) MaterialTheme.colorScheme.tertiary else Color.Gray,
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
                        enabled = !isSendingMedia,
                        modifier = Modifier.background(
                            if (!isSendingMedia) MaterialTheme.colorScheme.primary else Color.Gray,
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
                        imagePicker.launch("image/*")
                        showAttachmentSheet = false
                    }
                )
                ListItem(
                    headlineContent = { Text("Document") },
                    modifier = Modifier.clickable {
                        documentPicker.launch("application/pdf")
                        showAttachmentSheet = false
                    }
                )
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }
}
