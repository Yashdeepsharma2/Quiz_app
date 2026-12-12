package com.studypur.quizx.owner.users

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.api.user.User
import com.studypur.quizx.auth.session.UserRole
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

/**
 * Owner-only directory of users. Lists users with a search-by-uid filter and
 * surfaces their current role; tapping a row opens [UserDetails] which
 * supports role changes via the `updateUserRole` Cloud Function.
 *
 * The list query is intentionally bounded — we read up to 200 accounts. Adding pagination is a follow-up; at platform scale you'd
 * want a server-side search index (Algolia / Typesense) anyway.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ManageUsers(
    onUserClick: (String) -> Unit,
    viewModel: ManageUsersViewModel = hiltViewModel()
) {
    LaunchedEffect(Unit) { viewModel.load() }
    val state by viewModel.state.collectAsState()
    val users = state.users
    val isLoading = state.isLoading
    val loadError = state.error
    var query by remember { mutableStateOf("") }
    var roleFilter by remember { mutableStateOf<UserRole?>(null) }

    val filtered = remember(users, query, roleFilter) {
        users.filter { user ->
            val matchesQuery = query.isBlank() ||
                user.userId.contains(query, ignoreCase = true) ||
                user.phone.contains(query) ||
                user.email.contains(query, ignoreCase = true)
            val matchesRole = roleFilter == null || user.roleEnum == roleFilter
            matchesQuery && matchesRole
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text(stringResource(R.string.ui_search_by_uid_or_phone)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(16.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = roleFilter == null,
                onClick = { roleFilter = null },
                label = { Text(stringResource(R.string.ui_all)) }
            )
            UserRole.entries.forEach { role ->
                FilterChip(
                    selected = roleFilter == role,
                    onClick = { roleFilter = if (roleFilter == role) null else role },
                    label = { Text(role.name) }
                )
            }
        }

        when {
            isLoading -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LoadingState()
            }
            loadError != null -> ErrorState(
                title = "Couldn't load users",
                description = stringResource(R.string.role_retry),
                onRetry = { viewModel.load() }
            )
            filtered.isEmpty() -> EmptyState(
                title = if (query.isBlank() && roleFilter == null) "No users yet" else "No matching users",
                description = "Try a different UID, phone, email, or role."
            )
            else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(filtered, key = { it.userId }) { user ->
                    UserRow(user, onClick = { onUserClick(user.userId) })
                }
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun UserRow(user: User, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = user.userId,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                if (user.phone.isNotBlank()) {
                    Text(text = user.phone, style = MaterialTheme.typography.bodySmall)
                }
            }
            RoleBadge(role = user.roleEnum)
        }
    }
}

@Composable
private fun RoleBadge(role: UserRole) {
    val (label, container, content) = when (role) {
        UserRole.OWNER -> Triple("OWNER", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
        UserRole.CREATOR -> Triple("CREATOR", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
        UserRole.STUDENT -> Triple("STUDENT", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
    }
    Surface(
        color = container,
        shape = MaterialTheme.shapes.small
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = content,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
