package com.studypur.quizx.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBars; import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.razorpay.PaymentData
import com.razorpay.PaymentResultWithDataListener
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.auth.session.Logout
import com.studypur.quizx.auth.session.SessionManager
import com.studypur.quizx.auth.session.UserRole
import com.studypur.quizx.common.AppLanguageMode
import com.studypur.quizx.common.AppSettings
import com.studypur.quizx.common.AppThemeMode
import com.studypur.quizx.common.NetworkUtils
import com.studypur.quizx.config.AuthRedirects
import com.studypur.quizx.offline.SyncManager
import com.studypur.quizx.payment.PaymentHandler
import com.studypur.quizx.payment.PaymentState
import com.studypur.quizx.student.gamification.GamificationManager
import com.studypur.quizx.ui.theme.QuizXTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity(), PaymentResultWithDataListener {

    /**
     * Process-wide [SnackbarHostState]. Constructed eagerly so the
     * Razorpay callbacks ([onPaymentSuccess] / [onPaymentError]) — which
     * fire OUTSIDE the Compose tree — can post messages to the same host
     * the rest of the app uses through `LocalAppSnackbarHost`.
     *
     * Compose-side: the host is provided to the composition via
     * `CompositionLocalProvider(LocalAppSnackbarHost provides snackbarHost)`
     * and rendered by a single `SnackbarHost(hostState = snackbarHost)` at
     * the bottom of the layout.
     */
    private val snackbarHost: SnackbarHostState = SnackbarHostState()

    @javax.inject.Inject
    lateinit var remoteConfig: com.studypur.quizx.config.RemoteConfigRepository

    /** Posts [message] to the activity-level snackbar host on the main thread. */
    private fun showSnackbar(message: String) {
        lifecycleScope.launch { snackbarHost.showSnackbar(message) }
    }

    /**
     * Resolved route from a notification deep-link. Read once from the
     * launching intent, then mutated by [onNewIntent] when the
     * activity is already running. Compose collects it via
     * `mutableStateOf` so the navigation graph picks up the change.
     */
    private val deepLinkRoute = androidx.compose.runtime.mutableStateOf<String?>(null)

    /**
     * Bumped by the force-logout flow (session-mismatch path) AFTER
     * [Logout.execute] finishes its Firestore + prefs + auth teardown.
     * Navigation observes this and pops the back-stack to "login"
     * once it changes — separating "log the user out" from
     * "navigate them away" closes the race that previously left the
     * user on the dashboard with a half-cleared session.
     */
    private val forceLogoutTick = androidx.compose.runtime.mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Edge-to-edge: window draws under the system bars; we pad content via insets.
        enableEdgeToEdge()
        // FLAG_SECURE is applied per-screen via [SecureScreen] only on protected
        // viewers (PDF/video/live/quiz). Applying it globally previously broke
        // the user's ability to screenshot their own content (referral codes,
        // results, support tickets) without preventing leaks during playback.

        val intentData = intent.data
        if (intentData != null) {
            LinkState.originalLink = intentData.toString()
        }

        // Notification deep-link path: read extras the FCMService
        // stamped onto the launching intent.
        deepLinkRoute.value = resolveDeepLinkRoute(intent)

        com.razorpay.Checkout.preload(applicationContext)
        SyncManager.scheduleSync(applicationContext)

        val userId = GetSession.getUserId(this)
        val userRole = GetSession.getUserRole(this)

        // Attach user context to crash reports. These keys appear on every
        // Crashlytics report so we know which app version, user, and role
        // crashed without having to repro.
        com.studypur.quizx.common.Logger.setUserId(userId)
        com.studypur.quizx.common.Logger.setKey("role", userRole.name)
        com.studypur.quizx.common.Analytics.setUserId(userId)
        com.studypur.quizx.common.Analytics.setUserProperty("role", userRole.name)
        com.studypur.quizx.common.Logger.setKey(
            "app_version",
            com.studypur.quizx.config.AppConfig.buildLabel
        )
        com.studypur.quizx.common.Logger.setKey("debug_build", com.studypur.quizx.config.AppConfig.isDebug)

        setContent {
            LaunchedEffect(userId) {
                if (userId != null) {
                    val isValid = SessionManager.validateSession(this@MainActivity, userId)
                    if (!isValid) {
                        // Force-logout path: another device claimed the
                        // active session. Order matters here:
                        //   1. AWAIT Logout so prefs + Firebase Auth +
                        //      Firestore are fully torn down
                        //   2. THEN bump forceLogoutTick so Navigation
                        //      pops to "login" with a clean slate
                        //   3. THEN show the snackbar so the user sees
                        //      it on the login screen, not bouncing
                        //      between dashboard and login
                        Logout.execute(this@MainActivity)
                        forceLogoutTick.intValue += 1
                        showSnackbar(getString(com.studypur.quizx.R.string.session_logged_out_other_device))
                    } else {
                        com.studypur.quizx.notification.NotificationHandler.subscribeToTopic("all_users")
                        if (userRole == UserRole.STUDENT) {
                            GamificationManager.checkAndUpdateStreak(userId)
                        }
                    }
                }
            }

            val isOnline by NetworkUtils.observeIsOnline(this@MainActivity)
                .collectAsState(initial = NetworkUtils.isNetworkAvailable(this@MainActivity))
            val isOffline = !isOnline
            LaunchedEffect(isOffline) {
                com.studypur.quizx.common.Logger.setKey("is_offline", isOffline)
            }
            val appSettings by AppSettings.observe(this@MainActivity).collectAsState()
            val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
            val darkTheme = when (appSettings.themeMode) {
                AppThemeMode.SYSTEM -> systemDark
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }
            val localizedContext = androidx.compose.runtime.remember(appSettings.languageMode) {
                this@MainActivity.withAppLanguage(appSettings.languageMode)
            }

            QuizXTheme(userRole = userRole, darkTheme = darkTheme) {
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalContext provides localizedContext,
                    com.studypur.quizx.ui.state.LocalAppSnackbarHost provides snackbarHost
                ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    // The status-bar inset goes on the offline banner when it's showing,
                    // otherwise on the screen content. This keeps the banner reading
                    // correctly even when it's drawn beneath the status bar.
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (isOffline) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.errorContainer)
                                    .windowInsetsPadding(WindowInsets.statusBars)
                                    .padding(8.dp)
                            ) {
                                Text(
                                    text = androidx.compose.ui.res.stringResource(com.studypur.quizx.R.string.offline_banner),
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.fillMaxWidth(),
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            // Reserve the status-bar height when the banner is hidden so
                            // screens still see a content area starting below the status bar.
                            Spacer(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .windowInsetsPadding(WindowInsets.statusBars)
                                    .height(0.dp)
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            // Force-update gate — non-dismissible UI shown
                            // when this build's versionCode is below the
                            // server-published min_supported_version_code.
                            // Defaults to "permissive" until Remote Config
                            // activates, so a fetch failure can't lock
                            // every user out of the app.
                            var forceUpdate by androidx.compose.runtime.remember {
                                androidx.compose.runtime.mutableStateOf(false)
                            }
                            var updateMessage by androidx.compose.runtime.remember {
                                androidx.compose.runtime.mutableStateOf("")
                            }
                            var playStoreUrl by androidx.compose.runtime.remember {
                                androidx.compose.runtime.mutableStateOf("")
                            }
                            LaunchedEffect(Unit) {
                                remoteConfig.initialize()
                                val minCode = remoteConfig.minSupportedVersionCode()
                                if (minCode > com.studypur.quizx.config.AppConfig.versionCode) {
                                    updateMessage = remoteConfig.forceUpdateMessage()
                                    playStoreUrl = remoteConfig.playStoreUrl()
                                    forceUpdate = true
                                }
                            }

                            if (forceUpdate) {
                                val resolvedMessage = updateMessage.ifBlank {
                                    androidx.compose.ui.res.stringResource(
                                        com.studypur.quizx.R.string.force_update_default_message
                                    )
                                }
                                com.studypur.quizx.ui.state.ForceUpdateScreen(
                                    title = androidx.compose.ui.res.stringResource(
                                        com.studypur.quizx.R.string.force_update_title
                                    ),
                                    message = resolvedMessage,
                                    actionLabel = androidx.compose.ui.res.stringResource(
                                        com.studypur.quizx.R.string.force_update_action
                                    ),
                                    onUpdateClick = {
                                        if (playStoreUrl.isNotBlank()) {
                                            startActivity(
                                                android.content.Intent(
                                                    android.content.Intent.ACTION_VIEW,
                                                    android.net.Uri.parse(playStoreUrl)
                                                )
                                            )
                                        }
                                    }
                                )
                            } else {
                                Navigation(
                                    deepLinkRoute = deepLinkRoute.value,
                                    forceLogoutTick = forceLogoutTick.intValue
                                )
                            }
                            // Place the SnackbarHost in the same coordinate
                            // space as Navigation so it overlays content
                            // (above bottom-nav bars from feature Scaffolds).
                            androidx.compose.material3.SnackbarHost(
                                hostState = snackbarHost,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .windowInsetsPadding(WindowInsets.navigationBars)
                            )
                        }
                    }
                }
                }
            }
        }
    }

    override fun onPaymentSuccess(razorpayPaymentId: String?, paymentData: PaymentData?) {
        // Subscription Checkout: Razorpay's success callback fires
        // after the user authorises the mandate / first charge. We
        // don't need a client-side verify round-trip — the Razorpay
        // webhook flips `subscriptions/{id}.status` to ACTIVE on the
        // first `subscription.charged` event. Just show confirmation
        // and reset; SubscriptionsScreen's snapshot listener will
        // pick up the doc-status change once the webhook lands.
        if (PaymentState.mode == com.studypur.quizx.payment.PaymentMode.SUBSCRIPTION) {
            showSnackbar("Subscription authorised. Activation will appear shortly.")
            PaymentState.reset()
            return
        }

        val amount = PaymentState.currentAmount
        val itemId = PaymentState.currentItemId

        PaymentHandler.handlePaymentSuccess(
            context = this,
            itemId = itemId,
            amount = amount,
            paymentData = paymentData,
            onSuccessCallback = {
                showSnackbar("Payment successful & verified")
                PaymentState.reset()
            },
            onFailureCallback = { error ->
                showSnackbar(error)
                PaymentState.reset()
            }
        )
    }

    override fun onPaymentError(errorCode: Int, response: String?, paymentData: PaymentData?) {
        // Subscription error: nothing server-side has been written
        // (the createSubscription CF wrote a PENDING doc; the
        // webhook eventually marks it as failed if Razorpay never
        // collects). No server round-trip needed here — show the
        // user the error and let them retry from the screen.
        if (PaymentState.mode == com.studypur.quizx.payment.PaymentMode.SUBSCRIPTION) {
            showSnackbar(response ?: "Subscription authorisation cancelled.")
            PaymentState.reset()
            return
        }

        val amount = PaymentState.currentAmount
        val itemId = PaymentState.currentItemId

        PaymentHandler.handlePaymentError(
            context = this,
            itemId = itemId,
            amount = amount,
            code = errorCode,
            response = response,
            onFailureCallback = { error ->
                showSnackbar(error)
                PaymentState.reset()
            }
        )
    }

    /**
     * Receives intents while the activity is already running (e.g.
     * notification tapped while app is in the foreground or recents).
     * Re-runs the deep-link resolution so the Compose state flips and
     * the navigation graph routes to the new destination.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.data?.let { LinkState.originalLink = it.toString() }
        deepLinkRoute.value = resolveDeepLinkRoute(intent)
    }

    /**
     * Maps the FCM service's intent extras into a Compose route string.
     * Returns null when the intent has no recognised deep-link payload.
     *
     * The mapping is defensive — if `route` doesn't match any known
     * destination shape we drop it. Same for path-id mismatches (e.g.
     * `route="content_screen"` without a `contentId`) — better to
     * land the user on the home screen than to hit a navigation crash.
     */
    private fun resolveDeepLinkRoute(intent: Intent?): String? {
        if (intent == null) return null
        val data = intent.data
        if (AuthRedirects.isLoginLink(data)) {
            return "email_verification"
        }
        val route = intent.getStringExtra(
            com.studypur.quizx.notification.FCMService.EXTRA_DEEPLINK_ROUTE
        ) ?: return null
        val contentId = intent.getStringExtra(
            com.studypur.quizx.notification.FCMService.EXTRA_DEEPLINK_CONTENT_ID
        )
        val batchId = intent.getStringExtra(
            com.studypur.quizx.notification.FCMService.EXTRA_DEEPLINK_BATCH_ID
        )
        val testId = intent.getStringExtra(
            com.studypur.quizx.notification.FCMService.EXTRA_DEEPLINK_TEST_ID
        )
        val attemptId = intent.getStringExtra(
            com.studypur.quizx.notification.FCMService.EXTRA_DEEPLINK_ATTEMPT_ID
        )
        val sessionId = intent.getStringExtra(
            com.studypur.quizx.notification.FCMService.EXTRA_DEEPLINK_SESSION_ID
        )

        // Closed set of recognised destinations. Each branch composes
        // the route the same way Navigation.kt's composable() entries
        // expect them.
        return when (route) {
            "content_screen" ->
                contentId?.takeIf { it.isNotBlank() }?.let { "content_screen/$it" }
            "batch_detail" ->
                batchId?.takeIf { it.isNotBlank() }?.let { "batch_detail/$it" }
            "quiz_result" ->
                attemptId?.takeIf { it.isNotBlank() }?.let { "quiz_result/$it" }
            "live_student" ->
                sessionId?.takeIf { it.isNotBlank() }?.let { "live_student/$it" }
            "take_quiz" ->
                testId?.takeIf { it.isNotBlank() }?.let { "take_quiz/$it" }
            "notifications_list", "my_reports", "review_reports", "review_comment_reports",
            "my_payments", "my_downloads", "my_earnings", "battle_history", "live_join",
            "owner_dashboard", "owner_reports", "owner_payouts", "owner_refunds", "manage_creator_requests",
            "moderate_content", "system_logs" ->
                route
            else -> null
        }
    }

    private fun android.content.Context.withAppLanguage(mode: AppLanguageMode): android.content.Context {
        val tag = mode.tag ?: return this
        val locale = java.util.Locale.forLanguageTag(tag)
        java.util.Locale.setDefault(locale)
        val config = android.content.res.Configuration(resources.configuration)
        config.setLocale(locale)
        return createConfigurationContext(config)
    }
}
