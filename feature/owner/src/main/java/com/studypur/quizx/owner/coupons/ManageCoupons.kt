package com.studypur.quizx.owner.coupons

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import android.content.ClipboardManager
import android.content.ClipData
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.payment.Coupon
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageCoupons(
    onBackClick: () -> Unit,
    viewModel: ManageCouponsViewModel = hiltViewModel()
) {
    LaunchedEffect(Unit) { viewModel.load() }
    val state by viewModel.state.collectAsState()
    val coupons = state.coupons
    val isLoading = state.isLoading
    var showCreateDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Manage Coupons", fontWeight = FontWeight.Bold) },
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
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreateDialog = true }) {
                Icon(Icons.Filled.Add, contentDescription = "Create Coupon")
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when {
                isLoading -> LoadingState()
                state.error != null && coupons.isEmpty() -> ErrorState(
                    title = "Couldn't load coupons",
                    description = state.error?.message,
                    onRetry = { viewModel.load() }
                )
                coupons.isEmpty() -> EmptyState(
                    title = "No coupons yet",
                    description = "Tap the + button to create your first coupon."
                )
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(coupons, key = { it.couponId }) { coupon ->
                            CouponCard(
                                coupon = coupon,
                                onToggleStatus = {
                                    viewModel.toggleActive(coupon.couponId, coupon.isActive)
                                },
                                onDelete = { viewModel.delete(coupon.couponId) }
                            )
                        }
                    }
                }
            }

            if (showCreateDialog) {
                CreateCouponDialog(
                    onDismiss = { showCreateDialog = false },
                    onSaved = { newCoupon ->
                        viewModel.create(newCoupon) {
                            showCreateDialog = false
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun CouponCard(coupon: Coupon, onToggleStatus: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    val showMessage = com.studypur.quizx.ui.state.AppMessage.show()

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = if (coupon.isActive) MaterialTheme.colorScheme.surfaceVariant else Color.LightGray.copy(alpha = 0.3f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(coupon.code, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
                    IconButton(onClick = {
                        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = ClipData.newPlainText("Coupon Code", coupon.code)
                        clipboard.setPrimaryClip(clip)
                        showMessage("Copied to clipboard!")
                    }) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = "Copy")
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text("Type: ${coupon.discountType} | Value: ${coupon.discountValue}", style = MaterialTheme.typography.bodyMedium)
            if (coupon.discountType == "PERCENT") {
                Text("Max Discount: ₹${coupon.maxDiscount}", style = MaterialTheme.typography.bodySmall)
            }
            Text("Min Order: ₹${coupon.minAmount}", style = MaterialTheme.typography.bodySmall)
            Text("Usage: ${coupon.usedCount} / ${coupon.usageLimit}", style = MaterialTheme.typography.bodySmall)

            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onToggleStatus,
                colors = ButtonDefaults.buttonColors(containerColor = if (coupon.isActive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            ) {
                Text(if (coupon.isActive) "Deactivate" else "Activate")
            }
        }
    }
}

@Composable
fun CreateCouponDialog(onDismiss: () -> Unit, onSaved: (Coupon) -> Unit) {
    var code by remember { mutableStateOf("") }
    var discountType by remember { mutableStateOf("PERCENT") }
    var discountValue by remember { mutableStateOf("") }
    var maxDiscount by remember { mutableStateOf("") }
    var minAmount by remember { mutableStateOf("") }
    var usageLimit by remember { mutableStateOf("") }
    var validityDays by remember { mutableStateOf("30") }

    var scope by remember { mutableStateOf("GLOBAL") }
    var targetId by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create New Coupon") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(value = code, onValueChange = { code = it.uppercase().trim() }, label = { Text("Coupon Code (e.g. DIWALI50)") })

                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = discountType == "PERCENT", onClick = { discountType = "PERCENT" })
                    Text("Percent")
                    Spacer(modifier = Modifier.width(8.dp))
                    RadioButton(selected = discountType == "FLAT", onClick = { discountType = "FLAT" })
                    Text("Flat")
                }

                OutlinedTextField(value = discountValue, onValueChange = { discountValue = it }, label = { Text("Discount Value") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                if (discountType == "PERCENT") {
                    OutlinedTextField(value = maxDiscount, onValueChange = { maxDiscount = it }, label = { Text("Max Discount Amount (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                OutlinedTextField(value = minAmount, onValueChange = { minAmount = it }, label = { Text("Min Order Amount (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(value = usageLimit, onValueChange = { usageLimit = it }, label = { Text("Usage Limit (Total uses)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(value = validityDays, onValueChange = { validityDays = it }, label = { Text("Validity (Days)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))

                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = scope == "GLOBAL", onClick = { scope = "GLOBAL" })
                    Text("Global")
                    Spacer(modifier = Modifier.width(8.dp))
                    RadioButton(selected = scope == "BATCH", onClick = { scope = "BATCH" })
                    Text("Batch")
                    Spacer(modifier = Modifier.width(8.dp))
                    RadioButton(selected = scope == "TEST", onClick = { scope = "TEST" })
                    Text("Test")
                }

                if (scope != "GLOBAL") {
                    OutlinedTextField(
                        value = targetId,
                        onValueChange = { targetId = it },
                        label = { Text(if (scope == "BATCH") "Batch ID" else "Test ID") }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cValue = discountValue.toDoubleOrNull() ?: 0.0
                    val mDiscount = maxDiscount.toDoubleOrNull() ?: 0.0
                    val mAmount = minAmount.toDoubleOrNull() ?: 0.0
                    val uLimit = usageLimit.toIntOrNull() ?: 100
                    val vDays = validityDays.toLongOrNull() ?: 30L

                    // Owner-only flow: client clock is acceptable because
                    // the OWNER could set any expiry directly via Firestore
                    // console anyway. If we ever expose coupon creation to
                    // creators (delegated coupons), move this to a Cloud
                    // Function so creators can't backdate / future-date.
                    val expiry = System.currentTimeMillis() + (vDays * 24 * 60 * 60 * 1000)

                    val newCoupon = Coupon(
                        couponId = UUID.randomUUID().toString(),
                        code = code,
                        discountType = discountType,
                        discountValue = cValue,
                        maxDiscount = mDiscount,
                        minAmount = mAmount,
                        usageLimit = uLimit,
                        expiryDate = expiry,
                        usedCount = 0,
                        isActive = true,
                        scope = scope,
                        targetId = targetId
                    )
                    onSaved(newCoupon)
                },
                enabled = code.isNotBlank() && discountValue.isNotBlank() && (scope == "GLOBAL" || targetId.isNotBlank())
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
