package com.studypur.quizx.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.studypur.quizx.auth.login.LoginScreen
import com.studypur.quizx.auth.otp.OtpScreen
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
import com.studypur.quizx.creator.earnings.AddPayoutDetails
import com.studypur.quizx.creator.earnings.MyEarnings
import com.studypur.quizx.creator.earnings.RequestPayout
import com.studypur.quizx.creator.quiz.CreateQuiz
import com.studypur.quizx.creator.quiz.ManageQuiz
import com.studypur.quizx.creator.series.CreateSeries
import com.studypur.quizx.notification.send.CreateAnnouncement
import com.studypur.quizx.owner.content.ModerateContent
import com.studypur.quizx.owner.dashboard.OwnerDashboard
import com.studypur.quizx.owner.banners.ManageBanners
import com.studypur.quizx.owner.payments.Payouts
import com.studypur.quizx.payment.PaymentScreen
import com.studypur.quizx.result.analysis.AnalysisScreen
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
import com.studypur.quizx.student.quiz.QuizHistory
import com.studypur.quizx.student.quiz.QuizList
import com.studypur.quizx.student.quiz.QuizResult
import com.studypur.quizx.student.quiz.QuizReview
import com.studypur.quizx.student.quiz.TakeQuiz
import com.studypur.quizx.student.profile.Profile
import com.studypur.quizx.student.profile.LinkEmail
import com.studypur.quizx.auth.email.VerifyEmailLink
import com.studypur.quizx.auth.email.SendEmailLink
import com.studypur.quizx.auth.session.SaveSession
import androidx.navigation.navDeepLink
import androidx.compose.runtime.DisposableEffect; import androidx.compose.runtime.LaunchedEffect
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
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.launch

@Composable
fun Navigation(
    deepLinkRoute: String? = null,
    /**
     * Bumped by [MainActivity] AFTER `Logout.execute` finishes its
     * teardown when the session-mismatch path force-logs the user
     * out. The first non-zero value pops everything to "login" so
     * the user lands on a clean stack — separating logout from
     * navigation closes the race the legacy fire-and-forget flow had.
     */
    forceLogoutTick: Int = 0
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val showMessage = AppMessage.show()
    val isLoggedIn = GetSession.isLoggedIn(context)
    val startDestination = if (isLoggedIn) "dashboard" else "login"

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

    // Notification deep-link: when the activity launched (or was
    // resumed) with a route extra, navigate to it as soon as the
    // graph is set up. Skipped when the user isn't logged in — the
    // login flow itself will land them on the home screen and the
    // notification's route would be a poor first-screen experience
    // if it requires auth.
    LaunchedEffect(deepLinkRoute) {
        if (!deepLinkRoute.isNullOrBlank() && (isLoggedIn || deepLinkRoute == "email_verification")) {
            try {
                navController.navigate(deepLinkRoute)
            } catch (e: Exception) {
                com.studypur.quizx.common.Logger.w(
                    "Navigation",
                    "deepLink navigate failed for '$deepLinkRoute'",
                    e
                )
            }
        }
    }

    // Force-logout from MainActivity. Skips tick==0 (initial composition)
    // so we don't pop on first launch when the user genuinely IS on
    // their start destination.
    LaunchedEffect(forceLogoutTick) {
        if (forceLogoutTick > 0) {
            try {
                navController.navigate("login") {
                    popUpTo(navController.graph.id) { inclusive = true }
                }
            } catch (e: Exception) {
                com.studypur.quizx.common.Logger.w(
                    "Navigation",
                    "force-logout navigate failed",
                    e
                )
            }
        }
    }

    NavHost(navController = navController, startDestination = startDestination) {
        composable("login") {
            LoginScreen(
                onNavigateToOtp = { verificationId, phoneNumber, rememberMe ->
                    val encodedId = URLEncoder.encode(verificationId, StandardCharsets.UTF_8.toString())
                    val encodedPhone = URLEncoder.encode(phoneNumber, StandardCharsets.UTF_8.toString())
                    navController.navigate("otp/$encodedId/$encodedPhone/$rememberMe")
                },
                onEmailLinkSent = {
                    // Stay on login screen or show a message.
                },
                onAutoLoginSuccess = {
                    navController.navigate(GetSession.getUserRole(context).homeRoute) {
                        popUpTo(navController.graph.id) { inclusive = true }
                    }
                },
                onTroubleSigningIn = { navController.navigate("account_recovery") }
            )
        }
        composable("account_recovery") {
            com.studypur.quizx.auth.login.AccountRecoveryScreen(
                onLinkSent = { navController.popBackStack() },
                onBack = { navController.popBackStack() }
            )
        }
        composable("otp/{verificationId}/{phoneNumber}/{rememberMe}") { backStackEntry ->
            val encodedId = backStackEntry.arguments?.getString("verificationId") ?: ""
            val encodedPhone = backStackEntry.arguments?.getString("phoneNumber") ?: ""
            val rememberMe = backStackEntry.arguments?.getString("rememberMe")?.toBooleanStrictOrNull() ?: true

            val verificationId = URLDecoder.decode(encodedId, StandardCharsets.UTF_8.toString())
            val phoneNumber = URLDecoder.decode(encodedPhone, StandardCharsets.UTF_8.toString())

            OtpScreen(
                verificationId = verificationId,
                phoneNumber = phoneNumber,
                rememberMe = rememberMe,
                onLoginSuccess = {
                    navController.navigate(GetSession.getUserRole(context).homeRoute) {
                        popUpTo(navController.graph.id) { inclusive = true }
                    }
                },
                onChangeNumber = {
                    navController.popBackStack()
                }
            )
        }
        composable(
            route = "email_verification",
            deepLinks = listOf(navDeepLink { uriPattern = "https://quizx.studypur.com/login{link}" })
        ) { backStackEntry ->
            var isLoading by remember { mutableStateOf(true) }
            val coroutineScopeLocal = rememberCoroutineScope()

            LaunchedEffect(Unit) {
                val fullLink = LinkState.originalLink

                if (fullLink == null) {
                    isLoading = false
                    showMessage("Invalid link.")
                    return@LaunchedEffect
                }
                if (!com.studypur.quizx.config.AuthRedirects.isAllowed(fullLink)) {
                    isLoading = false
                    showMessage("This sign-in link is not allowed.")
                    return@LaunchedEffect
                }

                if (fullLink.contains("mode=verifyAndChangeEmail")) {
                    val auth = com.google.firebase.auth.FirebaseAuth.getInstance()
                    val uri = android.net.Uri.parse(fullLink)
                    val oobCode = uri.getQueryParameter("oobCode")

                    if (oobCode == null) {
                        isLoading = false
                        showMessage("Invalid link.")
                        return@LaunchedEffect
                    }

                    auth.applyActionCode(oobCode).addOnCompleteListener { task ->
                        if (!task.isSuccessful) {
                            isLoading = false
                            showMessage("Linking failed: ${task.exception?.message}")
                            return@addOnCompleteListener
                        }

                        val currentUser = auth.currentUser
                        currentUser?.reload()?.addOnCompleteListener {
                            val refreshedUser = auth.currentUser
                            val email = refreshedUser?.email
                            if (refreshedUser != null && !email.isNullOrBlank()) {
                                com.google.firebase.firestore.FirebaseFirestore.getInstance()
                                    .collection("users")
                                    .document(refreshedUser.uid)
                                    .update("email", email)
                                    .addOnCompleteListener {
                                        SendEmailLink.clearPendingEmail(context)
                                        showMessage("Email linked successfully!")
                                        navController.navigate(GetSession.getUserRole(context).homeRoute) {
                                            popUpTo(navController.graph.id) { inclusive = true }
                                        }
                                    }
                            } else {
                                SendEmailLink.clearPendingEmail(context)
                                showMessage("Email linked successfully!")
                                navController.navigate(GetSession.getUserRole(context).homeRoute) {
                                    popUpTo(navController.graph.id) { inclusive = true }
                                }
                            }
                        } ?: run {
                            SendEmailLink.clearPendingEmail(context)
                            showMessage("Email linked successfully!")
                            navController.navigate("login") {
                                popUpTo(navController.graph.id) { inclusive = true }
                            }
                        }
                    }
                    return@LaunchedEffect
                }

                val email = SendEmailLink.getPendingEmail(context)
                if (email == null) {
                    isLoading = false
                    showMessage("Open this link on the same device where you requested it.")
                    return@LaunchedEffect
                }

                VerifyEmailLink.execute(
                    email = email,
                    emailLink = fullLink,
                    onSuccess = { userId ->
                        coroutineScopeLocal.launch {
                            val role = com.studypur.quizx.api.user.GetUserApi.getUser(userId)?.roleEnum
                                ?: com.studypur.quizx.auth.session.UserRole.STUDENT
                            SaveSession.execute(
                                context = context,
                                userId = userId,
                                role = role,
                                rememberMe = SendEmailLink.getPendingRememberMe(context)
                            )
                            SendEmailLink.clearPendingEmail(context)

                            navController.navigate(role.homeRoute) {
                                popUpTo(navController.graph.id) { inclusive = true }
                            }
                        }
                    },
                    onError = {
                        isLoading = false
                        showMessage("Verification failed: ${it.message}")
                    }
                )
            }

            if (isLoading) {
                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("Verifying magic link...")
                }
            } else {
                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Verification failed. Please try logging in again.")
                    Button(onClick = { navController.navigate("login") { popUpTo(0) } }, modifier = Modifier.padding(top = 16.dp)) {
                        Text("Go to Login")
                    }
                }
            }
        }

        composable("offers") {
            com.studypur.quizx.student.offers.OffersScreen(
                onBackClick = { navController.popBackStack() }
            )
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
        composable("creator_dashboard") {
            val role = GetSession.getUserRole(context)
            if (role.isCreatorOrAbove) {
                CreatorDashboard(
                    onManageBatchesClick = { navController.navigate("manage_batches") },
                    onMyEarningsClick = { navController.navigate("my_earnings") },
                    onReviewReportsClick = { navController.navigate("review_reports") },
                    onReviewCommentReportsClick = { navController.navigate("review_comment_reports") },
                    onAnalyticsClick = { navController.navigate("creator_analytics") },
                    onSeriesBuilderClick = { navController.navigate("create_series") }
                )
            } else {
                LaunchedEffect(Unit) {
                    navController.navigate("dashboard") { popUpTo(0) }
                }
            }
        }
        composable("owner_dashboard") {
            val role = GetSession.getUserRole(context)
            if (role.isOwner) {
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
            } else {
                LaunchedEffect(Unit) {
                    navController.navigate("dashboard") { popUpTo(0) }
                }
            }
        }
        composable("create_announcement") {
            CreateAnnouncement(onAnnouncementCreated = { navController.popBackStack() })
        }
        composable("create_batch") {
            CreateBatch(onBatchCreated = { navController.popBackStack() })
        }
        composable("edit_batch/{batchId}") { backStackEntry ->
            val batchId = backStackEntry.arguments?.getString("batchId") ?: return@composable
            com.studypur.quizx.creator.batch.EditBatch(
                batchId = batchId,
                onBatchUpdated = { navController.popBackStack() }
            )
        }
        composable("manage_batches") {
            ManageBatches(
                onCreateBatchClick = { navController.navigate("create_batch") },
                onAddSubjectClick = { batchId -> navController.navigate("view_subjects/$batchId") },
                onCreateQuizClick = { batchId -> navController.navigate("manage_quiz/$batchId") },
                onEditBatchClick = { batchId -> navController.navigate("edit_batch/$batchId") }
            )
        }
        composable("manage_quiz/{batchId}") { backStackEntry ->
            val batchId = backStackEntry.arguments?.getString("batchId") ?: return@composable
            ManageQuiz(
                batchId = batchId,
                onAddQuestionClick = { testId -> navController.navigate("add_question/$testId") },
                onHostLiveClick = { testId -> navController.navigate("live_create/$testId") },
                onEditTestClick = { testId -> navController.navigate("edit_quiz/$testId") },
                onManageQuestionsClick = { testId -> navController.navigate("manage_questions/$testId") },
                onManageAttemptsClick = { testId -> navController.navigate("manage_attempts/$testId") }
            )
        }
        composable("manage_attempts/{testId}") { backStackEntry ->
            val testId = backStackEntry.arguments?.getString("testId") ?: return@composable
            com.studypur.quizx.creator.attempts.ManageAttemptsScreen(
                testId = testId,
                onBack = { navController.popBackStack() }
            )
        }
        composable("edit_quiz/{testId}") { backStackEntry ->
            val testId = backStackEntry.arguments?.getString("testId") ?: return@composable
            com.studypur.quizx.creator.quiz.EditQuiz(
                testId = testId,
                onTestUpdated = { navController.popBackStack() }
            )
        }
        composable("view_subjects/{batchId}") { backStackEntry ->
            val batchId = backStackEntry.arguments?.getString("batchId") ?: return@composable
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
        composable("moderate_content") {
            ModerateContent()
        }
        composable("manage_homepage_banners") {
            if (GetSession.getUserRole(context).isOwner) {
                ManageBanners(onBackClick = { navController.popBackStack() })
            } else {
                LaunchedEffect(Unit) {
                    navController.navigate("dashboard") { popUpTo(0) }
                }
            }
        }
        composable("review_reports") {
            com.studypur.quizx.creator.questions.ReviewReports()
        }
        composable("review_comment_reports") {
            com.studypur.quizx.creator.questions.ReviewCommentReports(
                onNavigateBack = { navController.popBackStack() }
            )
        }
        composable("creator_analytics") {
            com.studypur.quizx.creator.analytics.CreatorAnalyticsScreen()
        }
        composable("add_subject/{batchId}") { backStackEntry ->
            val batchId = backStackEntry.arguments?.getString("batchId") ?: return@composable
            AddSubject(batchId = batchId, onSubjectAdded = { navController.popBackStack() })
        }
        composable("add_chapter/{subjectId}") { backStackEntry ->
            val subjectId = backStackEntry.arguments?.getString("subjectId") ?: return@composable
            AddChapter(subjectId = subjectId, onChapterAdded = { navController.popBackStack() })
        }
        composable("upload_content/{chapterId}") { backStackEntry ->
            val chapterId = backStackEntry.arguments?.getString("chapterId") ?: return@composable
            UploadContent(chapterId = chapterId, onContentUploaded = { navController.popBackStack() })
        }
        composable("manage_content/{chapterId}") { backStackEntry ->
            val chapterId = backStackEntry.arguments?.getString("chapterId") ?: return@composable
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
        composable("create_quiz/{batchId}") { backStackEntry ->
            val batchId = backStackEntry.arguments?.getString("batchId") ?: return@composable
            CreateQuiz(batchId = batchId, onTestCreated = { navController.popBackStack() })
        }
        composable("add_question/{testId}") { backStackEntry ->
            val testId = backStackEntry.arguments?.getString("testId") ?: return@composable
            AddQuestion(testId = testId, onQuestionAdded = { navController.popBackStack() })
        }

        composable("create_series") {
            CreateSeries(
                onSeriesCreated = { navController.popBackStack() }
            )
        }
        composable("manage_questions/{testId}") { backStackEntry ->
            val testId = backStackEntry.arguments?.getString("testId") ?: return@composable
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
        composable("take_quiz/{testId}/{language}") { backStackEntry ->
            val testId = backStackEntry.arguments?.getString("testId") ?: return@composable
            val language = URLDecoder.decode(
                backStackEntry.arguments?.getString("language") ?: "English",
                StandardCharsets.UTF_8.toString()
            )
            TakeQuiz(testId = testId, language = language, onTestCompleted = { attemptId ->
                navController.navigate("quiz_result/$attemptId") {
                    popUpTo("take_quiz/$testId/$language") { inclusive = true }
                }
            })
        }
        composable("take_quiz/{testId}") { backStackEntry ->
            val testId = backStackEntry.arguments?.getString("testId") ?: return@composable
            TakeQuiz(testId = testId, onTestCompleted = { attemptId ->
                navController.navigate("quiz_result/$attemptId") {
                    popUpTo("take_quiz/$testId") { inclusive = true }
                }
            })
        }
        composable("quiz_result/{attemptId}") { backStackEntry ->
            val attemptId = backStackEntry.arguments?.getString("attemptId") ?: return@composable
            QuizResult(
                attemptId = attemptId,
                onReviewClick = { id -> navController.navigate("quiz_review/$id") },
                onAnalysisClick = { id -> navController.navigate("quiz_analysis/$id") }
            )
        }
        composable("quiz_review/{attemptId}") { backStackEntry ->
            val attemptId = backStackEntry.arguments?.getString("attemptId") ?: return@composable
            QuizReview(attemptId = attemptId)
        }
        composable("quiz_analysis/{attemptId}") { backStackEntry ->
            val attemptId = backStackEntry.arguments?.getString("attemptId") ?: return@composable
            AnalysisScreen(attemptId = attemptId)
        }
        composable("quiz_history") {
            QuizHistory(
                onBackClick = { navController.popBackStack() },
                onResultClick = { attemptId -> navController.navigate("quiz_result/$attemptId") }
            )
        }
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
        composable("live_create/{testId}") { backStackEntry ->
            val testId = backStackEntry.arguments?.getString("testId") ?: return@composable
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
        composable("live_host/{sessionId}") { backStackEntry ->
            val sessionId = backStackEntry.arguments?.getString("sessionId") ?: return@composable
            com.studypur.quizx.live.LiveHostScreen(
                sessionId = sessionId,
                onClose = { navController.popBackStack(route = "creator_dashboard", inclusive = false) }
            )
        }
        composable("manage_target_exam_pool") {
            com.studypur.quizx.owner.pool.ManageTargetExamPoolScreen(
                onBack = { navController.popBackStack() }
            )
        }
        composable("admin_access_matrix") {
            com.studypur.quizx.owner.users.AdminAccessMatrixScreen(
                onBack = { navController.popBackStack() }
            )
        }
        composable("system_logs") {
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
        composable("my_earnings") {
            MyEarnings(
                onRequestPayoutClick = { navController.navigate("request_payout") },
                onUpdateDetailsClick = { navController.navigate("add_payout_details") }
            )
        }
        composable("request_payout") {
            RequestPayout(onRequestSubmitted = { navController.popBackStack() })
        }
        composable("add_payout_details") {
            AddPayoutDetails(onSaved = { navController.popBackStack() })
        }
        composable("owner_payouts") {
            Payouts()
        }
        composable("owner_refunds") {
            if (GetSession.getUserRole(context).isOwner) {
                com.studypur.quizx.owner.payments.RefundRequests()
            } else {
                LaunchedEffect(Unit) { navController.popBackStack() }
            }
        }
        composable("finance_management") {
            if (GetSession.getUserRole(context).isOwner) {
                com.studypur.quizx.owner.finance.FinanceDashboardScreen(
                    onBack = { navController.popBackStack() },
                    onTransactions = { navController.navigate("finance_transactions") },
                    onCreatorEarnings = { navController.navigate("creator_earnings_sheet") },
                    onRevenueReports = { navController.navigate("revenue_reports") },
                    onRawCsv = { navController.navigate("raw_csv_export") }
                )
            } else {
                LaunchedEffect(Unit) { navController.popBackStack() }
            }
        }
        composable("finance_transactions") {
            if (GetSession.getUserRole(context).isOwner) {
                com.studypur.quizx.owner.finance.FinanceTransactionsScreen(onBack = { navController.popBackStack() })
            } else {
                LaunchedEffect(Unit) { navController.popBackStack() }
            }
        }
        composable("creator_earnings_sheet") {
            if (GetSession.getUserRole(context).isOwner) {
                com.studypur.quizx.owner.finance.CreatorEarningsScreen(
                    onBack = { navController.popBackStack() },
                    onCreatorClick = { creatorId -> navController.navigate("creator_earnings_sheet/$creatorId") }
                )
            } else {
                LaunchedEffect(Unit) { navController.popBackStack() }
            }
        }
        composable("creator_earnings_sheet/{creatorId}") { backStackEntry ->
            val creatorId = backStackEntry.arguments?.getString("creatorId")
                ?.takeIf { Regex("[A-Za-z0-9_-]{1,128}").matches(it) }
                ?: return@composable
            if (GetSession.getUserRole(context).isOwner) {
                com.studypur.quizx.owner.finance.CreatorEarningsSheetScreen(
                    creatorId = creatorId,
                    onBack = { navController.popBackStack() }
                )
            } else {
                LaunchedEffect(Unit) { navController.popBackStack() }
            }
        }
        composable("revenue_reports") {
            if (GetSession.getUserRole(context).isOwner) {
                com.studypur.quizx.owner.finance.RevenueReportsScreen(onBack = { navController.popBackStack() })
            } else {
                LaunchedEffect(Unit) { navController.popBackStack() }
            }
        }
        composable("raw_csv_export") {
            if (GetSession.getUserRole(context).isOwner) {
                com.studypur.quizx.owner.finance.RawCsvExportScreen(onBack = { navController.popBackStack() })
            } else {
                LaunchedEffect(Unit) { navController.popBackStack() }
            }
        }
        composable("manage_coupons") {
            com.studypur.quizx.owner.coupons.ManageCoupons(
                onBackClick = { navController.popBackStack() }
            )
        }
        composable("manage_users") {
            val role = GetSession.getUserRole(context)
            if (role.isCreatorOrAbove) {
                com.studypur.quizx.owner.users.ManageUsers(
                    onUserClick = { userId -> navController.navigate("user_details/$userId") }
                )
            } else {
                LaunchedEffect(Unit) { navController.popBackStack() }
            }
        }
        composable("manage_creator_requests") {
            val role = GetSession.getUserRole(context)
            if (role.isCreatorOrAbove) {
                com.studypur.quizx.owner.creatorrequests.ManageCreatorRequests()
            } else {
                LaunchedEffect(Unit) { navController.popBackStack() }
            }
        }
        composable("user_details/{userId}") { backStackEntry ->
            val userId = backStackEntry.arguments?.getString("userId") ?: return@composable
            val role = GetSession.getUserRole(context)
            if (role.isOwner) {
                com.studypur.quizx.owner.users.UserDetails(userId = userId)
            } else {
                LaunchedEffect(Unit) { navController.popBackStack() }
            }
        }
        composable("owner_reports") {
            val role = GetSession.getUserRole(context)
            if (role.isOwner) {
                com.studypur.quizx.owner.reports.Reports(
                    onReviewReportsClick = { navController.navigate("review_reports") },
                    onReviewCommentReportsClick = { navController.navigate("review_comment_reports") },
                    onCreatorRequestsClick = { navController.navigate("manage_creator_requests") },
                    onPayoutsClick = { navController.navigate("owner_payouts") },
                    onRefundsClick = { navController.navigate("owner_refunds") }
                )
            } else {
                LaunchedEffect(Unit) { navController.popBackStack() }
            }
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
        composable("creator_request") {
            com.studypur.quizx.student.profile.CreatorRequestScreen(
                onRequestSubmitted = { navController.popBackStack() },
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}
