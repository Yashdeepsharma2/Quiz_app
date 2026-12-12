const { functions, admin, db, enforceRateLimit } = require("../bootstrap");

const ROOMS = "teamQuizRooms";
const JOIN_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

function generateJoinCode() {
    let out = "";
    for (let i = 0; i < 6; i++) {
        out += JOIN_CODE_ALPHABET[Math.floor(Math.random() * JOIN_CODE_ALPHABET.length)];
    }
    return out;
}

async function getQuestionIds(testId) {
    const snap = await db.collection("questions").where("testId", "==", testId).get();
    if (snap.empty) {
        throw new functions.https.HttpsError("failed-precondition", "Test has no questions.");
    }
    return snap.docs.map(d => d.id);
}

async function writeActivity(tx, roomRef, userId, displayName, message) {
    const ref = roomRef.collection("activity").doc();
    tx.set(ref, {
        activityId: ref.id,
        userId,
        displayName: displayName || userId.slice(0, 8),
        message,
        createdAt: Date.now()
    });
}

async function createTeamQuizRoom(userId, data) {
    await enforceRateLimit({ action: "createTeamQuizRoom", userId, windowMs: 60000, maxPerWindow: 10 });
    const { testId, displayName } = data || {};
    if (!testId || typeof testId !== "string") {
        throw new functions.https.HttpsError("invalid-argument", "Missing testId.");
    }
    const testSnap = await db.collection("tests").doc(testId).get();
    if (!testSnap.exists) throw new functions.https.HttpsError("not-found", "Test not found.");
    const questionIds = await getQuestionIds(testId);

    let joinCode = "";
    for (let i = 0; i < 5; i++) {
        const candidate = generateJoinCode();
        const existing = await db.collection(ROOMS)
            .where("joinCode", "==", candidate)
            .where("status", "in", ["LOBBY", "IN_PROGRESS"])
            .limit(1)
            .get();
        if (existing.empty) { joinCode = candidate; break; }
    }
    if (!joinCode) throw new functions.https.HttpsError("internal", "Failed to allocate room code.");

    const roomRef = db.collection(ROOMS).doc();
    const memberRef = roomRef.collection("members").doc(userId);
    const now = Date.now();
    const avatarUrl = (await db.collection("users").doc(userId).get()).data()?.avatarUrl || "";
    const safeName = typeof displayName === "string" ? displayName.slice(0, 64) : "";
    await db.runTransaction(async tx => {
        tx.set(roomRef, {
            roomId: roomRef.id,
            testId,
            testTitle: testSnap.data().title || "",
            ownerId: userId,
            joinCode,
            status: "LOBBY",
            questionIds,
            currentQuestionIndex: -1,
            sharedAnswers: {},
            score: 0,
            memberIds: [userId],
            createdAt: now,
            startedAt: 0,
            endedAt: 0
        });
        tx.set(memberRef, {
            userId,
            displayName: safeName,
            avatarUrl,
            role: "OWNER",
            joinedAt: now,
            lastSeenAt: now,
            left: false
        });
        await writeActivity(tx, roomRef, userId, safeName, "created the team room");
    });
    return { roomId: roomRef.id, joinCode };
}

async function joinTeamQuizRoom(userId, data) {
    await enforceRateLimit({ action: "joinTeamQuizRoom", userId, windowMs: 60000, maxPerWindow: 20 });
    const { joinCode, displayName } = data || {};
    if (!joinCode || typeof joinCode !== "string") {
        throw new functions.https.HttpsError("invalid-argument", "Missing joinCode.");
    }
    const snap = await db.collection(ROOMS)
        .where("joinCode", "==", joinCode.toUpperCase().trim())
        .where("status", "==", "LOBBY")
        .limit(1)
        .get();
    if (snap.empty) throw new functions.https.HttpsError("not-found", "No open team room with that code.");
    const roomRef = snap.docs[0].ref;
    const memberRef = roomRef.collection("members").doc(userId);
    const now = Date.now();
    const avatarUrl = (await db.collection("users").doc(userId).get()).data()?.avatarUrl || "";
    const safeName = typeof displayName === "string" ? displayName.slice(0, 64) : "";
    await db.runTransaction(async tx => {
        // The lobby may have started or been deleted since the code query.
        const [room, member] = await Promise.all([tx.get(roomRef), tx.get(memberRef)]);
        if (!room.exists || room.data().status !== "LOBBY" ||
            room.data().joinCode !== joinCode.toUpperCase().trim()) {
            throw new functions.https.HttpsError("failed-precondition", "Room is no longer open.");
        }
        const alreadyActive = member.exists && member.data().left === false;
        if (member.exists) {
            tx.update(memberRef, { left: false, lastSeenAt: now, avatarUrl, displayName: safeName });
        } else {
            tx.set(memberRef, {
                userId,
                displayName: safeName,
                avatarUrl,
                role: "MEMBER",
                joinedAt: now,
                lastSeenAt: now,
                left: false
            });
        }
        // Rejoining must restore the index used for room visibility.
        tx.update(roomRef, { memberIds: admin.firestore.FieldValue.arrayUnion(userId) });
        if (!alreadyActive) await writeActivity(tx, roomRef, userId, safeName, "joined the room");
    });
    return { roomId: roomRef.id };
}

async function leaveTeamQuizRoom(userId, data) {
    await enforceRateLimit({ action: "leaveTeamQuizRoom", userId, windowMs: 60000, maxPerWindow: 20 });
    const { roomId } = data || {};
    if (!roomId || typeof roomId !== "string") throw new functions.https.HttpsError("invalid-argument", "Missing roomId.");
    const roomRef = db.collection(ROOMS).doc(roomId);
    const memberRef = roomRef.collection("members").doc(userId);
    await db.runTransaction(async tx => {
        const member = await tx.get(memberRef);
        if (!member.exists || member.data().left === true) return;
        tx.update(memberRef, { left: true, lastSeenAt: Date.now() });
        tx.update(roomRef, { memberIds: admin.firestore.FieldValue.arrayRemove(userId) });
        await writeActivity(tx, roomRef, userId, member.data().displayName, "left the room");
    });
    return { ok: true };
}

async function removeTeamQuizMember(ownerId, data) {
    await enforceRateLimit({ action: "removeTeamQuizMember", userId: ownerId, windowMs: 60000, maxPerWindow: 30 });
    const { roomId, memberId } = data || {};
    if (!roomId || !memberId || typeof roomId !== "string" || typeof memberId !== "string") {
        throw new functions.https.HttpsError("invalid-argument", "Missing roomId or memberId.");
    }
    const roomRef = db.collection(ROOMS).doc(roomId);
    const memberRef = roomRef.collection("members").doc(memberId);
    await db.runTransaction(async tx => {
        const room = await tx.get(roomRef);
        if (!room.exists) throw new functions.https.HttpsError("not-found", "Room not found.");
        if (room.data().ownerId !== ownerId) throw new functions.https.HttpsError("permission-denied", "Only owner can remove members.");
        if (memberId === ownerId) throw new functions.https.HttpsError("failed-precondition", "Owner cannot remove themselves.");
        const member = await tx.get(memberRef);
        if (!member.exists) return;
        tx.update(memberRef, { left: true, lastSeenAt: Date.now() });
        tx.update(roomRef, { memberIds: admin.firestore.FieldValue.arrayRemove(memberId) });
        await writeActivity(tx, roomRef, ownerId, "Owner", `removed ${member.data().displayName || memberId}`);
    });
    return { ok: true };
}

async function startTeamQuizRoom(userId, data) {
    await enforceRateLimit({ action: "startTeamQuizRoom", userId, windowMs: 60000, maxPerWindow: 10 });
    const { roomId } = data || {};
    if (!roomId || typeof roomId !== "string") throw new functions.https.HttpsError("invalid-argument", "Missing roomId.");
    const roomRef = db.collection(ROOMS).doc(roomId);
    await db.runTransaction(async tx => {
        const roomSnap = await tx.get(roomRef);
        if (!roomSnap.exists) throw new functions.https.HttpsError("not-found", "Room not found.");
        const room = roomSnap.data();
        if (room.ownerId !== userId) throw new functions.https.HttpsError("permission-denied", "Only owner can start.");
        if (room.status !== "LOBBY") throw new functions.https.HttpsError("failed-precondition", "Room already started.");
        tx.update(roomRef, { status: "IN_PROGRESS", currentQuestionIndex: 0, startedAt: Date.now() });
        await writeActivity(tx, roomRef, userId, "Owner", "started the quiz");
    });
    return { ok: true };
}

async function submitTeamQuizAnswer(userId, data) {
    await enforceRateLimit({ action: "submitTeamQuizAnswer", userId, windowMs: 60000, maxPerWindow: 60 });
    const { roomId, questionIndex, selectedAnswer } = data || {};
    if (!roomId || typeof roomId !== "string" || typeof questionIndex !== "number") {
        throw new functions.https.HttpsError("invalid-argument", "Missing roomId or questionIndex.");
    }
    const roomRef = db.collection(ROOMS).doc(roomId);
    const memberRef = roomRef.collection("members").doc(userId);
    await db.runTransaction(async tx => {
        const [roomSnap, memberSnap] = await Promise.all([tx.get(roomRef), tx.get(memberRef)]);
        if (!roomSnap.exists) throw new functions.https.HttpsError("not-found", "Room not found.");
        if (!memberSnap.exists || memberSnap.data().left === true) throw new functions.https.HttpsError("permission-denied", "Not an active member.");
        const room = roomSnap.data();
        if (room.status !== "IN_PROGRESS") throw new functions.https.HttpsError("failed-precondition", "Room is not in progress.");
        if (room.currentQuestionIndex !== questionIndex) throw new functions.https.HttpsError("failed-precondition", "Stale question.");

        const qId = room.questionIds[questionIndex];
        const [pubSnap, privSnap] = await Promise.all([
            tx.get(db.collection("questions").doc(qId)),
            tx.get(db.collection("questionsPrivate").doc(qId))
        ]);
        const marks = pubSnap.exists ? Number(pubSnap.data().marks) || 0 : 0;
        const correct = privSnap.exists ? privSnap.data().correctAnswer || "" : "";
        const award = selectedAnswer && selectedAnswer === correct ? marks : 0;
        const nextIndex = questionIndex + 1;
        const ended = nextIndex >= room.questionIds.length;
        tx.update(roomRef, {
            [`sharedAnswers.${qId}`]: selectedAnswer || "",
            score: (room.score || 0) + award,
            currentQuestionIndex: ended ? questionIndex : nextIndex,
            status: ended ? "ENDED" : "IN_PROGRESS",
            endedAt: ended ? Date.now() : (room.endedAt || 0)
        });
        tx.update(memberRef, { lastSeenAt: Date.now() });
        await writeActivity(tx, roomRef, userId, memberSnap.data().displayName, `answered question ${questionIndex + 1}`);
    });
    return { ok: true };
}

module.exports = {
    createTeamQuizRoom,
    joinTeamQuizRoom,
    leaveTeamQuizRoom,
    removeTeamQuizMember,
    startTeamQuizRoom,
    submitTeamQuizAnswer
};
