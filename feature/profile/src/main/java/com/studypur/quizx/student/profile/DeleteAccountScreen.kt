package com.studypur.quizx.student.profile

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.auth.otp.SendOtp
import com.studypur.quizx.common.Logger
import com.studypur.quizx.ui.state.AppMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Account deletion flow with re-authentication. Steps:
 *   1. User opens this screen and reads the consequences.
 *   2. Tap "Send OTP" — we trigger a phone re-auth.
 *   3. User enters the OTP. We sign in with that credential (which refreshes
 *      Firebase's `auth_time` claim).
 *   4. App calls `deleteMyAccount` Cloud Function which checks `auth_time`
 *      is fresh, scrubs PII, deletes ephemeral docs, and deletes the auth user.
 *   5. On success we route to login.
 *
 * Re-auth here is mandatory: Firebase Auth requires recent sign-in for
 * destructive operations, and Play Store's account-deletion policy expects
 * the user to confirm intent. The 5-minute freshness window is enforced
 * server-side (see deleteMyAccount).
 */
@HiltViewModel
class DeleteAccountViewModel @Inject constructor(
    private val functions: FirebaseFunctions
) : ViewModel() {

    enum class Step { CONFIRM, AWAITING_OTP, DELETING, DONE }

    data class UiState(
        val step: Step = Step.CONFIRM,
        val verificationId: String? = null,
        val phoneNumber: String? = null,
        val isWorking: Boolean = false,
        val error: String? = null
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun startReauth(activity: android.app.Activity) {
        if (_state.value.isWorking) return
        val phone = FirebaseAuth.getInstance().currentUser?.phoneNumber
        if (phone.isNullOrBlank()) {
            _state.update {
                it.copy(error = "This account doesn't have a verifiable phone number. Email support@studypur.com to delete it.")
            }
            return
        }
        _state.update { it.copy(isWorking = true, error = null, phoneNumber = phone) }
        SendOtp.execute(
            activity = activity,
            phoneNumber = phone,
            onCodeSent = { verificationId ->
                _state.update {
                    it.copy(
                        isWorking = false,
                        step = Step.AWAITING_OTP,
                        verificationId = verificationId
                    )
                }
            },
            onVerificationCompleted = { credential ->
                // Auto-retrieved (Google Play SMS auto-verify) — finish flow.
                completeReauthAndDelete(credential)
            },
            onVerificationFailed = { e ->
                Logger.e("DeleteAccountVM", "send otp failed", e)
                _state.update { it.copy(isWorking = false, error = e.message ?: "Failed to send OTP") }
            }
        )
    }

    fun submitOtp(code: String) {
        val verificationId = _state.value.verificationId ?: return
        val credential = PhoneAuthProvider.getCredential(verificationId, code.trim())
        completeReauthAndDelete(credential)
    }

    private fun completeReauthAndDelete(credential: PhoneAuthCredential) {
        if (_state.value.isWorking) return
        val user = FirebaseAuth.getInstance().currentUser ?: run {
            _state.update { it.copy(error = "Not signed in.") }
            return
        }
        _state.update { it.copy(isWorking = true, error = null, step = Step.DELETING) }
        viewModelScope.launch {
            try {
                user.reauthenticate(credential).await()
                functions.getHttpsCallable("deleteMyAccount")
                    .call(emptyMap<String, Any?>())
                    .await()
                _state.update { it.copy(isWorking = false, step = Step.DONE) }
            } catch (e: Exception) {
                Logger.e("DeleteAccountVM", "delete failed", e)
                _state.update {
                    it.copy(
                        isWorking = false,
                        step = Step.AWAITING_OTP,
                        error = e.message ?: "Failed to delete account"
                    )
                }
            }
        }
    }
}

@Composable
fun DeleteAccountScreen(
    onDeleted: () -> Unit,
    onCancel: () -> Unit,
    viewModel: DeleteAccountViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    val state by viewModel.state.collectAsState()
    val showMessage = AppMessage.show()

    LaunchedEffect(state.step) {
        if (state.step == DeleteAccountViewModel.Step.DONE) {
            showMessage("Account deleted.")
            onDeleted()
        }
    }

    var showFinalConfirm by remember { mutableStateOf(false) }
    var otp by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Delete account",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.error
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "This is permanent. We will:",
            style = MaterialTheme.typography.bodyMedium
        )
        Text(stringResource(R.string.ui_remove_your_profile_bookmarks_notes_and_gamificatio), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.ui_cancel_any_active_sessions_on_other_devices), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.ui_sign_you_out_everywhere), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Some records — payment receipts and results — are kept for 7 years for legal and tax compliance. After deletion they cannot be linked back to a real person.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(16.dp))

        when (state.step) {
            DeleteAccountViewModel.Step.CONFIRM -> {
                Button(
                    onClick = { showFinalConfirm = true },
                    enabled = !state.isWorking,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.ui_continue)) }

                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.quiz_cancel)) }
            }

            DeleteAccountViewModel.Step.AWAITING_OTP -> {
                Text(
                    text = "We sent an OTP to ${state.phoneNumber}. Enter it to confirm.",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = otp,
                    onValueChange = { otp = it.filter { c -> c.isDigit() }.take(6) },
                    label = { Text("OTP") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { viewModel.submitOtp(otp) },
                    enabled = otp.length == 6 && !state.isWorking,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.ui_confirm_and_delete)) }
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.quiz_cancel)) }
            }

            DeleteAccountViewModel.Step.DELETING -> {
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) { CircularProgressIndicator() }
                Text(
                    text = "Deleting...",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }

            DeleteAccountViewModel.Step.DONE -> {
                // Brief flash before LaunchedEffect navigates away.
                Text(stringResource(R.string.ui_account_deleted))
            }
        }

        if (state.error != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = state.error.orEmpty(),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

    if (showFinalConfirm) {
        AlertDialog(
            onDismissRequest = { showFinalConfirm = false },
            title = { Text(stringResource(R.string.ui_permanently_delete_account_confirm)) },
            text = { Text(stringResource(R.string.ui_we_will_send_a_one_time_code_to_confirm_this_is_rea)) },
            confirmButton = {
                TextButton(onClick = {
                    showFinalConfirm = false
                    if (activity != null) viewModel.startReauth(activity)
                    else AppMessage // no-op; dialog closes
                }) {
                    Text(stringResource(R.string.auth_login_send_otp), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showFinalConfirm = false }) { Text(stringResource(R.string.quiz_cancel)) }
            }
        )
    }
}
