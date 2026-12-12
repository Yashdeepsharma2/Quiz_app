package com.studypur.quizx.student.profile

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.ActionCodeSettings
import com.google.firebase.auth.FirebaseAuth
import com.studypur.quizx.config.AuthRedirects
import com.studypur.quizx.ui.state.AppMessage

@Composable
fun LinkEmail(
    onEmailSent: () -> Unit
) {
    val context = LocalContext.current
    val showMessage = AppMessage.show()
    var email by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(text = "Link Email", style = MaterialTheme.typography.headlineMedium)
        Spacer(modifier = Modifier.height(16.dp))
        Text(text = "Enter your email address to use for account recovery and passwordless login.", style = MaterialTheme.typography.bodyMedium)

        Spacer(modifier = Modifier.height(32.dp))

        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text(stringResource(R.string.ui_email_address)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            enabled = !isLoading
        )

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = {
                if (!isLoading && android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()) {
                    isLoading = true
                    val auth = FirebaseAuth.getInstance()
                    val user = auth.currentUser

                    if (user != null) {
                        val actionCodeSettings = ActionCodeSettings.newBuilder()
                            .setUrl(AuthRedirects.LOGIN_URL)
                            .setLinkDomain(AuthRedirects.HOST)
                            .setHandleCodeInApp(true)
                            .setAndroidPackageName(context.packageName, true, "1")
                            .build()

                        user.verifyBeforeUpdateEmail(email.trim(), actionCodeSettings)
                            .addOnCompleteListener { task ->
                                isLoading = false
                                if (task.exception is com.google.firebase.FirebaseNetworkException) {
                                    showMessage(context.getString(R.string.auth_offline_safe))
                                } else {
                                    showMessage(context.getString(R.string.auth_mail_safe))
                                    onEmailSent()
                                }
                            }
                    } else {
                        isLoading = false
                        showMessage("No authenticated user found.")
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() && !isLoading
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp
                )
            } else {
                Text(stringResource(R.string.ui_send_verification_link))
            }
        }
    }
}
