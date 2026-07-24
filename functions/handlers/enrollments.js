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
    if (!batchId || typeof batchId !== "string") {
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
        const b = batchSnap.data();
        const price = Number(b.price) || 0;
        const discounted = Number(b.discountedPrice) || 0;
        const isFree = price === 0 && discounted === 0 && b.isPaid !== true;
        if (!isFree) {
            throw new functions.https.HttpsError(
                "permission-denied",
                "Batch is paid. Use the payment flow."
            );
        }

        if (enrollSnap.exists) {
            return { success: true, alreadyEnrolled: true, enrollmentId };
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
