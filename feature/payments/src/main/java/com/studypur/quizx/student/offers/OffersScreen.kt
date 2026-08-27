package com.studypur.quizx.student.offers

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.payment.Coupon
import com.studypur.quizx.ui.state.AppMessage
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OffersScreen(
    onBackClick: () -> Unit,
    viewModel: OffersViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    var showOfferModal by remember { mutableStateOf<Coupon?>(null) }
    val showMessage = AppMessage.show()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Special Offers", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when {
                state.isLoading -> LoadingState()
                state.error != null && state.offers.isEmpty() -> ErrorState(
                    title = "Couldn't load offers",
                    description = state.error?.message,
                    onRetry = { /* Reload handled inside VM automatically, but could add explicit trigger */ }
                )
                state.offers.isEmpty() -> EmptyState(
                    title = "No offers available",
                    description = "Check back later for new discounts and coupons."
                )
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(state.offers, key = { it.couponId }) { coupon ->
                            OfferCard(coupon = coupon, onClick = { showOfferModal = coupon })
                        }
                    }
                }
            }

            showOfferModal?.let { coupon ->
                OfferModal(
                    coupon = coupon,
                    onDismiss = { showOfferModal = null },
                    onCopyCode = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = ClipData.newPlainText("Coupon Code", coupon.code)
                        clipboard.setPrimaryClip(clip)
                        showMessage("Copied to clipboard!")
                        showOfferModal = null
                    }
                )
            }
        }
    }
}

@Composable
fun OfferCard(coupon: Coupon, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "${coupon.discountValue}${if(coupon.discountType == "PERCENT") "%" else "₹"} OFF",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text("Tap to view details and copy code", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun OfferModal(coupon: Coupon, onDismiss: () -> Unit, onCopyCode: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Offer Details") },
        text = {
            Column {
                Text(
                    text = "${coupon.discountValue}${if(coupon.discountType == "PERCENT") "%" else "₹"} OFF",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(16.dp))
                if (coupon.minAmount > 0) {
                    Text("Minimum order amount: ₹${coupon.minAmount}", style = MaterialTheme.typography.bodyMedium)
                }
                if (coupon.discountType == "PERCENT" && coupon.maxDiscount > 0) {
                    Text("Maximum discount: ₹${coupon.maxDiscount}", style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedTextField(
                    value = coupon.code,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Coupon Code") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = onCopyCode) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Copy Code")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
