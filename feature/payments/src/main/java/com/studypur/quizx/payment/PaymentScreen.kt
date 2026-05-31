package com.studypur.quizx.payment

import android.app.Activity

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.api.payment.CreateOrderApi
import com.studypur.quizx.auth.session.GetSession
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.studypur.quizx.payment.coupon.ApplyCoupon
import kotlinx.coroutines.launch

@Composable
fun PaymentScreen(
    batchId: String,
    initialPrice: Double,
    viewModel: PaymentScreenViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val showMessage = com.studypur.quizx.ui.state.AppMessage.show()
    // Long-duration helper for money-flow errors. Users need time
    // to read what went wrong; auto-dismissing in 1.5s makes the
    // cause invisible by the time they look at the screen.
    val showError = com.studypur.quizx.ui.state.AppMessage.showError()
    val vmState by viewModel.state.collectAsState()

    var couponCode by remember { mutableStateOf("") }
    var finalPrice by remember { mutableStateOf(initialPrice) }
    var isApplyingCoupon by remember { mutableStateOf(false) }
    var couponMessage by remember { mutableStateOf<String?>(null) }

    var isProcessingPayment by remember { mutableStateOf(false) }

    var showOffers by remember { mutableStateOf(false) }
    var useCoins by remember { mutableStateOf(false) }
    val userId = GetSession.getUserId(context)
    val userCoins = vmState.prefill.userCoins

    LaunchedEffect(userId) { viewModel.load(userId.orEmpty()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Checkout", style = MaterialTheme.typography.headlineMedium)
        Spacer(modifier = Modifier.height(24.dp))

        Card(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Item ID: $batchId", style = MaterialTheme.typography.bodyLarge)
                Spacer(modifier = Modifier.height(8.dp))
                Text("Original Price: ₹$initialPrice", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                Text("Final Price: ₹$finalPrice", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = couponCode,
                onValueChange = { couponCode = it },
                label = { Text("Coupon Code") },
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(onClick = { showOffers = true }) {
                Text("View Offers")
            }
        }
        Spacer(modifier = Modifier.height(8.dp))

        Button(
            onClick = {
                coroutineScope.launch {
                    isApplyingCoupon = true
                    val result = ApplyCoupon.apply(couponCode.trim(), initialPrice)
                    val priceAfterCoupon = result.finalPrice

                    // Reapply coin discount if active
                    val coinDiscount = if (useCoins) (userCoins / 10).toDouble() else 0.0
                    finalPrice = (priceAfterCoupon - coinDiscount).coerceAtLeast(0.0)

                    couponMessage = result.message
                    isApplyingCoupon = false
                }
            },
            enabled = !isApplyingCoupon && couponCode.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isApplyingCoupon) "Applying..." else "Apply Coupon")
        }

        couponMessage?.let { message ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = message,
                color = if (finalPrice < initialPrice)
                    MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.error
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (userCoins >= 10) {
            val coinDiscountValue = (userCoins / 10).toDouble()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = useCoins,
                    onCheckedChange = { checked ->
                        useCoins = checked
                        val discount = if (checked) coinDiscountValue else -coinDiscountValue
                        finalPrice = (finalPrice - discount).coerceAtLeast(0.0)
                    }
                )
                Text("Use $userCoins Coins (Save ₹$coinDiscountValue)")
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        Button(
            onClick = {
                if (finalPrice <= 0.0) {
                    isProcessingPayment = true
                    // Directly enroll since it's free or 100% discounted
                    val rawBatchId = ItemId.parseOrNull(batchId)?.unprefixedId ?: batchId
                    com.studypur.quizx.student.purchases.EnrollBatch.enroll(
                        context = context,
                        batchId = rawBatchId,
                        onSuccess = {
                            isProcessingPayment = false
                            showMessage("Successfully unlocked for free.")
                            (context as? Activity)?.finish() // Or pop backstack via NavController
                        },
                        onFailure = { e ->
                            isProcessingPayment = false
                            showError("Failed to unlock: ${e.message ?: "unknown error"}")
                        }
                    )
                    return@Button
                }

                isProcessingPayment = true
                coroutineScope.launch {
                    try {
                        val authUserId = GetSession.getUserId(context) ?: throw Exception("User not logged in")
                        // Email + phone come from the VM's prefill state,
                        // which loads them once via UserRepository when the
                        // screen mounts. No inline Firestore read here.
                        val userEmail = vmState.prefill.email
                        val userPhone = vmState.prefill.phone

                        // Coins are NOT deducted client-side anymore. The
                        // server applies the deduction inside verifyPayment
                        // ONLY after Razorpay confirms capture, so a
                        // mid-payment drop-off no longer steals the user's
                        // coin balance. We pass the spend intent through
                        // createOrder; the server caps it at the user's
                        // actual balance and stamps the resolved amount
                        // into Razorpay's order.notes for verifyPayment to
                        // honour.
                        val coinsToUse = if (useCoins) userCoins else 0
                        val orderResult = CreateOrderApi.createOrder(
                            amount = finalPrice,
                            itemId = batchId,
                            couponCode = couponCode.trim().ifBlank { null },
                            coinsToUse = coinsToUse.takeIf { it > 0 }
                        )

                        if (orderResult.isSuccess) {
                            val info = orderResult.getOrThrow()
                            (context as? Activity)?.let { activity ->
                                // Mode reset in case a prior subscription
                                // flow was interrupted and left the
                                // singleton in SUBSCRIPTION — Activity
                                // payment callbacks would mis-route
                                // this success otherwise.
                                PaymentState.mode = PaymentMode.ORDER
                                PaymentState.currentItemId = batchId
                                PaymentState.currentAmount = info.finalPrice
                                com.studypur.quizx.common.Analytics.purchaseStart(batchId, info.finalPrice)

                                val launch = RazorpayManager.startPayment(
                                    activity = activity,
                                    orderId = info.orderId,
                                    amount = info.finalPrice,
                                    itemName = "Item: $batchId",
                                    userEmail = userEmail,
                                    userPhone = userPhone
                                )
                                if (launch is RazorpayLaunchResult.Failed) {
                                    showError(launch.reason)
                                    PaymentState.reset()
                                }
                            } ?: run {
                                showError("Unable to start payment.")
                            }
                        } else {
                            showError("Couldn't create order: ${orderResult.exceptionOrNull()?.message ?: "unknown error"}")
                        }
                    } catch (e: Exception) {
                        showError("Error initiating payment: ${e.message ?: "unknown error"}")
                    } finally {
                        isProcessingPayment = false
                    }
                }
            },
            enabled = !isProcessingPayment,
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) {
            Text(if (isProcessingPayment) "Processing..." else "Pay ₹$finalPrice")
        }
    }

    if (showOffers) {
        AlertDialog(
            onDismissRequest = { showOffers = false },
            title = { Text("Available Offers") },
            text = {
                if (vmState.activeCoupons.isEmpty()) {
                    Text("No offers available at the moment.")
                } else {
                    androidx.compose.foundation.lazy.LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        androidx.compose.foundation.lazy.items(vmState.activeCoupons) { coupon ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(coupon.code, style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                                        Text("${coupon.discountType}: ${coupon.discountValue}", style = MaterialTheme.typography.bodySmall)
                                    }
                                    Button(onClick = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        val clip = ClipData.newPlainText("Coupon Code", coupon.code)
                                        clipboard.setPrimaryClip(clip)
                                        showMessage("Coupon code ${coupon.code} copied!")
                                        showOffers = false
                                    }) {
                                        Text("Copy")
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showOffers = false }) {
                    Text("Close")
                }
            }
        )
    }
}
