package com.studypur.quizx.owner.dashboard

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.owner.analytics.GetAdminAnalytics
import com.studypur.quizx.owner.analytics.AdminAnalytics
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.common.admin.AdminPermission

@Composable
fun OwnerDashboard(
    onModerateContentClick: () -> Unit,
    onPayoutsClick: () -> Unit,
    onCreateAnnouncementClick: () -> Unit,
    onManageCouponsClick: () -> Unit = {},
    onManageUsersClick: () -> Unit = {},
    onCreatorRequestsClick: () -> Unit = {},
    onReportsClick: () -> Unit = {},
    onManageTargetExamPoolClick: () -> Unit = {},
    onSystemLogsClick: () -> Unit = {},
    onAccessMatrixClick: () -> Unit = {},
    onManageHomepageBannersClick: () -> Unit = {},
    onFinanceDashboardClick: () -> Unit = {},
    viewModel: OwnerDashboardViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var analytics by remember { mutableStateOf<AdminAnalytics?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    val userId = GetSession.getUserId(context) ?: ""
    val role = GetSession.getUserRole(context)
    val state by viewModel.state.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.loadPermissions(userId, role.isOwner)
        val result = GetAdminAnalytics.fetch()
        if (result.isSuccess) {
            analytics = result.getOrNull()
        }
        isLoading = false
    }

    Column(modifier = Modifier.fillMaxSize()) {
        val scopes = viewModel.getAvailableScopes()
        if (scopes.isNotEmpty()) {
            ScrollableTabRow(
                selectedTabIndex = scopes.indexOf(state.selectedScope).takeIf { it >= 0 } ?: 0,
                edgePadding = 16.dp
            ) {
                scopes.forEach { scope ->
                    Tab(
                        selected = state.selectedScope == scope,
                        onClick = { viewModel.selectScope(scope) },
                        text = { Text(scope.title) }
                    )
                }
            }
        }

        Column(modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {

            when (state.selectedScope) {
                AdminScope.PLATFORM_OVERVIEW -> {
                    Card(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(stringResource(R.string.ui_advanced_analytics), style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(8.dp))
                val a = analytics
                if (isLoading) {
                    Text(stringResource(R.string.ui_loading_stats))
                } else if (a != null) {
                    Text("Total Users: ${a.totalUsers} (Students: ${a.studentCount}, Creators: ${a.creatorCount}, Admins: ${a.adminCount})", style = MaterialTheme.typography.bodyMedium)
                    Text("New Signups (30d): ${a.newSignups}", style = MaterialTheme.typography.bodyMedium)
                    Text("Daily Active Users: ${a.dailyActiveUsers}", style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Total Revenue: ₹${a.totalRevenue}", style = MaterialTheme.typography.bodyMedium)
                    Text("Recent Revenue (30d): ₹${a.recentRevenue}", style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Total Quizzes: ${a.totalQuizzes}", style = MaterialTheme.typography.bodyMedium)
                    Text("Total Batches: ${a.totalBatches}", style = MaterialTheme.typography.bodyMedium)
                    Text("Total Quiz Attempts: ${a.totalTestAttempts}", style = MaterialTheme.typography.bodyMedium)
                    Text("Recent Quiz Attempts (30d): ${a.recentQuizAttempts}", style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(stringResource(R.string.ui_pending_actions), style = MaterialTheme.typography.titleSmall)
                    Text("- Creator Applications: ${a.pendingCreatorApps}", style = MaterialTheme.typography.bodyMedium)
                    Text("- Reported Questions: ${a.pendingReports}", style = MaterialTheme.typography.bodyMedium)
                    Text("- Payout Requests: ${a.pendingPayouts}", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text(stringResource(R.string.ui_failed_to_load_analytics), color = MaterialTheme.colorScheme.error)
                }
            }
                    }
                }
                AdminScope.USER_MANAGEMENT -> {
                    if (viewModel.hasPermission(AdminPermission.VIEW_USERS)) {
                        Button(onClick = onManageUsersClick, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.ui_manage_users)) }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    if (viewModel.hasPermission(AdminPermission.CHANGE_USER_ROLES)) {
                        Button(onClick = onCreatorRequestsClick, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.ui_creator_requests)) }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
                AdminScope.CONTENT_MODERATION -> {
                    if (viewModel.hasPermission(AdminPermission.VIEW_ALL_CONTENT)) {
                        Button(onClick = onModerateContentClick, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.ui_moderate_content)) }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    if (viewModel.hasPermission(AdminPermission.MANAGE_CATEGORIES)) {
                        Button(onClick = onManageTargetExamPoolClick, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.ui_manage_target_exam_pool)) }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
                AdminScope.FINANCE_PAYOUT -> {
                    if (viewModel.hasPermission(AdminPermission.VIEW_TRANSACTIONS) ||
                        viewModel.hasPermission(AdminPermission.VIEW_CREATOR_EARNINGS) ||
                        viewModel.hasPermission(AdminPermission.EXPORT_FINANCIAL_REPORTS)) {
                        Button(onClick = onFinanceDashboardClick, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.ui_finance_monitoring_reports)) }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    if (viewModel.hasPermission(AdminPermission.MANAGE_PAYOUTS)) {
                        Button(onClick = onPayoutsClick, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.ui_manage_payouts)) }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    if (viewModel.hasPermission(AdminPermission.VIEW_TRANSACTIONS)) {
                        Button(onClick = onManageCouponsClick, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.ui_manage_coupons_sales_offers)) }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
                AdminScope.REPORTS -> {
                    if (viewModel.hasPermission(AdminPermission.VIEW_REPORTS)) {
                        Button(onClick = onReportsClick, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.ui_reports)) }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
                AdminScope.SYSTEM_INFRASTRUCTURE -> {
                    if (viewModel.hasPermission(AdminPermission.VIEW_SYSTEM_LOGS)) {
                        Button(onClick = onSystemLogsClick, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.ui_system_logs)) }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    if (viewModel.hasPermission(AdminPermission.MANAGE_STAFF_PERMISSIONS)) {
                        Button(onClick = onAccessMatrixClick, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.ui_admin_access_matrix)) }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
                AdminScope.LIVE_COMMUNITY -> {
                    if (viewModel.hasPermission(AdminPermission.BROADCAST_NOTIFICATIONS)) {
                        Button(onClick = onCreateAnnouncementClick, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.ui_publish_announcement)) }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
                AdminScope.HOME_MARKETING -> {
                    Button(onClick = onManageHomepageBannersClick, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.ui_manage_homepage_banners)) }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "Upload promo banner images, set their tap destination and scheduling window, "
                            + "reorder the home carousel, and control visibility. Changes are reflected on "
                            + "the student home and the public homepage.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }
    }
}
