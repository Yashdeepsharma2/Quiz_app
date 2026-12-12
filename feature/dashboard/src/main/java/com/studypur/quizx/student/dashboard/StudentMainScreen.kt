package com.studypur.quizx.student.dashboard

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.studypur.quizx.student.profile.Profile
import com.studypur.quizx.student.quiz.QuizHistory

@Composable
fun StudentMainScreen(
    onSearchClick: () -> Unit,
    onDiscoveryClick: () -> Unit,
    onProfileClick: () -> Unit,
    onNotificationClick: () -> Unit,
    onOffersClick: () -> Unit = {},
    onLeaderboardClick: () -> Unit,
    onLinkEmailClick: () -> Unit,
    onBecomeCreatorClick: () -> Unit,
    onAdminPanelClick: () -> Unit,
    onResultClick: (String) -> Unit,
    onCourseClick: (String) -> Unit,
    onTestClick: (String) -> Unit,
    onCategoryClick: (String) -> Unit,
    onJoinLiveClick: () -> Unit,
    onResumeLiveClick: (sessionId: String) -> Unit,
    onBookmarksClick: () -> Unit,
    onNotesClick: () -> Unit,
    onTasksClick: () -> Unit = {},
    onFavouriteCategoriesClick: () -> Unit = {},
    onStudentAnalyticsClick: () -> Unit = {},
    onQuizHistoryClick: () -> Unit = {},
    onMyReportsClick: () -> Unit = {},
    onBattleHistoryClick: () -> Unit,
    onMyPaymentsClick: () -> Unit,
    onMyDownloadsClick: () -> Unit,
    onEditProfileClick: () -> Unit,
    onMySubscriptionsClick: () -> Unit,
    onPrivacyClick: () -> Unit,
    onTermsClick: () -> Unit,
    onRefundPolicyClick: () -> Unit,
    onDeleteAccountClick: () -> Unit,
    onLogout: () -> Unit
) {
    var selectedItem by remember { mutableIntStateOf(0) }
    val items = listOf("Home", "My Courses", "History", "Profile")
    val icons = listOf(Icons.Filled.Home, Icons.Filled.PlayArrow, Icons.Filled.History, Icons.Filled.Person)

    Scaffold(
        bottomBar = {
            NavigationBar {
                items.forEachIndexed { index, item ->
                    NavigationBarItem(
                        icon = { Icon(icons[index], contentDescription = item) },
                        label = { Text(item) },
                        selected = selectedItem == index,
                        onClick = { selectedItem = index }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (selectedItem) {
                0 -> DashboardScreen(
                    onSearchClick = onSearchClick,
                    onDiscoveryClick = onDiscoveryClick,
                    onProfileClick = { selectedItem = 3 }, // Navigate to profile tab
                    onNotificationClick = onNotificationClick,
                    onLeaderboardClick = onLeaderboardClick,
                    onCategoryClick = onCategoryClick,
                    onBatchClick = onCourseClick,
                    onTestClick = onTestClick,
                    onJoinLiveClick = onJoinLiveClick,
                    onResumeLiveClick = onResumeLiveClick
                )
                1 -> com.studypur.quizx.student.purchases.MyCoursesScreen(
                    onCourseClick = onCourseClick
                )
                2 -> QuizHistory(onResultClick = onResultClick, onBackClick = { selectedItem = 0 })
                3 -> Profile(
                    onLinkEmailClick = onLinkEmailClick,
                    onBecomeCreatorClick = onBecomeCreatorClick,
                    onAdminPanelClick = onAdminPanelClick,
                    onBookmarksClick = onBookmarksClick,
                    onNotesClick = onNotesClick,
                    onOffersClick = onOffersClick,
                    onTasksClick = onTasksClick,
                    onFavouriteCategoriesClick = onFavouriteCategoriesClick,
                    onStudentAnalyticsClick = onStudentAnalyticsClick,
                    onQuizHistoryClick = onQuizHistoryClick,
                    onMyReportsClick = onMyReportsClick,
                    onBattleHistoryClick = onBattleHistoryClick,
                    onMyPaymentsClick = onMyPaymentsClick,
                    onMyDownloadsClick = onMyDownloadsClick,
                    onEditProfileClick = onEditProfileClick,
                    onMySubscriptionsClick = onMySubscriptionsClick,
                    onPrivacyClick = onPrivacyClick,
                    onTermsClick = onTermsClick,
                    onRefundPolicyClick = onRefundPolicyClick,
                    onDeleteAccountClick = onDeleteAccountClick,
                    onLogout = onLogout
                )
            }
        }
    }
}
