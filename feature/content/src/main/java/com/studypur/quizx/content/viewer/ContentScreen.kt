package com.studypur.quizx.content.viewer

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.studypur.quizx.creator.content.YouTubeLive
import com.studypur.quizx.creator.content.Content
import com.studypur.quizx.creator.content.ContentType
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Download
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import androidx.compose.ui.platform.LocalContext
import com.studypur.quizx.student.ai.AIChatbotPanel
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.LoadingState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContentScreen(
    contentId: String,
    viewModel: ContentScreenViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val notify = com.studypur.quizx.ui.state.AppMessage.show()
    val userId = GetSession.getUserId(context) ?: "UnknownUser"
    LaunchedEffect(contentId, userId) { viewModel.load(userId, contentId) }
    val state by viewModel.state.collectAsState()
    val maybeContent = state.content
    val isLoading = state.isLoading
    val watermarkInfo = state.watermarkInfo
    var showAiSolver by remember { mutableStateOf(false) }

    if (isLoading) {
        LoadingState()
    } else if (state.error != null) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.content_access_error))
            Button(onClick = { viewModel.load(userId, contentId) }) {
                Text(stringResource(R.string.content_retry))
            }
        }
    } else if (maybeContent == null) {
        EmptyState(
            title = "Content not found",
            description = "It may have been removed by the creator."
        )
    } else {
        // Shadow the nullable state field with a non-null val so the rest of
        // the composable doesn't need `!!` to satisfy the smart-cast loss
        // across deep Box/Column scopes.
        val content: Content = maybeContent
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = content.title, style = MaterialTheme.typography.headlineMedium)
                    if (content.contentType == ContentType.VIDEO) {
                        val isDownloaded = remember(contentId) { SecureDownloadManager.isDownloaded(context, contentId) }
                        IconButton(
                            onClick = {
                                if (!isDownloaded) {
                                    SecureDownloadManager.downloadVideo(context, content.videoUrl, contentId)
                                }
                            },
                            enabled = !isDownloaded
                        ) {
                            Icon(
                                Icons.Filled.Download,
                                contentDescription = "Download for Offline",
                                tint = if (isDownloaded) MaterialTheme.colorScheme.secondary else LocalContentColor.current
                            )
                        }
                    } else if (content.contentType == ContentType.PDF) {
                        var downloading by remember(contentId) { mutableStateOf(false) }
                        var isDownloaded by remember(contentId) { mutableStateOf(SecureDownloadManager.isPdfDownloaded(context, contentId)) }
                        IconButton(
                            onClick = {
                                downloading = true
                                coroutineScope.launch {
                                    try {
                                        val file = SecureDownloadManager.downloadPdf(context, content.fileUrl, contentId)
                                        isDownloaded = file != null
                                        if (file == null) notify(context.getString(R.string.drive_pdf_error))
                                    } finally {
                                        downloading = false
                                    }
                                }
                            },
                            enabled = !isDownloaded && !downloading
                        ) {
                            if (downloading) CircularProgressIndicator(Modifier.size(22.dp)) else Icon(
                                Icons.Filled.Download,
                                contentDescription = "Download PDF for Offline",
                                tint = if (isDownloaded) MaterialTheme.colorScheme.secondary else LocalContentColor.current
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = content.description, style = MaterialTheme.typography.bodyLarge)
                Spacer(modifier = Modifier.height(16.dp))

                when (content.contentType) {
                    ContentType.PDF -> {
                        if (content.fileUrl.isBlank()) {
                            Text(
                                text = "This PDF has no file URL configured.",
                                color = MaterialTheme.colorScheme.error
                            )
                        } else {
                            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                                val localFile = remember(contentId) { SecureDownloadManager.getDownloadedPdf(context, contentId) }
                                SecurePdfViewer(
                                    contentId = contentId,
                                    pdfUrl = content.fileUrl,
                                    localFile = localFile,
                                    watermarkText = watermarkInfo
                                )
                            }
                        }
                    }
                    ContentType.VIDEO -> {
                        var showVideo by remember { mutableStateOf(true) }

                        if (showVideo && content.videoUrl.isNotBlank()) {
                            Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
                                // Top Half: Video Player
                                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                                    SecureVideoPlayer(
                                        videoUrl = content.videoUrl,
                                        watermarkText = watermarkInfo,
                                        drmLicenseUrl = content.drmLicenseUrl,
                                        onClose = { showVideo = false }
                                    )
                                }
                                // Bottom Half: Live Chat & Doubt Engine
                                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {

                                }
                            }
                        } else if (content.videoUrl.isNotBlank()) {
                            Button(onClick = { showVideo = true }) {
                                Text(stringResource(R.string.ui_play_secure_video))
                            }
                        } else {
                            Text(
                                text = "This video has no URL configured.",
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    ContentType.TEXT -> {
                        Text(text = content.textData, style = MaterialTheme.typography.bodyMedium)
                    }
                    ContentType.LIVE -> {
                        var showLive by remember { mutableStateOf(true) }

                        val videoId = YouTubeLive.videoId(content.videoUrl)
                        if (videoId != null) {
                            key(videoId) { YouTubePlayer(videoId) }
                        } else if (showLive && content.videoUrl.isNotBlank()) {
                            Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
                                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                                    val isBroadcaster = GetSession.getUserRole(context).isCreatorOrAbove
                                    LiveStreamScreen(
                                        contentId = contentId,
                                        isBroadcaster = isBroadcaster,
                                        onClose = { showLive = false }
                                    )
                                }
                                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {

                                }
                            }
                        } else if (content.videoUrl.isNotBlank()) {
                            Button(onClick = { showLive = true }) {
                                Text(stringResource(R.string.ui_join_live_class))
                            }
                        } else {
                            Text(
                                text = "This live class has no channel configured.",
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    ContentType.UNKNOWN -> {
                        Text(
                            text = "This content type isn't supported by your app version. Please update.",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // Render watermark over TEXT content (but not directly over the full screen Video Player or SecurePdfViewer to avoid double rendering)
            if (content.contentType == ContentType.TEXT) {
                DynamicWatermark(watermarkText = watermarkInfo)
            }

            // AI Doubt Solver FAB (Only for non-live content)
            if (content.contentType != ContentType.LIVE) {
                FloatingActionButton(
                    onClick = { showAiSolver = true },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp),
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = "Ask AI")
                }
            }

            // AI Bottom Sheet
            if (showAiSolver) {
                ModalBottomSheet(
                    onDismissRequest = { showAiSolver = false },
                    modifier = Modifier.fillMaxHeight(0.8f) // Occupy 80% of screen height
                ) {
                    val contextString = """
                        Content Title: ${content.title}
                        Content Description: ${content.description}
                        Content Data: ${content.textData}
                    """.trimIndent()

                    AIChatbotPanel(
                        contentContext = contextString,
                        onClose = { showAiSolver = false }
                    )
                }
            }
        }
    }
}
