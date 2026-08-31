package com.studypur.quizx.owner.creatorrequests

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

@Composable
fun ManageCreatorRequests(
    viewModel: ManageCreatorRequestsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Pending Creator Applications", style = MaterialTheme.typography.titleLarge)
        Spacer(modifier = Modifier.height(16.dp))

        if (state.isLoading) {
            LoadingState()
        } else if (state.requests.isEmpty()) {
            EmptyState("No pending requests")
        } else {
            LazyColumn {
                items(state.requests) { request ->
                    CreatorRequestItem(
                        request = request,
                        onApprove = { viewModel.processRequest(request.requestId, true) },
                        onReject = { viewModel.processRequest(request.requestId, false) }
                    )
                }
            }
        }
    }
}

@Composable
fun CreatorRequestItem(request: CreatorRequestModel, onApprove: () -> Unit, onReject: () -> Unit) {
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
                Button(onClick = onApprove) { Text("Approve") }
                OutlinedButton(onClick = onReject) { Text("Reject") }
            }
        }
    }
}
