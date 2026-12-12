package com.studypur.quizx.owner.users

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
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
import com.studypur.quizx.data.admin.AdminRepository
import com.studypur.quizx.auth.session.GetSession
import androidx.compose.ui.platform.LocalContext
import com.studypur.quizx.api.user.User
import com.studypur.quizx.auth.session.UserRole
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
    private val directory: AdminRepository,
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
        _state.update { UiState() }
        viewModelScope.launch {
            try {
                val user = directory.roleDirectory(userId).singleOrNull()
                if (user == null) {
                    _state.update { it.copy(isLoading = false, error = "User not found") }
                } else {
                    _state.update { it.copy(isLoading = false, user = user) }
                }
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false, error = "Unable to load user. Check access and retry.") }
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
                val result = functions.getHttpsCallable("updateUserRole")
                    .call(mapOf("targetUserId" to targetUserId, "newRole" to newRole.name))
                    .await()
                check((result.data as? Map<*, *>)?.get("success") == true)
                load(targetUserId)
            } catch (e: Exception) {
                _state.update { UiState(isLoading = false, error = "Role change not confirmed. Refresh before retrying.") }
            }
        }
    }

    fun toggleBlockUser(targetUserId: String, isBlocked: Boolean) {
        if (_state.value.isUpdating) return
        _state.update { it.copy(isUpdating = true, error = null, message = null) }
        viewModelScope.launch {
            try {
                functions.getHttpsCallable("adminBlockUser")
                    .call(mapOf("targetUserId" to targetUserId, "isBlocked" to isBlocked))
                    .await()
                _state.update { it.copy(isUpdating = false, message = "User ${if (isBlocked) "blocked" else "unblocked"} successfully.") }
                load(targetUserId)
            } catch (e: Exception) {
                _state.update { it.copy(isUpdating = false, error = "Failed to update block state") }
            }
        }
    }

    fun deleteUser(targetUserId: String) {
        if (_state.value.isUpdating) return
        _state.update { it.copy(isUpdating = true, error = null, message = null) }
        viewModelScope.launch {
            try {
                functions.getHttpsCallable("adminDeleteUser")
                    .call(mapOf("targetUserId" to targetUserId))
                    .await()
                _state.update { it.copy(isUpdating = false, message = "User deleted successfully.") }
                load(targetUserId)
            } catch (e: Exception) {
                _state.update { it.copy(isUpdating = false, error = "Failed to delete user") }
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
                    onChangeRole = { newRole -> viewModel.updateRole(userId, newRole) },
                    onBlockUser = { isBlocked -> viewModel.toggleBlockUser(userId, isBlocked) },
                    onDeleteUser = { viewModel.deleteUser(userId) }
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
    onChangeRole: (UserRole) -> Unit,
    onBlockUser: (Boolean) -> Unit,
    onDeleteUser: () -> Unit
) {
    val isSelf = user.userId == GetSession.getUserId(LocalContext.current)
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = user.userId, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (user.deleted) {
                    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small) {
                        Text(stringResource(R.string.ui_deleted), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(4.dp))
                    }
                }
                if (user.isBlocked) {
                    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small) {
                        Text(stringResource(R.string.ui_blocked), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(4.dp))
                    }
                }
            }
        }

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
        Text(stringResource(R.string.ui_change_role), style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(8.dp))

        UserRole.values().forEach { candidate ->
            val isCurrent = candidate == user.roleEnum
            OutlinedButton(
                enabled = !isSelf && !isUpdating && !isCurrent && !user.deleted,
                onClick = { onChangeRole(candidate) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
            ) {
                Text(if (isCurrent) "${candidate.name} (current)" else "Set ${candidate.name}")
            }
        }

        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.ui_moderation), style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(8.dp))

        OutlinedButton(
            enabled = !user.roleEnum.isOwner && !isUpdating && !user.deleted,
            onClick = { onBlockUser(!user.isBlocked) },
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = if (user.isBlocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            )
        ) {
            Text(if (user.isBlocked) "Unblock User" else "Block User")
        }

        Button(
            enabled = !user.roleEnum.isOwner && !isUpdating && !user.deleted,
            onClick = { showDeleteConfirm = true },
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError
            )
        ) {
            Text(stringResource(R.string.ui_delete_user))
        }

        if (errorMessage != null) {
            Spacer(Modifier.height(12.dp))
            Text(errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (successMessage != null) {
            Spacer(Modifier.height(12.dp))
            Text(successMessage, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
        }

        if (showDeleteConfirm) {
            AlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                title = { Text(stringResource(R.string.ui_delete_user)) },
                text = { Text(stringResource(R.string.ui_are_you_sure_you_want_to_delete_this_user_this_will)) },
                confirmButton = {
                    TextButton(onClick = {
                        showDeleteConfirm = false
                        onDeleteUser()
                    }) {
                        Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteConfirm = false }) {
                        Text(stringResource(R.string.quiz_cancel))
                    }
                }
            )
        }
    }
}
