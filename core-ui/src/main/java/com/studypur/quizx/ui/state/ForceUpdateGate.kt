package com.studypur.quizx.ui.state

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Renders the non-dismissible "update required" screen when the live
 * Remote Config min version exceeds this build's version code.
 *
 * Stays as a pure stateless Composable so it can be unit-tested without
 * the SDK; the activity-side wiring decides WHEN to show it (i.e. after
 * Remote Config activation completes) and passes the static copy in.
 *
 * Caller is responsible for resolving any string resources before
 * invoking this composable — keeps the component free of `:app` /
 * R.string dependencies so it stays in `:core-ui`.
 *
 * @param actionLabel CTA button label; defaults to a hardcoded English
 *   "Update now" so unconfigured callers still render sensibly.
 * @param onUpdateClick fired when the user taps the CTA — the activity
 *   should open the Play Store URL provided by Remote Config.
 */
@Composable
fun ForceUpdateScreen(
    title: String,
    message: String,
    actionLabel: String = "Update now",
    onUpdateClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(32.dp))
            Button(
                onClick = onUpdateClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(actionLabel)
            }
        }
    }
}
