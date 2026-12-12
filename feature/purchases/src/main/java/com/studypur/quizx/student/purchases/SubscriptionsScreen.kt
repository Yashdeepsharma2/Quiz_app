package com.studypur.quizx.student.purchases

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.core.ui.R
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.payment.SubscriptionPlan
import com.studypur.quizx.payment.UserSubscription
import com.studypur.quizx.ui.state.AppMessage
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

/**
 * Lists published subscription plans and the calling user's
 * subscription status against each. The actual Razorpay Checkout
 * integration is staged separately — this screen calls
 * `viewModel.subscribe(userId, planId)` which returns a razorpaySubscriptionId
 * that the caller hands to the Razorpay Checkout SDK via
 * RazorpayManager.startSubscription. The Razorpay webhook flips
 * `subscriptions/{id}.status` to ACTIVE on the first successful
 * charge; SubscriptionsScreen's snapshot listener reflects the
 * change without needing a manual refresh.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionsScreen(
    viewModel: SubscriptionsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val userId = GetSession.getUserId(context).orEmpty()
    LaunchedEffect(userId) { viewModel.bind(userId) }
    val state by viewModel.state.collectAsState()
    val showMessage = AppMessage.show()
    // Error-severity helper for failed flows — Long duration so the
    // user has time to read what went wrong before the snackbar
    // auto-dismisses. Money-flow surfaces (subscribe / cancel /
    // checkout-launch) deserve this; success snackbars stay Short
    // through the regular `showMessage`.
    val showError = AppMessage.showError()

    LaunchedEffect(state.checkoutLaunch) {
        val launch = state.checkoutLaunch ?: return@LaunchedEffect
        val activity = context as? android.app.Activity
        if (activity == null) {
            showError("Unable to start subscription checkout.")
            viewModel.consumeCheckoutLaunch()
            return@LaunchedEffect
        }

        // Stamp the global Razorpay state so MainActivity's
        // onPaymentSuccess / onPaymentError know this is a
        // subscription flow (skip verifyPayment, just acknowledge —
        // the webhook handles the doc state).
        com.studypur.quizx.payment.PaymentState.mode =
            com.studypur.quizx.payment.PaymentMode.SUBSCRIPTION
        com.studypur.quizx.payment.PaymentState.currentSubscriptionId =
            launch.razorpaySubscriptionId

        val result = com.studypur.quizx.payment.RazorpayManager.startSubscription(
            activity = activity,
            razorpaySubscriptionId = launch.razorpaySubscriptionId,
            planTitle = launch.planTitle,
            userEmail = launch.userEmail,
            userPhone = launch.userPhone
        )
        if (result is com.studypur.quizx.payment.RazorpayLaunchResult.Failed) {
            showError(result.reason)
            com.studypur.quizx.payment.PaymentState.reset()
        }
        viewModel.consumeCheckoutLaunch()
    }
    LaunchedEffect(state.cancelledTick) {
        if (state.cancelledTick > 0) {
            showMessage(context.getString(R.string.subscriptions_cancel_done))
        }
    }
    LaunchedEffect(state.error) {
        state.error?.let {
            showError(context.getString(R.string.subscriptions_failed_format, it))
            viewModel.clearError()
        }
    }

    var pendingCancel by remember { mutableStateOf<UserSubscription?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.subscriptions_title), fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when {
                state.isLoading -> LoadingState()
                state.error != null && state.plans.isEmpty() -> ErrorState(
                    title = stringResource(R.string.subscriptions_error_title),
                    description = state.error
                )
                state.plans.isEmpty() -> EmptyState(
                    title = stringResource(R.string.subscriptions_empty_title),
                    description = stringResource(R.string.subscriptions_empty_description)
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(state.plans, key = { it.planId }) { plan ->
                        PlanCard(
                            plan = plan,
                            myStatus = state.mySubscriptions[plan.planId],
                            isWorking = state.isWorking,
                            onSubscribeClick = { viewModel.subscribe(userId, plan.planId) },
                            onCancelClick = { sub -> pendingCancel = sub }
                        )
                    }
                }
            }
        }
    }

    pendingCancel?.let { sub ->
        AlertDialog(
            onDismissRequest = { pendingCancel = null },
            title = { Text(stringResource(R.string.subscriptions_cancel_dialog_title)) },
            text = { Text(stringResource(R.string.subscriptions_cancel_dialog_message)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.cancel(sub.subscriptionId)
                    pendingCancel = null
                }) { Text(stringResource(R.string.subscriptions_cancel_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingCancel = null }) {
                    Text(stringResource(R.string.subscriptions_cancel_keep))
                }
            }
        )
    }
}

@Composable
private fun PlanCard(
    plan: SubscriptionPlan,
    myStatus: UserSubscription?,
    isWorking: Boolean,
    onSubscribeClick: () -> Unit,
    onCancelClick: (UserSubscription) -> Unit
) {
    val periodLabel = when (plan.billingPeriod.lowercase()) {
        "yearly" -> stringResource(R.string.subscriptions_period_yearly)
        "quarterly" -> stringResource(R.string.subscriptions_period_quarterly)
        else -> stringResource(R.string.subscriptions_period_monthly)
    }
    val statusLabel = when (myStatus?.status) {
        UserSubscription.STATUS_ACTIVE -> stringResource(R.string.subscriptions_active_label)
        UserSubscription.STATUS_PENDING -> stringResource(R.string.subscriptions_pending_label)
        UserSubscription.STATUS_CANCELLED -> stringResource(R.string.subscriptions_cancelled_label)
        else -> null
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (myStatus?.status == UserSubscription.STATUS_ACTIVE)
                MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(plan.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (plan.description.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(plan.description, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(
                    R.string.subscriptions_price_format,
                    "%.0f".format(plan.priceInr),
                    periodLabel
                ),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (plan.includedBatchIds.isEmpty())
                    stringResource(R.string.subscriptions_includes_all)
                else
                    stringResource(R.string.subscriptions_includes_format, plan.includedBatchIds.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            statusLabel?.let {
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        it,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                if (myStatus == null || myStatus.status == UserSubscription.STATUS_EXPIRED) {
                    Button(onClick = onSubscribeClick, enabled = !isWorking) {
                        Text(stringResource(
                            if (isWorking) R.string.subscriptions_subscribing
                            else R.string.subscriptions_subscribe
                        ))
                    }
                } else if (myStatus.status == UserSubscription.STATUS_ACTIVE) {
                    OutlinedButton(
                        onClick = { onCancelClick(myStatus) },
                        enabled = !isWorking
                    ) { Text(stringResource(R.string.subscriptions_cancel)) }
                }
                // PENDING / CANCELLED states: no action button — wait
                // for the webhook to flip status, then the Cancel
                // button (or Subscribe again) appears.
            }
        }
    }
}
