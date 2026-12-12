package com.studypur.quizx.owner.content

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

@Composable
fun ModerateContent(viewModel: ModerateContentViewModel = hiltViewModel()) {
    LaunchedEffect(Unit) { viewModel.load() }
    val state by viewModel.state.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "Moderate Content",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(16.dp)
        )

        TabRow(selectedTabIndex = state.selectedTab) {
            Tab(selected = state.selectedTab == 0, onClick = { viewModel.selectTab(0) }, text = { Text(stringResource(R.string.ui_batches)) })
            Tab(selected = state.selectedTab == 1, onClick = { viewModel.selectTab(1) }, text = { Text(stringResource(R.string.batch_detail_quizzes)) })
        }

        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
            when {
                state.isLoading -> LoadingState()
                state.error != null && state.batches.isEmpty() && state.tests.isEmpty() -> ErrorState(
                    title = "Couldn't load content",
                    description = state.error?.message,
                    onRetry = { viewModel.load() }
                )
                state.selectedTab == 0 -> {
                    if (state.batches.isEmpty()) {
                        EmptyState(title = "No batches", description = "Nothing to moderate right now.")
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(state.batches, key = { it.batchId }) { batch ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Text(batch.title, style = MaterialTheme.typography.titleMedium)
                                        Text("Creator ID: ${batch.createdBy}")
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End
                                        ) {
                                            TextButton(onClick = { viewModel.deleteBatch(batch.batchId) }) {
                                                Text(stringResource(R.string.action_delete))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                state.selectedTab == 1 -> {
                    if (state.tests.isEmpty()) {
                        EmptyState(title = "No quizzes", description = "Nothing to moderate right now.")
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(state.tests, key = { it.testId }) { test ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Text(test.title, style = MaterialTheme.typography.titleMedium)
                                        Text("Creator ID: ${test.createdBy}")
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End
                                        ) {
                                            TextButton(onClick = { viewModel.deleteTest(test.testId) }) {
                                                Text(stringResource(R.string.action_delete))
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
    }
}
