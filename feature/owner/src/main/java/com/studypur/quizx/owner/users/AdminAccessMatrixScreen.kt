package com.studypur.quizx.owner.users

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
                title = { Text("Admin Access Matrix") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            if (state.isLoading) {
                LoadingState()
            } else {
                Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    Column {
                        // Header row
                        Row(modifier = Modifier.padding(8.dp)) {
                            Text("Staff User ID", modifier = Modifier.width(150.dp), style = MaterialTheme.typography.titleMedium)
                            AdminPermission.values().forEach { perm ->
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
                                    AdminPermission.values().forEach { perm ->
                                        val hasPerm = profile.permissions.contains(perm.name)
                                        Checkbox(
                                            checked = hasPerm,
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
