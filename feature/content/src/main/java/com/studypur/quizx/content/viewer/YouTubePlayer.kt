package com.studypur.quizx.content.viewer

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.studypur.quizx.core.ui.R
import com.studypur.quizx.creator.content.YouTubeLive
import com.studypur.quizx.ui.state.AppMessage
import com.studypur.quizx.ui.state.SecureScreen

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun YouTubePlayer(videoId: String) {
    SecureScreen()
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val showMessage = AppMessage.show()
    val watchUrl = YouTubeLive.watchUrl(videoId)
    fun openYouTube() {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(watchUrl)))
        } catch (_: ActivityNotFoundException) {
            showMessage(context.getString(R.string.youtube_no_browser))
        }
    }

    val player = remember(context, videoId) {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (!request.isForMainFrame) return false
                    if (request.hasGesture()) openYouTube()
                    return true
                }
            }
            // Identify the Android client to the YouTube embed, not a third-party website.
            loadUrl("https://www.youtube.com/embed/$videoId?playsinline=1",
                mapOf("Referer" to "https://${context.packageName}/"))
        }
    }
    DisposableEffect(player, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> player.onResume()
                Lifecycle.Event.ON_PAUSE -> player.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    TextButton(onClick = { openYouTube() }) { Text(stringResource(R.string.youtube_open)) }
    AndroidView(
        factory = { player },
        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
        onReset = null,
        onRelease = { it.stopLoading(); it.destroy() }
    )
}
