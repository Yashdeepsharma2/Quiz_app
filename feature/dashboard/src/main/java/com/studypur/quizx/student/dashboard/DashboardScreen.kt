package com.studypur.quizx.student.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import android.content.Intent
import android.net.Uri
import com.studypur.quizx.R
import com.studypur.quizx.banner.HomepageBanner
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.student.purchases.CourseProgressTracker
import kotlinx.coroutines.delay
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
// kotlinx.coroutines.launch import removed; VM owns coroutines now.

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun DashboardScreen(
    onSearchClick: () -> Unit = {},
    onDiscoveryClick: () -> Unit = {},
    onProfileClick: () -> Unit = {},
    onNotificationClick: () -> Unit = {},
    onLeaderboardClick: () -> Unit = {},
    onCategoryClick: (String) -> Unit = {},
    onBatchClick: (String) -> Unit = {},
    onTestClick: (String) -> Unit = {},
    onJoinLiveClick: () -> Unit = {},
    onResumeLiveClick: (sessionId: String) -> Unit = {},
    viewModel: DashboardViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        viewModel.load()
        // Side-channel check that runs once per dashboard entry. Cheap
        // (single CF call) and only fires when the user actually owns
        // a non-ended live session, so the prompt is rare.
        viewModel.checkResumableLiveSession()
    }
    val state by viewModel.state.collectAsState()
    state.resumableLiveSession?.let { session ->
        val sessionTitle = session.testTitle.ifBlank {
            stringResource(R.string.live_resume_message_default)
        }
        AlertDialog(
            onDismissRequest = { viewModel.dismissResumePrompt() },
            title = {
                Text(
                    stringResource(R.string.live_resume_title)
                )
            },
            text = {
                Text(
                    stringResource(R.string.live_resume_message, sessionTitle
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.dismissResumePrompt()
                    onResumeLiveClick(session.sessionId)
                }) {
                    Text(
                        stringResource(R.string.live_resume_action)
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissResumePrompt() }) {
                    Text(
                        stringResource(R.string.live_resume_dismiss)
                    )
                }
            }
        )
    }
    val announcements = state.announcements
    val recommendedBatches = state.recommendedBatches
    val popularTests = state.popularTests
    val enrolledBatches = state.enrolledBatches
    val isRefreshing = state.isRefreshing
    val loadError = state.error
    val gamificationData = state.gamification

    fun triggerRefresh() = viewModel.refresh()

    val categories = listOf("SSC", "Banking", "Railway", "State Exams", "UPSC", "Defense")

    Box(modifier = Modifier.fillMaxSize()) {
    // The whole screen should be scrollable
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 80.dp) // Padding for bottom nav
    ) {
        item {
            // --- TOP BAR ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("QuizX", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)

            Row(verticalAlignment = Alignment.CenterVertically) {
                // Streak & Coin Badges
                if (gamificationData.currentStreak > 0 || gamificationData.totalCoins > 0) {
                    Row(
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.surfaceVariant, shape = CircleShape)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.dashboard_streak_format, gamificationData.currentStreak), style = MaterialTheme.typography.labelMedium, color = Color(0xFFE65100))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.dashboard_coins_format, gamificationData.totalCoins), style = MaterialTheme.typography.labelMedium, color = Color(0xFFF57F17))
                    }
                }

                IconButton(onClick = ::triggerRefresh, enabled = !isRefreshing) {
                    Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.cd_refresh))
                }
                IconButton(onClick = onLeaderboardClick) {
                    Icon(Icons.Filled.EmojiEvents, contentDescription = stringResource(R.string.cd_leaderboard), tint = Color(0xFFFFD700))
                }
                IconButton(onClick = onNotificationClick) {
                    Icon(Icons.Filled.Notifications, contentDescription = stringResource(R.string.cd_notifications))
                }
                IconButton(onClick = onProfileClick) {
                    Icon(Icons.Filled.Person, contentDescription = stringResource(R.string.cd_profile))
                }
            }
        }

        item {
            // Live Quiz join shortcut. Deliberate one-card slot directly under
            // the top bar so students always know where the join entry is.
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.dashboard_join_live_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = stringResource(R.string.dashboard_join_live_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Button(onClick = onJoinLiveClick) {
                        Text(stringResource(R.string.dashboard_join_live_action))
                    }
                }
            }
        }

        }

        if (loadError != null) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.dashboard_partial_load_error),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
        }

        item {
            // --- SEARCH BAR (Button acting as Search Input) ---
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clickable { onSearchClick() },
                shape = RoundedCornerShape(12.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.cd_search), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.dashboard_search_hint),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        item {
            // --- PROMO BANNER SLIDER (owner-managed marketing slots) ---
            if (state.homepageBanners.isNotEmpty()) {
                HomepagePromoCarousel(
                    banners = state.homepageBanners,
                    onBatchClick = onBatchClick,
                    onTestClick = onTestClick
                )
            }
        }

        item {
            // --- BANNER SLIDER ---
            if (announcements.isNotEmpty()) {
            val pagerState = rememberPagerState(pageCount = { announcements.size })

            // Auto-scroll logic
            LaunchedEffect(pagerState) {
                while (true) {
                    delay(3000)
                    if (announcements.isNotEmpty()) {
                        val nextPage = (pagerState.currentPage + 1) % announcements.size
                        pagerState.animateScrollToPage(nextPage)
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .padding(horizontal = 16.dp)
                ) { page ->
                    val announcement = announcements[page]
                    Card(
                        modifier = Modifier.fillMaxSize(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Optional banner thumbnail. The owner can attach
                            // an image when broadcasting; rendered alongside
                            // the text instead of taking up the whole card.
                            if (announcement.imageUrl.isNotBlank()) {
                                coil.compose.AsyncImage(
                                    model = announcement.imageUrl,
                                    contentDescription = announcement.title,
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                    modifier = Modifier
                                        .height(96.dp)
                                        .width(96.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = announcement.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = announcement.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Pager Indicators
                Row(
                    modifier = Modifier
                        .wrapContentHeight()
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    repeat(pagerState.pageCount) { iteration ->
                        val color = if (pagerState.currentPage == iteration) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        Box(
                            modifier = Modifier
                                .padding(2.dp)
                                .clip(CircleShape)
                                .background(color)
                                .size(8.dp)
                        )
                    }
                }
            }
            }
        }

        item {
            // --- CATEGORIES ---
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.dashboard_explore_categories),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(categories) { category ->
                    Card(
                        modifier = Modifier.clickable { onCategoryClick(category) },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = category,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }
        }

        item {
            // --- RECOMMENDED ---
            Spacer(modifier = Modifier.height(24.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.dashboard_recommended_for_you),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = stringResource(R.string.dashboard_see_all),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { onDiscoveryClick() }
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(recommendedBatches) { batch ->
                    Card(
                        modifier = Modifier
                            .width(200.dp)
                            .height(120.dp)
                            .clickable { onBatchClick(batch.batchId) },
                        shape = RoundedCornerShape(12.dp),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(modifier = Modifier.padding(12.dp).fillMaxSize(), verticalArrangement = Arrangement.Center) {
                            Text(batch.title, style = MaterialTheme.typography.titleSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(batch.examName, style = MaterialTheme.typography.bodySmall)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(stringResource(R.string.dashboard_price_format, batch.price.toString()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                }
                if (recommendedBatches.isEmpty()) {
                    item {
                        Text(stringResource(R.string.dashboard_no_recommendations), modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        item {
            // --- ENROLLED BATCHES ---
            Spacer(modifier = Modifier.height(24.dp))
            Text(
                text = stringResource(R.string.dashboard_continue_learning),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(enrolledBatches) { batch ->
                    val userId = GetSession.getUserId(context) ?: ""
                    var progress by remember { mutableFloatStateOf(0f) }

                    LaunchedEffect(batch.batchId) {
                        progress = CourseProgressTracker.getProgress(context, userId, batch.batchId)
                    }

                    Card(
                        modifier = Modifier
                            .width(260.dp)
                            .height(100.dp)
                            .clickable { onBatchClick(batch.batchId) },
                        shape = RoundedCornerShape(12.dp),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(100.dp)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = stringResource(R.string.cd_play), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(batch.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Spacer(modifier = Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = progress,
                                    modifier = Modifier.fillMaxWidth().height(4.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.primaryContainer,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(stringResource(R.string.dashboard_progress_format, (progress * 100).toInt()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (enrolledBatches.isEmpty()) {
                    item {
                        // Empty-state CTA — push the user toward discovery so they
                        // have an obvious first action instead of staring at a
                        // blank row.
                        Card(
                            modifier = Modifier
                                .width(260.dp)
                                .height(100.dp)
                                .clickable { onDiscoveryClick() },
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(12.dp),
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    stringResource(R.string.dashboard_no_courses_title),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    stringResource(R.string.dashboard_no_courses_cta),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            // --- POPULAR TESTS ---
            Spacer(modifier = Modifier.height(24.dp))
            Text(
                text = stringResource(R.string.dashboard_popular_tests),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(popularTests) { test ->
                    Card(
                        modifier = Modifier
                            .width(180.dp)
                            .height(140.dp)
                            .clickable { onTestClick(test.testId) },
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(test.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(stringResource(R.string.dashboard_test_meta_format, test.totalQuestions, test.duration), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f))
                            }
                            Button(
                                onClick = { onTestClick(test.testId) },
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Text(stringResource(R.string.dashboard_attempt_now))
                            }
                        }
                    }
                }
                if (popularTests.isEmpty()) {
                    item {
                        Text(stringResource(R.string.dashboard_no_popular_tests), modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
        if (isRefreshing) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter))
        }
    }
}

/**
 * Auto-scrolling carousel of owner-curated [HomepageBanner]s. Image-first
 * cards (unlike the announcement slider, which is text-first) because a
 * promo banner is fundamentally a visual slot.
 *
 * Tapping a banner resolves its [HomepageBanner.linkType]:
 *  - BATCH -> [onBatchClick]
 *  - TEST  -> [onTestClick]
 *  - URL   -> opened in the system browser
 *  - NONE  -> no-op
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun HomepagePromoCarousel(
    banners: List<HomepageBanner>,
    onBatchClick: (String) -> Unit = {},
    onTestClick: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val pagerState = rememberPagerState(pageCount = { banners.size })

    LaunchedEffect(pagerState, banners.size) {
        while (banners.size > 1) {
            delay(3500)
            val next = (pagerState.currentPage + 1) % banners.size
            pagerState.animateScrollToPage(next)
        }
    }

    fun handleTap(banner: HomepageBanner) {
        when (banner.linkType) {
            HomepageBanner.LINK_BATCH -> onBatchClick(banner.linkValue)
            HomepageBanner.LINK_TEST -> onTestClick(banner.linkValue)
            HomepageBanner.LINK_URL -> {
                val uri = Uri.parse(banner.linkValue.trim())
                if (uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()) {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                    }
                }
            }
            else -> Unit // LINK_NONE
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .padding(horizontal = 16.dp)
        ) { page ->
            val banner = banners[page]
            Card(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { handleTap(banner) },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
            ) {
                if (banner.imageUrl.isNotBlank()) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        coil.compose.AsyncImage(
                            model = banner.imageUrl,
                            contentDescription = if (banner.title.isBlank() && banner.subtitle.isBlank()) "Promo banner" else null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (banner.title.isNotBlank() || banner.subtitle.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                                        )
                                    )
                            )
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                if (banner.title.isNotBlank()) {
                                    Text(
                                        text = banner.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (banner.subtitle.isNotBlank()) {
                                    Text(
                                        text = banner.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.92f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Column {
                            Text(
                                text = banner.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (banner.subtitle.isNotBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = banner.subtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Pager indicators.
        Row(
            modifier = Modifier
                .wrapContentHeight()
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.Center
        ) {
            repeat(pagerState.pageCount) { iteration ->
                val color = if (pagerState.currentPage == iteration)
                    MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                Box(
                    modifier = Modifier
                        .padding(2.dp)
                        .clip(CircleShape)
                        .background(color)
                        .size(8.dp)
                )
            }
        }
    }
}
