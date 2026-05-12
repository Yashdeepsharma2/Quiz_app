package com.studypur.quizx.legal

import androidx.compose.runtime.Composable

/**
 * Terms of Service. As with the Privacy Policy this is a starting template;
 * have legal counsel review for your jurisdiction (Indian Contract Act,
 * Information Technology Act, Consumer Protection Act, etc.) before launch.
 */
@Composable
fun TermsOfService() {
    LegalScreen(
        title = "Terms of Service",
        lastUpdated = "May 4, 2026",
        sections = termsSections
    )
}

private val termsSections = listOf(
    LegalSection(
        heading = "Agreement",
        body = """
            By creating an account on Quiz-X (the "App"), you agree to these
            Terms of Service. The App is operated by Studypur. These Terms
            form a binding agreement between you and Studypur.
        """.trimIndent()
    ),
    LegalSection(
        heading = "Eligibility",
        body = """
            You must be at least 13 years old to create an account. If you
            are between 13 and 18, you confirm that a parent or guardian has
            reviewed these Terms. We may refuse service or terminate accounts
            at our discretion if eligibility cannot be verified.
        """.trimIndent()
    ),
    LegalSection(
        heading = "Account responsibility",
        body = """
            You are responsible for all activity that happens under your
            account. Keep your phone or email login credentials private.
            We use device fingerprint and active-session tracking to
            disconnect compromised devices; cooperate with the resulting
            sign-out prompts.
        """.trimIndent()
    ),
    LegalSection(
        heading = "Content and conduct",
        body = """
            You agree NOT to:
            - Share, screenshot, screen-record, or redistribute paid content (the App enforces FLAG_SECURE on protected content; circumventing it is a Terms breach)
            - Reverse-engineer or modify the App
            - Submit fake test attempts, abuse coupon codes, or attempt to manipulate leaderboards or coin balances
            - Upload illegal, defamatory, or infringing content as a Creator
            - Impersonate another user, creator, or moderator
            We may suspend or terminate accounts that violate these rules
            and refuse refunds for accounts terminated for cause.
        """.trimIndent()
    ),
    LegalSection(
        heading = "Creator terms",
        body = """
            If you are approved as a Creator, additional terms apply:
            - You retain copyright in the content you upload
            - You grant Studypur a non-exclusive, worldwide, royalty-free license to host, distribute, and promote your content within the App
            - Earnings are paid out via the Payouts flow per the published payout schedule
            - You are responsible for the accuracy of your content and any taxes on your earnings
            - We may remove content that violates these Terms or applicable law
        """.trimIndent()
    ),
    LegalSection(
        heading = "Purchases and refunds",
        body = """
            All purchases are processed by Razorpay. Pricing and applicable
            taxes are shown at checkout. Refund eligibility and process are
            described in the Refund Policy screen. Refunds are at the
            discretion of Studypur subject to that policy.
        """.trimIndent()
    ),
    LegalSection(
        heading = "Intellectual property",
        body = """
            The App, branding, and Studypur-authored content are owned by
            Studypur. Creator-uploaded content is owned by the respective
            Creator. You may not copy, modify, or redistribute either
            without permission.
        """.trimIndent()
    ),
    LegalSection(
        heading = "Disclaimer",
        body = """
            The App is provided "as is". Test scores, ranks, and leaderboard
            positions are advisory and do not constitute exam predictions or
            placement guarantees. Studypur is not liable for indirect,
            incidental, or consequential damages arising from use of the App.
        """.trimIndent()
    ),
    LegalSection(
        heading = "Termination",
        body = """
            You can terminate your account at any time via Profile → Delete
            Account. We may terminate accounts that violate these Terms,
            with notice when reasonable. Sections that protect rights
            (intellectual property, disclaimer, governing law) survive
            termination.
        """.trimIndent()
    ),
    LegalSection(
        heading = "Governing law",
        body = """
            These Terms are governed by the laws of India. Disputes are
            subject to the exclusive jurisdiction of courts in [your city].
            Contact support@studypur.com for any dispute resolution.
        """.trimIndent()
    )
)
