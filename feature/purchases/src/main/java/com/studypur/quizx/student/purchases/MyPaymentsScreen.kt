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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.core.ui.R
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.payment.Payment
import com.studypur.quizx.payment.RefundRequest
import com.studypur.quizx.ui.state.AppMessage
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

/**
 * Lists the user's payments + offers a "Request refund" action on each
 * SUCCESS payment that doesn't already have an in-flight refund.
 *
 * Refund flow: user taps "Request refund" → reason dialog opens →
 * `requestRefund` CF runs → live snapshot listener picks up the new
 * refundRequest doc and the row flips to "Refund pending" automatically.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyPaymentsScreen(
    viewModel: MyPaymentsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val userId = GetSession.getUserId(context).orEmpty()
    LaunchedEffect(userId) { viewModel.bind(userId) }
    val state by viewModel.state.collectAsState()

    val showMessage = AppMessage.show()
    LaunchedEffect(state.refundError) {
        state.refundError?.let {
            showMessage(it)
            viewModel.clearRefundError()
        }
    }

    var refundTarget by remember { mutableStateOf<Payment?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.my_payments_title), fontWeight = FontWeight.Bold) },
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
                state.error != null -> ErrorState(
                    title = stringResource(R.string.my_payments_error_title),
                    description = state.error?.message
                )
                state.payments.isEmpty() -> EmptyState(
                    title = stringResource(R.string.my_payments_empty_title),
                    description = stringResource(R.string.my_payments_empty_description)
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(state.payments, key = { it.paymentId }) { payment ->
                        PaymentRow(
                            payment = payment,
                            refund = state.refundsByPaymentId[payment.paymentId],
                            onRequestRefundClick = { refundTarget = payment }
                        )
                    }
                }
            }
        }
    }

    refundTarget?.let { payment ->
        RefundReasonDialog(
            payment = payment,
            isSubmitting = state.isSubmittingRefund,
            onConfirm = { reason ->
                viewModel.requestRefund(payment.paymentId, reason) { ok ->
                    if (ok) {
                        showMessage(context.getString(R.string.refund_submitted_success))
                        refundTarget = null
                    }
                }
            },
            onDismiss = { refundTarget = null }
        )
    }
}

@Composable
private fun PaymentRow(
    payment: Payment,
    refund: RefundRequest?,
    onRequestRefundClick: () -> Unit
) {
    val refundLabel: String? = when (refund?.status) {
        RefundRequest.STATUS_PENDING -> stringResource(R.string.refund_status_pending)
        RefundRequest.STATUS_APPROVED -> stringResource(R.string.refund_status_approved)
        RefundRequest.STATUS_REJECTED -> stringResource(R.string.refund_status_rejected)
        else -> null
    }
    val canRequest = payment.isRefundable && refund == null

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = payment.itemId,
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(
                            R.string.my_payments_amount_format,
                            "%.2f".format(payment.amount)
                        ),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.my_payments_status_format, payment.status),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    payment.createdAt?.toDate()?.let { created ->
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Date: ${java.text.SimpleDateFormat("dd MMM yyyy, HH:mm", java.util.Locale.getDefault()).format(created)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Payment ID: ${payment.paymentId.take(12)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (payment.razorpayPaymentId.isNotBlank()) {
                        Text(
                            text = "Razorpay: ${payment.razorpayPaymentId}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    refundLabel?.let {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall,
                            color = when (refund?.status) {
                                RefundRequest.STATUS_APPROVED -> MaterialTheme.colorScheme.primary
                                RefundRequest.STATUS_REJECTED -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
                if (canRequest) {
                    OutlinedButton(onClick = onRequestRefundClick) {
                        Text(stringResource(R.string.refund_request_button))
                    }
                }
            }
        }
    }
}

@Composable
private fun RefundReasonDialog(
    payment: Payment,
    isSubmitting: Boolean,
    onConfirm: (reason: String) -> Unit,
    onDismiss: () -> Unit
) {
    var reason by remember { mutableStateOf("") }
    val canConfirm = reason.trim().length >= MIN_REASON_LEN && !isSubmitting

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(stringResource(R.string.refund_dialog_title)) },
        text = {
            Column {
                Text(
                    text = stringResource(
                        R.string.refund_dialog_summary_format,
                        "%.2f".format(payment.amount),
                        payment.itemId
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.refund_dialog_reason_prompt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = reason,
                    onValueChange = {
                        // Hard cap matches the CF's `reason.length > 1000` reject.
                        if (it.length <= MAX_REASON_LEN) reason = it
                    },
                    label = { Text(stringResource(R.string.refund_dialog_reason_label)) },
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 5
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(
                        R.string.refund_dialog_char_count_format,
                        reason.length, MAX_REASON_LEN
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(reason.trim()) },
                enabled = canConfirm
            ) {
                Text(stringResource(
                    if (isSubmitting) R.string.refund_dialog_submitting
                    else R.string.refund_dialog_submit
                ))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSubmitting) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

private const val MIN_REASON_LEN = 10
private const val MAX_REASON_LEN = 1000
