package com.studypur.quizx.student.discovery

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.studypur.quizx.api.discovery.DiscoveryApi
import com.studypur.quizx.api.discovery.RecentActivityCache
import com.studypur.quizx.api.search.SearchApi
import com.studypur.quizx.api.user.User
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.creator.batch.Batch
import kotlinx.coroutines.launch

@Composable
fun DiscoveryScreen(
    onBatchClick: (String) -> Unit,
    onCategoryClick: (String) -> Unit = {},
    onCreatorClick: (String, String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var trendingBatches by remember { mutableStateOf<List<Batch>>(emptyList()) }
    var recommendedBatches by remember { mutableStateOf<List<Batch>>(emptyList()) }
    var creators by remember { mutableStateOf<List<User>>(emptyList()) }
    var recentActivity by remember { mutableStateOf(RecentActivityCache.getRecentActivity(context)) }

    LaunchedEffect(Unit) {
        val userId = GetSession.getUserId(context) ?: return@LaunchedEffect
        coroutineScope.launch {
            trendingBatches = DiscoveryApi.getTrendingBatches()
            recommendedBatches = DiscoveryApi.getRecommendedBatches(userId)
            creators = SearchApi.searchCreators("")
        }
    }

    LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        item {
            Text(stringResource(R.string.ui_categories), style = MaterialTheme.typography.titleLarge)
            LazyRow(modifier = Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("Govt Exams", "School", "Competitive", "IT & Software")) { category ->
                    AssistChip(
                        onClick = { onCategoryClick(category) },
                        label = { Text(category) }
                    )
                }
            }
            Divider(modifier = Modifier.padding(vertical = 8.dp))
        }

        if (recentActivity.isNotEmpty()) {
            item {
                Text(stringResource(R.string.ui_recent_activity), style = MaterialTheme.typography.titleLarge)
                LazyRow(modifier = Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(recentActivity) { activity ->
                        Card(
                            modifier = Modifier
                                .width(150.dp)
                                .clickable {
                                    if (activity.type == "BATCH") onBatchClick(activity.id)
                                },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Text(activity.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                                Text(activity.type, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                Divider(modifier = Modifier.padding(vertical = 8.dp))
            }
        }

        if (trendingBatches.isNotEmpty()) {
            item {
                Text(stringResource(R.string.ui_trending_batches), style = MaterialTheme.typography.titleLarge)
                LazyRow(modifier = Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(trendingBatches) { batch ->
                        Card(
                            modifier = Modifier
                                .width(200.dp)
                                .clickable {
                                    RecentActivityCache.addActivity(
                                        context,
                                        com.studypur.quizx.api.discovery.ActivityItem(batch.batchId, batch.title, "BATCH", System.currentTimeMillis())
                                    )
                                    onBatchClick(batch.batchId)
                                }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(batch.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                Text(batch.examName, style = MaterialTheme.typography.bodySmall)
                                Text(if (batch.isPaid) "Paid" else "Free", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                Divider(modifier = Modifier.padding(vertical = 8.dp))
            }
        }

        if (creators.isNotEmpty()) {
            item {
                Text(stringResource(R.string.ui_creators_to_follow), style = MaterialTheme.typography.titleLarge)
                LazyRow(modifier = Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(creators, key = { it.userId }) { creator ->
                        Card(
                            modifier = Modifier
                                .width(220.dp)
                                .clickable { onCreatorClick(creator.userId, creator.displayName) },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        creator.displayName.ifBlank { creator.userId },
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1
                                    )
                                    Text(creator.role, style = MaterialTheme.typography.labelSmall)
                                }
                                CreatorFollowButton(creatorId = creator.userId)
                            }
                        }
                    }
                }
                Divider(modifier = Modifier.padding(vertical = 8.dp))
            }
        }

        if (recommendedBatches.isNotEmpty()) {
            item {
                Text(stringResource(R.string.ui_recommended_for_you), style = MaterialTheme.typography.titleLarge)
            }
            items(recommendedBatches) { batch ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clickable {
                            RecentActivityCache.addActivity(
                                context,
                                com.studypur.quizx.api.discovery.ActivityItem(batch.batchId, batch.title, "BATCH", System.currentTimeMillis())
                            )
                            onBatchClick(batch.batchId)
                        }
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(batch.title, style = MaterialTheme.typography.titleMedium)
                        Text(batch.description, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                    }
                }
            }
        }
    }
}
