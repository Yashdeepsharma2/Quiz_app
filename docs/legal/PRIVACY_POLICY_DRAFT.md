# Privacy Policy — DRAFT, NOT YET REVIEWED BY COUNSEL

> **Critical disclaimer.** This document was drafted by an AI engineer based
> on what the QuizX app currently does technically. It is **NOT a legally
> reviewed Privacy Policy**. It must be reviewed by a lawyer admitted in
> the jurisdictions you ship to (at minimum: India under DPDP Act 2023 and
> Play Store global requirements; additionally GDPR if you have EU users)
> before you publish it or link to it from the Play Store listing.
>
> The lawyer's job is to check that:
> - Stated data uses match what the app actually does (the engineer-author
>   below tried to be accurate but is not authoritative).
> - The DPDP Act 2023's specific notice/consent/withdrawal/grievance
>   officer requirements are met.
> - Play Store Data Safety form alignment is correct.
> - Children's data handling (if any users are under 18) is correct.
> - Razorpay's PCI compliance posture is described correctly.
> - Your retention periods, cross-border transfer disclosures, and
>   complaint addresses are accurate.

**Effective date**: <TO BE FILLED BY COUNSEL>
**Last updated**: <TO BE FILLED BY COUNSEL>
**Data Protection Officer / Grievance Officer**: <NAME, EMAIL, ADDRESS — TO BE FILLED>

---

## 1. Who we are

QuizX is a learning and assessment app operated by <LEGAL ENTITY NAME>,
registered at <REGISTERED ADDRESS>. References to "we", "us", or "our" mean
that entity.

## 2. What this Policy covers

This Policy applies to the QuizX Android app, the QuizX server backend
(hosted on Google Firebase), and any communications you receive from us
(in-app notifications, FCM push, support emails).

## 3. Information we collect

### 3.1 Information you provide

- **Account identifiers**: phone number (required for OTP-based login),
  email address (optional, for magic-link / account recovery).
- **Profile information**: display name, role (Student / Creator / Owner).
- **Test attempts and answers**: when you attempt a test, we store your
  selected answers, score, time spent, and per-question outcome.
- **User-generated content**: bookmarks, notes, reported questions, and
  (for Creators) the batches, tests, questions, and content you publish.
- **Payments**: when you purchase a paid item, we receive payment metadata
  (Razorpay payment id, order id, signature, status, amount, item id) from
  Razorpay. We do **not** receive or store your card number, UPI handle,
  CVV, or net-banking credentials — those stay with Razorpay and your
  bank.

### 3.2 Information collected automatically

- **Device identifiers**: Firebase Installation ID and FCM token (for
  push notifications), Android advertising ID (only if you opt in via
  system settings).
- **App diagnostics**: crash reports (Firebase Crashlytics), performance
  metrics (Firebase Performance), basic analytics events (Firebase
  Analytics — see "Events we log" below).
- **Network status**: whether the device is online or offline (used to
  decide between live Firestore reads and on-device cached data).
- **App Check token**: a Play Integrity attestation that lets our backend
  reject requests from modified APKs.

### 3.3 Events we log via Firebase Analytics

We log the following business events with the parameters listed:

- `screen_view` — current navigation route
- `login_start`, `login_success`, `login_failure` — auth method (phone /
  email / phone_auto), error message on failure
- `batch_view`, `batch_enroll_free`, `batch_purchase_start`,
  `purchase_success`, `purchase_failure` — item id, price, error code if
  any
- `test_start`, `test_submit` — test id
- `content_open` — content id, content type
- `search` — first ~100 characters of the search term
- `live_session_*`, `battle_*` — session id, outcome
- `bookmark_add`, `bookmark_remove`, `note_create`, `note_delete`
- `quiz_duplicated`, `quiz_deleted`

Each event is associated with your user id and role as set on the
Firebase Analytics user properties.

## 4. How we use your information

We use the data we collect to:

- Operate core app features (let you log in, attempt tests, get graded,
  access purchased content).
- Process payments (via Razorpay), prevent payment fraud, and process
  refunds.
- Send transactional notifications (test results, content drops,
  payment confirmations, refund updates).
- Send promotional notifications related to QuizX features (you can
  opt out via system notification settings or in-app preferences when
  available).
- Detect crashes, performance regressions, and security incidents.
- Comply with legal obligations (tax, anti-fraud).

We do not use your data to train AI models. The Gemini-based AI doubt
solver feature sends your typed question and the open content's title +
description + textData to Google's Generative AI service for the
purpose of generating an answer; Google's terms apply to that
processing. We do not pass your identity to Gemini.

## 5. Who we share data with

- **Firebase / Google Cloud**: hosts our database, authentication, push
  delivery, crash reports, analytics, and Cloud Functions. Google's
  privacy policy applies to that processing.
- **Razorpay**: processes payments. Razorpay's privacy policy applies.
- **Agora**: powers Live Classroom video streaming. Agora's privacy
  policy applies. Audio and video from a Live Classroom session are
  transmitted through Agora's media servers and are not stored by us.
- **Google AI (Gemini)**: handles AI doubt solver requests as described
  in Section 4.
- **Law enforcement**: where required by valid legal process.

We do **not** sell your personal data, run third-party ad SDKs, or share
your phone number / email with marketing partners.

## 6. Data retention

- Account data: retained while your account is active. On deletion (see
  Section 8), we delete personally-identifying fields within 30 days,
  except where retention is required by law (e.g. tax records on
  payments).
- Payment records: retained for <TO BE CONFIRMED BY COUNSEL — typically
  7 years for Indian tax purposes>.
- Test attempts and results: retained while your account is active so
  you can review your past attempts.
- Crash reports: retained per Firebase Crashlytics defaults (90 days).
- Analytics events: retained per Firebase Analytics defaults (14 months
  unless we configure a shorter window).

## 7. Security

- Sensitive on-device data (your user id, session id, role, pending
  email) is stored in `EncryptedSharedPreferences` backed by the Android
  Keystore.
- All network traffic uses HTTPS.
- Test answer keys are stored in a server-only collection
  (`questionsPrivate`) that is unreadable from any client.
- Payments are signature-verified end-to-end by our `verifyPayment`
  Cloud Function before any access is granted.
- Cloud Functions are protected by Firebase App Check (Play Integrity)
  to reject requests from modified APKs.
- Sessions are tracked server-side; logging out from one device is
  reflected on the others.

## 8. Your rights — DPDP Act 2023

Subject to applicable law, you have the right to:

- Access the personal data we hold about you.
- Correct inaccurate personal data.
- Delete your account and associated personal data (in-app via Profile
  → Delete account, **TO BE IMPLEMENTED**, or by emailing
  <SUPPORT EMAIL>).
- Withdraw consent for any processing that relies on your consent.
- File a complaint with the Data Protection Board of India.

Our Grievance Officer is <NAME>, reachable at <EMAIL> and <PHYSICAL
ADDRESS>. We respond to verifiable requests within <TIMELINE TO BE
SET BY COUNSEL — typically 30 days under DPDP rules>.

## 9. Children's data

QuizX is not intended for users under 18. We do not knowingly collect
personal data from children. If you believe we have collected data from
a child, contact <SUPPORT EMAIL> and we will delete it.

> **Counsel review point**: if there is ANY chance that students under 18
> use the app (highly likely for SSC / school tests), this section must
> be rewritten to reflect that and to add age-gating, parental consent
> mechanics, and DPDP children's-data protections.

## 10. Cross-border transfer

Our backend runs on Google Cloud / Firebase regions in <TO BE FILLED —
e.g. asia-south1>. Some Google sub-processors may operate outside India
(notably for Crashlytics and Analytics, which historically transit the US).
Where this happens, we rely on Google's contractual safeguards for the
transfer.

## 11. Changes to this Policy

We may update this Policy from time to time. Material changes will be
notified in-app at least <TIMELINE> before they take effect.

## 12. Contact

Questions, complaints, or requests: <SUPPORT EMAIL>.
Grievance Officer: <NAME>, <EMAIL>, <ADDRESS>.

---

## Appendix — questions for counsel

1. Is "Owner / Creator / Student" a sufficient role disclosure or do we
   need to call out that creators handle other users' submissions?
2. Razorpay's data flow — do we need a sub-processor list section
   (similar to GDPR Article 28)?
3. DPDP Act 2023's "significant data fiduciary" thresholds — do we
   trigger them?
4. Should we publish a Data Safety form on Play Store that matches this
   document line-by-line? (Yes — this is now required, but counsel
   should confirm we can sign the answers.)
5. Refund-related personal data retention vs. tax-mandated retention —
   need a clean rule we can implement in the deletion flow.
6. Do we need a separate Children's Privacy Notice if the app sees
   minor users in practice?
