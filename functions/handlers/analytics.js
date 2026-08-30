// Analytics handlers — owner-side platform aggregation +
// creator-side per-catalogue aggregation.
//
// Both are on-demand. For the platform sizes we have today (single-digit
// thousands of payments / users) full-collection scans are acceptable.
// When the catalogue grows past ~10k payments per creator, swap each
// scan for a precomputed `creatorAggregates/{userId}` doc updated by a
// scheduled job.

const { functions, db, enforceRateLimit, requireRole, requirePermission } = require("../bootstrap");
const logger = require("firebase-functions/logger");

async function getAdminAnalytics(callerId, _data) {
    await enforceRateLimit({ action: "getAdminAnalytics", userId: callerId, windowMs: 60000, maxPerWindow: 10 });
    // Use the granular permission as requested
    await requirePermission(callerId, "VIEW_SYSTEM_LOGS");
    // ^ Assuming VIEW_SYSTEM_LOGS or a general admin permission handles platform overview

    try {
        const usersSnap = await db.collection("users").get();
        const totalUsers = usersSnap.size;
        let studentCount = 0;
        let creatorCount = 0;
        let adminCount = 0;
        let dauCount = 0;

        const now = Date.now();
        const thirtyDaysMs = 30 * 24 * 60 * 60 * 1000;
        let newSignups = 0;

        usersSnap.forEach(d => {
            const data = d.data();
            const role = data.role || "STUDENT";
            if (role === "OWNER") adminCount++;
            else if (role === "CREATOR") creatorCount++;
            else studentCount++;

            if (data.activeSessions && data.activeSessions.length > 0) dauCount++;

            // Use createdAt if available, falling back to heuristic
            const createdAtMs = data.createdAt ?
                (typeof data.createdAt.toMillis === 'function' ? data.createdAt.toMillis() : Number(data.createdAt))
                : 0;
            if (createdAtMs > 0 && (now - createdAtMs) <= thirtyDaysMs) {
                newSignups++;
            }
        });

        const paymentsSnapshot = await db.collection("payments")
            .where("status", "==", "SUCCESS")
            .get();
        let totalRevenue = 0;
        let recentRevenue = 0;
        paymentsSnapshot.forEach(d => {
            const amt = Number(d.data().amount) || 0;
            const ts = Number(d.data().createdAt) || 0;
            totalRevenue += amt;
            if (ts > 0 && (now - ts) <= thirtyDaysMs) {
                recentRevenue += amt;
            }
        });

        const totalTestAttempts = (await db.collection("testAttempts").count().get()).data().count;
        // Approximation for recent attempts (can't do where filtering with count easily on changing timestamps without an index)
        const recentAttemptsSnap = await db.collection("testAttempts")
            .where("lastSavedAt", ">=", now - thirtyDaysMs)
            .count()
            .get();
        const recentQuizAttempts = recentAttemptsSnap.data().count;

        const totalQuizzes = (await db.collection("tests").count().get()).data().count;
        const totalBatches = (await db.collection("batches").count().get()).data().count;

        const pendingCreatorApps = (await db.collection("creatorRequests").where("status", "==", "PENDING").count().get()).data().count;
        const pendingReports = (await db.collection("reportedQuestions").where("status", "==", "PENDING").count().get()).data().count;
        const pendingPayouts = (await db.collection("payoutRequests").where("status", "==", "PENDING").count().get()).data().count;

        return {
            success: true,
            data: {
                totalUsers,
                studentCount,
                creatorCount,
                adminCount,
                newSignups,
                dailyActiveUsers: dauCount,
                totalRevenue,
                recentRevenue,
                totalTestAttempts,
                recentQuizAttempts,
                totalQuizzes,
                totalBatches,
                pendingCreatorApps,
                pendingReports,
                pendingPayouts
            }
        };
    } catch (error) {
        logger.error("Error generating analytics:", error);
        throw new functions.https.HttpsError("internal", "Failed to generate analytics.");
    }
}

async function getCreatorAnalytics(userId, _data) {
    await enforceRateLimit({ action: "getCreatorAnalytics", userId, windowMs: 60000, maxPerWindow: 10 });
    await requireRole(userId, ["CREATOR", "OWNER"]);

    const batchesSnap = await db.collection("batches").where("createdBy", "==", userId).get();
    const testsSnap = await db.collection("tests").where("createdBy", "==", userId).get();

    const totalBatches = batchesSnap.size;
    const totalTests = testsSnap.size;

    let totalAttempts = 0;
    const tests = [];
    testsSnap.forEach(d => {
        const t = d.data();
        totalAttempts += Number(t.attemptCount) || 0;
        tests.push({
            testId: t.testId,
            title: t.title || "",
            attemptCount: Number(t.attemptCount) || 0,
            isPaid: !!t.isPaid,
            price: Number(t.price) || 0
        });
    });
    tests.sort((a, b) => b.attemptCount - a.attemptCount);
    const topTests = tests.slice(0, 5);

    const ownedItemIds = new Set();
    batchesSnap.forEach(d => ownedItemIds.add(`batch_${d.id}`));
    testsSnap.forEach(d => ownedItemIds.add(`test_${d.id}`));

    let totalRevenue = 0;
    let last30dRevenue = 0;
    const revenueByDay = {};
    if (ownedItemIds.size > 0) {
        // Firestore `where in` caps at 30 ids per query; chunk.
        const itemIdArr = Array.from(ownedItemIds);
        const chunks = [];
        for (let i = 0; i < itemIdArr.length; i += 30) chunks.push(itemIdArr.slice(i, i + 30));

        const now = Date.now();
        const thirtyDays = 30 * 24 * 60 * 60 * 1000;
        const fourteenDays = 14 * 24 * 60 * 60 * 1000;

        for (const chunk of chunks) {
            const paymentsSnap = await db.collection("payments")
                .where("itemId", "in", chunk)
                .where("status", "==", "SUCCESS")
                .get();
            paymentsSnap.forEach(p => {
                const data = p.data();
                const amt = Number(data.amount) || 0;
                const ts = Number(data.createdAt) || 0;
                totalRevenue += amt;
                if (ts && (now - ts) <= thirtyDays) last30dRevenue += amt;
                if (ts && (now - ts) <= fourteenDays) {
                    const dayKey = new Date(ts).toISOString().slice(0, 10); // YYYY-MM-DD
                    revenueByDay[dayKey] = (revenueByDay[dayKey] || 0) + amt;
                }
            });
        }
    }

    const followersSnap = await db.collection("creatorFollows").where("creatorId", "==", userId).count().get();
    const totalFollowers = followersSnap.data().count;

    return {
        totalBatches,
        totalTests,
        totalAttempts,
        totalRevenue,
        last30dRevenue,
        totalFollowers,
        topTests,
        revenueByDay
    };
}

module.exports = { getAdminAnalytics, getCreatorAnalytics };
