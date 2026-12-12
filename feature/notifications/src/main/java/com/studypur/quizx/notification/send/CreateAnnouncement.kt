package com.studypur.quizx.notification.send

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.ui.state.AppMessage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateAnnouncement(
    onAnnouncementCreated: () -> Unit,
    viewModel: CreateAnnouncementViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val showMessage = AppMessage.show()
    var title by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    var targetType by remember { mutableStateOf("ALL") }
    var targetTypeExpanded by remember { mutableStateOf(false) }
    val targetTypeOptions = listOf("ALL", "BATCH", "EXAM")

    var targetId by remember { mutableStateOf("") }
    val isSaving = state.isSubmitting

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(stringResource(R.string.ui_create_announcement), style = MaterialTheme.typography.headlineMedium)
        Spacer(modifier = Modifier.height(24.dp))

        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text(stringResource(R.string.ui_title)) },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = message,
            onValueChange = { message = it },
            label = { Text(stringResource(R.string.ui_message)) },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3
        )
        Spacer(modifier = Modifier.height(8.dp))

        ExposedDropdownMenuBox(
            expanded = targetTypeExpanded,
            onExpandedChange = { targetTypeExpanded = !targetTypeExpanded }
        ) {
            OutlinedTextField(
                value = targetType,
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.ui_target_type)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = targetTypeExpanded) },
                colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                modifier = Modifier.fillMaxWidth().menuAnchor()
            )
            ExposedDropdownMenu(
                expanded = targetTypeExpanded,
                onDismissRequest = { targetTypeExpanded = false }
            ) {
                targetTypeOptions.forEach { selectionOption ->
                    DropdownMenuItem(
                        text = { Text(selectionOption) },
                        onClick = {
                            targetType = selectionOption
                            targetTypeExpanded = false
                        }
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))

        if (targetType != "ALL") {
            OutlinedTextField(
                value = targetId,
                onValueChange = { targetId = it },
                label = { Text(stringResource(R.string.ui_target_id_e_g_batchid)) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = {
                viewModel.publish(
                    title = title,
                    message = message,
                    targetType = targetType,
                    targetId = targetId,
                    onPublished = onAnnouncementCreated,
                    onMessage = { showMessage(it) }
                )
            },
            enabled = !isSaving && title.isNotBlank() && message.isNotBlank() &&
                (targetType == "ALL" || targetId.isNotBlank()),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isSaving) "Publishing..." else "Publish Announcement")
        }
    }
}
