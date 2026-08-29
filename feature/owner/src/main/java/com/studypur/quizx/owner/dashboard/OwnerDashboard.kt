package com.studypur.quizx.owner.dashboard

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.studypur.quizx.owner.analytics.GetAdminAnalytics
import com.studypur.quizx.owner.analytics.AdminAnalytics

@Composable
fun OwnerDashboard(
    onModerateContentClick: () -> Unit,
    onPayoutsClick: () -> Unit,
    onCreateAnnouncementClick: () -> Unit,
    onManageCouponsClick: () -> Unit = {},
    onManageUsersClick: () -> Unit = {},
    onReportsClick: () -> Unit = {},
    onManageTargetExamPoolClick: () -> Unit = {}
) {
    val coroutineScope = rememberCoroutineScope()
    var analytics by remember { mutableStateOf<AdminAnalytics?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        val result = GetAdminAnalytics.fetch()
        if (result.isSuccess) {
            analytics = result.getOrNull()
        }
        isLoading = false
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Owner Dashboard", style = MaterialTheme.typography.headlineMedium)
        Spacer(modifier = Modifier.height(16.dp))

        Card(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Advanced Analytics", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(8.dp))
                // Snapshot once so the smart-cast survives across the
                // three reads. `analytics` itself is a Compose-state
                // delegate so each access is a property read that
                // doesn't promote to non-null.
                val a = analytics
                if (isLoading) {
                    Text("Loading stats...")
                } else if (a != null) {
                    Text("Daily Active Users: ${a.dailyActiveUsers}")
                    Text("Total Revenue: ₹${a.totalRevenue}")
                    Text("Total Test Attempts: ${a.totalTestAttempts}")
                } else {
                    Text("Failed to load analytics.")
                }
            }
        }

        Button(onClick = onModerateContentClick, modifier = Modifier.fillMaxWidth()) {
            Text("Moderate Content")
        }
        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = onManageCouponsClick, modifier = Modifier.fillMaxWidth()) {
            Text("Manage Coupons (Sales/Offers)")
        }
        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = onManageTargetExamPoolClick, modifier = Modifier.fillMaxWidth()) {
            Text("Manage Target Exam Pool")
        }
        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = onPayoutsClick, modifier = Modifier.fillMaxWidth()) {
            Text("Manage Payouts")
        }
        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = onCreateAnnouncementClick, modifier = Modifier.fillMaxWidth()) {
            Text("Publish Announcement")
        }
        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = onManageUsersClick, modifier = Modifier.fillMaxWidth()) {
            Text("Manage Users")
        }
        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = onReportsClick, modifier = Modifier.fillMaxWidth()) {
            Text("Reports")
        }
    }
}
