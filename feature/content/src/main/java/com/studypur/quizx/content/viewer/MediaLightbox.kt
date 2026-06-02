package com.studypur.quizx.content.viewer

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.studypur.quizx.content.utils.MediaUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaLightbox(
    mediaUrl: String,
    mediaType: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    // Fallback intent for non-image types
    val openInBrowser = {
        val fallbackUrl = if (mediaType == "VOICE") {
            MediaUtils.getVoiceBrowserFallbackUrl(mediaUrl, "audio/mp3") // Defaulting MIME type assumption for fallback
        } else {
            mediaUrl
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl))
        context.startActivity(intent)
    }

    DialogContent(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            TopAppBar(
                title = { Text("Media Viewer", color = Color.White) },
                navigationIcon = {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White)
                    }
                },
                actions = {
                    IconButton(onClick = openInBrowser) {
                        Icon(Icons.Filled.OpenInBrowser, contentDescription = "Open in Browser", tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )

            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (mediaType == "IMAGE") {
                    AsyncImage(
                        model = mediaUrl,
                        contentDescription = "Image Preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Preview not supported for $mediaType", color = Color.White)
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = openInBrowser) {
                            Text("Open in Browser")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DialogContent(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        content()
    }
}
