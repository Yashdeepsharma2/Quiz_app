// Subscription lifecycle handlers — create + cancel via Razorpay's
// Subscriptions API. The plan catalogue (`subscriptionPlans/{planId}`)
// is owner-managed and read directly by the client; this file only
// owns the per-user subscription state writes because they touch
// Razorpay credentials.
//
// Webhooks for renewal events (charged / halted / cancelled by
// Razorpay) come in through the existing handleRazorpayWebhook in
// payments.js. We update `subscriptions/{subscriptionId}` from there
// based on Razorpay's `subscription.charged` and friends. That wiring
// lives at the bottom of this file as helper functions exported back
// up to the webhook handler.

const Razorpay = require("razorpay");
const { functions, admin, db, enforceRateLimit } = require("../bootstrap");
const logger = require("firebase-functions/logger");

const COLLECTION_PLANS = "subscriptionPlans";
const COLLECTION_SUBSCRIPTIONS = "subscriptions";

function razorpayKeys() {
    const keyId = functions.config().razorpay && functions.config().razorpay.key_id;
    const keySecret = functions.config().razorpay && functions.config().razorpay.key_secret;
    if (!keyId || !keySecret) {
        throw new functions.https.HttpsError(
            "failed-precondition",
            "Razorpay keys not configured."
        );
    }
    return { keyId, keySecret };
}

/**
 * Creates a Razorpay subscription for the calling user against a
 * published plan. Returns the Razorpay-side subscription id which
 * the client passes to the Razorpay Checkout SDK to confirm the
 * first charge.
 *
 * Flow:
 *   1. Look up the plan, ensure it's PUBLISHED + has a razorpayPlanId
 *   2. Check there isn't already an ACTIVE subscription for the same
 *      (user, plan) — if so, return that (idempotent re-entry)
 *   3. Call Razorpay subscriptions.create
 *   4. Write the user-side `subscriptions/{userId_planId}` doc with
 *      status=PENDING; the Razorpay webhook flips it to ACTIVE on
 *      first successful charge
 */
async function createSubscription(userId, data) {
    await enforceRateLimit({
        action: "createSubscription", userId,
        windowMs: 60000, maxPerWindow: 5
    });

    const { planId } = data || {};
    if (!planId || typeof planId !== "string") {
        throw new functions.https.HttpsError("invalid-argument", "Missing planId.");
    }

    const planSnap = await db.collection(COLLECTION_PLANS).doc(planId).get();
    if (!planSnap.exists) {
        throw new functions.https.HttpsError("not-found", "Plan not found.");
    }
    const plan = planSnap.data();
    if (plan.state !== "PUBLISHED") {
        throw new functions.https.HttpsError("failed-precondition",
            "Plan is not currently available.");
    }
    if (!plan.razorpayPlanId) {
        throw new functions.https.HttpsError("failed-precondition",
            "Plan has no razorpayPlanId configured.");
    }

    // Idempotency: an existing PENDING/ACTIVE doc for the same
    // (user, plan) means this user already has a subscription in
    // flight. Return it instead of double-charging via a fresh
    // Razorpay create.
    const subDocId = `${userId}_${planId}`;
    const subRef = db.collection(COLLECTION_SUBSCRIPTIONS).doc(subDocId);
    const existing = await subRef.get();
    if (existing.exists) {
        const e = existing.data();
        if (e.status === "PENDING" || e.status === "ACTIVE") {
            return {
                subscriptionId: subDocId,
                razorpaySubscriptionId: e.razorpaySubscriptionId,
                alreadyExists: true
            };
        }
    }

    const { keyId, keySecret } = razorpayKeys();
    const instance = new Razorpay({ key_id: keyId, key_secret: keySecret });

    let rzpSub;
    try {
        rzpSub = await instance.subscriptions.create({
            plan_id: plan.razorpayPlanId,
            // 12 cycles by default — Razorpay requires a fixed cap;
            // the user can renew via a fresh create when this expires.
            // The actual cycle count belongs in the plan doc later.
            total_count: 12,
            customer_notify: 1,
            notes: {
                userId,
                planId
            }
        });
    } catch (e) {
        logger.error("Razorpay subscriptions.create failed", e);
        throw new functions.https.HttpsError("internal",
            "Could not create subscription with Razorpay.");
    }

    await subRef.set({
        subscriptionId: subDocId,
        userId,
        planId,
        razorpaySubscriptionId: rzpSub.id,
        status: "PENDING",
        createdAt: admin.firestore.FieldValue.serverTimestamp(),
        currentPeriodStart: null,
        currentPeriodEnd: null,
        cancelledAt: null
    });

    return {
        subscriptionId: subDocId,
        razorpaySubscriptionId: rzpSub.id,
        alreadyExists: false
    };
}

/**
 * Non-renewing cancel — Razorpay marks the subscription as cancelled
 * but the user keeps access until currentPeriodEnd (the standard
 * SaaS pattern). The doc's `status` flips to CANCELLED but
 * `currentPeriodEnd` is left intact so entitlement queries can keep
 * granting access until that date passes.
 */
async function cancelSubscription(userId, data) {
    await enforceRateLimit({
        action: "cancelSubscription", userId,
        windowMs: 60000, maxPerWindow: 10
    });

    const { subscriptionId } = data || {};
    if (!subscriptionId || typeof subscriptionId !== "string") {
        throw new functions.https.HttpsError("invalid-argument",
            "Missing subscriptionId.");
    }

    const ref = db.collection(COLLECTION_SUBSCRIPTIONS).doc(subscriptionId);
    const snap = await ref.get();
    if (!snap.exists) {
        throw new functions.https.HttpsError("not-found", "Subscription not found.");
    }
    const sub = snap.data();
    if (sub.userId !== userId) {
        throw new functions.https.HttpsError("permission-denied",
            "Cannot cancel a subscription you don't own.");
    }
    if (sub.status === "CANCELLED" || sub.status === "EXPIRED") {
        return { success: true, alreadyCancelled: true };
    }

    const { keyId, keySecret } = razorpayKeys();
    const instance = new Razorpay({ key_id: keyId, key_secret: keySecret });

    try {
        await instance.subscriptions.cancel(sub.razorpaySubscriptionId, {
            cancel_at_cycle_end: 1
        });
    } catch (e) {
        logger.error("Razorpay subscriptions.cancel failed", e);
        throw new functions.https.HttpsError("internal",
            "Could not cancel subscription with Razorpay.");
    }

    await ref.update({
        status: "CANCELLED",
        cancelledAt: admin.firestore.FieldValue.serverTimestamp()
    });
    return { success: true, alreadyCancelled: false };
}

module.exports = { createSubscription, cancelSubscription };
