package com.studypur.quizx.auth.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.studypur.quizx.R
import com.studypur.quizx.auth.email.SendPasswordResetEmail
import com.studypur.quizx.auth.email.SendEmailLink
import com.studypur.quizx.ui.state.AppMessage

/**
 * "Trouble signing in?" entry point reachable from [LoginScreen].
 *
 * QuizX's primary recovery path is passwordless: send a fresh magic
 * link to an email address. Password reset is also exposed for accounts
 * that have a Firebase password provider attached.
 *
 * For users who lost access to their phone AND don't have email linked,
 * we surface the support contact rather than pretending there's a
 * self-service option that doesn't exist.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountRecoveryScreen(
    onLinkSent: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val showMessage = AppMessage.show()
    var email by remember { mutableStateOf("") }
    var isWorking by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.recovery_title)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary
                ),
                navigationIcon = {
                    TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.recovery_email_heading),
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = stringResource(R.string.recovery_email_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text(stringResource(R.string.recovery_email_label)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                singleLine = true,
                enabled = !isWorking,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    val trimmed = email.trim()
                    if (trimmed.isBlank() || !trimmed.contains("@")) {
                        showMessage(context.getString(R.string.recovery_invalid_email))
                        return@Button
                    }
                    isWorking = true
                    SendEmailLink.execute(
                        context = context,
                        email = trimmed,
                        onSuccess = {
                            isWorking = false
                            showMessage(context.getString(R.string.recovery_link_sent))
                            onLinkSent()
                        },
                        onError = { e ->
                            isWorking = false
                            showMessage(e.message ?: context.getString(R.string.recovery_send_link_failed))
                        }
                    )
                },
                enabled = !isWorking,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(if (isWorking) R.string.recovery_sending else R.string.recovery_send_link))
            }
            OutlinedButton(
                onClick = {
                    val trimmed = email.trim()
                    if (trimmed.isBlank() || !trimmed.contains("@")) {
                        showMessage(context.getString(R.string.recovery_invalid_email))
                        return@OutlinedButton
                    }
                    isWorking = true
                    SendPasswordResetEmail.execute(
                        email = trimmed,
                        onSuccess = {
                            isWorking = false
                            showMessage(context.getString(R.string.recovery_password_reset_sent))
                        },
                        onError = { e ->
                            isWorking = false
                            showMessage(e.message ?: context.getString(R.string.recovery_password_reset_failed))
                        }
                    )
                },
                enabled = !isWorking,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.recovery_send_password_reset))
            }

            Spacer(Modifier.height(24.dp))

            Text(
                text = stringResource(R.string.recovery_lost_both_heading),
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                text = stringResource(R.string.recovery_lost_both_description),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
