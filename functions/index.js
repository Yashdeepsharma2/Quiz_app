// All shared infrastructure (admin SDK init, db, callable wrapper,
// helpers like enforceRateLimit / parseItemId / writeUserNotification)
// lives in `bootstrap.js`. This file is now mostly thin wrappers
// around handlers in `handlers/<feature>.js`, plus the razorpayWebhook
// HTTP endpoint which has different shape requirements.
const { functions, callable: authenticated } = require("./bootstrap");
const accounts = require("./handlers/auth");

// Auth handlers perform their own account checks; all other callables share the gate.
exports.bootstrapUser = authenticated.onCall(accounts.bootstrapUser);
exports.checkSession = authenticated.onCall(accounts.checkSession);
exports.syncVerifiedEmail = authenticated.onCall(accounts.syncVerifiedEmail);
function activeApi(api) {
    return { onCall: handler => api.onCall(async (data, context) => {
        const profile = await accounts.requireActiveAccount(context);
        const access = require('./access');
        access.requireProfileRole(profile, access.roles);
        return handler(data, context);
    }) };
}
const callable = activeApi(authenticated);
exports.removeSession = callable.onCall(accounts.removeSession);


// Migrated handlers — pulled in here so wrappers below can reference
// them. As each callable is moved to handlers/<feature>.js, add the
// require line here and replace the `exports.X` body with a thin
// wrapper. See functions/handlers/README.md for the recipe.
const paymentHandlers = require("./handlers/payments");
const testAttemptHandlers = require("./handlers/test_attempts");
const enrollmentHandlers = require("./handlers/enrollments");
const userHandlers = require("./handlers/users");
const battleHandlers = require("./handlers/battles");
const liveSessionHandlers = require("./handlers/live_sessions");
const notificationHandlers = require("./handlers/notifications");
const analyticsHandlers = require("./handlers/analytics");
const financeHandlers = require("./handlers/finance");
const gamificationHandlers = require("./handlers/gamification");
const payoutHandlers = require("./handlers/payouts");
const aiHandlers = require("./handlers/ai");
const agoraHandlers = require("./handlers/agora");
const subscriptionHandlers = require("./handlers/subscriptions");
const teamQuizHandlers = require("./handlers/team_quiz");
const contentHandlers = require("./handlers/content");
const homepageHandlers = require("./handlers/homepage");
const reportManagementHandlers = require("./handlers/report_management");
const adminNotificationHandlers = require("./handlers/admin_notifications");

const paymentsApi = activeApi(functions.runWith({
    enforceAppCheck: true, secrets: ["RAZORPAY_KEY_ID", "RAZORPAY_KEY_SECRET"]
}).https);
const aiApi = activeApi(functions.runWith({ enforceAppCheck: true, secrets: ["GEMINI_API_KEY"] }).https);
const agoraApi = activeApi(functions.runWith({
    enforceAppCheck: true, secrets: ["AGORA_APP_ID", "AGORA_APP_CERTIFICATE"]
}).https);

exports.createRazorpayOrder = paymentsApi.onCall(async (data, context) => {
    if (!context.auth) {
        throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    }
    return paymentHandlers.createRazorpayOrder(context.auth.uid, data);
});

exports.sendTopicNotification = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return notificationHandlers.sendTopicNotification(context.auth.uid, data);
});

// Report moderation actions are server-authorized and atomically create the
// in-app notification. Successful status/reply changes then dispatch a best-
// effort FCM push to the other participant.
exports.updateReportStatus = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return reportManagementHandlers.updateReportStatus(context.auth.uid, data);
});

exports.replyToReport = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return reportManagementHandlers.replyToReport(context.auth.uid, data);
});

exports.verifyPayment = paymentsApi.onCall(async (data, context) => {
    if (!context.auth) {
        throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    }
    return paymentHandlers.verifyPayment(context.auth.uid, data);
});

const roles = require('./handlers/roles');
exports.submitCreatorRequest = callable.onCall((data, context) => roles.submitCreatorRequest(context.auth.uid, data));
exports.getMyCreatorApplication = callable.onCall((data, context) => roles.getMyCreatorApplication(context.auth.uid, data));
exports.countPendingCreatorRequests = callable.onCall((data, context) => roles.countPendingCreatorRequests(context.auth.uid, data));
exports.listCreatorRequests = callable.onCall((data, context) => roles.listCreatorRequests(context.auth.uid, data));
exports.roleDirectory = callable.onCall((data, context) => roles.roleDirectory(context.auth.uid, data));

exports.updateUserRole = callable.onCall(async (data, context) => {
    if (!context.auth) {
        throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    }
    return userHandlers.updateUserRole(context.auth.uid, data);
});

exports.adminBlockUser = callable.onCall(async (data, context) => {
    if (!context.auth) {
        throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    }
    return userHandlers.adminBlockUser(context.auth.uid, data);
});

exports.adminDeleteUser = callable.onCall(async (data, context) => {
    if (!context.auth) {
        throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    }
    return userHandlers.adminDeleteUser(context.auth.uid, data);
});

exports.processCreatorRequest = callable.onCall(async (data, context) => {
    if (!context.auth) {
        throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    }
    return userHandlers.processCreatorRequest(context.auth.uid, data);
});

exports.updateStaffPermissions = callable.onCall(async (data, context) => {
    if (!context.auth) {
        throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    }
    return userHandlers.updateStaffPermissions(context.auth.uid, data);
});

exports.razorpayWebhook = functions.runWith({ secrets: ["RAZORPAY_WEBHOOK_SECRET"] }).https.onRequest((req, res) => paymentHandlers.handleRazorpayWebhook(req, res));

exports.requestRefund = callable.onCall(async (data, context) => {
    if (!context.auth) {
        throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    }
    return paymentHandlers.requestRefund(context.auth.uid, data);
});

exports.processRefund = paymentsApi.onCall(async (data, context) => {
    if (!context.auth) {
        throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    }
    return paymentHandlers.processRefund(context.auth.uid, data);
});

exports.logoutOtherDevices = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return userHandlers.logoutOtherDevices(context.auth.uid, data);
});

exports.registerSession = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return userHandlers.registerSession(context.auth.uid, data);
});

// Server-side test submission. Score, accuracy, topic performance, badges, rank,
// and notifications are all computed and written here. Clients never write to
// `results` or recompute their own score.
exports.submitTestAttempt = callable.onCall(async (data, context) => {
    if (!context.auth) {
        throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    }
    return testAttemptHandlers.submitTestAttempt(context.auth.uid, data);
});

exports.getMyRank = callable.onCall(async (data, context) => {
    if (!context.auth) {
        throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    }
    return testAttemptHandlers.getMyRank(context.auth.uid, data);
});

exports.enrollFreeBatch = callable.onCall(async (data, context) => {
    if (!context.auth) {
        throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    }
    return enrollmentHandlers.enrollFreeBatch(context.auth.uid, data);
});

exports.getAdminAnalytics = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return analyticsHandlers.getAdminAnalytics(context.auth.uid, data);
});

exports.getFinanceDashboard = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return financeHandlers.getFinanceDashboard(context.auth.uid, data);
});

exports.getFinanceTransactions = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return financeHandlers.getFinanceTransactions(context.auth.uid, data);
});

exports.getCreatorEarnings = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return financeHandlers.getCreatorEarnings(context.auth.uid, data);
});

exports.getCreatorEarningsSheet = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return financeHandlers.getCreatorEarningsSheet(context.auth.uid, data);
});

exports.getRevenueReport = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return financeHandlers.getRevenueReport(context.auth.uid, data);
});

exports.exportFinanceTransactions = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return financeHandlers.exportFinanceTransactions(context.auth.uid, data);
});

// ---------------------------------------------------------------------------
// Battle (1v1 quiz) functions
// ---------------------------------------------------------------------------
// Design notes:
// - Matchmaking is FCFS via the `battleQueue` collection. The earliest-joined
//   waiting opponent who isn't the caller is matched in a single transaction.
// - All scoring happens server-side. Clients submit (battleId, questionIndex,
//   selectedAnswer) and the function reads `questionsPrivate` (admin SDK
//   bypasses rules) to award marks. Clients never see correct answers.
// - The full battle state is one document at `battles/{battleId}`. Both
//   players subscribe and react to status / score changes via a single
//   onSnapshot listener.
// - Forfeit collapses the battle immediately; whoever calls forfeit loses.
//   Disconnect/timeout policy is currently enforced by the survivor calling
//   `forfeitBattle` themselves with `selfForfeit: false` after a UI heartbeat
//   threshold (see app/student/battle/BattleArenaViewModel).

// Battle constants + helpers (shuffleInPlace, awardBattleCoins) and the
// four exports below have been migrated to handlers/battles.js.
//   BATTLE_QUEUE_COLLECTION, BATTLES_COLLECTION, BATTLE_DEFAULT_QUESTIONS,
//   BATTLE_DEFAULT_PER_QUESTION_SECONDS, BATTLE_*_COINS — see that file.

exports.joinBattleQueue = callable.onCall(async (data, context) => {
    if (!context.auth) {
        throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    }
    return battleHandlers.joinBattleQueue(context.auth.uid, data);
});

exports.cancelBattleQueue = callable.onCall(async (data, context) => {
    if (!context.auth) {
        throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    }
    return battleHandlers.cancelBattleQueue(context.auth.uid, data);
});

exports.getBattleStatus = callable.onCall(async (data, context) => {
    if (!context.auth) {
        throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    }
    return battleHandlers.getBattleStatus(context.auth.uid, data);
});

exports.getBattleScore = callable.onCall(async (data, context) => {
    if (!context.auth) {
        throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    }
    return battleHandlers.getBattleScore(context.auth.uid, data);
});

exports.submitBattleAnswer = callable.onCall(async (data, context) => {
    if (!context.auth) {
        throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    }
    return battleHandlers.submitBattleAnswer(context.auth.uid, data);
});

exports.forceSubmitBattleAttempt = callable.onCall(async (data, context) => {
    if (!context.auth) {
        throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    }
    return battleHandlers.forceSubmitBattleAttempt(context.auth.uid, data);
});

exports.forfeitBattle = callable.onCall(async (data, context) => {
    if (!context.auth) {
        throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    }
    return battleHandlers.forfeitBattle(context.auth.uid, data);
});

// Live quiz handlers — see handlers/live_sessions.js.

exports.createLiveSession = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return liveSessionHandlers.createLiveSession(context.auth.uid, data);
});

exports.joinLiveSession = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return liveSessionHandlers.joinLiveSession(context.auth.uid, data);
});

exports.startLiveSession = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    await require('./bootstrap').requireRole(context.auth.uid, ['CREATOR', 'OWNER']);
    return liveSessionHandlers.startLiveSession(context.auth.uid, data);
});

exports.advanceLiveSession = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    await require('./bootstrap').requireRole(context.auth.uid, ['CREATOR', 'OWNER']);
    return liveSessionHandlers.advanceLiveSession(context.auth.uid, data);
});

exports.submitLiveAnswer = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return liveSessionHandlers.submitLiveAnswer(context.auth.uid, data);
});

exports.endLiveSession = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    await require('./bootstrap').requireRole(context.auth.uid, ['CREATOR', 'OWNER']);
    return liveSessionHandlers.endLiveSession(context.auth.uid, data);
});

exports.leaveLiveSession = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return liveSessionHandlers.leaveLiveSession(context.auth.uid, data);
});

exports.findActiveLiveSession = callable.onCall(async (_data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return liveSessionHandlers.findActiveLiveSession(context.auth.uid);
});

// ---------------------------------------------------------------------------
// Creator analytics
// ---------------------------------------------------------------------------
// On-demand aggregation. For creators with < ~1000 tests + < ~1000 payments
// this is cheap enough; if a creator's catalogue grows past that, swap to a
// precomputed `creatorAggregates/{userId}` doc updated by a scheduled job.
//
// Returns:
//   - totalBatches, totalTests, totalAttempts (across all owned tests)
//   - totalRevenue (sum of payments referencing owned items, status = SUCCESS)
//   - last30dRevenue
//   - topTests: top 5 owned tests by attemptCount
//   - revenueByDay: 14-day daily revenue series
exports.getCreatorAnalytics = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return analyticsHandlers.getCreatorAnalytics(context.auth.uid, data);
});

// Account-deletion helpers (DELETION_BLOCKING_COLLECTIONS,
// hasBlockingContent, purgeUserOwnedDocs) and the deleteMyAccount
// handler have been migrated to handlers/users.js.

// ---------------------------------------------------------------------------
// Referral bonus claim
exports.claimReferralBonus = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return gamificationHandlers.claimReferralBonus(context.auth.uid, data);
});

exports.processPayoutApproval = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return payoutHandlers.processPayoutApproval(context.auth.uid, data);
});

exports.markPayoutPaid = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return payoutHandlers.markPayoutPaid(context.auth.uid, data);
});

exports.revertPayoutPaid = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return payoutHandlers.revertPayoutPaid(context.auth.uid, data);
});

exports.checkAndUpdateStreak = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return gamificationHandlers.checkAndUpdateStreak(context.auth.uid, data);
});

exports.deleteMyAccount = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    // Re-auth check needs context.auth.token.auth_time, so we pass it in.
    const authTime = context.auth.token.auth_time || 0;
    return userHandlers.deleteMyAccount(context.auth.uid, data, authTime);
});

exports.solveAIDoubt = aiApi.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return aiHandlers.solveAIDoubt(context.auth.uid, data);
});

exports.generateAIQuestions = aiApi.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return aiHandlers.generateAIQuestions(context.auth.uid, data);
});

exports.enhanceAIExplanation = aiApi.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return aiHandlers.enhanceAIExplanation(context.auth.uid, data);
});

exports.translateQuestion = aiApi.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return aiHandlers.translateQuestion(context.auth.uid, data);
});

exports.getAgoraToken = agoraApi.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return agoraHandlers.getAgoraToken(context.auth.uid, data);
});

// ---------------------------------------------------------------------------
// Subscriptions — Razorpay Subscriptions API for recurring billing.
// Plan catalogue (subscriptionPlans/{planId}) is owner-managed; client
// reads it directly. Per-user subscription state is server-only.
// ---------------------------------------------------------------------------

exports.createSubscription = paymentsApi.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return subscriptionHandlers.createSubscription(context.auth.uid, data);
});

exports.cancelSubscription = paymentsApi.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return subscriptionHandlers.cancelSubscription(context.auth.uid, data);
});

exports.createTeamQuizRoom = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return teamQuizHandlers.createTeamQuizRoom(context.auth.uid, data);
});

exports.joinTeamQuizRoom = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return teamQuizHandlers.joinTeamQuizRoom(context.auth.uid, data);
});

exports.leaveTeamQuizRoom = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return teamQuizHandlers.leaveTeamQuizRoom(context.auth.uid, data);
});

exports.removeTeamQuizMember = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return teamQuizHandlers.removeTeamQuizMember(context.auth.uid, data);
});

exports.startTeamQuizRoom = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return teamQuizHandlers.startTeamQuizRoom(context.auth.uid, data);
});

exports.submitTeamQuizAnswer = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return teamQuizHandlers.submitTeamQuizAnswer(context.auth.uid, data);
});

// ---------------------------------------------------------------------------
// Scheduled cleanup workers
// ---------------------------------------------------------------------------
// These run on a Cloud Scheduler timer and sweep stale state. They're
// safety-net workers — missing one run is fine, the next run reconciles.
// The handlers themselves are pure logic with injectable Firestore clients
// so the unit tests run them against the emulator without scheduler
// involvement; this file just wires them to the scheduler.

exports.cleanupBattleQueue = functions.pubsub
    .schedule("every 5 minutes")
    .timeZone("UTC")
    .onRun(async () => battleHandlers.cleanupBattleQueue());

exports.cleanupLiveSessions = functions.pubsub
    .schedule("every 1 hours")
    .timeZone("UTC")
    .onRun(async () => liveSessionHandlers.cleanupLiveSessions());

exports.getSystemLogs = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");

    // Quick inline handler for fetching system logs
    const { db, enforceRateLimit, requirePermission } = require("./bootstrap");
    await enforceRateLimit({ action: "getSystemLogs", userId: context.auth.uid, windowMs: 60000, maxPerWindow: 20 });
    await requirePermission(context.auth.uid, "VIEW_SYSTEM_LOGS");

    const { limit = 100 } = data || {};
    if (!Number.isInteger(limit) || limit < 1 || limit > 200) throw new functions.https.HttpsError("invalid-argument", "Invalid page size.");
    const snap = await db.collection("systemLogs")
        .orderBy("timestamp", "desc")
        .limit(limit)
        .get();

    const logs = [];
    snap.forEach(doc => {
        const d = doc.data();
        logs.push({
            id: doc.id,
            timestamp: d.timestamp ? d.timestamp.toMillis() : Date.now(),
            actorId: d.actorId || "",
            actorRole: d.actorRole || "",
            action: d.action || "",
            targetType: d.targetType || "",
            targetId: d.targetId || "",
            description: d.description || "",
            metadata: d.metadata || {}
        });
    });

    return { success: true, data: logs };
});

exports.getStaffPermissions = callable.onCall((data, context) => roles.getStaffPermissions(context.auth.uid, data));

exports.getMyStaffPermissions = callable.onCall((data, context) => roles.getMyStaffPermissions(context.auth.uid, data));

// Public homepage + search + Open Graph share cards (no auth; served to
// social crawlers and anonymous visitors). See handlers/homepage.js.
exports.homepage = functions.https.onRequest((req, res) => homepageHandlers.homepage(req, res));

// Event-triggered notification fan-out. The in-app row is written with a
// deterministic ID before best-effort FCM delivery, so retries do not create
// duplicate alerts. The longer timeout supports creators with large follower
// lists while the handler paginates those lists in bounded chunks.
const notificationTrigger = functions.runWith({ timeoutSeconds: 540, memory: "512MB" });

exports.notifyAdminsOnQuestionReport = notificationTrigger.firestore
    .document("reportedQuestions/{reportId}")
    .onCreate((snapshot, context) => adminNotificationHandlers.onReportCreated(
        "QUESTION", context.params.reportId, snapshot.data(), context.eventId
    ));
exports.notifyAdminsOnQuestionReportStatus = notificationTrigger.firestore
    .document("reportedQuestions/{reportId}")
    .onUpdate((change, context) => adminNotificationHandlers.onReportUpdated(
        "QUESTION", context.params.reportId, change.before.data(), change.after.data(), context.eventId
    ));
exports.notifyAdminsOnCommentReport = notificationTrigger.firestore
    .document("reportedComments/{reportId}")
    .onCreate((snapshot, context) => adminNotificationHandlers.onReportCreated(
        "COMMENT", context.params.reportId, snapshot.data(), context.eventId
    ));
exports.notifyAdminsOnCommentReportStatus = notificationTrigger.firestore
    .document("reportedComments/{reportId}")
    .onUpdate((change, context) => adminNotificationHandlers.onReportUpdated(
        "COMMENT", context.params.reportId, change.before.data(), change.after.data(), context.eventId
    ));
exports.notifyAdminsOnCreatorRequest = notificationTrigger.firestore
    .document("creatorRequests/{requestId}")
    .onCreate((snapshot, context) => adminNotificationHandlers.onCreatorRequestCreated(
        context.params.requestId, snapshot.data()
    ));
exports.notifyAdminsOnPayoutRequest = notificationTrigger.firestore
    .document("payoutRequests/{requestId}")
    .onCreate((snapshot, context) => adminNotificationHandlers.onPayoutRequestCreated(
        context.params.requestId, snapshot.data()
    ));
exports.notifyAdminsOnRefundRequest = notificationTrigger.firestore
    .document("refundRequests/{requestId}")
    .onCreate((snapshot, context) => adminNotificationHandlers.onRefundRequestCreated(
        context.params.requestId, snapshot.data()
    ));
exports.notifyAdminsOnPaymentReceived = notificationTrigger.firestore
    .document("payments/{paymentId}")
    .onWrite((change, context) => adminNotificationHandlers.onPaymentWritten(
        context.params.paymentId,
        change.before.exists ? change.before.data() : null,
        change.after.exists ? change.after.data() : null,
        context.eventId
    ));
exports.notifyAdminsOnSettlementAudit = notificationTrigger.firestore
    .document("settlementAudits/{auditId}")
    .onCreate((snapshot, context) => adminNotificationHandlers.onSettlementAuditCreated(
        context.params.auditId, snapshot.data()
    ));

function creatorPublicationTrigger(collectionName, idParameter) {
    return (change, context) => adminNotificationHandlers.onCreatorContentWritten(
        collectionName,
        context.params[idParameter],
        change.before.exists ? change.before.data() : null,
        change.after.exists ? change.after.data() : null,
        context.eventId
    );
}

exports.notifyFollowersOnBatchPublish = notificationTrigger.firestore
    .document("batches/{batchId}")
    .onWrite(creatorPublicationTrigger("batches", "batchId"));
exports.notifyFollowersOnTestPublish = notificationTrigger.firestore
    .document("tests/{testId}")
    .onWrite(creatorPublicationTrigger("tests", "testId"));
exports.notifyFollowersOnContentPublish = notificationTrigger.firestore
    .document("contents/{contentId}")
    .onWrite(creatorPublicationTrigger("contents", "contentId"));

exports.adminDeleteBatch = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return contentHandlers.adminDeleteBatch(context.auth.uid, data);
});

exports.adminDeleteTest = callable.onCall(async (data, context) => {
    if (!context.auth) throw new functions.https.HttpsError("unauthenticated", "User must be logged in.");
    return contentHandlers.adminDeleteTest(context.auth.uid, data);
});

const maintenance = require('./handlers/maintenance');
exports.indexCreatorSearch = functions.firestore.document('users/{id}').onWrite(maintenance.maintainSearch);
exports.indexContentSearch = functions.firestore.document('contents/{id}').onWrite(maintenance.maintainSearch);
exports.auditPayments = functions.runWith({ timeoutSeconds: 540 }).pubsub.schedule('every 24 hours')
    .timeZone('UTC').onRun(maintenance.auditPayments);

const mediaHandlers = require('./handlers/media');
function mediaCallable(secrets, handler) {
    return activeApi(functions.runWith({ enforceAppCheck: true, secrets }).https).onCall((data, context) => {
        if (!context.auth) throw new functions.https.HttpsError('unauthenticated', 'Sign in first.');
        return handler(context.auth.uid, data || {});
    });
}
exports.uploadMediaImage = mediaCallable([1, 2, 3, 4, 5, 6, 7].map(i => `CLOUDINARY_URL${i}`), mediaHandlers.upload);
exports.getPrivateImage = mediaCallable(['CLOUDINARY_URL1', 'CLOUDINARY_URL5'], mediaHandlers.read);
