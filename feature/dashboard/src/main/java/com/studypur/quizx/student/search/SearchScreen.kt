package com.studypur.quizx.student.search

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.studypur.quizx.api.search.RecentSearchCache
import com.studypur.quizx.api.search.SearchApi
import com.studypur.quizx.api.search.SearchSuggestion
import com.studypur.quizx.api.search.SearchSuggestionKind
import com.studypur.quizx.api.user.User
import com.studypur.quizx.creator.batch.Batch
import com.studypur.quizx.creator.content.Content
import com.studypur.quizx.creator.quiz.TestModel
import com.google.firebase.firestore.DocumentSnapshot
import com.studypur.quizx.student.discovery.CreatorFollowButton
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

fun String.highlightMatch(query: String): androidx.compose.ui.text.AnnotatedString {
    if (query.isBlank()) return androidx.compose.ui.text.AnnotatedString(this)
    val startIndex = this.indexOf(query, ignoreCase = true)
    if (startIndex < 0) return androidx.compose.ui.text.AnnotatedString(this)

    return buildAnnotatedString {
        append(this@highlightMatch.substring(0, startIndex))
        withStyle(style = SpanStyle(background = androidx.compose.ui.graphics.Color.Yellow)) {
            append(this@highlightMatch.substring(startIndex, startIndex + query.length))
        }
        append(this@highlightMatch.substring(startIndex + query.length))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    initialQuery: String = "",
    onBatchClick: (String) -> Unit,
    onTestClick: (String) -> Unit = {},
    onContentClick: (String) -> Unit = {},
    onCreatorClick: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var query by remember { mutableStateOf(initialQuery) }
    var debouncedQuery by remember { mutableStateOf(initialQuery) }
    var searchJob by remember { mutableStateOf<Job?>(null) }

    var stateFilter by remember { mutableStateOf<String?>(null) }
    var examFilter by remember { mutableStateOf<String?>(null) }
    var isPaidFilter by remember { mutableStateOf<Boolean?>(null) }
    var sortBy by remember { mutableStateOf("latest") }

    var batches by remember { mutableStateOf<List<Batch>>(emptyList()) }
    var tests by remember { mutableStateOf<List<TestModel>>(emptyList()) }
    var contents by remember { mutableStateOf<List<Content>>(emptyList()) }
    var creators by remember { mutableStateOf<List<User>>(emptyList()) }
    var lastVisibleBatch by remember { mutableStateOf<DocumentSnapshot?>(null) }
    var lastVisibleTest by remember { mutableStateOf<DocumentSnapshot?>(null) }

    var isLoading by remember { mutableStateOf(false) }

    var recentSearches by remember { mutableStateOf(RecentSearchCache.getRecentSearches(context)) }

    /**
     * Live autocomplete suggestions. Updated by a separate debounce
     * (250ms — tighter than the main 500ms search debounce) so the
     * dropdown feels responsive while the heavier full-search query
     * waits for the user to stop typing.
     */
    var suggestions by remember { mutableStateOf<List<SearchSuggestion>>(emptyList()) }
    var suggestionJob by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(query) {
        suggestionJob?.cancel()
        if (query.trim().length < 2) {
            suggestions = emptyList()
        } else {
            suggestionJob = coroutineScope.launch {
                delay(250)
                suggestions = SearchApi.getSuggestions(query)
            }
        }
    }

    fun performSearch(isLoadMore: Boolean = false) {
        if (debouncedQuery.isNotBlank() || stateFilter != null || examFilter != null || isPaidFilter != null) {
            if (!isLoadMore && debouncedQuery.isNotBlank()) {
                com.studypur.quizx.common.Analytics.search(debouncedQuery)
            }
            coroutineScope.launch {
                isLoading = true
                val batchResult = SearchApi.searchBatches(
                    queryText = debouncedQuery,
                    stateFilter = stateFilter,
                    examFilter = examFilter,
                    isPaidFilter = isPaidFilter,
                    sortBy = sortBy,
                    lastVisible = if (isLoadMore) lastVisibleBatch else null
                )
                val testResult = SearchApi.searchTests(
                    queryText = debouncedQuery,
                    stateFilter = stateFilter,
                    examFilter = examFilter,
                    isPaidFilter = isPaidFilter,
                    sortBy = sortBy,
                    lastVisible = if (isLoadMore) lastVisibleTest else null
                )
                val creatorResult = if (isLoadMore) {
                    emptyList()
                } else {
                    SearchApi.searchCreators(debouncedQuery)
                }
                val contentResult = if (isLoadMore) {
                    emptyList()
                } else {
                    SearchApi.searchContents(debouncedQuery)
                }

                if (isLoadMore) {
                    batches = batches + batchResult.first
                    tests = tests + testResult.first
                } else {
                    batches = batchResult.first
                    tests = testResult.first
                    contents = contentResult
                    creators = creatorResult
                }

                lastVisibleBatch = batchResult.second
                lastVisibleTest = testResult.second
                isLoading = false
            }
        } else {
            batches = emptyList()
            tests = emptyList()
            contents = emptyList()
            creators = emptyList()
            lastVisibleBatch = null
            lastVisibleTest = null
        }
    }

    // Debounce effect
    LaunchedEffect(query) {
        searchJob?.cancel()
        if (query.isBlank()) {
            batches = emptyList()
            tests = emptyList()
            contents = emptyList()
            creators = emptyList()
            debouncedQuery = ""
        } else {
            searchJob = coroutineScope.launch {
                delay(500)
                debouncedQuery = query
                RecentSearchCache.addSearchQuery(context, query)
                recentSearches = RecentSearchCache.getRecentSearches(context)
            }
        }
    }

    // Search effect
    LaunchedEffect(debouncedQuery, stateFilter, examFilter, isPaidFilter, sortBy) {
        performSearch(isLoadMore = false)
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text(stringResource(R.string.ui_search_batches_tests_content_creators)) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search") },
            modifier = Modifier.fillMaxWidth()
        )

        // Inline autocomplete dropdown — visible only while the user is
        // typing AND we have at least one suggestion. Hides as soon as
        // the full search results are loaded (query == debouncedQuery
        // and results non-empty) so the suggestions don't fight with
        // the result list for screen real-estate.
        val showSuggestions = suggestions.isNotEmpty() &&
            (query != debouncedQuery || (batches.isEmpty() && tests.isEmpty() && contents.isEmpty() && creators.isEmpty()))
        if (showSuggestions) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.small
            ) {
                Column {
                    suggestions.forEach { s ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    when (s.kind) {
                                        SearchSuggestionKind.BATCH -> onBatchClick(s.id)
                                        SearchSuggestionKind.TEST -> onTestClick(s.id)
                                        SearchSuggestionKind.CONTENT -> onContentClick(s.id)
                                        SearchSuggestionKind.CREATOR -> onCreatorClick(s.id)
                                    }
                                    RecentSearchCache.addSearchQuery(context, s.title)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = s.title,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = when (s.kind) {
                                    SearchSuggestionKind.BATCH -> "Batch"
                                    SearchSuggestionKind.TEST -> "Test"
                                    SearchSuggestionKind.CONTENT -> "Content"
                                    SearchSuggestionKind.CREATOR -> "Creator"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        var sortExpanded by remember { mutableStateOf(false) }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.ui_filters_sorting), style = MaterialTheme.typography.labelLarge)
            Box {
                TextButton(onClick = { sortExpanded = true }) {
                    Text("Sort: $sortBy")
                }
                DropdownMenu(
                    expanded = sortExpanded,
                    onDismissRequest = { sortExpanded = false }
                ) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.ui_latest)) }, onClick = { sortBy = "latest"; sortExpanded = false })
                    DropdownMenuItem(text = { Text(stringResource(R.string.ui_popular)) }, onClick = { sortBy = "popular"; sortExpanded = false })
                    DropdownMenuItem(text = { Text(stringResource(R.string.ui_price_low_high)) }, onClick = { sortBy = "price_asc"; sortExpanded = false })
                    DropdownMenuItem(text = { Text(stringResource(R.string.ui_price_high_low)) }, onClick = { sortBy = "price_desc"; sortExpanded = false })
                }
            }
        }

        // Filters
        LazyRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FilterChip(
                    selected = isPaidFilter == false,
                    onClick = { isPaidFilter = if (isPaidFilter == false) null else false },
                    label = { Text(stringResource(R.string.ui_free)) }
                )
            }
            item {
                FilterChip(
                    selected = isPaidFilter == true,
                    onClick = { isPaidFilter = if (isPaidFilter == true) null else true },
                    label = { Text(stringResource(R.string.ui_paid)) }
                )
            }
            item {
                FilterChip(
                    selected = stateFilter == "NY",
                    onClick = { stateFilter = if (stateFilter == "NY") null else "NY" },
                    label = { Text("NY") }
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = stateFilter.orEmpty(),
                onValueChange = { stateFilter = it.trim().ifBlank { null } },
                label = { Text(stringResource(R.string.ui_state)) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = examFilter.orEmpty(),
                onValueChange = { examFilter = it.trim().ifBlank { null } },
                label = { Text(stringResource(R.string.ui_exam)) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (query.isBlank() && batches.isEmpty() && tests.isEmpty() && contents.isEmpty() && creators.isEmpty()) {
            if (recentSearches.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.ui_recent_searches), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = {
                        RecentSearchCache.clearAll(context)
                        recentSearches = emptyList()
                    }) {
                        Text(stringResource(R.string.ui_clear_all))
                    }
                }
                LazyColumn {
                    items(recentSearches) { recent ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = recent,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { query = recent }
                                    .padding(vertical = 8.dp)
                            )
                            IconButton(
                                onClick = {
                                    RecentSearchCache.removeSearchQuery(context, recent)
                                    recentSearches = RecentSearchCache.getRecentSearches(context)
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Remove from recent searches"
                                )
                            }
                        }
                    }
                }
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.ui_search_for_batches_tests_content_creators_exams_or))
                }
            }
        } else if (isLoading && batches.isEmpty() && tests.isEmpty() && contents.isEmpty() && creators.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (batches.isEmpty() && tests.isEmpty() && contents.isEmpty() && creators.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.ui_no_results_found_try_adjusting_filters_or_query))
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(creators, key = { it.userId }) { creator ->
                    CreatorResultCard(
                        creator = creator,
                        query = debouncedQuery,
                        onCreatorClick = onCreatorClick
                    )
                }
                items(contents, key = { it.contentId }) { content ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable { onContentClick(content.contentId) },
                        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = buildAnnotatedString { append("Content: "); append(content.title.highlightMatch(debouncedQuery)) },
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(content.type, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                items(batches) { batch ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable {
                                com.studypur.quizx.api.discovery.RecentActivityCache.addActivity(
                                    context,
                                    com.studypur.quizx.api.discovery.ActivityItem(batch.batchId, batch.title, "BATCH")
                                )
                                onBatchClick(batch.batchId)
                            },
                        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(text = buildAnnotatedString { append("Batch: "); append(batch.title.highlightMatch(debouncedQuery)) }, style = MaterialTheme.typography.titleMedium)
                            Text(text = buildAnnotatedString { append("Exam: "); append(batch.examName.highlightMatch(debouncedQuery)) }, style = MaterialTheme.typography.bodyMedium)
                            Text(text = if (batch.isPaid) "Paid" else "Free", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                items(tests) { test ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable {
                                com.studypur.quizx.api.discovery.RecentActivityCache.addActivity(
                                    context,
                                    com.studypur.quizx.api.discovery.ActivityItem(test.testId, test.title, "TEST")
                                )
                                onTestClick(test.testId)
                            },
                        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(text = buildAnnotatedString { append("Test: "); append(test.title.highlightMatch(debouncedQuery)) }, style = MaterialTheme.typography.titleMedium)
                            Text(text = buildAnnotatedString { append("Exam: "); append(test.examName.highlightMatch(debouncedQuery)) }, style = MaterialTheme.typography.bodyMedium)
                            Text(text = if (test.isPaid) "Paid" else "Free", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                if (lastVisibleBatch != null || lastVisibleTest != null) {
                    item {
                        Button(
                            onClick = { performSearch(isLoadMore = true) },
                            modifier = Modifier.fillMaxWidth().padding(16.dp)
                        ) {
                            Text(if (isLoading) "Loading..." else "Load More")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreatorResultCard(
    creator: User,
    query: String,
    onCreatorClick: (String) -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable { onCreatorClick(creator.userId) },
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                val displayName = creator.displayName.ifBlank { creator.userId }
                Text(
                    text = buildAnnotatedString { append("Creator: "); append(displayName.highlightMatch(query)) },
                    style = MaterialTheme.typography.titleMedium
                )
                if (creator.email.isNotBlank()) {
                    Text(creator.email, style = MaterialTheme.typography.bodySmall)
                }
            }
            CreatorFollowButton(creatorId = creator.userId)
        }
    }
}
