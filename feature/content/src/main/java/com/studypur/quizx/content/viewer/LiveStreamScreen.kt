package com.studypur.quizx.content.viewer

import android.Manifest
import android.content.pm.PackageManager
import android.view.SurfaceView
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.studypur.quizx.api.agora.AgoraTokenApi
import com.studypur.quizx.common.Logger
import com.studypur.quizx.ui.state.AppMessage
import io.agora.rtc2.*
import io.agora.rtc2.video.VideoCanvas

@Composable
fun LiveStreamScreen(
    /**
     * Content document id. The server resolves this to the canonical
     * channel name + a short-lived Agora token, so the client never has
     * to hold the App ID or App Certificate.
     */
    contentId: String,
    isBroadcaster: Boolean,
    onClose: () -> Unit
) {
    com.studypur.quizx.ui.state.SecureScreen()
    val context = LocalContext.current
    val showMessage = AppMessage.show()
    var rtcEngine by remember { mutableStateOf<RtcEngine?>(null) }
    var hasPermissions by remember { mutableStateOf(false) }

    // State for local controls
    var isMuted by remember { mutableStateOf(false) }
    var isVideoEnabled by remember { mutableStateOf(true) }

    // Broadcaster's local video container
    var localSurfaceView by remember { mutableStateOf<android.view.SurfaceView?>(null) }

    // Audience's remote video container
    var remoteSurfaceView by remember { mutableStateOf<android.view.SurfaceView?>(null) }
    var remoteUid by remember { mutableStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val audioGranted = permissions[Manifest.permission.RECORD_AUDIO] ?: false
        val cameraGranted = permissions[Manifest.permission.CAMERA] ?: false
        hasPermissions = if (isBroadcaster) (audioGranted && cameraGranted) else audioGranted
    }

    LaunchedEffect(Unit) {
        val permissionsToRequest = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (isBroadcaster) permissionsToRequest.add(Manifest.permission.CAMERA)

        val ungranted = permissionsToRequest.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }

        if (ungranted.isEmpty()) {
            hasPermissions = true
        } else {
            permissionLauncher.launch(ungranted.toTypedArray())
        }
    }

    // Fetch a server-issued Agora token before joining the channel. The
    // token is channel-scoped, role-scoped, and expires in ~2h. The Cloud
    // Function also returns the App ID so we don't bundle it in the APK.
    LaunchedEffect(hasPermissions, contentId, isBroadcaster) {
        if (!hasPermissions) return@LaunchedEffect

        val role = if (isBroadcaster) AgoraTokenApi.Role.PUBLISHER
                   else AgoraTokenApi.Role.AUDIENCE
        val credsResult = AgoraTokenApi.fetch(contentId, role)
        val creds = credsResult.getOrElse { e ->
            Logger.e("LiveStream", "getAgoraToken failed", e)
            showMessage(e.message ?: "Couldn't join the live class. Try again.")
            return@LaunchedEffect
        }

        try {
            val config = RtcEngineConfig()
            config.mContext = context
            config.mAppId = creds.appId
            config.mEventHandler = object : IRtcEngineEventHandler() {
                override fun onUserJoined(uid: Int, elapsed: Int) {
                    if (!isBroadcaster && remoteUid == 0) {
                        remoteUid = uid
                    }
                }
                override fun onUserOffline(uid: Int, reason: Int) {
                    if (uid == remoteUid) {
                        remoteUid = 0
                    }
                }
            }

            rtcEngine = RtcEngine.create(config)

            rtcEngine?.setChannelProfile(Constants.CHANNEL_PROFILE_LIVE_BROADCASTING)
            if (isBroadcaster) {
                rtcEngine?.setClientRole(Constants.CLIENT_ROLE_BROADCASTER)
                rtcEngine?.enableVideo()
                rtcEngine?.startPreview()
            } else {
                rtcEngine?.setClientRole(Constants.CLIENT_ROLE_AUDIENCE)
                rtcEngine?.enableVideo()
            }

            // Token-authenticated join. Agora ignores empty token mode in
            // production; using a signed token here is the only way the
            // server-side App Certificate adds value.
            rtcEngine?.joinChannel(creds.token, creds.channelName, "", 0)

        } catch (e: Exception) {
            Logger.e("LiveStream", "engine init failed", e)
            showMessage("Error initializing Agora: ${e.message}")
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            rtcEngine?.leaveChannel()
            RtcEngine.destroy()
            rtcEngine = null
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (!hasPermissions) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        } else {
            if (isBroadcaster) {
                // Render Local Broadcaster Video
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            val surfaceView = SurfaceView(ctx)
                            surfaceView.setZOrderMediaOverlay(true)
                            addView(surfaceView)
                            localSurfaceView = surfaceView

                            rtcEngine?.setupLocalVideo(VideoCanvas(surfaceView, VideoCanvas.RENDER_MODE_HIDDEN, 0))
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    update = {
                        if (localSurfaceView != null && rtcEngine != null) {
                            rtcEngine?.setupLocalVideo(VideoCanvas(localSurfaceView, VideoCanvas.RENDER_MODE_HIDDEN, 0))
                        }
                    }
                )
            } else {
                // Render Remote Broadcaster Video for Audience
                if (remoteUid != 0) {
                    AndroidView(
                        factory = { ctx ->
                            FrameLayout(ctx).apply {
                                val surfaceView = SurfaceView(ctx)
                                addView(surfaceView)
                                remoteSurfaceView = surfaceView

                                rtcEngine?.setupRemoteVideo(VideoCanvas(surfaceView, VideoCanvas.RENDER_MODE_HIDDEN, remoteUid))
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                        update = {
                            if (remoteSurfaceView != null && remoteUid != 0) {
                                rtcEngine?.setupRemoteVideo(VideoCanvas(remoteSurfaceView, VideoCanvas.RENDER_MODE_HIDDEN, remoteUid))
                            }
                        }
                    )
                } else {
                    Text(
                        "Waiting for Creator to join...",
                        color = Color.White,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }

            // Controls Overlay
            Column(
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp)
            ) {
                if (isBroadcaster) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        IconButton(
                            onClick = {
                                isMuted = !isMuted
                                rtcEngine?.muteLocalAudioStream(isMuted)
                            },
                            modifier = Modifier.background(Color.DarkGray.copy(alpha=0.7f), shape = androidx.compose.foundation.shape.CircleShape)
                        ) {
                            Icon(if (isMuted) Icons.Default.MicOff else Icons.Default.Mic, contentDescription = "Mute", tint = Color.White)
                        }

                        IconButton(
                            onClick = {
                                isVideoEnabled = !isVideoEnabled
                                rtcEngine?.muteLocalVideoStream(!isVideoEnabled)
                            },
                            modifier = Modifier.background(Color.DarkGray.copy(alpha=0.7f), shape = androidx.compose.foundation.shape.CircleShape)
                        ) {
                            Icon(if (isVideoEnabled) Icons.Default.Videocam else Icons.Default.VideocamOff, contentDescription = "Video", tint = Color.White)
                        }
                    }
                }
            }

            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .background(Color.Red.copy(alpha = 0.8f), shape = androidx.compose.foundation.shape.CircleShape)
            ) {
                Icon(Icons.Default.Close, contentDescription = "End Stream", tint = Color.White)
            }
        }
    }
}
