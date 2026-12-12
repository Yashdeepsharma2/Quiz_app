package com.studypur.quizx.app

import androidx.compose.runtime.Composable
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.studypur.quizx.auth.session.RoleAccess
import com.studypur.quizx.auth.session.UserRole
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.content.viewer.ContentScreen
import com.studypur.quizx.creator.batch.AddChapter
import com.studypur.quizx.creator.batch.AddSubject
import com.studypur.quizx.creator.batch.CreateBatch
import com.studypur.quizx.creator.batch.ManageBatches
import com.studypur.quizx.creator.batch.ViewSubjects
import com.studypur.quizx.creator.content.ManageContent
import com.studypur.quizx.creator.content.UploadContent
import com.studypur.quizx.creator.questions.AddQuestion
import com.studypur.quizx.creator.dashboard.CreatorDashboard
import com.studypur.quizx.creator.quiz.CreateQuiz
import com.studypur.quizx.creator.quiz.ManageQuiz
import com.studypur.quizx.creator.series.CreateSeries
import com.studypur.quizx.notification.send.CreateAnnouncement
import com.studypur.quizx.owner.content.ModerateContent
import com.studypur.quizx.owner.dashboard.OwnerDashboard
import com.studypur.quizx.owner.banners.ManageBanners
import com.studypur.quizx.payment.PaymentScreen
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.studypur.quizx.student.dashboard.BatchDetail
import com.studypur.quizx.student.dashboard.BatchList
import com.studypur.quizx.student.search.SearchScreen
import com.studypur.quizx.student.discovery.DiscoveryScreen
import com.studypur.quizx.student.materials.Materials
import com.studypur.quizx.student.purchases.EnrollBatch
import com.studypur.quizx.student.quiz.QuizList
import com.studypur.quizx.student.profile.Profile
import com.studypur.quizx.student.profile.LinkEmail
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Arrangement
import com.studypur.quizx.ui.state.AppMessage
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.launch

@Composable
fun Navigation(verifiedRole: UserRole, creatorStatus: com.studypur.quizx.auth.session.CreatorStatus?, deepLinkRoute: String? = null) {
    val latestStatus by androidx.compose.runtime.rememberUpdatedState(creatorStatus)
    // This graph is composed ONLY by the verified-session branch in MainActivity.
    val context = LocalContext.current
    if (!GetSession.isLoggedIn(context)) return
    val navController = rememberNavController()
    val showMessage = AppMessage.show()
    val startDestination = verifiedRole.homeRoute

    // Record every route change for crash + analytics breadcrumbs,
    // and emit a `screen_time` event for the route the user is
    // LEAVING so the dashboard can chart time-on-screen by route.
    DisposableEffect(navController) {
        var lastRoute: String? = null
        var lastEnteredAt: Long = 0L
        val listener = androidx.navigation.NavController.OnDestinationChangedListener { _, dest, _ ->
            val now = System.currentTimeMillis()
            val previousRoute = lastRoute
            if (previousRoute != null && lastEnteredAt > 0L) {
                com.studypur.quizx.common.Analytics.screenTime(
                    previousRoute,
                    now - lastEnteredAt
                )
            }
            val route = dest.route
            com.studypur.quizx.common.Logger.setScreen(route)
            com.studypur.quizx.common.Analytics.screenView(route)
            lastRoute = route
            lastEnteredAt = now
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose {
            navController.removeOnDestinationChangedListener(listener)
            // Flush whatever the user was on when the activity tore
            // down so the final screen's time isn't lost.
            val previousRoute = lastRoute
            if (previousRoute != null && lastEnteredAt > 0L) {
                com.studypur.quizx.common.Analytics.screenTime(
                    previousRoute,
                    System.currentTimeMillis() - lastEnteredAt
                )
            }
        }
    }

    LaunchedEffect(deepLinkRoute) {
        if (!deepLinkRoute.isNullOrBlank()) {
            runCatching { navController.navigate(deepLinkRoute) }
                .onFailure { showMessage(context.getString(com.studypur.quizx.core.ui.R.string.error_generic)) }
        }
    }

    NavHost(navController = navController, startDestination = startDestination) {
        composable("login") {
            LaunchedEffect(Unit) { com.studypur.quizx.auth.session.Logout.execute(context) }
        }
        composable("offers") {
            // The referenced feature is absent. Keep the route safe without a stub screen.
            LaunchedEffect(Unit) {
                navController.popBackStack()
                showMessage(context.getString(com.studypur.quizx.core.ui.R.string.error_generic))
            }
        }

        composable("dashboard") {
            com.studypur.quizx.student.dashboard.StudentMainScreen(
                onSearchClick = { navController.navigate("search_screen") },
                onDiscoveryClick = { navController.navigate("discovery_screen") },
                onProfileClick = { navController.navigate("profile") },
                onNotificationClick = { navController.navigate("notifications_list") },
                onLeaderboardClick = { navController.navigate("leaderboard") },
                onOffersClick = { navController.navigate("offers") },
                onLinkEmailClick = { navController.navigate("link_email") },
                onBecomeCreatorClick = { navController.navigate("creator_request") },
                onAdminPanelClick = { navController.navigate("owner_dashboard") },
                onResultClick = { attemptId -> navController.navigate("quiz_result/$attemptId") },
                onCourseClick = { batchId -> navController.navigate("batch_detail/$batchId") },
                onTestClick = { testId -> navController.navigate("take_quiz/$testId") },
                onCategoryClick = { category ->
                    val encoded = URLEncoder.encode(category, StandardCharsets.UTF_8.toString())
                    navController.navigate("search_screen?query=$encoded")
                },
                onJoinLiveClick = { navController.navigate("live_join") },
                onResumeLiveClick = { sessionId ->
                    navController.navigate("live_student/$sessionId")
                },
                onBookmarksClick = { navController.navigate("bookmarks") },
                onNotesClick = { navController.navigate("notes") },
                onTasksClick = { navController.navigate("tasks") },
                onFavouriteCategoriesClick = { navController.navigate("favourite_categories") },
                onStudentAnalyticsClick = { navController.navigate("student_analytics") },
                onQuizHistoryClick = { navController.navigate("quiz_history") },
                onMyReportsClick = { navController.navigate("my_reports") },
                onBattleHistoryClick = { navController.navigate("battle_history") },
                onMyPaymentsClick = { navController.navigate("my_payments") },
                onMyDownloadsClick = { navController.navigate("my_downloads") },
                onEditProfileClick = { navController.navigate("edit_profile") },
                onMySubscriptionsClick = { navController.navigate("subscriptions") },
                onPrivacyClick = { navController.navigate("privacy_policy") },
                onTermsClick = { navController.navigate("terms_of_service") },
                onRefundPolicyClick = { navController.navigate("refund_policy") },
                onDeleteAccountClick = { navController.navigate("delete_account") },
                onLogout = {
                    navController.navigate("login") {
                        popUpTo(navController.graph.id) { inclusive = true }
                    }
                }
            )
        }

        composable("leaderboard") {
            com.studypur.quizx.student.gamification.LeaderboardScreen(
                onBackClick = { navController.popBackStack() }
            )
        }

        composable("notifications_list") {
            com.studypur.quizx.notification.receive.NotificationsList(
                onBackClick = { navController.popBackStack() },
                onNotificationClick = { notification ->
                    fun safeRouteId(key: String): String? = notification.routing[key]
                        ?.takeIf { Regex("[A-Za-z0-9_-]{1,128}").matches(it) }

                    val destination = when (notification.routing["route"]) {
                        "batch_detail" -> safeRouteId("batchId")?.let { "batch_detail/$it" }
                        "content_screen" -> safeRouteId("contentId")?.let { "content_screen/$it" }
                        "take_quiz" -> safeRouteId("testId")?.let { "take_quiz/$it" }
                        "notifications_list", "my_reports", "review_reports", "review_comment_reports",
                        "my_payments", "my_downloads", "my_earnings", "battle_history", "live_join",
                        "owner_dashboard", "owner_reports", "owner_payouts", "owner_refunds", "manage_creator_requests",
                        "moderate_content", "system_logs" -> notification.routing["route"]
                        else -> null
                    }
                    if (destination != null) {
                        navController.navigate(destination)
                    } else {
                        when (notification.type) {
                            "RESULT" -> navController.navigate("quiz_history")
                            "PAYMENT" -> navController.navigate("dashboard")
                            "EARNING", "REFUND_DEDUCTED" -> navController.navigate("my_earnings")
                            "REFUND_APPROVED", "REFUND_REJECTED" -> navController.navigate("my_payments")
                            "ADMIN_PAYMENT_RECEIVED", "ADMIN_SETTLEMENT" -> navController.navigate("system_logs")
                            "ADMIN_MODERATION" -> navController.navigate("owner_reports")
                            "REPORT_STATUS", "REPORT_REPLY" -> navController.navigate("my_reports")
                            "BATTLE" -> {
                                val battleId = notification.message
                                    .substringAfter("battle_", "")
                                    .substringBefore(" ")
                                if (battleId.isNotBlank()) {
                                    navController.navigate("battle_result/$battleId")
                                } else {
                                    navController.navigate("battle_history")
                                }
                            }
                            "BATCH" -> {
                                val batchId = notification.message
                                    .substringAfter("batch_", "")
                                    .substringBefore(" ")
                                if (Regex("[A-Za-z0-9_-]{1,128}").matches(batchId)) {
                                    navController.navigate("batch_detail/$batchId")
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            )
        }
        restricted("creator_dashboard", verifiedRole, RoleAccess.PUBLISHER, navController) {
            CreatorDashboard(
                onManageBatchesClick = { navController.navigate("manage_batches") },
                onMyEarningsClick = { navController.navigate("my_earnings") },
                onReviewReportsClick = { navController.navigate("review_reports") },
                onReviewCommentReportsClick = { navController.navigate("review_comment_reports") },
                onAnalyticsClick = { navController.navigate("creator_analytics") },
                onSeriesBuilderClick = { navController.navigate("create_series") }
            )
        }
        restricted("owner_dashboard", verifiedRole, RoleAccess.ADMIN, navController) {
            OwnerDashboard(
                onModerateContentClick = { navController.navigate("moderate_content") },
                onPayoutsClick = { navController.navigate("owner_payouts") },
                onCreateAnnouncementClick = { navController.navigate("create_announcement") },
                onManageCouponsClick = { navController.navigate("manage_coupons") },
                onManageUsersClick = { navController.navigate("manage_users") },
                onCreatorRequestsClick = { navController.navigate("manage_creator_requests") },
                onReportsClick = { navController.navigate("owner_reports") },
                onManageTargetExamPoolClick = { navController.navigate("manage_target_exam_pool") },
                onSystemLogsClick = { navController.navigate("system_logs") },
                onAccessMatrixClick = { navController.navigate("admin_access_matrix") },
                onManageHomepageBannersClick = { navController.navigate("manage_homepage_banners") },
                onFinanceDashboardClick = { navController.navigate("finance_management") }
            )
        }
        restricted("create_announcement", verifiedRole, RoleAccess.ADMIN, navController) {
            CreateAnnouncement(onAnnouncementCreated = { navController.popBackStack() })
        }
        restricted("create_batch", verifiedRole, RoleAccess.PUBLISHER, navController) {
            CreateBatch(onBatchCreated = { navController.popBackStack() })
        }
        restricted("edit_batch/{batchId}", verifiedRole, RoleAccess.PUBLISHER, navController) { backStackEntry ->
            val batchId = backStackEntry.arguments?.getString("batchId") ?: return@restricted
            com.studypur.quizx.creator.batch.EditBatch(
                batchId = batchId,
                onBatchUpdated = { navController.popBackStack() }
            )
        }
        restricted("manage_batches", verifiedRole, RoleAccess.PUBLISHER, navController) {
            ManageBatches(
                onCreateBatchClick = { navController.navigate("create_batch") },
                onAddSubjectClick = { batchId -> navController.navigate("view_subjects/$batchId") },
                onCreateQuizClick = { batchId -> navController.navigate("manage_quiz/$batchId") },
                onEditBatchClick = { batchId -> navController.navigate("edit_batch/$batchId") }
            )
        }
        restricted("manage_quiz/{batchId}", verifiedRole, RoleAccess.PUBLISHER, navController) { backStackEntry ->
            val batchId = backStackEntry.arguments?.getString("batchId") ?: return@restricted
            ManageQuiz(
                batchId = batchId,
                onAddQuestionClick = { testId -> navController.navigate("add_question/$testId") },
                onHostLiveClick = { testId -> navController.navigate("live_create/$testId") },
                onEditTestClick = { testId -> navController.navigate("edit_quiz/$testId") },
                onManageQuestionsClick = { testId -> navController.navigate("manage_questions/$testId") },
                onManageAttemptsClick = { testId -> navController.navigate("manage_attempts/$testId") }
            )
        }
        restricted("manage_attempts/{testId}", verifiedRole, RoleAccess.PUBLISHER, navController) { backStackEntry ->
            val testId = backStackEntry.arguments?.getString("testId") ?: return@restricted
            com.studypur.quizx.creator.attempts.ManageAttemptsScreen(
                testId = testId,
                onBack = { navController.popBackStack() }
            )
        }
        restricted("edit_quiz/{testId}", verifiedRole, RoleAccess.PUBLISHER, navController) { backStackEntry ->
            val testId = backStackEntry.arguments?.getString("testId") ?: return@restricted
            com.studypur.quizx.creator.quiz.EditQuiz(
                testId = testId,
                onTestUpdated = { navController.popBackStack() }
            )
        }
        restricted("view_subjects/{batchId}", verifiedRole, RoleAccess.PUBLISHER, navController) { backStackEntry ->
            val batchId = backStackEntry.arguments?.getString("batchId") ?: return@restricted
            ViewSubjects(
                batchId = batchId,
                onAddSubjectClick = { id -> navController.navigate("add_subject/$id") },
                onAddChapterClick = { subjectId -> navController.navigate("add_chapter/$subjectId") },
                onManageContentClick = { chapterId -> navController.navigate("manage_content/$chapterId") }
            )
        }
        composable("batch_list") {
            BatchList(onBatchClick = { batchId -> navController.navigate("batch_detail/$batchId") })
        }
        composable("batch_detail/{batchId}") { backStackEntry ->
            val batchId = backStackEntry.arguments?.getString("batchId") ?: return@composable
            BatchDetail(
                batchId = batchId,
                onEnrollClick = { id ->
                    EnrollBatch.enroll(
                        context = context,
                        batchId = id,
                        onSuccess = { navController.popBackStack() },
                        onFailure = { /* Handle Error */ }
                    )
                },
                onPaymentClick = { id, price ->
                    navController.navigate("payment_screen/$id/$price")
                },
                onViewMaterialsClick = { id -> navController.navigate("materials/$id") },
                onViewQuizzesClick = { id -> navController.navigate("quiz_list/$id") }
            )
        }
        composable("payment_screen/{batchId}/{price}") { backStackEntry ->
            val batchId = backStackEntry.arguments?.getString("batchId") ?: return@composable
            val priceStr = backStackEntry.arguments?.getString("price") ?: "0.0"
            val price = priceStr.toDoubleOrNull() ?: 0.0
            PaymentScreen(batchId = batchId, initialPrice = price)
        }
        restricted("moderate_content", verifiedRole, RoleAccess.ADMIN, navController) {
            ModerateContent()
        }
        restricted("manage_homepage_banners", verifiedRole, RoleAccess.ADMIN, navController) {
            ManageBanners(onBackClick = { navController.popBackStack() })
        }
        restricted("review_reports", verifiedRole, RoleAccess.PUBLISHER, navController) {
            com.studypur.quizx.creator.questions.ReviewReports()
        }
        restricted("review_comment_reports", verifiedRole, RoleAccess.PUBLISHER, navController) {
            com.studypur.quizx.creator.questions.ReviewCommentReports(
                onNavigateBack = { navController.popBackStack() }
            )
        }
        restricted("creator_analytics", verifiedRole, RoleAccess.PUBLISHER, navController) {
            com.studypur.quizx.creator.analytics.CreatorAnalyticsScreen()
        }
        restricted("add_subject/{batchId}", verifiedRole, RoleAccess.PUBLISHER, navController) { backStackEntry ->
            val batchId = backStackEntry.arguments?.getString("batchId") ?: return@restricted
            AddSubject(batchId = batchId, onSubjectAdded = { navController.popBackStack() })
        }
        restricted("add_chapter/{subjectId}", verifiedRole, RoleAccess.PUBLISHER, navController) { backStackEntry ->
            val subjectId = backStackEntry.arguments?.getString("subjectId") ?: return@restricted
            AddChapter(subjectId = subjectId, onChapterAdded = { navController.popBackStack() })
        }
        restricted("upload_content/{chapterId}", verifiedRole, RoleAccess.PUBLISHER, navController) { backStackEntry ->
            val chapterId = backStackEntry.arguments?.getString("chapterId") ?: return@restricted
            UploadContent(chapterId = chapterId, onContentUploaded = { navController.popBackStack() })
        }
        restricted("manage_content/{chapterId}", verifiedRole, RoleAccess.PUBLISHER, navController) { backStackEntry ->
            val chapterId = backStackEntry.arguments?.getString("chapterId") ?: return@restricted
            ManageContent(
                chapterId = chapterId,
                onUploadContentClick = { navController.navigate("upload_content/$chapterId") }
            )
        }
        composable("materials/{batchId}") { backStackEntry ->
            val batchId = backStackEntry.arguments?.getString("batchId") ?: return@composable
            Materials(
                batchId = batchId,
                onContentClick = { contentId -> navController.navigate("content_screen/$contentId") }
            )
        }
        composable("content_screen/{contentId}") { backStackEntry ->
            val contentId = backStackEntry.arguments?.getString("contentId") ?: return@composable
            ContentScreen(contentId = contentId)
        }
        restricted("create_quiz/{batchId}", verifiedRole, RoleAccess.PUBLISHER, navController) { backStackEntry ->
            val batchId = backStackEntry.arguments?.getString("batchId") ?: return@restricted
            CreateQuiz(batchId = batchId, onTestCreated = { navController.popBackStack() })
        }
        restricted("add_question/{testId}", verifiedRole, RoleAccess.PUBLISHER, navController) { backStackEntry ->
            val testId = backStackEntry.arguments?.getString("testId") ?: return@restricted
            AddQuestion(testId = testId, onQuestionAdded = { navController.popBackStack() })
        }

        restricted("create_series", verifiedRole, RoleAccess.PUBLISHER, navController) {
            CreateSeries(
                onSeriesCreated = { navController.popBackStack() }
            )
        }
        restricted("manage_questions/{testId}", verifiedRole, RoleAccess.PUBLISHER, navController) { backStackEntry ->
            val testId = backStackEntry.arguments?.getString("testId") ?: return@restricted
            com.studypur.quizx.creator.questions.ManageQuestions(
                testId = testId,
                onAddQuestionsClick = { navController.navigate("add_question/$testId") }
            )
        }
        composable("quiz_list/{batchId}") { backStackEntry ->
            val batchId = backStackEntry.arguments?.getString("batchId") ?: return@composable
            QuizList(
                batchId = batchId,
                onStartTestClick = { testId, language ->
                    val encodedLanguage = URLEncoder.encode(language, StandardCharsets.UTF_8.toString())
                    navController.navigate("take_quiz/$testId/$encodedLanguage")
                },
                onPaymentClick = { testId, price -> navController.navigate("payment_screen/$testId/$price") },
                onBattleClick = { testId -> navController.navigate("battle_matchmaking/$testId") },
                onTeamQuizClick = { testId -> navController.navigate("team_quiz_create/$testId") },
                onJoinTeamQuizClick = { navController.navigate("team_quiz_join") }
            )
        }
        composable("team_quiz_create/{testId}") { backStackEntry ->
            val testId = backStackEntry.arguments?.getString("testId") ?: return@composable
            com.studypur.quizx.student.quiz.TeamQuizCreateScreen(
                testId = testId,
                onCreated = { roomId ->
                    navController.navigate("team_quiz_room/$roomId") {
                        popUpTo("team_quiz_create/$testId") { inclusive = true }
                    }
                },
                onBack = { navController.popBackStack() }
            )
        }
        composable("team_quiz_join") {
            com.studypur.quizx.student.quiz.TeamQuizJoinScreen(
                onJoined = { roomId ->
                    navController.navigate("team_quiz_room/$roomId") {
                        popUpTo("team_quiz_join") { inclusive = true }
                    }
                },
                onBack = { navController.popBackStack() }
            )
        }
        composable("team_quiz_room/{roomId}") { backStackEntry ->
            val roomId = backStackEntry.arguments?.getString("roomId") ?: return@composable
            com.studypur.quizx.student.quiz.TeamQuizRoomScreen(
                roomId = roomId,
                onClose = { navController.popBackStack(route = "dashboard", inclusive = false) }
            )
        }
        quizGraph(navController)
        composable("my_reports") {
            com.studypur.quizx.student.quiz.MyReportsScreen(
                onBackClick = { navController.popBackStack() }
            )
        }
        composable("bookmarks") {
            com.studypur.quizx.student.bookmarks.BookmarksScreen()
        }
        composable("notes") {
            com.studypur.quizx.student.notes.NotesScreen(
                onBackClick = { navController.popBackStack() }
            )
        }
        composable("tasks") {
            com.studypur.quizx.student.tasks.TasksScreen(
                onBackClick = { navController.popBackStack() }
            )
        }
        composable("favourite_categories") {
            com.studypur.quizx.student.profile.FavouriteCategoriesScreen(
                onBack = { navController.popBackStack() }
            )
        }
        composable("student_analytics") {
            com.studypur.quizx.student.profile.StudentAnalyticsScreen(
                onBack = { navController.popBackStack() }
            )
        }
        composable("battle_history") {
            com.studypur.quizx.student.battle.BattleHistoryScreen()
        }
        composable("my_payments") {
            com.studypur.quizx.student.purchases.MyPaymentsScreen()
        }
        composable("my_downloads") {
            com.studypur.quizx.student.purchases.MyDownloadsScreen(
                onContentClick = { contentId ->
                    navController.navigate("content_screen/$contentId")
                }
            )
        }
        composable("edit_profile") {
            com.studypur.quizx.student.profile.EditProfileScreen(
                onBack = { navController.popBackStack() }
            )
        }
        composable("profile_settings") {
            com.studypur.quizx.student.profile.ProfileSettingsScreen(
                onBack = { navController.popBackStack() }
            )
        }
        composable("subscriptions") {
            com.studypur.quizx.student.purchases.SubscriptionsScreen()
        }
        composable("privacy_policy") {
            com.studypur.quizx.legal.PrivacyPolicy()
        }
        composable("terms_of_service") {
            com.studypur.quizx.legal.TermsOfService()
        }
        composable("refund_policy") {
            com.studypur.quizx.legal.RefundPolicy()
        }
        composable("delete_account") {
            com.studypur.quizx.student.profile.DeleteAccountScreen(
                onDeleted = {
                    // Account is gone — push back to login and clear stack.
                    navController.navigate("login") {
                        popUpTo(navController.graph.id) { inclusive = true }
                    }
                },
                onCancel = { navController.popBackStack() }
            )
        }
        composable("battle_matchmaking/{testId}") { backStackEntry ->
            val testId = backStackEntry.arguments?.getString("testId") ?: return@composable
            com.studypur.quizx.student.battle.BattleMatchmakingScreen(
                testId = testId,
                onMatched = { battleId ->
                    navController.navigate("battle_arena/$battleId") {
                        popUpTo("battle_matchmaking/$testId") { inclusive = true }
                    }
                },
                onClose = { navController.popBackStack() }
            )
        }
        composable("battle_arena/{battleId}") { backStackEntry ->
            val battleId = backStackEntry.arguments?.getString("battleId") ?: return@composable
            com.studypur.quizx.student.battle.BattleArenaScreen(
                battleId = battleId,
                onBattleCompleted = {
                    navController.navigate("battle_result/$battleId") {
                        popUpTo("battle_arena/$battleId") { inclusive = true }
                    }
                }
            )
        }
        composable("battle_result/{battleId}") { backStackEntry ->
            val battleId = backStackEntry.arguments?.getString("battleId") ?: return@composable
            com.studypur.quizx.student.battle.BattleResultScreen(
                battleId = battleId,
                onPlayAgain = { navController.popBackStack(route = "dashboard", inclusive = false) },
                onClose = { navController.popBackStack(route = "dashboard", inclusive = false) }
            )
        }
        restricted("live_create/{testId}", verifiedRole, RoleAccess.PUBLISHER, navController) { backStackEntry ->
            val testId = backStackEntry.arguments?.getString("testId") ?: return@restricted
            com.studypur.quizx.live.LiveCreateScreen(
                testId = testId,
                onSessionCreated = { sessionId ->
                    navController.navigate("live_host/$sessionId") {
                        popUpTo("live_create/$testId") { inclusive = true }
                    }
                },
                onClose = { navController.popBackStack() }
            )
        }
        restricted("live_host/{sessionId}", verifiedRole, RoleAccess.PUBLISHER, navController) { backStackEntry ->
            val sessionId = backStackEntry.arguments?.getString("sessionId") ?: return@restricted
            com.studypur.quizx.live.LiveHostScreen(
                sessionId = sessionId,
                onClose = { navController.popBackStack(route = "creator_dashboard", inclusive = false) }
            )
        }
        restricted("manage_target_exam_pool", verifiedRole, RoleAccess.ADMIN, navController) {
            com.studypur.quizx.owner.pool.ManageTargetExamPoolScreen(
                onBack = { navController.popBackStack() }
            )
        }
        restricted("admin_access_matrix", verifiedRole, RoleAccess.ADMIN, navController) {
            com.studypur.quizx.owner.users.AdminAccessMatrixScreen(
                onBack = { navController.popBackStack() }
            )
        }
        restricted("system_logs", verifiedRole, RoleAccess.ADMIN, navController) {
            com.studypur.quizx.owner.logs.SystemLogsScreen(
                onBack = { navController.popBackStack() }
            )
        }
        composable("live_join") {
            com.studypur.quizx.live.LiveJoinScreen(
                onJoined = { sessionId ->
                    navController.navigate("live_student/$sessionId") {
                        popUpTo("live_join") { inclusive = true }
                    }
                },
                onClose = { navController.popBackStack() }
            )
        }
        composable("live_student/{sessionId}") { backStackEntry ->
            val sessionId = backStackEntry.arguments?.getString("sessionId") ?: return@composable
            com.studypur.quizx.live.LiveStudentScreen(
                sessionId = sessionId,
                onClose = { navController.popBackStack(route = "dashboard", inclusive = false) }
            )
        }
        financeGraph(navController, verifiedRole)
        restricted("manage_coupons", verifiedRole, RoleAccess.ADMIN, navController) {
            com.studypur.quizx.owner.coupons.ManageCoupons(
                onBackClick = { navController.popBackStack() }
            )
        }
        restricted("manage_users", verifiedRole, RoleAccess.ADMIN, navController) {
            com.studypur.quizx.owner.users.ManageUsers(
                onUserClick = { userId -> navController.navigate("user_details/$userId") }
            )
        }
        restricted("manage_creator_requests", verifiedRole, RoleAccess.ADMIN, navController) {
            com.studypur.quizx.owner.creatorrequests.ManageCreatorRequests()
        }
        restricted("user_details/{userId}", verifiedRole, RoleAccess.ADMIN, navController) { backStackEntry ->
            val userId = backStackEntry.arguments?.getString("userId") ?: return@restricted
            com.studypur.quizx.owner.users.UserDetails(userId = userId)
        }
        restricted("owner_reports", verifiedRole, RoleAccess.ADMIN, navController) {
            com.studypur.quizx.owner.reports.Reports(
                onReviewReportsClick = { navController.navigate("review_reports") },
                onReviewCommentReportsClick = { navController.navigate("review_comment_reports") },
                onCreatorRequestsClick = { navController.navigate("manage_creator_requests") },
                onPayoutsClick = { navController.navigate("owner_payouts") },
                onRefundsClick = { navController.navigate("owner_refunds") }
            )
        }
        composable("search_screen?query={query}") { backStackEntry ->
            val initialQuery = backStackEntry.arguments?.getString("query") ?: ""
            SearchScreen(
                initialQuery = initialQuery,
                onBatchClick = { batchId -> navController.navigate("batch_detail/$batchId") },
                onTestClick = { testId -> navController.navigate("take_quiz/$testId") },
                onContentClick = { contentId -> navController.navigate("content_screen/$contentId") }
            )
        }
        composable("discovery_screen") {
            DiscoveryScreen(
                onBatchClick = { batchId -> navController.navigate("batch_detail/$batchId") },
                onCategoryClick = { category ->
                    val encoded = URLEncoder.encode(category, StandardCharsets.UTF_8.toString())
                    navController.navigate("search_screen?query=$encoded")
                },
                onCreatorClick = { creatorId, creatorName ->
                    val encodedName = URLEncoder.encode(creatorName.ifBlank { creatorId }, StandardCharsets.UTF_8.toString())
                    navController.navigate("creator_profile/$creatorId?name=$encodedName")
                }
            )
        }
        composable(
            route = "creator_profile/{creatorId}?name={name}",
            arguments = listOf(
                androidx.navigation.navArgument("creatorId") { type = androidx.navigation.NavType.StringType },
                androidx.navigation.navArgument("name") {
                    type = androidx.navigation.NavType.StringType
                    defaultValue = "Creator Profile"
                }
            )
        ) { backStackEntry ->
            val creatorId = backStackEntry.arguments?.getString("creatorId") ?: return@composable
            val creatorName = backStackEntry.arguments?.getString("name") ?: "Creator Profile"
            com.studypur.quizx.student.discovery.CreatorProfileScreen(
                creatorId = creatorId,
                creatorName = creatorName,
                onBackClick = { navController.popBackStack() },
                onBatchClick = { batchId -> navController.navigate("batch_detail/$batchId") }
            )
        }
        composable("profile") {
            Profile(
                onLinkEmailClick = { navController.navigate("link_email") },
                onBecomeCreatorClick = { navController.navigate("creator_request") },
                onAdminPanelClick = { navController.navigate("owner_dashboard") },
                onReferClick = { navController.navigate("referral_screen") },
                onBookmarksClick = { navController.navigate("bookmarks") },
                onNotesClick = { navController.navigate("notes") },
                onOffersClick = { navController.navigate("offers") },
                onTasksClick = { navController.navigate("tasks") },
                onFavouriteCategoriesClick = { navController.navigate("favourite_categories") },
                onStudentAnalyticsClick = { navController.navigate("student_analytics") },
                onQuizHistoryClick = { navController.navigate("quiz_history") },
                onMyReportsClick = { navController.navigate("my_reports") },
                onBattleHistoryClick = { navController.navigate("battle_history") },
                onMyPaymentsClick = { navController.navigate("my_payments") },
                onMyDownloadsClick = { navController.navigate("my_downloads") },
                onSettingsClick = { navController.navigate("profile_settings") },
                onLogout = {
                    navController.navigate("login") {
                        popUpTo(navController.graph.id) { inclusive = true }
                    }
                }
            )
        }
        composable("referral_screen") {
            com.studypur.quizx.student.gamification.ReferralScreen(
                onBackClick = { navController.popBackStack() }
            )
        }
        composable("link_email") {
            LinkEmail(onEmailSent = { navController.popBackStack() })
        }
        restricted("creator_request", verifiedRole, RoleAccess.STUDENT, navController) {
            com.studypur.quizx.student.profile.CreatorRequestScreen(
                serverStatus = latestStatus,
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}

// Keep denied deep links as real destinations, but never compose their screen or ViewModel.
internal fun NavGraphBuilder.restricted(
    route: String,
    verifiedRole: UserRole,
    access: RoleAccess,
    navController: NavHostController,
    content: @Composable (NavBackStackEntry) -> Unit
) {
    composable(route) { entry ->
        if (access.allows(verifiedRole)) content(entry)
        else {
            val context = LocalContext.current
            val show = AppMessage.show()
            LaunchedEffect(Unit) {
                show(context.getString(com.studypur.quizx.core.ui.R.string.role_denied))
                if (!navController.popBackStack()) navController.navigate(verifiedRole.homeRoute)
            }
        }
    }
}
