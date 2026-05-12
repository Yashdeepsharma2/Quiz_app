package com.studypur.quizx.legal

import androidx.compose.runtime.Composable

/**
 * Refund Policy. Reflects the existing refund flow in the codebase
 * (`requestRefund` + `processRefund` Cloud Functions, refund-first-then-write
 * pattern). Have counsel verify against Razorpay merchant rules and your
 * jurisdiction before publishing.
 */
@Composable
fun RefundPolicy() {
    LegalScreen(
        title = "Refund Policy",
        lastUpdated = "May 4, 2026",
        sections = refundSections
    )
}

private val refundSections = listOf(
    LegalSection(
        heading = "When you can request a refund",
        body = """
            You may request a refund within 7 days of purchase if:
            - The course or test was not delivered as described
            - You experienced a technical issue that prevented access despite our best support efforts
            - The purchase was duplicate or unauthorised
            Refunds for partial completion (some content consumed) are
            decided case-by-case at Studypur's discretion.
        """.trimIndent()
    ),
    LegalSection(
        heading = "When refunds are NOT available",
        body = """
            Refunds are not available if:
            - More than 7 days have passed since purchase
            - You completed more than 30% of the course material or attempted more than 50% of a test
            - The account was terminated for violating the Terms of Service (e.g. content piracy, leaderboard manipulation)
            - The amount paid was effectively zero after coupon / coins (no charge to refund)
        """.trimIndent()
    ),
    LegalSection(
        heading = "How to request a refund",
        body = """
            From the App:
            - Open the My Courses or Test History screen
            - Tap the order you want refunded and select "Request refund"
            - Provide a reason; submit
            By email:
            - Email support@studypur.com from the address linked to your account with your order ID and reason
            We confirm receipt within 2 business days.
        """.trimIndent()
    ),
    LegalSection(
        heading = "Processing and timeline",
        body = """
            - We review the request and respond within 5 business days
            - If approved, the refund is processed via Razorpay back to the original payment method
            - Bank-side settlement typically takes 5 to 10 business days; some banks take longer
            - You receive an in-app + email confirmation when the refund is initiated and when settlement is complete
            We process the Razorpay refund first, then update our internal
            records, so you'll see the refund hit your account before the
            order status flips in the App.
        """.trimIndent()
    ),
    LegalSection(
        heading = "Cancellations of subscriptions",
        body = """
            Subscriptions can be cancelled from the My Courses screen.
            Cancellation stops future renewals; the current billing period
            remains active until its end. Pro-rated mid-period refunds are
            not standard but may be granted on a case-by-case basis for
            documented service issues.
        """.trimIndent()
    ),
    LegalSection(
        heading = "Coins and rewards",
        body = """
            Coins earned from gamification (streaks, referrals, daily logins)
            have no monetary value, are non-transferable, and cannot be
            converted to cash. Coin balances are forfeited if the account is
            deleted or terminated.
        """.trimIndent()
    ),
    LegalSection(
        heading = "Disputes",
        body = """
            If you disagree with a refund decision, you can escalate by
            replying to the support email thread. We will review and
            respond within 10 business days. Beyond that, the dispute is
            governed by the Terms of Service.
        """.trimIndent()
    )
)
