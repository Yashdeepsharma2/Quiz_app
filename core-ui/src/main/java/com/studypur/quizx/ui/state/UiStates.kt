package com.studypur.quizx.ui.state

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * A centred spinner for screens that are still loading their first batch of data.
 */
@Composable
fun LoadingState(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator()
    }
}

/**
 * Friendly empty state with optional call-to-action. Use when a query returned
 * zero results successfully (not an error).
 */
@Composable
fun EmptyState(
    title: String,
    description: String? = null,
    icon: ImageVector = Icons.Outlined.Inbox,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    StateScaffold(modifier = modifier, icon = icon, title = title, description = description) {
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onAction) { Text(actionLabel) }
        }
    }
}

/**
 * Error state shown when a load fails. If [isOffline] is true the visual hints
 * at connectivity rather than a generic error so users know to retry once
 * they are back online.
 */
@Composable
fun ErrorState(
    title: String = "Something went wrong",
    description: String? = null,
    isOffline: Boolean = false,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val resolvedIcon = if (isOffline) Icons.Outlined.CloudOff else Icons.Outlined.ErrorOutline
    val resolvedTitle = if (isOffline) "You're offline" else title
    val resolvedDescription = description
        ?: if (isOffline) "Check your connection and try again." else "Please try again in a moment."
    StateScaffold(modifier = modifier, icon = resolvedIcon, title = resolvedTitle, description = resolvedDescription) {
        if (onRetry != null) {
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onRetry) { Text("Retry") }
        }
    }
}

@Composable
private fun StateScaffold(
    modifier: Modifier,
    icon: ImageVector,
    title: String,
    description: String?,
    content: @Composable () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.height(48.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        if (description != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
        content()
    }
}

/**
 * Common UI phase for screens loading a single remote resource. Use [Idle] only
 * when nothing has been requested yet (rare); most screens jump straight to
 * [Loading] in their initial composition.
 */
sealed interface LoadPhase<out T> {
    data object Idle : LoadPhase<Nothing>
    data object Loading : LoadPhase<Nothing>
    data class Success<T>(val data: T) : LoadPhase<T>
    data class Failure(val error: Throwable, val isOffline: Boolean = false) : LoadPhase<Nothing>
}
