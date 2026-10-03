package com.studypur.quizx.common

/**
 * Canonical Firestore collection names. Every existing call site uses string
 * literals like `db.collection("batches")`; new code is encouraged to use
 * these constants so a rename only happens in one place. Renaming an existing
 * call site is not a hard requirement — it's a soft convention.
 *
 * Subcollections (e.g. `liveSessions/{id}/participants`) are not represented
 * here because they're always accessed via their parent's reference.
 */
object DbHelper {

    object Collection {
        const val USERS = "users"
        const val BATCHES = "batches"
        const val SUBJECTS = "subjects"
        const val CHAPTERS = "chapters"
        const val CONTENTS = "contents"
        const val TESTS = "tests"
        const val QUESTIONS = "questions"
        const val QUESTIONS_PRIVATE = "questionsPrivate"
        const val TEST_ATTEMPTS = "testAttempts"
        const val RESULTS = "results"
        const val ENROLLMENTS = "enrollments"
        const val TEST_ACCESS = "testAccess"
        const val PAYMENTS = "payments"
        const val PAYOUT_REQUESTS = "payoutRequests"
        const val EARNINGS_LEDGER = "earningsLedger"
        const val CREATOR_PAYOUT_DETAILS = "creatorPayoutDetails"
        const val REFUND_REQUESTS = "refundRequests"
        const val COUPONS = "coupons"
        const val ANNOUNCEMENTS = "announcements"
        const val NOTIFICATIONS = "userNotifications"
        const val GAMIFICATION = "gamification"
        const val CREATOR_REQUESTS = "creatorRequests"
        const val REPORTED_QUESTIONS = "reportedQuestions"
        const val REPORTED_COMMENTS = "reportedComments"
        const val DISCUSSION_COMMENTS = "discussion_comments"
        const val BOOKMARKS = "bookmarks"
        const val NOTES = "notes"
        const val BATTLE_QUEUE = "battleQueue"
        const val BATTLES = "battles"
        const val LIVE_SESSIONS = "liveSessions"
        /** Subcollection inside liveSessions — dereferenced as `liveSessions/{id}/<this>`. */
        const val PARTICIPANTS_SUB = "participants"
        const val RATE_LIMITS = "rateLimits"
        const val SERIES = "series"
    }

    /** Common Firestore field names referenced across queries. */
    object Field {
        const val USER_ID = "userId"
        const val CREATED_BY = "createdBy"
        const val CREATED_AT = "createdAt"
        const val UPDATED_AT = "updatedAt"
        const val STATUS = "status"
        const val IS_ACTIVE = "isActive"
        const val BATCH_ID = "batchId"
        const val TEST_ID = "testId"
        const val QUESTION_ID = "questionId"
        const val CONTENT_ID = "contentId"
    }
}
