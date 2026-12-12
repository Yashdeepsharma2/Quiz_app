// Enrollment-related callable handlers (free-batch enrollment; paid
// enrollment is handled inside verifyPayment in `payments.js`).

const { functions, admin, db, enforceRateLimit } = require("../bootstrap");

/**
 * Creates a free-batch enrollment for the calling user. Refuses if the
 * batch is paid (those go through Razorpay + verifyPayment instead).
 *
 * Uses the deterministic enrollment id `${userId}_${batchId}` so two
 * concurrent clicks can't create duplicate docs — they race for the
 * same key, one wins, the other's `tx.get` sees an existing doc and
 * returns `alreadyEnrolled: true`.
 */
async function enrollFreeBatch(userId, data) {
    await enforceRateLimit({ action: "enrollFreeBatch", userId, windowMs: 60000, maxPerWindow: 10 });

    const { batchId } = data || {};
    if (typeof batchId !== "string" || !batchId || batchId.length > 128 || batchId.includes("/")) {
        throw new functions.https.HttpsError("invalid-argument", "Missing batchId.");
    }

    const enrollmentId = `${userId}_${batchId}`;
    const enrollmentRef = db.collection("enrollments").doc(enrollmentId);
    const batchRef = db.collection("batches").doc(batchId);

    return await db.runTransaction(async (tx) => {
        const [batchSnap, enrollSnap] = await Promise.all([
            tx.get(batchRef),
            tx.get(enrollmentRef)
        ]);

        if (!batchSnap.exists) {
            throw new functions.https.HttpsError("not-found", "Batch not found.");
        }
        // Preserve existing access across unpublishing or price changes,
        // but never treat a mismatched deterministic ID as an entitlement.
        if (enrollSnap.exists) {
            const existing = enrollSnap.data();
            if (existing.userId !== userId || existing.batchId !== batchId) {
                throw new functions.https.HttpsError("failed-precondition", "Enrollment unavailable.");
            }
            return { success: true, alreadyEnrolled: true, enrollmentId };
        }
        const b = batchSnap.data();
        // Missing, malformed, negative or conflicting values fail closed.
        const free = b.status === "published" && b.deleted !== true && b.isDeleted !== true &&
            b.isPaid === false && typeof b.price === "number" && Number.isFinite(b.price) && b.price === 0 &&
            typeof b.discountedPrice === "number" && Number.isFinite(b.discountedPrice) && b.discountedPrice === 0;
        if (!free) {
            throw new functions.https.HttpsError("permission-denied", "Batch is not available for free enrollment.");
        }

        tx.set(enrollmentRef, {
            enrollmentId,
            userId,
            batchId,
            createdAt: admin.firestore.FieldValue.serverTimestamp()
        });

        const studentNotifRef = db.collection("userNotifications").doc();
        tx.set(studentNotifRef, {
            notificationId: studentNotifRef.id,
            userId,
            title: "Batch Unlocked",
            message: `You have successfully enrolled in batch ${batchId}. Content unlocked.`,
            type: "PAYMENT",
            isRead: false,
            createdAt: admin.firestore.FieldValue.serverTimestamp()
        });

        return { success: true, enrollmentId };
    });
}

module.exports = { enrollFreeBatch };
