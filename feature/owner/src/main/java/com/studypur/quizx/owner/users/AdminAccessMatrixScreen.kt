package com.studypur.quizx.owner.users

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.common.admin.AdminPermission
import com.studypur.quizx.data.admin.StaffProfile
import com.studypur.quizx.ui.state.LoadingState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminAccessMatrixScreen(
    onBack: () -> Unit,
    viewModel: AdminAccessMatrixViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ui_admin_access_matrix)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            if (state.error != null) {
                com.studypur.quizx.ui.state.ErrorState(title = stringResource(R.string.role_retry), onRetry = viewModel::load)
            } else if (state.isLoading) {
                LoadingState()
            } else if (state.staffProfiles.isEmpty()) {
                com.studypur.quizx.ui.state.EmptyState(stringResource(R.string.staff_empty),
                    actionLabel = stringResource(R.string.role_refresh), onAction = viewModel::load)
            } else {
                Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    Column {
                        // Header row
                        Row(modifier = Modifier.padding(8.dp)) {
                            Text(stringResource(R.string.ui_staff_user_id), modifier = Modifier.width(150.dp), style = MaterialTheme.typography.titleMedium)
                            AdminPermission.entries.filter { it.delegable }.forEach { perm ->
                                Text(perm.name, modifier = Modifier.width(150.dp).padding(horizontal = 4.dp), style = MaterialTheme.typography.titleSmall)
                            }
                        }

                        LazyColumn {
                            items(state.staffProfiles, key = { it.userId }) { profile ->
                                Row(
                                    modifier = Modifier.padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(profile.userId, modifier = Modifier.width(150.dp), style = MaterialTheme.typography.bodyMedium)
                                    AdminPermission.entries.filter { it.delegable }.forEach { perm ->
                                        val hasPerm = profile.permissions.contains(perm.name)
                                        Checkbox(
                                            checked = hasPerm,
                                            enabled = !state.saving,
                                            onCheckedChange = { checked ->
                                                viewModel.togglePermission(profile.userId, perm.name, checked)
                                            },
                                            modifier = Modifier.width(150.dp).padding(horizontal = 4.dp)
                                        )
                                    }
                                }
                                HorizontalDivider()
                            }
                        }
                    }
                }
            }
        }
    }
}
