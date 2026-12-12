package com.studypur.quizx.student.profile

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.core.ui.R
import com.studypur.quizx.auth.session.CreatorStatus
import androidx.compose.runtime.LaunchedEffect
import com.studypur.quizx.ui.state.AppMessage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatorRequestScreen(
    serverStatus: CreatorStatus?,
    onNavigateBack: () -> Unit,
    viewModel: CreatorRequestViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val showMessage = AppMessage.show()
    val state by viewModel.state.collectAsState()

    LaunchedEffect(serverStatus) { viewModel.refresh() }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.creator_request_title)) },
                navigationIcon = {
                    TextButton(onClick = onNavigateBack) {
                        Text(stringResource(R.string.action_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val error = state.error
            if (state.isLoading) {
                CircularProgressIndicator()
                return@Column
            }
            if (error != null) {
                Text(stringResource(error), color = MaterialTheme.colorScheme.error)
                Button(onClick = viewModel::refresh) { Text(stringResource(R.string.action_retry)) }
                return@Column
            }
            state.status?.let { status ->
                val label = when (status) {
                    CreatorStatus.PENDING -> R.string.application_pending
                    CreatorStatus.APPROVED -> R.string.application_approved
                    CreatorStatus.REJECTED -> R.string.application_rejected
                }
                Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
                if (status != CreatorStatus.REJECTED) {
                    OutlinedButton(onClick = viewModel::refresh) { Text(stringResource(R.string.role_refresh)) }
                    return@Column
                }
            }
            Text(
                text = stringResource(R.string.creator_request_description),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center
            )

            OutlinedTextField(
                value = state.displayName,
                onValueChange = viewModel::onDisplayNameChange,
                label = { Text(stringResource(R.string.creator_request_display_name)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !state.isSubmitting
            )
            OutlinedTextField(
                value = state.subjects,
                onValueChange = viewModel::onSubjectsChange,
                label = { Text(stringResource(R.string.creator_request_subjects)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !state.isSubmitting
            )
            OutlinedTextField(
                value = state.experience,
                onValueChange = viewModel::onExperienceChange,
                label = { Text(stringResource(R.string.creator_request_experience)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !state.isSubmitting
            )
            OutlinedTextField(
                value = state.portfolioUrl,
                onValueChange = viewModel::onPortfolioUrlChange,
                label = { Text(stringResource(R.string.creator_request_portfolio)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !state.isSubmitting
            )
            OutlinedTextField(
                value = state.bio,
                onValueChange = viewModel::onBioChange,
                label = { Text(stringResource(R.string.creator_request_bio)) },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                enabled = !state.isSubmitting
            )

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = {
                    viewModel.submit { showMessage(context.getString(R.string.application_required)) }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.isSubmitting
            ) {
                if (state.isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(stringResource(R.string.creator_request_submit))
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            OutlinedButton(
                onClick = onNavigateBack,
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.isSubmitting
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    }
}
