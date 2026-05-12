package com.studypur.quizx.ui.state

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Single app-wide snackbar host. Provided by [LocalAppSnackbarHost] from
 * MainActivity so any screen can call `AppMessage.show(...)` without
 * threading a host through nav callbacks.
 *
 * Why a CompositionLocal: Toasts are easy to fire-and-forget from any
 * context, and the goal here is to preserve that ergonomics while gaining
 * Material 3 snackbar styling, accessibility (TalkBack reads the message),
 * and theme adaptation.
 */
val LocalAppSnackbarHost = compositionLocalOf<SnackbarHostState> {
    error("LocalAppSnackbarHost not provided — wrap your composition in MainActivity.")
}

/**
 * Severity tag for [AppMessage.show]. Drives default duration:
 *
 * - [INFO]    — neutral confirmation, transient, [SnackbarDuration.Short]
 * - [SUCCESS] — same duration as INFO; kept distinct so consumers can
 *               style differently if they choose to subclass the host
 * - [WARNING] — visible long enough to read but not blocking,
 *               [SnackbarDuration.Long]
 * - [ERROR]   — longest auto-dismiss, [SnackbarDuration.Long]; for
 *               truly blocking errors that need a user action, pass
 *               [SnackbarDuration.Indefinite] explicitly with an
 *               action label
 */
enum class MessageKind { INFO, SUCCESS, WARNING, ERROR }

private fun MessageKind.defaultDuration(): SnackbarDuration = when (this) {
    MessageKind.INFO, MessageKind.SUCCESS -> SnackbarDuration.Short
    MessageKind.WARNING, MessageKind.ERROR -> SnackbarDuration.Long
}

/**
 * Convenience wrapper. Use this inside @Composable functions:
 *
 *   val show = AppMessage.show()
 *   show("Saved.")                              // INFO + Short
 *   show("Couldn't load batch.", MessageKind.ERROR)
 */
object AppMessage {

    /**
     * Returns a callable that posts an INFO-severity snackbar in the
     * current composition's scope. Same single-arg signature as the
     * legacy implementation, so existing `show("Saved.")` call sites
     * keep working with no refactor.
     *
     * For error / warning severity (longer duration), call
     * [showWithKind] or use the convenience [showError] / [showWarning]
     * helpers.
     */
    @Composable
    fun show(): (message: String) -> Unit {
        val full = showWithKind()
        return { message -> full(message, MessageKind.INFO) }
    }

    /**
     * Like [show], but the returned lambda takes a [MessageKind] which
     * drives duration:
     *
     *   val showWithKind = AppMessage.showWithKind()
     *   showWithKind("Couldn't load batch.", MessageKind.ERROR) // Long
     *   showWithKind("Saved.", MessageKind.INFO)                // Short
     */
    @Composable
    fun showWithKind(): (message: String, kind: MessageKind) -> Unit {
        val host = LocalAppSnackbarHost.current
        val scope = remember { kotlinx.coroutines.MainScope() }
        return { message, kind ->
            scope.launch {
                host.showSnackbar(
                    message = message,
                    duration = kind.defaultDuration()
                )
            }
        }
    }

    /**
     * Convenience: posts a [MessageKind.ERROR] snackbar (Long duration)
     * so the user has time to read what went wrong.
     */
    @Composable
    fun showError(): (message: String) -> Unit {
        val full = showWithKind()
        return { message -> full(message, MessageKind.ERROR) }
    }

    /**
     * Convenience: posts a [MessageKind.WARNING] snackbar (Long
     * duration) for non-blocking warnings.
     */
    @Composable
    fun showWarning(): (message: String) -> Unit {
        val full = showWithKind()
        return { message -> full(message, MessageKind.WARNING) }
    }

    /**
     * Coroutine-friendly variant for non-Composable call sites that already
     * have a [CoroutineScope]. Returns the user's response (Dismissed /
     * ActionPerformed) so callers can branch on it.
     */
    suspend fun showFromScope(
        host: SnackbarHostState,
        message: String,
        actionLabel: String? = null,
        duration: SnackbarDuration = SnackbarDuration.Short
    ): SnackbarResult = host.showSnackbar(
        message = message,
        actionLabel = actionLabel,
        duration = duration
    )

    /**
     * Plain helper for non-Composable call sites that just want fire-and-
     * forget. Pass the scope you already have (viewModelScope, etc.).
     * Defaults to [SnackbarDuration.Short]; pass a custom duration for
     * errors that should stay visible longer.
     */
    fun showInScope(
        scope: CoroutineScope,
        host: SnackbarHostState,
        message: String,
        duration: SnackbarDuration = SnackbarDuration.Short
    ) {
        scope.launch { host.showSnackbar(message, duration = duration) }
    }
}
