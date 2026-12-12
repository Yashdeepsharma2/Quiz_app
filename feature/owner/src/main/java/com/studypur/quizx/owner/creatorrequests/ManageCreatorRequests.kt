package com.studypur.quizx.owner.creatorrequests

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.ui.state.LoadingState
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState

@Composable
fun ManageCreatorRequests(
    viewModel: ManageCreatorRequestsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text(stringResource(R.string.ui_pending_creator_applications), style = MaterialTheme.typography.titleLarge)
        Spacer(modifier = Modifier.height(16.dp))

        val error = state.error
        if (state.isLoading) {
            LoadingState()
        } else if (error != null) {
            ErrorState(title = stringResource(error), onRetry = viewModel::loadRequests)
        } else if (state.requests.isEmpty()) {
            EmptyState(stringResource(R.string.application_empty), actionLabel = stringResource(R.string.role_refresh),
                onAction = viewModel::loadRequests)
        } else {
            TextButton(onClick = viewModel::loadRequests) { Text(stringResource(R.string.role_refresh)) }
            LazyColumn {
                items(state.requests, key = { it.requestId }) { request ->
                    CreatorRequestItem(
                        request = request,
                        enabled = request.userId != com.studypur.quizx.auth.session.GetSession.getUserId(androidx.compose.ui.platform.LocalContext.current),
                        onApprove = { viewModel.processRequest(request.requestId, true) },
                        onReject = { viewModel.processRequest(request.requestId, false) }
                    )
                }
            }
        }
    }
}

@Composable
fun CreatorRequestItem(request: CreatorRequestModel, enabled: Boolean, onApprove: () -> Unit, onReject: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("User: ${request.displayName} (${request.userId})", style = MaterialTheme.typography.titleMedium)
            Text("Subjects: ${request.subjects}")
            Text("Experience: ${request.experience}")
            if (request.portfolioUrl.isNotBlank()) {
                Text("Portfolio: ${request.portfolioUrl}", color = MaterialTheme.colorScheme.primary)
            }
            Text("Bio: ${request.bio}")
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = enabled, onClick = onApprove) { Text(stringResource(R.string.ui_approve)) }
                OutlinedButton(enabled = enabled, onClick = onReject) { Text(stringResource(R.string.ui_reject)) }
            }
        }
    }
}
