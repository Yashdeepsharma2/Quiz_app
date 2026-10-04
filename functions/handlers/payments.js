// Payments-related callable handlers.
//
// `createRazorpayOrder` and `verifyPayment` are the hot path; the
// security model documented inline is preserved verbatim from the
// original index.js. Refunds (`requestRefund` student-side,
// `processRefund` owner-side) follow the refund-first-then-write
// pattern so a Razorpay/Firestore mismatch cannot leave the user
// with a "REFUNDED" record but no money returned.

const crypto = require("crypto");
const Razorpay = require("razorpay");
const {
    functions,
    admin,
    db,
    enforceRateLimit,
    parseItemId,
    requireRole,
    requirePermission
} = require("../bootstrap");
const logger = require("firebase-functions/logger");

// ---------------------------------------------------------------------------
// resolveDiscount — coupon + coin-spend math, server-authoritative.
// ---------------------------------------------------------------------------
async function resolveDiscount({ userId, basePrice, couponCode, coinsToUse }) {
    let couponDiscount = 0;
    let appliedCouponId = null;
    let appliedCouponCode = null;

    if (typeof couponCode === "string" && couponCode.trim().length > 0) {
        const code = couponCode.trim().toUpperCase();
        const couponSnap = await db.collection("coupons")
            .where("code", "==", code)
            .limit(1)
            .get();
        if (!couponSnap.empty) {
            const cDoc = couponSnap.docs[0];
            const c = cDoc.data();
            const now = Date.now();
            const isExpired = c.expiryDate && Number(c.expiryDate) > 0 && Number(c.expiryDate) < now;
            const isExhausted = c.usageLimit && c.usageLimit > 0 && (c.usedCount || 0) >= c.usageLimit;
            const meetsMinAmount = (Number(c.minAmount) || 0) <= basePrice;
            if (c.isActive !== false && !isExpired && !isExhausted && meetsMinAmount) {
                let discount = 0;
                if (c.discountType === "PERCENT") {
                    discount = basePrice * (Number(c.discountValue) || 0) / 100;
                    if (c.maxDiscount && c.maxDiscount > 0) {
                        discount = Math.min(discount, Number(c.maxDiscount));
                    }
                } else if (c.discountType === "FLAT") {
                    discount = Number(c.discountValue) || 0;
                }
                discount = Math.min(discount, basePrice);
                if (discount > 0) {
                    couponDiscount = discount;
                    appliedCouponId = cDoc.id;
                    appliedCouponCode = c.code;
                }
            }
        }
    }

    let coinDiscount = 0;
    let coinsActuallyUsed = 0;
    const requestedCoins = Number(coinsToUse) || 0;
    if (requestedCoins > 0) {
        const gamiSnap = await db.collection("gamification").doc(userId).get();
        const ownedCoins = gamiSnap.exists
            ? Number(gamiSnap.data().totalCoins || 0)
            : 0;
        // 10 coins == ₹1, capped at the user's actual balance.
        coinsActuallyUsed = Math.max(0, Math.min(Math.floor(requestedCoins), ownedCoins));
        coinDiscount = coinsActuallyUsed / 10;
    }

    let finalPrice = basePrice - couponDiscount - coinDiscount;
    if (finalPrice < 0) {
        // Coin discount overshot — refund the excess coins by clamping.
        const overflow = -finalPrice;
        const refundedCoins = Math.ceil(overflow * 10);
        coinsActuallyUsed = Math.max(0, coinsActuallyUsed - refundedCoins);
        coinDiscount = coinsActuallyUsed / 10;
        finalPrice = basePrice - couponDiscount - coinDiscount;
    }
    finalPrice = Math.max(0, finalPrice);

    return {
        finalPrice: Math.round(finalPrice * 100) / 100,
        couponDiscount,
        coinDiscount,
        appliedCouponId,
        appliedCouponCode,
        coinsUsed: coinsActuallyUsed
    };
}

function razorpayKeys() {
    const keyId = functions.config().razorpay && functions.config().razorpay.key_id;
    const keySecret = functions.config().razorpay && functions.config().razorpay.key_secret;
    if (!keyId || !keySecret) {
        throw new functions.https.HttpsError(
            "failed-precondition",
            "Razorpay keys not configured. Run: firebase functions:config:set razorpay.key_id=... razorpay.key_secret=..."
        );
    }
    return { keyId, keySecret };
}

// ---------------------------------------------------------------------------
// createRazorpayOrder
// ---------------------------------------------------------------------------
async function createRazorpayOrder(userId, data) {
    await enforceRateLimit({ action: "createRazorpayOrder", userId, windowMs: 60000, maxPerWindow: 10 });

    const { amount, itemId, couponCode, coinsToUse } = data || {};

    if (typeof amount !== "number" || amount < 0) {
        throw new functions.https.HttpsError("invalid-argument", "Amount must be a non-negative number.");
    }
    if (!itemId || typeof itemId !== "string") {
        throw new functions.https.HttpsError("invalid-argument", "Missing itemId.");
    }
    if (couponCode != null && (typeof couponCode !== "string" || couponCode.length > 64)) {
        throw new functions.https.HttpsError("invalid-argument", "Invalid couponCode.");
    }
    if (coinsToUse != null && (typeof coinsToUse !== "number" || coinsToUse < 0 || coinsToUse > 100000)) {
        throw new functions.https.HttpsError("invalid-argument", "Invalid coinsToUse.");
    }

    const { collection: collectionName, rawId: actualId } = parseItemId(itemId);

    const itemDoc = await db.collection(collectionName).doc(actualId).get();
    if (!itemDoc.exists) {
        throw new functions.https.HttpsError("not-found", "Item not found.");
    }

    const itemData = itemDoc.data();
    const basePrice = (itemData.discountedPrice && itemData.discountedPrice > 0)
        ? itemData.discountedPrice
        : (itemData.price || 0);

    const discount = await resolveDiscount({ userId, basePrice, couponCode, coinsToUse });
    const finalPrice = discount.finalPrice;

    // Refuse if the client computed a different final price.
    if (Math.abs(amount - finalPrice) > 0.01) {
        throw new functions.https.HttpsError(
            "invalid-argument",
            `Amount mismatch with server. Server computed ${finalPrice}, client sent ${amount}.`
        );
    }

    if (finalPrice <= 0) {
        // Coupon + coins fully covered the price; switch to free flow.
        throw new functions.https.HttpsError(
            "failed-precondition",
            "After discounts the amount is zero. Use the free-enrollment flow instead."
        );
    }

    const { keyId, keySecret } = razorpayKeys();

    try {
        const instance = new Razorpay({ key_id: keyId, key_secret: keySecret });

        // Razorpay receipt has a 40-char limit. SHA1 to fit.
        const receiptSource = `${userId}_${itemId}_${Date.now()}`;
        const receipt = crypto.createHash("sha1").update(receiptSource).digest("hex").substring(0, 40);

        const order = await instance.orders.create({
            amount: Math.round(finalPrice * 100), // paise
            currency: "INR",
            receipt,
            // notes are server-stamped, immutable from the client's view, so
            // verifyPayment can trust them on capture confirmation.
            notes: {
                userId,
                itemId,
                basePrice: String(basePrice),
                couponId: discount.appliedCouponId || "",
                couponCode: discount.appliedCouponCode || "",
                couponDiscount: String(discount.couponDiscount),
                coinsUsed: String(discount.coinsUsed),
                coinDiscount: String(discount.coinDiscount)
            }
        });

        // Persist a PENDING payment record so razorpayWebhook can mark it
        // captured later even if the client never returns to the success
        // handler.
        const paymentRecordId = crypto.randomUUID();
        await db.collection("payments").doc(paymentRecordId).set({
            paymentId: paymentRecordId,
            userId,
            itemId,
            amount: finalPrice,
            basePrice,
            couponId: discount.appliedCouponId,
            couponCode: discount.appliedCouponCode,
            couponDiscount: discount.couponDiscount,
            coinsUsed: discount.coinsUsed,
            coinDiscount: discount.coinDiscount,
            status: "PENDING",
            razorpayOrderId: order.id,
            createdAt: admin.firestore.FieldValue.serverTimestamp()
        });

        return {
            success: true,
            orderId: order.id,
            finalPrice,
            couponApplied: discount.appliedCouponCode,
            couponDiscount: discount.couponDiscount,
            coinsUsed: discount.coinsUsed,
            coinDiscount: discount.coinDiscount
        };
    } catch (error) {
        if (error instanceof functions.https.HttpsError) throw error;
        logger.error("createRazorpayOrder error:", error);
        throw new functions.https.HttpsError("internal", error.message || "Failed to create order.");
    }
}

// ---------------------------------------------------------------------------
// verifyPayment — signature check + Razorpay capture probe + Firestore writes
// ---------------------------------------------------------------------------
async function verifyPayment(userId, data) {
    await enforceRateLimit({ action: "verifyPayment", userId, windowMs: 60000, maxPerWindow: 10 });

    const { orderId, paymentId, signature, itemId } = data || {};
    if (!orderId || !paymentId || !signature || !itemId) {
        throw new functions.https.HttpsError("invalid-argument", "Missing required fields.");
    }

    const { keyId, keySecret } = razorpayKeys();

    const generatedSignature = crypto
        .createHmac("sha256", keySecret)
        .update(`${orderId}|${paymentId}`)
        .digest("hex");
    if (generatedSignature !== signature) {
        throw new functions.https.HttpsError("permission-denied", "Payment verification failed.");
    }

    const { kind, rawId: actualId, collection: collectionName } = parseItemId(itemId);
    const isBatch = kind === "batch";

    try {
        // Idempotency: refuse double-processing.
        const existingPayment = await db.collection("payments")
            .where("razorpayPaymentId", "==", paymentId).get();
        if (!existingPayment.empty) {
            return { success: true, message: "Payment already processed." };
        }

        const itemDoc = await db.collection(collectionName).doc(actualId).get();
        if (!itemDoc.exists) {
            throw new functions.https.HttpsError("not-found", "Purchased item not found.");
        }
        const itemData = itemDoc.data();
        const basePrice = (itemData.discountedPrice && itemData.discountedPrice > 0)
            ? itemData.discountedPrice
            : (itemData.price || 0);

        // Re-fetch from Razorpay — never trust the client's `amount`.
        const instance = new Razorpay({ key_id: keyId, key_secret: keySecret });
        const paymentDetails = await instance.payments.fetch(paymentId);

        if (paymentDetails.status !== "captured") {
            throw new functions.https.HttpsError("failed-precondition", "Payment not captured in Razorpay.");
        }
        if (paymentDetails.order_id !== orderId) {
            throw new functions.https.HttpsError("permission-denied", "Order id mismatch between client and Razorpay.");
        }
        const actualPaidAmount = paymentDetails.amount / 100; // paise → rupees

        // Cross-check order ownership + itemId match via notes (server-stamped).
        let orderNotes = {};
        try {
            const orderDetails = await instance.orders.fetch(orderId);
            orderNotes = (orderDetails && orderDetails.notes) || {};
            if (orderNotes.userId && orderNotes.userId !== userId) {
                throw new functions.https.HttpsError("permission-denied", "Order does not belong to the calling user.");
            }
            if (orderNotes.itemId && orderNotes.itemId !== itemId) {
                throw new functions.https.HttpsError("permission-denied", "Order itemId mismatch.");
            }
        } catch (orderErr) {
            if (orderErr instanceof functions.https.HttpsError) throw orderErr;
            logger.error("Order verification failed:", orderErr);
            throw new functions.https.HttpsError("internal", "Could not verify order.");
        }

        const expectedFinal = Math.max(0,
            basePrice
            - (Number(orderNotes.couponDiscount) || 0)
            - (Number(orderNotes.coinDiscount) || 0)
        );
        if (actualPaidAmount + 0.01 < expectedFinal) {
            throw new functions.https.HttpsError(
                "invalid-argument",
                `Paid amount ${actualPaidAmount} is less than expected ${expectedFinal}.`
            );
        }

        const creatorId = itemData.createdBy || "system";
        const paymentRecordId = crypto.randomUUID();
        const batch = db.batch();

        batch.set(db.collection("payments").doc(paymentRecordId), {
            paymentId: paymentRecordId,
            userId,
            itemId,
            amount: actualPaidAmount,
            status: "SUCCESS",
            razorpayOrderId: orderId,
            razorpayPaymentId: paymentId,
            createdAt: admin.firestore.FieldValue.serverTimestamp()
        });

        // Earnings ledger — split: 2% Razorpay fee + 18% GST on fee, then
        // 80/20 creator/owner split.
        const razorpayFee = actualPaidAmount * 0.02;
        const gstOnFee = razorpayFee * 0.18;
        const netAmount = actualPaidAmount - (razorpayFee + gstOnFee);
        const creatorShare = netAmount * 0.80;
        const ownerShare = netAmount * 0.20;
        const ledgerEntryId = crypto.randomUUID();

        batch.set(db.collection("earningsLedger").doc(ledgerEntryId), {
            entryId: ledgerEntryId,
            paymentId: paymentRecordId,
            creatorId,
            itemId,
            totalAmount: actualPaidAmount,
            razorpayFee,
            gstOnFee,
            netAmount,
            creatorShare,
            ownerShare,
            status: "EARNED",
            createdAt: admin.firestore.FieldValue.serverTimestamp()
        });

        const creatorNotifRef = db.collection("userNotifications").doc();
        batch.set(creatorNotifRef, {
            notificationId: creatorNotifRef.id,
            userId: creatorId,
            title: "New earning",
            message: `You earned ₹${creatorShare.toFixed(2)} from a recent purchase.`,
            type: "EARNING",
            createdAt: admin.firestore.FieldValue.serverTimestamp(),
            isRead: false,
            routing: { route: "my_earnings" }
        });

        const studentNotifRef = db.collection("userNotifications").doc();
        batch.set(studentNotifRef, {
            notificationId: studentNotifRef.id,
            userId,
            title: "Payment successful",
            message: `Your payment of ₹${actualPaidAmount.toFixed(2)} was successful. Content unlocked.`,
            type: "PAYMENT",
            createdAt: admin.firestore.FieldValue.serverTimestamp(),
            isRead: false,
            routing: { route: "my_payments" }
        });

        // Deterministic enrollment / access ids prevent duplicate docs even
        // if verifyPayment is invoked twice for the same successful payment.
        if (isBatch) {
            const enrollmentId = `${userId}_${actualId}`;
            batch.set(db.collection("enrollments").doc(enrollmentId), {
                enrollmentId,
                userId,
                batchId: actualId,
                createdAt: admin.firestore.FieldValue.serverTimestamp()
            }, { merge: true });
        } else {
            const accessId = `${userId}_${actualId}`;
            batch.set(db.collection("testAccess").doc(accessId), {
                accessId,
                userId,
                testId: actualId,
                createdAt: admin.firestore.FieldValue.serverTimestamp()
            }, { merge: true });
        }

        // Discount side-effects, only after Razorpay confirmed capture.
        const couponId = orderNotes.couponId || "";
        if (couponId) {
            batch.update(
                db.collection("coupons").doc(couponId),
                { usedCount: admin.firestore.FieldValue.increment(1) }
            );
        }
        const coinsUsed = Number(orderNotes.coinsUsed) || 0;
        if (coinsUsed > 0) {
            batch.set(
                db.collection("gamification").doc(userId),
                {
                    userId,
                    totalCoins: admin.firestore.FieldValue.increment(-coinsUsed)
                },
                { merge: true }
            );
        }

        await batch.commit();
        return { success: true };
    } catch (error) {
        if (error instanceof functions.https.HttpsError) throw error;
        logger.error("Payment processing error:", error);
        throw new functions.https.HttpsError("internal", "An error occurred while processing the payment.");
    }
}

// ---------------------------------------------------------------------------
// requestRefund — student-side; just records a PENDING refundRequest.
// ---------------------------------------------------------------------------
async function requestRefund(userId, data) {
    // Hourly window — refunds are exceptional, no legitimate need to spam.
    await enforceRateLimit({ action: "requestRefund", userId, windowMs: 3600000, maxPerWindow: 5 });
    const { paymentId, reason } = data || {};

    if (!paymentId || !reason) {
        throw new functions.https.HttpsError("invalid-argument", "Missing paymentId or reason.");
    }
    if (typeof paymentId !== "string" || typeof reason !== "string") {
        throw new functions.https.HttpsError("invalid-argument", "paymentId and reason must be strings.");
    }
    if (reason.length > 1000) {
        throw new functions.https.HttpsError("invalid-argument", "Reason too long (max 1000 chars).");
    }

    const paymentDoc = await db.collection("payments").doc(paymentId).get();
    if (!paymentDoc.exists) {
        throw new functions.https.HttpsError("not-found", "Payment record not found.");
    }
    const paymentData = paymentDoc.data();
    if (paymentData.userId !== userId) {
        throw new functions.https.HttpsError("permission-denied", "Not authorized to request refund for this payment.");
    }
    if (paymentData.status !== "SUCCESS") {
        throw new functions.https.HttpsError("failed-precondition", "Can only refund successful payments.");
    }

    const existingRequests = await db.collection("refundRequests")
        .where("paymentId", "==", paymentId)
        .where("status", "in", ["PENDING", "APPROVED"])
        .get();
    if (!existingRequests.empty) {
        throw new functions.https.HttpsError("already-exists", "A refund request already exists for this payment.");
    }

    try {
        const refundRequestId = crypto.randomUUID();
        await db.collection("refundRequests").doc(refundRequestId).set({
            refundRequestId,
            paymentId,
            userId,
            itemId: paymentData.itemId,
            amount: paymentData.amount,
            reason,
            status: "PENDING",
            createdAt: admin.firestore.FieldValue.serverTimestamp()
        });
        return { success: true, refundRequestId, message: "Refund request submitted successfully." };
    } catch (error) {
        logger.error("Error creating refund request:", error);
        throw new functions.https.HttpsError("internal", "Failed to submit refund request.");
    }
}

// ---------------------------------------------------------------------------
// processRefund — owner-side; refund-first-then-write.
// ---------------------------------------------------------------------------
async function processRefund(callerId, data) {
    await enforceRateLimit({ action: "processRefund", userId: callerId, windowMs: 60000, maxPerWindow: 60 });
    await requirePermission(callerId, "MANAGE_SETTLEMENTS");

    const { refundRequestId, action } = data || {};
    if (typeof refundRequestId !== "string" || !/^[A-Za-z0-9_-]{1,128}$/.test(refundRequestId)) {
        throw new functions.https.HttpsError("invalid-argument", "Missing or invalid refundRequestId.");
    }
    if (action !== "APPROVE" && action !== "REJECT") {
        throw new functions.https.HttpsError("invalid-argument", "action must be APPROVE or REJECT.");
    }

    const requestDoc = await db.collection("refundRequests").doc(refundRequestId).get();
    if (!requestDoc.exists) {
        throw new functions.https.HttpsError("not-found", "Refund request not found.");
    }
    const requestData = requestDoc.data();
    if (requestData.status !== "PENDING") {
        throw new functions.https.HttpsError("failed-precondition", "Refund request is no longer pending.");
    }

    const batch = db.batch();
    const requestRef = db.collection("refundRequests").doc(refundRequestId);
    const auditId = `refund_${refundRequestId}_${action.toLowerCase()}`;
    const auditRef = db.collection("settlementAudits").doc(auditId);
    const systemLogRef = db.collection("systemLogs").doc(`${auditId}_log`);

    try {
        if (action === "REJECT") {
            const processedAt = admin.firestore.FieldValue.serverTimestamp();
            const amount = Number(requestData.amount) || 0;
            batch.update(requestRef, {
                status: "REJECTED",
                updatedAt: processedAt,
                processedBy: callerId
            });
            batch.set(auditRef, {
                auditId,
                auditType: "REFUND",
                refundRequestId,
                requestId: refundRequestId,
                paymentId: requestData.paymentId || "",
                userId: requestData.userId || "",
                itemId: requestData.itemId || "",
                amount,
                currency: "INR",
                decision: "REJECTED",
                settlementStatus: "REJECTED",
                processedBy: callerId,
                processedAt,
                createdAt: processedAt,
                ledgerEntryIds: []
            });
            batch.set(systemLogRef, {
                timestamp: processedAt,
                actorId: callerId,
                actorRole: "OWNER/ADMIN",
                action: "REFUND_REJECTED",
                targetType: "REFUND_REQUEST",
                targetId: refundRequestId,
                description: `Rejected refund request of ₹${amount.toFixed(2)}.`,
                metadata: { refundRequestId, paymentId: requestData.paymentId || "", amount }
            });
            const notifRef = db.collection("userNotifications").doc();
            batch.set(notifRef, {
                notificationId: notifRef.id,
                userId: requestData.userId,
                title: "Refund request rejected",
                message: `Your refund request for item ${requestData.itemId} was rejected.`,
                type: "REFUND_REJECTED",
                createdAt: processedAt,
                isRead: false,
                routing: { route: "my_payments", requestId: refundRequestId }
            });
        } else if (action === "APPROVE") {
            const paymentId = requestData.paymentId;
            const itemId = requestData.itemId;
            const userId = requestData.userId;

            const paymentRef = db.collection("payments").doc(paymentId);
            const paymentDoc = await paymentRef.get();
            if (!paymentDoc.exists) {
                throw new functions.https.HttpsError("not-found", "Underlying payment not found.");
            }
            const paymentData = paymentDoc.data();

            const { keyId, keySecret } = razorpayKeys();
            if (!paymentData.razorpayPaymentId) {
                throw new functions.https.HttpsError(
                    "failed-precondition",
                    "Payment record has no razorpayPaymentId; cannot refund."
                );
            }

            // Refund FIRST. Mutating Firestore before this would leave a
            // record claiming REFUNDED while the user still has the money
            // taken (or worse, no money returned but access revoked).
            let refundResp;
            try {
                const instance = new Razorpay({ key_id: keyId, key_secret: keySecret });
                refundResp = await instance.payments.refund(paymentData.razorpayPaymentId, {
                    amount: Math.round(paymentData.amount * 100)
                });
            } catch (rzErr) {
                logger.error("Razorpay refund failed:", rzErr);
                throw new functions.https.HttpsError(
                    "internal",
                    "Razorpay refund call failed; refund not processed."
                );
            }

            const processedAt = admin.firestore.FieldValue.serverTimestamp();
            batch.update(requestRef, {
                status: "APPROVED",
                refundId: refundResp && refundResp.id ? refundResp.id : null,
                updatedAt: processedAt,
                processedBy: callerId
            });
            batch.update(paymentRef, {
                status: "REFUNDED",
                refundId: refundResp && refundResp.id ? refundResp.id : null,
                updatedAt: processedAt
            });

            // Revert earnings ledger and retain the exact rows affected.
            const ledgerSnapshot = await db.collection("earningsLedger")
                .where("paymentId", "==", paymentId).get();
            let creatorId = null;
            const ledgerEntryIds = [];
            ledgerSnapshot.forEach(doc => {
                creatorId = doc.data().creatorId;
                ledgerEntryIds.push(doc.id);
                batch.update(doc.ref, {
                    status: "REFUNDED",
                    updatedAt: processedAt
                });
            });

            // Revoke access via parseItemId so prefix-stripping is correct.
            const { kind: itemKind, rawId: itemRawId } = parseItemId(itemId);
            if (itemKind === "batch") {
                const enrollSnapshot = await db.collection("enrollments")
                    .where("userId", "==", userId)
                    .where("batchId", "==", itemRawId)
                    .get();
                enrollSnapshot.forEach(doc => batch.delete(doc.ref));
            } else {
                const accessSnapshot = await db.collection("testAccess")
                    .where("userId", "==", userId)
                    .where("testId", "==", itemRawId)
                    .get();
                accessSnapshot.forEach(doc => batch.delete(doc.ref));
            }

            const refundAmount = Number(paymentData.amount) || Number(requestData.amount) || 0;
            batch.set(auditRef, {
                auditId,
                auditType: "REFUND",
                refundRequestId,
                requestId: refundRequestId,
                paymentId,
                userId,
                creatorId: creatorId || "",
                itemId,
                refundId: refundResp && refundResp.id ? refundResp.id : "",
                amount: refundAmount,
                currency: "INR",
                decision: "REFUNDED",
                settlementStatus: "REFUNDED",
                processedBy: callerId,
                processedAt,
                createdAt: processedAt,
                ledgerEntryIds
            });
            batch.set(systemLogRef, {
                timestamp: processedAt,
                actorId: callerId,
                actorRole: "OWNER/ADMIN",
                action: "REFUND_PROCESSED",
                targetType: "REFUND_REQUEST",
                targetId: refundRequestId,
                description: `Processed refund of ₹${refundAmount.toFixed(2)}.`,
                metadata: { refundRequestId, paymentId, itemId, creatorId: creatorId || "", amount: refundAmount, ledgerEntryIds }
            });

            const userNotifRef = db.collection("userNotifications").doc();
            batch.set(userNotifRef, {
                notificationId: userNotifRef.id,
                userId,
                title: "Refund processed",
                message: `Your refund for ₹${refundAmount.toFixed(2)} has been approved. Access revoked.`,
                type: "REFUND_APPROVED",
                createdAt: processedAt,
                isRead: false,
                routing: { route: "my_payments", requestId: refundRequestId }
            });
            if (creatorId) {
                const creatorNotifRef = db.collection("userNotifications").doc();
                batch.set(creatorNotifRef, {
                    notificationId: creatorNotifRef.id,
                    userId: creatorId,
                    title: "Earnings adjusted for refund",
                    message: `A refund was processed for a purchase of item ${itemId}. Earnings have been reverted.`,
                    type: "REFUND_DEDUCTED",
                    createdAt: processedAt,
                    isRead: false,
                    routing: { route: "my_earnings" }
                });
            }
        }

        await batch.commit();
        return {
            success: true,
            message: action === "APPROVE"
                ? "Refund request approved successfully."
                : "Refund request rejected successfully."
        };
    } catch (error) {
        if (error instanceof functions.https.HttpsError) throw error;
        logger.error(`Error processing refund action ${action}:`, error);
        throw new functions.https.HttpsError("internal", "Failed to process refund request.");
    }
}

// ---------------------------------------------------------------------------
// razorpayWebhook — server-to-server status reconciliation.
// ---------------------------------------------------------------------------
// Razorpay calls this when a payment captures, fails, or is refunded
// outside our own client-driven verifyPayment / processRefund flows
// (async settlement, retry-then-success, or a manual refund issued
// from the Razorpay dashboard). Without this hook a payment can sit
// PENDING forever if the user dropped off the success handler.
//
// Different shape from callables: takes (req, res) directly because
// it's an `onRequest`, not `onCall`.
async function handleRazorpayWebhook(req, res) {
    const webhookSecret = functions.config().razorpay && functions.config().razorpay.webhook_secret;
    if (!webhookSecret) {
        // Without a real secret we'd HMAC-verify with a public default
        // and accept any forged webhook, marking unpaid orders SUCCESS.
        logger.error("razorpay.webhook_secret is not configured.");
        return res.status(500).send("Webhook secret not configured");
    }

    const signature = req.headers["x-razorpay-signature"];
    if (!signature) {
        logger.error("Missing signature in webhook.");
        return res.status(400).send("Missing signature");
    }

    const expectedSignature = crypto
        .createHmac("sha256", webhookSecret)
        .update(req.rawBody)
        .digest("hex");
    if (expectedSignature !== signature) {
        return res.status(400).send("Invalid signature");
    }

    const event = req.body.event;
    const payload = req.body.payload;

    try {
        if (event === "payment.captured") {
            const paymentObj = payload.payment.entity;
            const razorpayOrderId = paymentObj.order_id;
            const razorpayPaymentId = paymentObj.id;
            const paymentsSnapshot = await db.collection("payments")
                .where("razorpayOrderId", "==", razorpayOrderId)
                .limit(1).get();
            if (!paymentsSnapshot.empty) {
                const doc = paymentsSnapshot.docs[0];
                // Idempotent: skip if verifyPayment already finalised.
                if (doc.data().status !== "SUCCESS") {
                    await doc.ref.update({
                        status: "SUCCESS",
                        razorpayPaymentId,
                        updatedAt: admin.firestore.FieldValue.serverTimestamp()
                    });
                }
            } else {
                logger.warn("Payment captured webhook received but order not found in DB.");
            }
        } else if (event === "payment.failed") {
            const paymentObj = payload.payment.entity;
            const razorpayOrderId = paymentObj.order_id;
            const errorDescription = paymentObj.error_description;
            const paymentsSnapshot = await db.collection("payments")
                .where("razorpayOrderId", "==", razorpayOrderId)
                .limit(1).get();
            if (!paymentsSnapshot.empty) {
                const doc = paymentsSnapshot.docs[0];
                await doc.ref.update({
                    status: "FAILED",
                    errorDetails: errorDescription,
                    updatedAt: admin.firestore.FieldValue.serverTimestamp()
                });
            }
        } else if (event === "refund.processed") {
            const refundObj = payload.refund.entity;
            const razorpayPaymentId = refundObj.payment_id;
            const paymentsSnapshot = await db.collection("payments")
                .where("razorpayPaymentId", "==", razorpayPaymentId)
                .limit(1).get();
            if (!paymentsSnapshot.empty) {
                const doc = paymentsSnapshot.docs[0];
                await doc.ref.update({
                    status: "REFUNDED",
                    refundId: refundObj.id,
                    updatedAt: admin.firestore.FieldValue.serverTimestamp()
                });
            }
        } else if (
            event === "subscription.charged" ||
            event === "subscription.activated"
        ) {
            // First successful charge (or activation event Razorpay
            // sometimes fires alongside) — flip the user-side
            // subscription doc to ACTIVE and stamp the new billing
            // period. Razorpay's payload carries `current_start` /
            // `current_end` as Unix epoch seconds.
            await applySubscriptionEvent(payload, "ACTIVE");
        } else if (event === "subscription.cancelled") {
            // Cancellation finalised on Razorpay's side. We may have
            // already flipped to CANCELLED via cancelSubscription —
            // applySubscriptionEvent is idempotent so re-applying is
            // safe.
            await applySubscriptionEvent(payload, "CANCELLED");
        } else if (
            event === "subscription.halted" ||
            event === "subscription.completed"
        ) {
            // Halted = too many retry failures (card expired etc).
            // Completed = total_count reached. Both end the
            // entitlement so we mark EXPIRED.
            await applySubscriptionEvent(payload, "EXPIRED");
        }

        res.status(200).send("Webhook received and processed");
    } catch (error) {
        logger.error("Error processing webhook:", error);
        res.status(500).send("Internal Server Error");
    }
}

/**
 * Updates the user-side `subscriptions/{id}` doc based on a Razorpay
 * subscription webhook payload. We look up by `razorpaySubscriptionId`
 * because that's the foreign key — the deterministic doc id
 * (`{userId}_{planId}`) isn't in the webhook payload directly.
 *
 * Idempotent: if the doc is already in the target status with the
 * same period stamps, the write is a no-op (we still update the
 * `updatedAt` timestamp to leave a trail).
 */
async function applySubscriptionEvent(payload, targetStatus) {
    const sub = payload && payload.subscription && payload.subscription.entity;
    if (!sub || !sub.id) {
        logger.warn("Subscription webhook missing payload.subscription.entity.id");
        return;
    }
    const snapshot = await db.collection("subscriptions")
        .where("razorpaySubscriptionId", "==", sub.id)
        .limit(1)
        .get();
    if (snapshot.empty) {
        logger.warn(`Subscription webhook received for unknown rzp id ${sub.id}.`);
        return;
    }
    const doc = snapshot.docs[0];
    const update = {
        status: targetStatus,
        updatedAt: admin.firestore.FieldValue.serverTimestamp()
    };
    // Razorpay sends Unix epoch seconds; Firestore wants Timestamps.
    if (sub.current_start) {
        update.currentPeriodStart = admin.firestore.Timestamp.fromMillis(
            sub.current_start * 1000
        );
    }
    if (sub.current_end) {
        update.currentPeriodEnd = admin.firestore.Timestamp.fromMillis(
            sub.current_end * 1000
        );
    }
    if (targetStatus === "CANCELLED" && !doc.data().cancelledAt) {
        update.cancelledAt = admin.firestore.FieldValue.serverTimestamp();
    }
    await doc.ref.update(update);
}

module.exports = {
    resolveDiscount,
    createRazorpayOrder,
    verifyPayment,
    requestRefund,
    processRefund, handleRazorpayWebhook
};
