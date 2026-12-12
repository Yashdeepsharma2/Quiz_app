package com.studypur.quizx.auth.otp

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.studypur.quizx.auth.login.AuthViewModel
import kotlinx.coroutines.delay

private const val RESEND_COOLDOWN_SECONDS = 60

@Composable
fun OtpScreen(vm: AuthViewModel, activity: android.app.Activity, phoneNumber: String) {
    val state by vm.state.collectAsState()
    val isLoading = state.busy
    val sent by vm.sent.collectAsState()
    var otpCode by remember(sent) { mutableStateOf("") }
    var resendCountdown by remember(sent) { mutableIntStateOf(RESEND_COOLDOWN_SECONDS) }
    LaunchedEffect(sent) {
        while (resendCountdown > 0) {
            delay(1000)
            resendCountdown -= 1
        }
    }
    fun submitOtp() = vm.otp(otpCode)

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
            label = { Text(stringResource(R.string.ui_6_digit_otp)) },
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
                Text(stringResource(R.string.ui_verify))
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
            TextButton(onClick = { vm.resend(activity) }, enabled = !isLoading) {
                Text(if (isLoading) "Resending..." else "Resend OTP")
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        TextButton(onClick = vm::clearPhone, enabled = !isLoading) {
            Text(stringResource(R.string.ui_change_number))
        }
    }
}
