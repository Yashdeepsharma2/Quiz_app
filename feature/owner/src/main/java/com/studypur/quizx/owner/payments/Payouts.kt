package com.studypur.quizx.owner.payments

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.creator.earnings.CreatorPayoutDetails
import com.studypur.quizx.creator.earnings.PayoutRequest
import com.studypur.quizx.ui.state.AppMessage
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

private val PAYOUT_STATUS_FILTERS = listOf("ALL", "PENDING", "APPROVED", "PAID", "REJECTED")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Payouts(viewModel: PayoutsViewModel = hiltViewModel()) {
    val showMessage = AppMessage.show()
    LaunchedEffect(viewModel) { viewModel.load() }
    val state by viewModel.state.collectAsState()
    var markingPaidFor by remember { mutableStateOf<PayoutRequest?>(null) }
    var revertingFor by remember { mutableStateOf<PayoutRequest?>(null) }

    markingPaidFor?.let { request ->
        MarkPayoutPaidDialog(
            request = request,
            details = if (state.payoutDetailsForCreator == request.creatorId) state.payoutDetails else null,
            isLoadingDetails = state.isLoadingPayoutDetails && state.payoutDetailsForCreator == request.creatorId,
            detailsError = if (state.payoutDetailsForCreator == request.creatorId) state.payoutDetailsError?.message else null,
            onRetryDetails = { viewModel.loadPayoutDetails(request.creatorId) },
            onDismiss = {
                markingPaidFor = null
                viewModel.clearPayoutDetails()
            },
            onConfirm = { reference, verified ->
                markingPaidFor = null
                viewModel.clearPayoutDetails()
                viewModel.markPaid(request.requestId, reference, verified, showMessage)
            }
        )
    }

    revertingFor?.let { request ->
        RevertPayoutStatusDialog(
            request = request,
            onDismiss = { revertingFor = null },
            onConfirm = { reason ->
                revertingFor = null
                viewModel.revertPaidStatus(request.requestId, reason, showMessage)
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.ui_creator_settlements), style = MaterialTheme.typography.headlineMedium)
            TextButton(onClick = { viewModel.load() }, enabled = !state.isLoading) {
                Text(if (state.isLoading) "Loading…" else "Refresh")
            }
        }
        Text(
            "Review payout requests, confirm creator destinations, and record completed transfers.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            "Pending ${state.requests.count { it.status == "PENDING" }}   ·   " +
                "Approved ${state.requests.count { it.status == "APPROVED" }}   ·   " +
                "Paid ${state.requests.count { it.status == "PAID" }}",
            style = MaterialTheme.typography.labelLarge
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PAYOUT_STATUS_FILTERS.forEach { status ->
                FilterChip(
                    selected = state.statusFilter == status,
                    onClick = { viewModel.setStatusFilter(status) },
                    label = { Text(status.lowercase().replaceFirstChar { it.uppercase() }) }
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))

        val visibleRequests = if (state.statusFilter == "ALL") {
            state.requests
        } else {
            state.requests.filter { it.status == state.statusFilter }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.isLoading && state.requests.isEmpty() -> LoadingState()
                state.error != null && state.requests.isEmpty() -> ErrorState(
                    title = "Couldn't load payout requests",
                    description = state.error?.message,
                    onRetry = { viewModel.load() }
                )
                visibleRequests.isEmpty() -> EmptyState(
                    title = if (state.statusFilter == "ALL") "No payout requests" else "No ${state.statusFilter.lowercase()} requests",
                    description = if (state.statusFilter == "ALL") "New creator payout requests will appear here." else "Try a different status filter."
                )
                else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                    item {
                        Text(
                            "${visibleRequests.size} request${if (visibleRequests.size == 1) "" else "s"}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                    items(visibleRequests, key = { it.requestId }) { request ->
                        PayoutRequestCard(
                            request = request,
                            isWorking = state.workingOn == request.requestId,
                            isBusy = state.workingOn != null,
                            onDecision = { decision -> viewModel.decide(request.requestId, decision, showMessage) },
                            onMarkPaid = {
                                markingPaidFor = request
                                viewModel.loadPayoutDetails(request.creatorId)
                            },
                            onRevert = { revertingFor = request }
                        )
                    }
                }
            }
        }
        if (state.error != null && state.requests.isNotEmpty()) {
            Text(
                "Refresh failed: ${state.error?.message ?: "unknown error"}",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun PayoutRequestCard(
    request: PayoutRequest,
    isWorking: Boolean,
    isBusy: Boolean,
    onDecision: (String) -> Unit,
    onMarkPaid: () -> Unit,
    onRevert: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "₹${"%.2f".format(request.amount)}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(request.status, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
            Text("Creator: ${request.creatorId}", style = MaterialTheme.typography.bodyMedium)
            Text("Request: ${request.requestId}", style = MaterialTheme.typography.bodySmall)

            if (request.status == "PAID") {
                Text(
                    "Transfer reference: ${request.paymentReference.ifBlank { "Not recorded" }}",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            if (request.status == "APPROVED" && request.paymentReference.isNotBlank()) {
                Text(
                    "Previously marked paid · reference ${request.paymentReference}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                Text(
                    "The status correction did not undo the transfer or restore settled earnings. Verify the transfer history before marking paid again.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (request.status == "APPROVED" && request.payoutStatusRevertReason.isNotBlank()) {
                Text("Last status-correction reason: ${request.payoutStatusRevertReason}", style = MaterialTheme.typography.bodySmall)
            }

            if (request.status == "PENDING") {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(enabled = !isBusy, onClick = { onDecision("REJECTED") }) {
                        Text(stringResource(R.string.ui_reject), color = MaterialTheme.colorScheme.error)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(enabled = !isBusy, onClick = { onDecision("APPROVED") }) {
                        Text(if (isWorking) "Working…" else "Approve & settle")
                    }
                }
            } else if (request.status == "APPROVED") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Button(enabled = !isBusy, onClick = onMarkPaid) {
                        Text(if (isWorking) "Working…" else "Mark this payout paid")
                    }
                }
            } else if (request.status == "PAID") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(enabled = !isBusy, onClick = onRevert) {
                        Text(if (isWorking) "Working…" else "Revert paid status", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkPayoutPaidDialog(
    request: PayoutRequest,
    details: CreatorPayoutDetails?,
    isLoadingDetails: Boolean,
    detailsError: String?,
    onRetryDetails: () -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (paymentReference: String, verifiedDestination: Boolean) -> Unit
) {
    var paymentReference by remember(request.requestId) { mutableStateOf("") }
    var destinationConfirmed by remember(request.requestId) { mutableStateOf(false) }
    val hasDestination = !isLoadingDetails && detailsError == null && details != null &&
        (details.upiId.isNotBlank() || details.bankDetails.isNotBlank())
    val validReference = paymentReference.trim().let { reference ->
        reference.length in 3..128 && reference.matches(Regex("[A-Za-z0-9._/-]+"))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ui_verify_and_record_payout)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Creator: ${request.creatorId}", style = MaterialTheme.typography.bodyMedium)
                Text("Amount: ₹${"%.2f".format(request.amount)}", style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.ui_payout_destination), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                when {
                    isLoadingDetails -> Text(stringResource(R.string.ui_loading_creator_payout_details))
                    detailsError != null -> {
                        Text("Could not load payout details: $detailsError", color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = onRetryDetails) { Text(stringResource(R.string.action_retry)) }
                    }
                    details == null -> Text(
                        "No payout details are available. Do not mark this request paid until the creator's destination can be reviewed.",
                        color = MaterialTheme.colorScheme.error
                    )
                    else -> {
                        if (details.name.isNotBlank()) Text("Account name: ${details.name}")
                        if (details.upiId.isNotBlank()) Text("UPI ID: ${details.upiId}")
                        if (details.bankDetails.isNotBlank()) Text("Bank details: ${details.bankDetails}")
                        if (!hasDestination) Text(stringResource(R.string.ui_no_upi_id_or_bank_details_are_on_file), color = MaterialTheme.colorScheme.error)
                    }
                }

                if (request.paymentReference.isNotBlank()) {
                    Text(
                        "Previous payment record: ${request.paymentReference}. The status was reverted only; this did not undo any transfer or restore settled earnings. Do not send another transfer just because the status is approved again. Reconcile the existing transfer first.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    Text(
                        "Only use this action after the transfer has been completed outside the app. This records the transfer; it does not send money.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    value = paymentReference,
                    onValueChange = { if (it.length <= 128) paymentReference = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.ui_transfer_reference)) },
                    supportingText = { Text(stringResource(R.string.ui_required_3_128_letters_numbers)) },
                    singleLine = true
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = destinationConfirmed,
                        onCheckedChange = { destinationConfirmed = it },
                        enabled = hasDestination
                    )
                    Text(
                        "I reviewed this destination and verified the transfer is complete.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = hasDestination && destinationConfirmed && validReference,
                onClick = { onConfirm(paymentReference.trim(), destinationConfirmed) }
            ) { Text(stringResource(R.string.ui_confirm_paid)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.quiz_cancel)) } }
    )
}

@Composable
private fun RevertPayoutStatusDialog(
    request: PayoutRequest,
    onDismiss: () -> Unit,
    onConfirm: (reason: String) -> Unit
) {
    var reason by remember(request.requestId) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ui_revert_paid_status_confirm)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Payout request: ${request.requestId}")
                Text(
                    "This is a status-only correction: PAID will return to APPROVED. It will NOT reverse a bank or UPI transfer, restore earnings-ledger entries, or otherwise undo a financial transaction. Reconcile the actual transfer separately.",
                    color = MaterialTheme.colorScheme.error
                )
                if (request.paymentReference.isNotBlank()) {
                    Text("Recorded transfer reference: ${request.paymentReference}")
                }
                OutlinedTextField(
                    value = reason,
                    onValueChange = { if (it.length <= 500) reason = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.ui_audit_reason)) },
                    supportingText = { Text(stringResource(R.string.ui_explain_why_the_paid_marker_is_being_corrected_8_50)) },
                    minLines = 3
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = reason.trim().length in 8..500,
                onClick = { onConfirm(reason.trim()) }
            ) { Text(stringResource(R.string.ui_revert_to_approved)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.quiz_cancel)) } }
    )
}
