package com.studypur.quizx.payment

import com.google.firebase.Timestamp

/**
 * Public catalogue entry — what the user sees on the "All Plans" page.
 * Owner-managed; lives at `subscriptionPlans/{planId}`. Pricing fields
 * are denormalised so the UI never needs a join, and the
 * `razorpayPlanId` field is the foreign-key into Razorpay's
 * Subscriptions API used by `createSubscription`.
 *
 * `state` controls visibility: PUBLISHED appears in catalogue,
 * DRAFT is owner-only, ARCHIVED stays for renewal continuity but
 * doesn't show in the picker.
 */
data class SubscriptionPlan(
    val planId: String = "",
    val title: String = "",
    val description: String = "",
    val priceInr: Double = 0.0,
    /** "monthly" / "quarterly" / "yearly". Reserved for UI grouping. */
    val billingPeriod: String = "monthly",
    /** Razorpay-side plan id — stamped by the owner when creating the plan. */
    val razorpayPlanId: String = "",
    /**
     * Doc ids of the batches a subscriber gets access to. Empty list
     * means "all current and future batches" (top-tier plan).
     */
    val includedBatchIds: List<String> = emptyList(),
    val state: String = STATE_DRAFT,
    val createdAt: Timestamp? = null
) {
    companion object {
        const val STATE_DRAFT = "DRAFT"
        const val STATE_PUBLISHED = "PUBLISHED"
        const val STATE_ARCHIVED = "ARCHIVED"
    }
}

/**
 * The user-side subscription record at
 * `subscriptions/{userId_planId}`. Doc id is deterministic so the
 * client can do an O(1) get on app startup to render the "Active
 * subscription" badge without a query.
 *
 * Status transitions are server-only — the createSubscription /
 * cancelSubscription Cloud Functions are the only writers.
 *
 *   PENDING   — Razorpay subscription created, waiting on first
 *               charge confirmation
 *   ACTIVE    — Razorpay confirmed at least one successful charge;
 *               grants access to includedBatchIds via verifyPayment
 *               -style entitlement
 *   CANCELLED — User-initiated; access continues until currentPeriodEnd
 *   EXPIRED   — Past currentPeriodEnd with no successful renewal
 */
data class UserSubscription(
    val subscriptionId: String = "",
    val userId: String = "",
    val planId: String = "",
    val razorpaySubscriptionId: String = "",
    val status: String = STATUS_PENDING,
    val createdAt: Timestamp? = null,
    val currentPeriodStart: Timestamp? = null,
    val currentPeriodEnd: Timestamp? = null,
    val cancelledAt: Timestamp? = null
) {
    val isActiveOrInGrace: Boolean
        get() = status == STATUS_ACTIVE ||
            (status == STATUS_CANCELLED && currentPeriodEnd != null &&
                currentPeriodEnd.toDate().time > System.currentTimeMillis())

    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_ACTIVE = "ACTIVE"
        const val STATUS_CANCELLED = "CANCELLED"
        const val STATUS_EXPIRED = "EXPIRED"

        /** Deterministic doc id so client + CF agree without a query. */
        fun docId(userId: String, planId: String): String = "${userId}_$planId"
    }
}
