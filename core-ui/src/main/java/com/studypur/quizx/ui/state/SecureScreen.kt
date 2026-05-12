package com.studypur.quizx.ui.state

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext

/**
 * Marks the host Activity's window as `FLAG_SECURE` for as long as this
 * composable is in the composition. When it leaves the composition the flag is
 * cleared so non-protected screens (login, dashboard, etc.) remain
 * screenshot-friendly for the user's own use (sharing referral codes, support
 * tickets, etc).
 *
 * Apply this *only* on screens that render paid content or content where
 * recording would defeat the purpose:
 * - SecurePdfViewer
 * - SecureVideoPlayer
 * - LiveStreamScreen
 * - TakeQuiz (mid-test)
 */
@Composable
fun SecureScreen() {
    val context = LocalContext.current
    DisposableEffect(context) {
        val window = context.findActivity()?.window
        window?.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
