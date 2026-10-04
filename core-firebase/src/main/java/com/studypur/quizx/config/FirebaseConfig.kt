package com.studypur.quizx.config

/**
 * Firebase wiring constants. Project credentials themselves live in
 * google-services.json (parsed by the Google Services plugin); this object
 * only holds the FCM topic names and Cloud Functions IDs that show up in
 * multiple places, so a rename only happens in one file.
 */
object FirebaseConfig {

    /** FCM topic that all logged-in users are subscribed to from MainActivity. */
    const val TOPIC_ALL_USERS: String = "all_users"

    /** Per-batch FCM topic prefix; full topic is "$BATCH_PREFIX$batchId". */
    const val TOPIC_BATCH_PREFIX: String = "batch_"

    /**
     * Names of Cloud Function callables. These match `exports.<name>` in
     * functions/index.js. Keeping them as constants prevents string typos in
     * `getHttpsCallable("...")` calls.
     */
    object Function {
        const val CREATE_RAZORPAY_ORDER = "createRazorpayOrder"
        const val VERIFY_PAYMENT = "verifyPayment"
        const val REQUEST_REFUND = "requestRefund"
        const val PROCESS_REFUND = "processRefund"
        const val SEND_TOPIC_NOTIFICATION = "sendTopicNotification"
        const val UPDATE_USER_ROLE = "updateUserRole"
        const val LOGOUT_OTHER_DEVICES = "logoutOtherDevices"
        const val REGISTER_SESSION = "registerSession"
        const val SUBMIT_TEST_ATTEMPT = "submitTestAttempt"
        const val GET_MY_RANK = "getMyRank"
        const val ENROLL_FREE_BATCH = "enrollFreeBatch"
        const val GET_ADMIN_ANALYTICS = "getAdminAnalytics"
        const val GET_CREATOR_ANALYTICS = "getCreatorAnalytics"
        const val JOIN_BATTLE_QUEUE = "joinBattleQueue"
        const val CANCEL_BATTLE_QUEUE = "cancelBattleQueue"
        const val GET_BATTLE_STATUS = "getBattleStatus"
        const val GET_BATTLE_SCORE = "getBattleScore"
        const val SUBMIT_BATTLE_ANSWER = "submitBattleAnswer"
        const val FORCE_SUBMIT_BATTLE_ATTEMPT = "forceSubmitBattleAttempt"
        const val FORFEIT_BATTLE = "forfeitBattle"
        const val CREATE_LIVE_SESSION = "createLiveSession"
        const val JOIN_LIVE_SESSION = "joinLiveSession"
        const val START_LIVE_SESSION = "startLiveSession"
        const val ADVANCE_LIVE_SESSION = "advanceLiveSession"
        const val SUBMIT_LIVE_ANSWER = "submitLiveAnswer"
        const val END_LIVE_SESSION = "endLiveSession"
        const val DELETE_MY_ACCOUNT = "deleteMyAccount"
        const val SOLVE_AI_DOUBT = "solveAIDoubt"
        const val GENERATE_AI_QUESTIONS = "generateAIQuestions"
        const val ENHANCE_AI_EXPLANATION = "enhanceAIExplanation"
        const val TRANSLATE_QUESTION = "translateQuestion"
        const val GET_AGORA_TOKEN = "getAgoraToken"
        const val CHECK_AND_UPDATE_STREAK = "checkAndUpdateStreak"
        const val PROCESS_PAYOUT_APPROVAL = "processPayoutApproval"
        const val MARK_PAYOUT_PAID = "markPayoutPaid"
        const val REVERT_PAYOUT_PAID = "revertPayoutPaid"
        const val GET_FINANCE_DASHBOARD = "getFinanceDashboard"
        const val GET_FINANCE_TRANSACTIONS = "getFinanceTransactions"
        const val GET_CREATOR_EARNINGS = "getCreatorEarnings"
        const val GET_CREATOR_EARNINGS_SHEET = "getCreatorEarningsSheet"
        const val GET_REVENUE_REPORT = "getRevenueReport"
        const val EXPORT_FINANCE_TRANSACTIONS = "exportFinanceTransactions"
        const val CLAIM_REFERRAL_BONUS = "claimReferralBonus"
    }
}
