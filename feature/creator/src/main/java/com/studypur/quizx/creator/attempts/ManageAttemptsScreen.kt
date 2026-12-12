package com.studypur.quizx.creator.attempts

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.ui.state.AppMessage
import com.studypur.quizx.ui.state.LoadingState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageAttemptsScreen(
    testId: String,
    onBack: () -> Unit,
    viewModel: ManageAttemptsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val showMessage = AppMessage.show()

    LaunchedEffect(testId) {
        viewModel.loadRecentAttempts(testId)
    }

    var selectedUserId by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ui_manage_attempts)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            Text(stringResource(R.string.ui_reset_manage_student_attempts), style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(16.dp))

            // Dropdown to prefill identifier from recent attempts
            ExposedDropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { expanded = !expanded }
            ) {
                OutlinedTextField(
                    value = selectedUserId,
                    onValueChange = { selectedUserId = it },
                    label = { Text(stringResource(R.string.ui_student_identifier_user_id)) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                    colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor()
                )

                ExposedDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    val uniqueUsers = state.attempts.map { it.userId }.distinct()
                    if (uniqueUsers.isEmpty()) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.ui_no_recent_attempts_found)) },
                            onClick = { expanded = false }
                        )
                    } else {
                        uniqueUsers.forEach { uid ->
                            DropdownMenuItem(
                                text = { Text(uid) },
                                onClick = {
                                    selectedUserId = uid
                                    expanded = false
                                }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            if (state.isLoading) {
                LoadingState(modifier = Modifier.fillMaxSize())
            } else {
                val filteredAttempts = if (selectedUserId.isNotBlank()) {
                    state.attempts.filter { it.userId.contains(selectedUserId, ignoreCase = true) }
                } else {
                    state.attempts
                }

                if (filteredAttempts.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.ui_no_attempts_found))
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(filteredAttempts, key = { it.attemptId }) { attempt ->
                            val dateStr = SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault()).format(Date(attempt.lastSavedAt))
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("User: ${attempt.userId}", style = MaterialTheme.typography.bodyMedium)
                                        Text("Status: ${attempt.status}", style = MaterialTheme.typography.bodySmall)
                                        Text("Last Saved: $dateStr", style = MaterialTheme.typography.bodySmall)
                                    }
                                    IconButton(
                                        onClick = {
                                            viewModel.deleteAttempt(attempt.attemptId) {
                                                showMessage("Attempt reset successfully")
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = "Reset/Delete Attempt", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
