package com.studypur.quizx.auth.login

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.studypur.quizx.auth.otp.OtpScreen
import com.studypur.quizx.core.ui.R

@Composable
fun AuthGate(vm: AuthViewModel, activity: android.app.Activity) {
    val state by vm.state.collectAsState()
    val phone by vm.phone.collectAsState()
    var recovery by remember { mutableStateOf(false) }
    if (state.access == Access.SIGNED_OUT) {
        BackHandler(enabled = state.busy || recovery || phone != null) {
            if (!state.busy) { vm.clearPhone(); recovery = false }
        }
        when {
            phone != null -> OtpScreen(vm, activity, phone.orEmpty())
            recovery -> AccountRecoveryScreen(vm) { recovery = false }
            else -> LoginScreen(vm, activity) { recovery = true }
        }
        return
    }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally) {
        val message = when (state.access) {
            Access.BLOCKED -> R.string.auth_blocked
            Access.UNAVAILABLE -> R.string.auth_unknown
            Access.EXPIRED -> R.string.auth_expired
            else -> { CircularProgressIndicator(); return@Column }
        }
        Text(stringResource(message), textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        if (state.access != Access.EXPIRED) {
            Button(onClick = vm::verify) { Text(stringResource(R.string.action_retry)) }
        }
        TextButton(onClick = vm::logout) { Text(stringResource(R.string.action_logout)) }
    }
}
