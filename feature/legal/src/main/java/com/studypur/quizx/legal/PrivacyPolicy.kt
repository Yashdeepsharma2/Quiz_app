package com.studypur.quizx.legal

import androidx.compose.runtime.Composable

/**
 * Privacy Policy screen. The text below is a starting template that
 * accurately reflects the data the app actually collects and processes; it
 * is NOT a substitute for legal review. Have your counsel verify and adjust
 * for jurisdiction (DPDP Act 2023 in India, GDPR if you have EU users, etc.)
 * before public release.
 */
@Composable
fun PrivacyPolicy() {
    LegalScreen(
        title = "Privacy Policy",
        lastUpdated = "May 4, 2026",
        sections = privacySections
    )
}

private val privacySections = listOf(
    LegalSection(
        heading = "Overview",
        body = """
            Quiz-X (the "App") is operated by Studypur. This policy explains what
            data the App collects, how it is used, and your rights as a user.
            By creating an account or using the App you accept this policy.
        """.trimIndent()
    ),
    LegalSection(
        heading = "Data we collect",
        body = """
            We collect the minimum data needed to operate the service:
            - Phone number or email used to sign in
            - Display name and avatar where you provide them
            - Test attempts, results, scores, and ranks
            - Bookmarks, notes, and progress data you create
            - Payment records (transaction id, amount, item; never card details — those go directly to Razorpay)
            - Device + crash diagnostics (app version, OS version, anonymised crash stack traces) via Firebase Crashlytics
            - Anonymised analytics events (screen views, feature usage) via Firebase Analytics
            We do NOT collect contact lists, photos, microphone, or location data.
        """.trimIndent()
    ),
    LegalSection(
        heading = "How we use your data",
        body = """
            - Authenticate you and keep your session secure
            - Deliver the courses, tests, and content you've enrolled in
            - Score your test attempts and produce your result + ranking
            - Process payments and refunds via Razorpay
            - Send transactional notifications (purchase receipts, test results) and announcements you've opted into
            - Detect bugs and abuse, and improve the App
            We do NOT sell your data to third parties.
        """.trimIndent()
    ),
    LegalSection(
        heading = "Where your data lives",
        body = """
            - Account, course, and test data: Google Cloud Firestore
            - Files (PDFs, videos): Google Cloud Storage
            - Payments: Razorpay (PCI-DSS compliant)
            - Crash + analytics: Firebase Crashlytics + Firebase Analytics
            All data is stored on Google Cloud infrastructure with encryption
            in transit (TLS) and at rest. The app itself stores session and
            preference data in encrypted on-device storage (AES-256, hardware-
            backed where available).
        """.trimIndent()
    ),
    LegalSection(
        heading = "Your rights",
        body = """
            You have the right to:
            - Request a copy of the personal data we hold on you
            - Correct any inaccurate data via the Profile screen
            - Delete your account and associated data from inside the App (Profile → Delete Account) or by emailing support@studypur.com
            - Opt out of non-essential analytics by turning off "Allow Diagnostics" in Settings (where available)
            We respond to verified requests within 30 days.
        """.trimIndent()
    ),
    LegalSection(
        heading = "Account deletion",
        body = """
            When you delete your account, we permanently remove your user
            profile, enrollments, bookmarks, notes, and gamification data.
            Records that we are legally required to retain — payment receipts,
            tax records, and aggregated anonymised analytics — are kept for
            the period mandated by law (typically 7 years for financial
            records). These retained records cannot be linked back to you
            after deletion.
        """.trimIndent()
    ),
    LegalSection(
        heading = "Children",
        body = """
            The App is intended for users 13 years or older. We do not
            knowingly collect data from children under 13. If you believe
            we have collected data from a child under 13, please email
            support@studypur.com and we will delete it promptly.
        """.trimIndent()
    ),
    LegalSection(
        heading = "Changes",
        body = """
            We may update this policy. Material changes will be announced
            in-app and via email to users with email-linked accounts.
            Continued use after the effective date constitutes acceptance.
        """.trimIndent()
    )
)
