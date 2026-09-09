const { functions, admin, db, enforceRateLimit, requirePermission, writeAuditLog } = require("../bootstrap");
const logger = require("firebase-functions/logger");

async function adminDeleteBatch(callerId, data) {
    await enforceRateLimit({ action: "adminDeleteBatch", userId: callerId, windowMs: 60000, maxPerWindow: 20 });
    await requirePermission(callerId, "MODERATE_BATCHES");

    const { batchId } = data || {};
    if (!batchId) {
        throw new functions.https.HttpsError("invalid-argument", "Missing batchId.");
    }

    try {
        await writeAuditLog({
            actorId: callerId,
            actorRole: "ADMIN",
            action: "BATCH_DELETED",
            targetType: "BATCH",
            targetId: batchId,
            description: "Admin deleted batch via moderation tools"
        });

        await db.collection("batches").doc(batchId).delete();

        return { success: true, message: "Batch deleted successfully." };
    } catch (error) {
        logger.error("Error deleting batch:", error);
        throw new functions.https.HttpsError("internal", "Failed to delete batch.");
    }
}

async function adminDeleteTest(callerId, data) {
    await enforceRateLimit({ action: "adminDeleteTest", userId: callerId, windowMs: 60000, maxPerWindow: 20 });
    await requirePermission(callerId, "MODERATE_QUIZZES");

    const { testId } = data || {};
    if (!testId) {
        throw new functions.https.HttpsError("invalid-argument", "Missing testId.");
    }

    try {
        await writeAuditLog({
            actorId: callerId,
            actorRole: "ADMIN",
            action: "TEST_DELETED",
            targetType: "TEST",
            targetId: testId,
            description: "Admin deleted test via moderation tools"
        });

        // Use the same logic as TestRepository.deleteTestWithQuestions
        // To delete questions, we must fetch them
        const publicQ = await db.collection("questions").where("testId", "==", testId).get();
        const privateQ = await db.collection("questionsPrivate").where("testId", "==", testId).get();

        const docs = [...publicQ.docs, ...privateQ.docs];

        // Chunk deletions
        const chunks = [];
        for (let i = 0; i < docs.length; i += 450) chunks.push(docs.slice(i, i + 450));

        for (const chunk of chunks) {
            const batch = db.batch();
            for (const doc of chunk) {
                batch.delete(doc.ref);
            }
            await batch.commit();
        }

        await db.collection("tests").doc(testId).delete();

        return { success: true, message: "Test deleted successfully." };
    } catch (error) {
        logger.error("Error deleting test:", error);
        throw new functions.https.HttpsError("internal", "Failed to delete test.");
    }
}

module.exports = {
    adminDeleteBatch,
    adminDeleteTest
};
