package com.studypur.quizx.owner.users

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.functions.FirebaseFunctions
import com.studypur.quizx.api.user.GetUserApi
import com.studypur.quizx.api.user.User
import com.studypur.quizx.auth.session.UserRole
import com.studypur.quizx.common.Logger
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@HiltViewModel
class UserDetailsViewModel @Inject constructor(
    private val functions: FirebaseFunctions
) : ViewModel() {

    data class UiState(
        val isLoading: Boolean = true,
        val user: User? = null,
        val isUpdating: Boolean = false,
        val error: String? = null,
        val message: String? = null
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun load(userId: String) {
        _state.update { it.copy(isLoading = true, error = null, message = null) }
        viewModelScope.launch {
            try {
                val user = GetUserApi.getUser(userId)
                if (user == null) {
                    _state.update { it.copy(isLoading = false, error = "User not found") }
                } else {
                    _state.update { it.copy(isLoading = false, user = user) }
                }
            } catch (e: Exception) {
                Logger.e("UserDetailsVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e.message ?: "Failed to load user") }
            }
        }
    }

    /**
     * Calls the `updateUserRole` Cloud Function which is the only path that's
     * allowed to mutate `users/{uid}.role` (rules deny client direct writes
     * to that field). The function checks that caller is OWNER, applies the
     * change in a transaction, and writes a userNotification.
     */
    fun updateRole(targetUserId: String, newRole: UserRole) {
        if (_state.value.isUpdating) return
        _state.update { it.copy(isUpdating = true, error = null, message = null) }
        viewModelScope.launch {
            try {
                functions.getHttpsCallable("updateUserRole")
                    .call(mapOf("targetUserId" to targetUserId, "newRole" to newRole.name))
                    .await()
                _state.update { it.copy(isUpdating = false, message = "Role updated to ${newRole.name}.") }
                load(targetUserId)
            } catch (e: Exception) {
                Logger.e("UserDetailsVM", "updateRole failed", e)
                _state.update { it.copy(isUpdating = false, error = e.message ?: "Failed to update role") }
            }
        }
    }
}

@Composable
fun UserDetails(
    userId: String,
    viewModel: UserDetailsViewModel = hiltViewModel()
) {
    LaunchedEffect(userId) { viewModel.load(userId) }
    val state by viewModel.state.collectAsState()

    when {
        state.isLoading -> LoadingState()
        state.error != null && state.user == null -> ErrorState(
            title = "Couldn't load user",
            description = state.error,
            onRetry = { viewModel.load(userId) }
        )
        else -> {
            // Snapshot to a local val so smart-cast removes the !!.
            val user = state.user
            if (user != null) {
                UserDetailsBody(
                    user = user,
                    isUpdating = state.isUpdating,
                    errorMessage = state.error,
                    successMessage = state.message,
                    onChangeRole = { newRole -> viewModel.updateRole(userId, newRole) }
                )
            }
        }
    }
}

@Composable
private fun UserDetailsBody(
    user: User,
    isUpdating: Boolean,
    errorMessage: String?,
    successMessage: String?,
    onChangeRole: (UserRole) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text(text = user.userId, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
        if (user.phone.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(text = "Phone: ${user.phone}", style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(4.dp))
        Text(text = "Current role: ${user.roleEnum.name}", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (user.isCreatorApproved) "Creator approved" else "Not approved as creator",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(24.dp))
        Text("Change role", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(8.dp))

        UserRole.values().forEach { candidate ->
            val isCurrent = candidate == user.roleEnum
            OutlinedButton(
                enabled = !isUpdating && !isCurrent,
                onClick = { onChangeRole(candidate) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
            ) {
                Text(if (isCurrent) "${candidate.name} (current)" else "Set ${candidate.name}")
            }
        }

        if (errorMessage != null) {
            Spacer(Modifier.height(12.dp))
            Text(errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (successMessage != null) {
            Spacer(Modifier.height(12.dp))
            Text(successMessage, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
        }
    }
}
