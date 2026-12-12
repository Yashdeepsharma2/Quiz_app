package com.studypur.quizx.student.gamification

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.*
import android.os.Environment
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LeaderboardScreen(
    onBackClick: () -> Unit,
    viewModel: LeaderboardViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val userId = GetSession.getUserId(context).orEmpty()

    LaunchedEffect(userId) { viewModel.loadInitial(userId) }
    val state by viewModel.state.collectAsState()
    val globalLeaders = state.globalLeaders
    val batchLeaders = state.batchLeaders
    val myEnrolledBatches = state.enrolledBatches
    val selectedBatchId = state.selectedBatchId
    val isLoading = state.isLoading
    val rankProfile = state.rankProfile

    var selectedTab by remember { mutableIntStateOf(0) }
    var batchDropdownExpanded by remember { mutableStateOf(false) }

    val userRole = GetSession.getUserRole(context)
    // Only show download if looking at global (where Admin/Owner) or if looking at batch (where Admin/Owner or Creator of that batch)
    val canDownload = if (selectedTab == 0) {
        userRole.isOwner
    } else {
        userRole.isOwner || (userRole.isCreatorOrAbove && myEnrolledBatches.find { it.batchId == selectedBatchId }?.createdBy == userId)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ui_leaderboard), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (canDownload) {
                        IconButton(onClick = {
                            try {
                            val csvContent = buildString {
                                append("Rank,User,Score\n")
                                val currentList = if (selectedTab == 0) globalLeaders else batchLeaders
                                currentList.forEach { item ->
                                    append("${item.rank},${item.userName.replace(",", "")},${item.score}\n")
                                }
                            }

                            val fileName = "leaderboard_${if (selectedTab == 0) "global" else selectedBatchId ?: "batch"}.csv"

                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                                val resolver = context.contentResolver
                                val contentValues = android.content.ContentValues().apply {
                                    put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                                    put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/csv")
                                    put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                                }
                                val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
                                if (uri != null) {
                                    resolver.openOutputStream(uri)?.use { outputStream ->
                                        val writer = java.io.OutputStreamWriter(outputStream)
                                        writer.append(csvContent)
                                        writer.flush()
                                    }
                                    Toast.makeText(context, "Leaderboard saved to Downloads", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, "Could not create file", Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                                val file = java.io.File(dir, fileName)
                                file.writeText(csvContent)
                                Toast.makeText(context, "Leaderboard saved to App Downloads folder", Toast.LENGTH_LONG).show()
                            }
                            } catch (e: Exception) {
                                Toast.makeText(context, "Download failed", Toast.LENGTH_SHORT).show()
                            }
                        }) {
                            Icon(Icons.Filled.Download, contentDescription = "Download CSV")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text(stringResource(R.string.ui_global_top_10)) })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text(stringResource(R.string.ui_batch_toppers)) })
            }

            if (isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                if (selectedTab == 0) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        RankProfileCard(rankProfile)
                        LeaderboardList(leaders = globalLeaders, currentUserId = userId)
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Batch Selector
                        if (myEnrolledBatches.isEmpty()) {
                            Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                Text(stringResource(R.string.ui_you_are_not_enrolled_in_any_batches))
                            }
                        } else {
                            ExposedDropdownMenuBox(
                                expanded = batchDropdownExpanded,
                                onExpandedChange = { batchDropdownExpanded = !batchDropdownExpanded },
                                modifier = Modifier.fillMaxWidth().padding(16.dp)
                            ) {
                                val selectedBatchName = myEnrolledBatches.find { it.batchId == selectedBatchId }?.title ?: "Select Batch"
                                OutlinedTextField(
                                    value = selectedBatchName,
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text(stringResource(R.string.ui_filter_by_batch)) },
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = batchDropdownExpanded) },
                                    colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                                    modifier = Modifier.fillMaxWidth().menuAnchor()
                                )
                                ExposedDropdownMenu(
                                    expanded = batchDropdownExpanded,
                                    onDismissRequest = { batchDropdownExpanded = false }
                                ) {
                                    myEnrolledBatches.forEach { batch ->
                                        DropdownMenuItem(
                                            text = { Text(batch.title) },
                                            onClick = {
                                                viewModel.selectBatch(batch.batchId)
                                                batchDropdownExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                            LeaderboardList(leaders = batchLeaders, currentUserId = userId)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RankProfileCard(rankProfile: LeaderboardItem?) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(stringResource(R.string.ui_my_rank_profile), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            if (rankProfile == null) {
                Text(stringResource(R.string.ui_attempt_more_quizzes_to_enter_the_global_top_10), style = MaterialTheme.typography.bodyMedium)
            } else {
                Text("Global rank: #${rankProfile.rank}")
                Text("Best score: ${rankProfile.score} pts")
            }
        }
    }
}

@Composable
fun LeaderboardList(leaders: List<LeaderboardItem>, currentUserId: String) {
    if (leaders.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.ui_no_scores_available_yet), color = Color.Gray)
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(leaders) { item ->
            val isMe = item.userId == currentUserId
            val cardColor = if (isMe) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = cardColor),
                elevation = CardDefaults.cardElevation(defaultElevation = if (isMe) 4.dp else 1.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Rank Badge
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(
                                color = when (item.rank) {
                                    1 -> Color(0xFFFFD700) // Gold
                                    2 -> Color(0xFFC0C0C0) // Silver
                                    3 -> Color(0xFFCD7F32) // Bronze
                                    else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
                                },
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("${item.rank}", fontWeight = FontWeight.Bold, color = if (item.rank <= 3) Color.White else MaterialTheme.colorScheme.onSurface)
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    // Name
                    Text(
                        text = if (isMe) "${item.userName} (You)" else item.userName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (isMe) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.weight(1f)
                    )

                    // Score
                    Text(
                        text = "${item.score} pts",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
