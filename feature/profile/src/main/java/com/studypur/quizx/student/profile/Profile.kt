package com.studypur.quizx.student.profile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.filled.Person
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.core.ui.R
import com.studypur.quizx.auth.session.GetSession
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Profile(
    onLinkEmailClick: () -> Unit,
    onBecomeCreatorClick: () -> Unit,
    onAdminPanelClick: () -> Unit,
    onReferClick: () -> Unit = {},
    onBookmarksClick: () -> Unit = {},
    onNotesClick: () -> Unit = {},
    onOffersClick: () -> Unit = {},
    onTasksClick: () -> Unit = {},
    onFavouriteCategoriesClick: () -> Unit = {},
    onStudentAnalyticsClick: () -> Unit = {},
    onQuizHistoryClick: () -> Unit = {},
    onMyReportsClick: () -> Unit = {},
    onPrivacyClick: () -> Unit = {},
    onTermsClick: () -> Unit = {},
    onRefundPolicyClick: () -> Unit = {},
    onDeleteAccountClick: () -> Unit = {},
    onBattleHistoryClick: () -> Unit = {},
    onMyPaymentsClick: () -> Unit = {},
    onMyDownloadsClick: () -> Unit = {},
    onSettingsClick: () -> Unit = {},
    onEditProfileClick: () -> Unit = {},
    onMySubscriptionsClick: () -> Unit = {},
    onLogout: () -> Unit = {},
    viewModel: ProfileViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val userId = GetSession.getUserId(context).orEmpty()
    val sessionRole = GetSession.getUserRole(context)
    LaunchedEffect(userId) { viewModel.load(userId) }
    val state by viewModel.state.collectAsState()
    val user = state.user
    val gamificationData = state.gamification
    val isLoading = state.isLoading
    var showLogoutConfirm by remember { mutableStateOf(false) }
    var isLoggingOut by remember { mutableStateOf(false) }
    val logoutScope = androidx.compose.runtime.rememberCoroutineScope()

    // Verification snackbars — surface success / error from the VM.
    val showMessage = com.studypur.quizx.ui.state.AppMessage.show()
    LaunchedEffect(state.verificationSentTick) {
        if (state.verificationSentTick > 0) {
            showMessage(context.getString(R.string.profile_email_verify_sent))
        }
    }
    LaunchedEffect(state.verificationError) {
        state.verificationError?.let { code ->
            val message = when (code) {
                "no_email" -> context.getString(R.string.profile_email_verify_no_email)
                else -> context.getString(R.string.profile_email_verify_failed_format, code)
            }
            showMessage(message)
            viewModel.clearVerificationError()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (isLoading) {
            CircularProgressIndicator()
        } else if (user != null) {
            // Smart-cast works through `user` since it's a local val
            // captured at the top of the function from state.user.
            val currentUser = user

            Card(
                modifier = Modifier.fillMaxWidth(),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Avatar circle — falls back to a Person icon when
                    // the user hasn't uploaded a photo.
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (currentUser.avatarUrl.isNotBlank()) {
                            coil.compose.AsyncImage(
                                model = currentUser.avatarUrl,
                                contentDescription = null,
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                modifier = Modifier
                                    .size(96.dp)
                                    .clip(androidx.compose.foundation.shape.CircleShape)
                            )
                        } else {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .size(96.dp)
                                    .clip(androidx.compose.foundation.shape.CircleShape)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    androidx.compose.material3.Icon(
                                        imageVector = androidx.compose.material.icons.Icons.Filled.Person,
                                        contentDescription = null,
                                        modifier = Modifier.size(56.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))

                    // Display name with userId fallback. Legacy accounts
                    // without a chosen handle render "User XXXXX" so
                    // they're never blank.
                    val effectiveDisplayName = currentUser.displayName.ifBlank {
                        stringResource(R.string.edit_profile_default_name_format,
                            currentUser.userId.take(6))
                    }
                    Text(text = effectiveDisplayName, style = MaterialTheme.typography.headlineSmall)

                    Spacer(modifier = Modifier.height(4.dp))
                    Text(text = stringResource(R.string.profile_user_id_format, currentUser.userId),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (currentUser.phone.isNotEmpty()) {
                        Text(text = stringResource(R.string.profile_phone_format, currentUser.phone),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    // Email verification status block. Only renders when
                    // the user has an email linked; otherwise we'd be
                    // surfacing UI for a situation that has no action.
                    if (currentUser.email.isNotBlank() && state.isEmailVerified != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        EmailVerificationRow(
                            email = currentUser.email,
                            isVerified = state.isEmailVerified == true,
                            isSending = state.isSendingVerification,
                            onSendClick = viewModel::sendEmailVerification
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    val badgeColor = when (sessionRole) {
                        com.studypur.quizx.auth.session.UserRole.OWNER -> Color(0xFFFFD700)
                        com.studypur.quizx.auth.session.UserRole.CREATOR -> Color(0xFF800080)
                        com.studypur.quizx.auth.session.UserRole.STUDENT -> Color(0xFF0000FF)
                    }

                    @OptIn(ExperimentalMaterial3Api::class)
                    Badge(containerColor = badgeColor) {
                        Text(
                            text = sessionRole.name,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            color = Color.White
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(text = state.followerCount.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                            Text(text = "Followers", style = MaterialTheme.typography.labelMedium)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(text = state.followingCount.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                            Text(text = "Following", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    OutlinedButton(
                        onClick = onEditProfileClick,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.profile_edit_action)) }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Gamification Badges Section
            Card(
                modifier = Modifier.fillMaxWidth(),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(text = stringResource(R.string.profile_achievements_heading), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(8.dp))

                    val unlockedBadges = gamificationData?.badges?.distinct() ?: emptyList()
                    if (unlockedBadges.isEmpty()) {
                        Text(stringResource(R.string.profile_no_badges), style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            unlockedBadges.forEach { badgeName ->
                                Surface(
                                    color = Color(0xFFFFD700).copy(alpha = 0.2f),
                                    shape = MaterialTheme.shapes.small,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFFD700))
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                                        Text("🏆 ", style = MaterialTheme.typography.bodySmall)
                                        Text(badgeName, style = MaterialTheme.typography.labelMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = Color(0xFFB8860B))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            if (sessionRole == com.studypur.quizx.auth.session.UserRole.STUDENT) {
                Button(
                    onClick = onBecomeCreatorClick,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.profile_become_creator))
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            if (sessionRole == com.studypur.quizx.auth.session.UserRole.OWNER) {
                Button(
                    onClick = onAdminPanelClick,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.profile_admin_panel))
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            OutlinedButton(
                onClick = onBookmarksClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.profile_my_bookmarks))
            }
            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = onFavouriteCategoriesClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.ui_favourite_categories))
            }
            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = onStudentAnalyticsClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.ui_performance_analytics))
            }
            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = onQuizHistoryClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.ui_quiz_attempt_history))
            }
            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = onMyReportsClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.ui_my_reports_replies))
            }
            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = onOffersClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.profile_offers))
            }
            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = onTasksClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.ui_my_to_do_tasks))
            }
            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = onNotesClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.profile_my_notes))
            }
            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = onBattleHistoryClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.profile_battle_history))
            }
            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = onMyPaymentsClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.profile_my_payments))
            }
            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = onMyDownloadsClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.profile_my_downloads))
            }
            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = onMySubscriptionsClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.profile_my_subscriptions))
            }
            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = onSettingsClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.profile_settings))
            }
            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = onReferClick,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
            ) {
                Text(stringResource(R.string.profile_refer_earn))
            }
            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = onLinkEmailClick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.profile_link_email))
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Legal entries — required for Play Store policy.
            Text(
                stringResource(R.string.profile_about_heading),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            TextButton(
                onClick = onPrivacyClick,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.profile_privacy_policy)) }
            TextButton(
                onClick = onTermsClick,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.profile_terms_of_service)) }
            TextButton(
                onClick = onRefundPolicyClick,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.profile_refund_policy)) }

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedButton(
                onClick = { showLogoutConfirm = true },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Text(stringResource(R.string.action_logout))
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Account deletion — Play Store policy requires this be reachable
            // from inside the app, not only from a website.
            TextButton(
                enabled = !sessionRole.isOwner,
                onClick = onDeleteAccountClick,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                )
            ) {
                Text(stringResource(R.string.profile_delete_account))
            }
        } else {
            Text(stringResource(R.string.profile_user_not_found))
        }
    }

    if (showLogoutConfirm) {
        AlertDialog(
            // Disable dismissal while the logout is in flight — the
            // dialog stays visible (with a disabled confirm button)
            // until the suspend Logout returns. Tapping outside or
            // hitting back during teardown would race with the
            // navigation pop.
            onDismissRequest = { if (!isLoggingOut) showLogoutConfirm = false },
            title = { Text(stringResource(R.string.profile_logout_confirm_title)) },
            text = { Text(stringResource(R.string.profile_logout_confirm_message)) },
            confirmButton = {
                TextButton(
                    enabled = !isLoggingOut,
                    onClick = {
                        if (isLoggingOut) return@TextButton
                        isLoggingOut = true
                        // Await the suspending Logout BEFORE calling
                        // onLogout() (which navigates to "login").
                        // The previous fire-and-forget version raced
                        // navigation against prefs.clear() / signOut(),
                        // so the login screen's auto-login effect
                        // could see still-cached state and bounce the
                        // user back into the app.
                        logoutScope.launch {
                            com.studypur.quizx.auth.session.Logout.execute(context)
                            showLogoutConfirm = false
                            isLoggingOut = false
                            onLogout()
                        }
                    }
                ) {
                    Text(
                        text = stringResource(
                            if (isLoggingOut) R.string.profile_logout_confirm_progress
                            else R.string.action_logout
                        ),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isLoggingOut,
                    onClick = { showLogoutConfirm = false }
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}


/**
 * Inline email-verification status row. Renders a small badge plus a
 * "Send verification email" action when not yet verified.
 *
 * Kept inside `Profile.kt` rather than a sibling file because the
 * row is tightly coupled to the surrounding ProfileViewModel state.
 */
@Composable
private fun EmailVerificationRow(
    email: String,
    isVerified: Boolean,
    isSending: Boolean,
    onSendClick: () -> Unit
) {
    Surface(
        color = if (isVerified) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth()
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            androidx.compose.foundation.layout.Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = email,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isVerified) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = stringResource(
                        if (isVerified) R.string.profile_email_verified
                        else R.string.profile_email_unverified
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isVerified) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onErrorContainer
                )
            }
            if (!isVerified) {
                TextButton(onClick = onSendClick, enabled = !isSending) {
                    Text(stringResource(
                        if (isSending) R.string.profile_email_verify_sending
                        else R.string.profile_email_verify_send
                    ))
                }
            }
        }
    }
}
