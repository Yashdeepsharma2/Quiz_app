// Owner-side payout approval. Atomically settles enough EARNED ledger
// entries to cover the requested amount (splitting the last entry if
// it overshoots), flips the payoutRequest to APPROVED, and writes a
// notification to the creator — all inside one Firestore transaction.
//
// The previous client-side flow let an OWNER mutate the ledger
// directly. That had two failure modes:
//   1. Hostile/buggy owner client could mark a request APPROVED
//      without settling the matching ledger entries (or settle MORE
//      than the request amount).
//   2. Mid-flight crash could double-debit a creator's available
//      balance because the settle math wasn't transactional.

const { functions, admin, db, enforceRateLimit, requireRole, requirePermission } = require("../bootstrap");

async function processPayoutApproval(callerId, data) {
    await enforceRateLimit({ action: "processPayoutApproval", userId: callerId, windowMs: 60000, maxPerWindow: 30 });
    await requirePermission(callerId, "MANAGE_PAYOUTS");

    const { requestId, decision } = data || {};
    if (typeof requestId !== "string" || !requestId.trim()) {
        throw new functions.https.HttpsError("invalid-argument", "Missing requestId.");
    }
    if (decision !== "APPROVED" && decision !== "REJECTED") {
        throw new functions.https.HttpsError("invalid-argument", "decision must be APPROVED or REJECTED.");
    }

    const requestRef = db.collection("payoutRequests").doc(requestId);

    return await db.runTransaction(async (tx) => {
        const reqSnap = await tx.get(requestRef);
        if (!reqSnap.exists) {
            throw new functions.https.HttpsError("not-found", "Payout request not found.");
        }
        const req = reqSnap.data();
        if (req.status !== "PENDING") {
            throw new functions.https.HttpsError(
                "failed-precondition",
                `Request is already ${req.status}; cannot transition.`
            );
        }

        if (decision === "REJECTED") {
            tx.update(requestRef, {
                status: "REJECTED",
                processedAt: admin.firestore.FieldValue.serverTimestamp()
            });
            return { success: true, decision: "REJECTED" };
        }

        // APPROVED path — read all EARNED ledger rows BEFORE writes
        // (Firestore txn rule: all reads first).
        const ledgerQuery = await tx.get(
            db.collection("earningsLedger")
                .where("creatorId", "==", req.creatorId)
                .where("status", "==", "EARNED")
                .orderBy("createdAt", "asc")
        );

        const earnedDocs = ledgerQuery.docs;
        const totalEarned = earnedDocs.reduce(
            (sum, d) => sum + (Number(d.data().creatorShare) || 0),
            0
        );
        if (totalEarned + 0.01 < req.amount) {
            throw new functions.https.HttpsError(
                "failed-precondition",
                `Creator has only ₹${totalEarned.toFixed(2)} available; cannot pay out ₹${req.amount.toFixed(2)}.`
            );
        }

        let remaining = req.amount;
        for (const doc of earnedDocs) {
            if (remaining <= 0.01) break;
            const entry = doc.data();
            const share = Number(entry.creatorShare) || 0;
            if (share <= remaining + 0.01) {
                // Whole entry consumed.
                tx.update(doc.ref, { status: "SETTLED" });
                remaining -= share;
            } else {
                // Split: settle the portion owed, create a new EARNED entry
                // for the remainder so the creator's available balance stays
                // accurate.
                const remainder = share - remaining;
                const newRef = db.collection("earningsLedger").doc();
                tx.set(newRef, {
                    ...entry,
                    entryId: newRef.id,
                    creatorShare: remainder,
                    status: "EARNED",
                    createdAt: admin.firestore.FieldValue.serverTimestamp()
                });
                tx.update(doc.ref, {
                    creatorShare: remaining,
                    status: "SETTLED"
                });
                remaining = 0;
            }
        }

        tx.update(requestRef, {
            status: "APPROVED",
            processedAt: admin.firestore.FieldValue.serverTimestamp(),
            processedBy: callerId
        });

        // Notify the creator.
        const notifRef = db.collection("userNotifications").doc();
        tx.set(notifRef, {
            id: notifRef.id,
            notificationId: notifRef.id,
            userId: req.creatorId,
            title: "Payout Approved",
            message: `Your payout of ₹${Number(req.amount).toFixed(2)} has been approved.`,
            type: "EARNING",
            createdAt: admin.firestore.FieldValue.serverTimestamp(),
            isRead: false
        });

        return { success: true, decision: "APPROVED" };
    });
}

module.exports = { processPayoutApproval };
