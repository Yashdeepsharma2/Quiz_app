package com.studypur.quizx.auth.otp

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.studypur.quizx.api.user.GetUserApi
import com.studypur.quizx.auth.login.findActivity
import com.studypur.quizx.auth.session.SaveSession
import com.studypur.quizx.ui.state.AppMessage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val RESEND_COOLDOWN_SECONDS = 60

@Composable
fun OtpScreen(
    verificationId: String,
    phoneNumber: String,
    rememberMe: Boolean = true,
    onLoginSuccess: () -> Unit,
    onChangeNumber: () -> Unit = {}
) {
    val context = LocalContext.current
    val showMessage = AppMessage.show()
    val coroutineScope = rememberCoroutineScope()
    var otpCode by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var isResending by remember { mutableStateOf(false) }
    // Mutable so we can swap in a fresh verification id after a resend.
    var currentVerificationId by remember(verificationId) { mutableStateOf(verificationId) }
    var resendCountdown by remember { mutableIntStateOf(RESEND_COOLDOWN_SECONDS) }

    LaunchedEffect(currentVerificationId) {
        resendCountdown = RESEND_COOLDOWN_SECONDS
        while (resendCountdown > 0) {
            delay(1000)
            resendCountdown -= 1
        }
    }

    fun finishLogin(userId: String) {
        coroutineScope.launch {
            val role = GetUserApi.getUser(userId)?.roleEnum
                ?: com.studypur.quizx.auth.session.UserRole.STUDENT
            SaveSession.execute(context, userId, role, rememberMe)
            com.studypur.quizx.common.Analytics.loginSuccess("phone")
            isLoading = false
            onLoginSuccess()
        }
    }

    fun submitOtp() {
        if (otpCode.length != 6 || isLoading) return
        isLoading = true
        VerifyOtp.execute(
            code = otpCode,
            verificationId = currentVerificationId,
            phoneNumber = phoneNumber,
            onSuccess = ::finishLogin,
            onError = { exception ->
                isLoading = false
                showMessage(exception.message ?: "Verification failed")
            }
        )
    }

    fun resendOtp() {
        val activity = context.findActivity()
        if (activity == null) {
            showMessage("Activity context not found")
            return
        }
        isResending = true
        SendOtp.execute(
            activity = activity,
            phoneNumber = phoneNumber,
            onCodeSent = { newVerificationId ->
                isResending = false
                currentVerificationId = newVerificationId
                otpCode = ""
                showMessage("OTP resent.")
            },
            onVerificationCompleted = { credential ->
                // Auto-retrieved on this device — sign in immediately.
                isResending = false
                isLoading = true
                VerifyOtp.signInWithCredential(
                    credential = credential,
                    phoneNumber = phoneNumber,
                    onSuccess = ::finishLogin,
                    onError = { ex ->
                        isLoading = false
                        showMessage(ex.message ?: "Auto sign-in failed")
                    }
                )
            },
            onVerificationFailed = { exception ->
                isResending = false
                showMessage(exception.message ?: "Resend failed")
            },
            forceResend = true
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(text = "Verify OTP", style = MaterialTheme.typography.headlineMedium)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Sent to $phoneNumber",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(32.dp))

        OutlinedTextField(
            value = otpCode,
            onValueChange = { newValue ->
                val digitsOnly = newValue.filter { it.isDigit() }.take(6)
                otpCode = digitsOnly
                if (digitsOnly.length == 6) submitOtp()
            },
            label = { Text("6-Digit OTP") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            enabled = !isLoading
        )

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = ::submitOtp,
            modifier = Modifier.fillMaxWidth(),
            enabled = otpCode.length == 6 && !isLoading
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp
                )
            } else {
                Text("Verify")
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (resendCountdown > 0) {
            Text(
                text = "Resend in ${resendCountdown}s",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            TextButton(onClick = ::resendOtp, enabled = !isResending && !isLoading) {
                Text(if (isResending) "Resending..." else "Resend OTP")
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        TextButton(onClick = onChangeNumber, enabled = !isLoading) {
            Text("Change number")
        }
    }
}
