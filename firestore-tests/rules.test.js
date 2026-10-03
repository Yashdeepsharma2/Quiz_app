/**
 * Firestore security rules tests against the local emulator.
 *
 * Run via: cd firestore-tests && npm install && npm test
 *
 * Each test creates a fresh authenticated context and asserts that a write
 * either succeeds (assertSucceeds) or is rejected (assertFails) by rules.
 * `withSecurityRulesDisabled` is used to seed reference data without going
 * through rules — that's the standard pattern for test fixtures.
 */
const assert = require("assert");
const fs = require("fs");
const path = require("path");
const {
    initializeTestEnvironment,
    assertSucceeds,
    assertFails
} = require("@firebase/rules-unit-testing");
const {
    collection,
    doc,
    setDoc,
    updateDoc,
    deleteDoc,
    getDoc,
    getDocs,
    query,
    where,
    orderBy,
    serverTimestamp,
    arrayUnion,
    arrayRemove
} = require("firebase/firestore");

const PROJECT_ID = "demo-quizx";
const RULES_PATH = path.resolve(__dirname, "..", "firestore.rules");

let env;

before(async function () {
    this.timeout(30000);
    env = await initializeTestEnvironment({
        projectId: PROJECT_ID,
        firestore: {
            rules: fs.readFileSync(RULES_PATH, "utf8"),
            host: "127.0.0.1",
            port: 8080
        }
    });
});

after(async () => {
    if (env) await env.cleanup();
});

beforeEach(async () => {
    await env.clearFirestore();
});

// Convenience: build a Firestore client authed as a user with a given role.
async function dbAs(uid, role = "STUDENT") {
    if (uid === null) {
        return env.unauthenticatedContext().firestore();
    }
    // Seed the user doc so getUserRole() in rules resolves correctly.
    await env.withSecurityRulesDisabled(async (ctx) => {
        await setDoc(doc(ctx.firestore(), `users/${uid}`), { userId: uid, role });
    });
    return env.authenticatedContext(uid).firestore();
}

describe("users collection", () => {
    it("user can read own doc", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertSucceeds(getDoc(doc(db, "users/alice")));
    });

    it("user cannot read someone else's doc", async () => {
        const db = await dbAs("alice", "STUDENT");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "users/bob"), { userId: "bob", role: "STUDENT" });
        });
        await assertFails(getDoc(doc(db, "users/bob")));
    });

    it("user cannot self-promote to OWNER", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertFails(updateDoc(doc(db, "users/alice"), { role: "OWNER" }));
    });
});

describe("questionsPrivate collection (answer key)", () => {
    it("authenticated student cannot read questionsPrivate", async () => {
        const db = await dbAs("alice", "STUDENT");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "questionsPrivate/q1"), {
                questionId: "q1", testId: "t1", correctAnswer: "B", explanation: "..."
            });
        });
        await assertFails(getDoc(doc(db, "questionsPrivate/q1")));
    });

    it("creator who owns the test can write questionsPrivate", async () => {
        const db = await dbAs("creator1", "CREATOR");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "tests/t1"), { testId: "t1", createdBy: "creator1" });
        });
        await assertSucceeds(setDoc(doc(db, "questionsPrivate/q1"), {
            questionId: "q1", testId: "t1", correctAnswer: "C", explanation: ""
        }));
    });

    it("creator who does NOT own the test cannot write questionsPrivate", async () => {
        const db = await dbAs("creator2", "CREATOR");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "tests/t1"), { testId: "t1", createdBy: "creator1" });
        });
        await assertFails(setDoc(doc(db, "questionsPrivate/q1"), {
            questionId: "q1", testId: "t1", correctAnswer: "A", explanation: ""
        }));
    });
});

describe("results collection", () => {
    it("client cannot create results (server-only)", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertFails(setDoc(doc(db, "results/r1"), {
            resultId: "r1", userId: "alice", testId: "t1", score: 100
        }));
    });

    it("client cannot tamper with existing result", async () => {
        const db = await dbAs("alice", "STUDENT");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "results/r1"), {
                resultId: "r1", userId: "alice", testId: "t1", score: 50
            });
        });
        await assertFails(updateDoc(doc(db, "results/r1"), { score: 100 }));
    });

    it("any authenticated user can read results (leaderboards)", async () => {
        const db = await dbAs("alice", "STUDENT");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "results/r1"), {
                resultId: "r1", userId: "bob", testId: "t1", score: 80
            });
        });
        await assertSucceeds(getDoc(doc(db, "results/r1")));
    });
});

describe("report management collections", () => {
    async function seedQuestionTestReferences() {
        await env.withSecurityRulesDisabled(async (ctx) => {
            const db = ctx.firestore();
            await setDoc(doc(db, "tests/t1"), { testId: "t1", createdBy: "creator" });
            await setDoc(doc(db, "questions/q1"), { questionId: "q1", testId: "t1" });
        });
    }

    it("student can file and track their report; only its test owner can moderate it", async () => {
        const studentDb = await dbAs("student", "STUDENT");
        await dbAs("creator", "CREATOR");
        await seedQuestionTestReferences();

        const reportRef = doc(collection(studentDb, "reportedQuestions"));
        await assertSucceeds(setDoc(reportRef, {
            reportId: reportRef.id,
            questionId: "q1",
            testId: "t1",
            testOwnerId: "creator",
            reporterId: "student",
            reason: "The marked answer seems incorrect.",
            status: "PENDING",
            timestamp: serverTimestamp()
        }));
        await assertSucceeds(getDoc(reportRef));
        await assertFails(updateDoc(reportRef, { status: "RESOLVED" }));

        const creatorDb = env.authenticatedContext("creator").firestore();
        await assertSucceeds(getDoc(reportRef));
        const queue = await assertSucceeds(getDocs(query(
            collection(creatorDb, "reportedQuestions"),
            where("status", "in", ["PENDING", "RE_EVALUATING"]),
            where("testOwnerId", "==", "creator"),
            orderBy("timestamp", "desc")
        )));
        assert.equal(queue.size, 1);

        const otherDb = await dbAs("other", "STUDENT");
        await assertFails(getDoc(reportRef));
        await assertFails(getDocs(query(collection(otherDb, "reportedQuestions"), where("status", "==", "PENDING"))));
    });

    it("rejects forged question report ownership and backdated report timestamps", async () => {
        const studentDb = await dbAs("student", "STUDENT");
        await dbAs("creator", "CREATOR");
        await seedQuestionTestReferences();

        await assertFails(setDoc(doc(studentDb, "reportedQuestions/forged"), {
            reportId: "forged", questionId: "q1", testId: "t1", testOwnerId: "attacker",
            reporterId: "student", reason: "Wrong owner", status: "PENDING", timestamp: serverTimestamp()
        }));
        await assertFails(setDoc(doc(studentDb, "reportedQuestions/backdated"), {
            reportId: "backdated", questionId: "q1", testId: "t1", testOwnerId: "creator",
            reporterId: "student", reason: "Old report", status: "PENDING", timestamp: 1
        }));
    });

    it("comment reports are visible to their reporter and test owner, but not directly editable", async () => {
        const studentDb = await dbAs("student", "STUDENT");
        await dbAs("creator", "CREATOR");
        await seedQuestionTestReferences();
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "discussion_comments/comment1"), {
                commentId: "comment1", questionId: "q1", userId: "author", userName: "Author",
                text: "Please review this comment", replyToCommentId: null,
                likesCount: 0, votedUserIds: [], timestamp: Date.now()
            });
        });

        const reportRef = doc(collection(studentDb, "reportedComments"));
        await assertSucceeds(setDoc(reportRef, {
            reportId: reportRef.id, commentId: "comment1", questionId: "q1",
            testId: "t1", testOwnerId: "creator", reporterId: "student",
            reason: "Spam", status: "PENDING", timestamp: serverTimestamp()
        }));
        await assertSucceeds(getDoc(reportRef));
        await assertFails(updateDoc(reportRef, { status: "RESOLVED" }));

        const creatorDb = env.authenticatedContext("creator").firestore();
        await assertSucceeds(getDoc(reportRef));
        const queue = await assertSucceeds(getDocs(query(
            collection(creatorDb, "reportedComments"),
            where("status", "==", "PENDING"),
            where("testOwnerId", "==", "creator"),
            orderBy("timestamp", "desc")
        )));
        assert.equal(queue.size, 1);
    });

    it("report conversation reads are limited to its reporter and test owner; clients cannot write replies", async () => {
        await dbAs("student", "STUDENT");
        const creatorDb = await dbAs("creator", "CREATOR");
        const intruderDb = await dbAs("intruder", "STUDENT");
        await seedQuestionTestReferences();
        await env.withSecurityRulesDisabled(async (ctx) => {
            const db = ctx.firestore();
            await setDoc(doc(db, "reportedQuestions/r1"), {
                reportId: "r1", questionId: "q1", testId: "t1", testOwnerId: "creator",
                reporterId: "student", reason: "Wrong answer", status: "PENDING", timestamp: Date.now()
            });
            await setDoc(doc(db, "reportedQuestions/r1/replies/reply1"), {
                replyId: "reply1", senderId: "creator", message: "We are checking this."
            });
        });

        const studentDb = env.authenticatedContext("student").firestore();
        const replyRef = doc(studentDb, "reportedQuestions/r1/replies/reply1");
        await assertSucceeds(getDoc(replyRef));
        await assertSucceeds(getDoc(doc(creatorDb, "reportedQuestions/r1/replies/reply1")));
        await assertFails(getDoc(doc(intruderDb, "reportedQuestions/r1/replies/reply1")));
        await assertFails(setDoc(doc(studentDb, "reportedQuestions/r1/replies/new"), {
            replyId: "new", senderId: "student", message: "Hello"
        }));
    });

    it("discussion authors can post, users can only toggle their own like, and creators can remove comments", async () => {
        const studentDb = await dbAs("student", "STUDENT");
        const creatorDb = await dbAs("creator", "CREATOR");
        await seedQuestionTestReferences();
        const commentRef = doc(studentDb, "discussion_comments/comment2");
        await assertSucceeds(setDoc(commentRef, {
            commentId: "comment2", questionId: "q1", userId: "student", userName: "Student",
            text: "A useful explanation", replyToCommentId: null,
            likesCount: 0, votedUserIds: [], timestamp: Date.now()
        }));
        await assertSucceeds(updateDoc(commentRef, {
            likesCount: 1, votedUserIds: arrayUnion("student")
        }));
        await assertSucceeds(updateDoc(commentRef, {
            likesCount: 0, votedUserIds: arrayRemove("student")
        }));
        await assertFails(updateDoc(commentRef, { text: "Edited content" }));
        await assertSucceeds(deleteDoc(doc(creatorDb, "discussion_comments/comment2")));
    });
});

describe("payout request moderation", () => {
    it("accepts a valid creator request but keeps decisions server-only", async () => {
        const creatorDb = await dbAs("creator", "CREATOR");
        const ownerDb = await dbAs("owner", "OWNER");
        const requestRef = doc(creatorDb, "payoutRequests/payout-1");
        await assertSucceeds(setDoc(requestRef, {
            requestId: "payout-1",
            creatorId: "creator",
            amount: 125.5,
            status: "PENDING",
            createdAt: serverTimestamp()
        }));
        await assertFails(updateDoc(doc(ownerDb, "payoutRequests/payout-1"), { status: "APPROVED" }));
        await assertFails(setDoc(doc(creatorDb, "payoutRequests/invalid"), {
            requestId: "invalid",
            creatorId: "creator",
            amount: -1,
            status: "PENDING",
            createdAt: serverTimestamp()
        }));
    });
});

describe("settlement audit records", () => {
    it("are owner-readable and server-write-only", async () => {
        const ownerDb = await dbAs("owner", "OWNER");
        const studentDb = await dbAs("student", "STUDENT");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "settlementAudits/payout-1_approved"), {
                auditId: "payout-1_approved",
                requestId: "payout-1",
                creatorId: "creator",
                decision: "APPROVED",
                amount: 125.5,
                settlementStatus: "SETTLED"
            });
        });

        const auditRef = doc(ownerDb, "settlementAudits/payout-1_approved");
        await assertSucceeds(getDoc(auditRef));
        await assertFails(getDoc(doc(studentDb, "settlementAudits/payout-1_approved")));
        await assertFails(setDoc(doc(ownerDb, "settlementAudits/forged"), {
            auditId: "forged", decision: "APPROVED", amount: 999999
        }));
    });
});

describe("enrollments collection", () => {
    it("client cannot self-enroll into a paid batch", async () => {
        const db = await dbAs("alice", "STUDENT");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "batches/b1"), {
                batchId: "b1", price: 999, isPaid: true, createdBy: "creator1"
            });
        });
        await assertFails(setDoc(doc(db, "enrollments/e1"), {
            enrollmentId: "e1", userId: "alice", batchId: "b1", createdAt: Date.now()
        }));
    });

    it("client cannot self-enroll into a free batch directly either (server-only writes)", async () => {
        const db = await dbAs("alice", "STUDENT");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "batches/b1"), {
                batchId: "b1", price: 0, isPaid: false, createdBy: "creator1"
            });
        });
        // Even free batches go through enrollFreeBatch Cloud Function now.
        await assertFails(setDoc(doc(db, "enrollments/e1"), {
            enrollmentId: "e1", userId: "alice", batchId: "b1", createdAt: Date.now()
        }));
    });
});

describe("coupons collection", () => {
    it("any authenticated user can read coupons (apply flow)", async () => {
        const db = await dbAs("alice", "STUDENT");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "coupons/CODE10"), {
                code: "CODE10", isActive: true, discountValue: 10
            });
        });
        await assertSucceeds(getDoc(doc(db, "coupons/CODE10")));
    });

    it("non-owner cannot create coupons", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertFails(setDoc(doc(db, "coupons/CODE10"), {
            code: "CODE10", isActive: true, discountValue: 10
        }));
    });

    it("owner can create coupons", async () => {
        const db = await dbAs("admin", "OWNER");
        await assertSucceeds(setDoc(doc(db, "coupons/CODE10"), {
            code: "CODE10", isActive: true, discountValue: 10
        }));
    });
});

describe("payments collection", () => {
    it("client cannot create payment records (server-only)", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertFails(setDoc(doc(db, "payments/p1"), {
            paymentId: "p1", userId: "alice", amount: 100, status: "SUCCESS"
        }));
    });

    it("user can read own payments", async () => {
        const db = await dbAs("alice", "STUDENT");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "payments/p1"), {
                paymentId: "p1", userId: "alice", amount: 100, status: "SUCCESS"
            });
        });
        await assertSucceeds(getDoc(doc(db, "payments/p1")));
    });

    it("user cannot read someone else's payments", async () => {
        const db = await dbAs("alice", "STUDENT");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "payments/p1"), {
                paymentId: "p1", userId: "bob", amount: 100, status: "SUCCESS"
            });
        });
        await assertFails(getDoc(doc(db, "payments/p1")));
    });
});

describe("bookmarks collection", () => {
    // Note: rules now require `createdAt == request.time`, which is what
    // FieldValue.serverTimestamp() produces. The rules-test framework
    // exposes serverTimestamp() via the Firestore SDK we already imported.
    const { serverTimestamp } = require("firebase/firestore");

    it("user can create own bookmark with correct id and serverTimestamp", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertSucceeds(setDoc(doc(db, "bookmarks/alice_q1"), {
            bookmarkId: "alice_q1",
            userId: "alice",
            bookmarkType: "QUESTION",
            itemId: "q1",
            questionId: "q1",
            questionText: "Q",
            createdAt: serverTimestamp()
        }));
    });

    it("user cannot create bookmark with a client-set timestamp (backdating defence)", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertFails(setDoc(doc(db, "bookmarks/alice_q1"), {
            bookmarkId: "alice_q1",
            userId: "alice",
            bookmarkType: "QUESTION",
            itemId: "q1",
            questionId: "q1",
            createdAt: 0 // client-side number; rules expect request.time
        }));
    });

    it("user cannot create bookmark with wrong doc id", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertFails(setDoc(doc(db, "bookmarks/alice_q1"), {
            bookmarkId: "alice_q1",
            userId: "alice",
            bookmarkType: "QUESTION",
            itemId: "q2",
            questionId: "q2", // mismatched
            createdAt: serverTimestamp()
        }));
    });

    it("user cannot create bookmark for another user", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertFails(setDoc(doc(db, "bookmarks/bob_q1"), {
            bookmarkId: "bob_q1",
            userId: "bob",
            bookmarkType: "QUESTION",
            itemId: "q1",
            questionId: "q1",
            createdAt: serverTimestamp()
        }));
    });

    it("user cannot read other users' bookmarks", async () => {
        const db = await dbAs("alice", "STUDENT");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "bookmarks/bob_q1"), {
                bookmarkId: "bob_q1", userId: "bob", questionId: "q1"
            });
        });
        await assertFails(getDoc(doc(db, "bookmarks/bob_q1")));
    });

    it("user can create own quiz bookmark with separate id namespace", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertSucceeds(setDoc(doc(db, "bookmarks/alice_quiz_t1"), {
            bookmarkId: "alice_quiz_t1",
            userId: "alice",
            bookmarkType: "QUIZ",
            itemId: "t1",
            testId: "t1",
            title: "Test 1",
            createdAt: serverTimestamp()
        }));
    });

    it("user can create own batch bookmark with separate id namespace", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertSucceeds(setDoc(doc(db, "bookmarks/alice_batch_b1"), {
            bookmarkId: "alice_batch_b1",
            userId: "alice",
            bookmarkType: "BATCH",
            itemId: "b1",
            batchId: "b1",
            title: "Batch 1",
            createdAt: serverTimestamp()
        }));
    });

    it("user can toggle revision flag on own saved question", async () => {
        const db = await dbAs("alice", "STUDENT");
        await setDoc(doc(db, "bookmarks/alice_q1"), {
            bookmarkId: "alice_q1",
            userId: "alice",
            bookmarkType: "QUESTION",
            itemId: "q1",
            questionId: "q1",
            inRevisionSet: false,
            createdAt: serverTimestamp()
        });
        await assertSucceeds(updateDoc(doc(db, "bookmarks/alice_q1"), { inRevisionSet: true }));
    });
});

describe("notes collection", () => {
    const { serverTimestamp } = require("firebase/firestore");

    it("user can create own note with serverTimestamp createdAt + updatedAt", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertSucceeds(setDoc(doc(db, "notes/n1"), {
            noteId: "n1", userId: "alice", title: "T", body: "B",
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp()
        }));
    });

    it("user cannot create note with client-set timestamp (backdating defence)", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertFails(setDoc(doc(db, "notes/n1"), {
            noteId: "n1", userId: "alice", title: "T", body: "B",
            createdAt: 0, updatedAt: 0
        }));
    });

    it("user cannot create note as someone else", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertFails(setDoc(doc(db, "notes/n1"), {
            noteId: "n1", userId: "bob", title: "T", body: "B",
            createdAt: serverTimestamp(), updatedAt: serverTimestamp()
        }));
    });

    it("user cannot read other users' notes", async () => {
        const db = await dbAs("alice", "STUDENT");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "notes/n1"), {
                noteId: "n1", userId: "bob", body: "secret"
            });
        });
        await assertFails(getDoc(doc(db, "notes/n1")));
    });

    it("user cannot reassign a note to another user via update", async () => {
        const db = await dbAs("alice", "STUDENT");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "notes/n1"), {
                noteId: "n1", userId: "alice", body: "mine",
                createdAt: new Date(0), updatedAt: new Date(0)
            });
        });
        await assertFails(updateDoc(doc(db, "notes/n1"), { userId: "bob" }));
    });

    it("user cannot mutate createdAt on an update", async () => {
        const db = await dbAs("alice", "STUDENT");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "notes/n1"), {
                noteId: "n1", userId: "alice", body: "mine",
                createdAt: new Date(0), updatedAt: new Date(0)
            });
        });
        await assertFails(updateDoc(doc(db, "notes/n1"), {
            body: "edit",
            createdAt: serverTimestamp(), // attempt to bump
            updatedAt: serverTimestamp()
        }));
    });
});

describe("liveSessions collection", () => {
    async function seedSession(hostUid) {
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "liveSessions/s1"), {
                sessionId: "s1",
                testId: "t1",
                hostId: hostUid,
                joinCode: "ABC123",
                questionIds: ["q1"],
                totalQuestions: 1,
                perQuestionSeconds: 30,
                currentQuestionIndex: -1,
                status: "LOBBY",
                participantCount: 0,
                createdAt: Date.now()
            });
        });
    }

    it("any authenticated user can read the session root doc", async () => {
        const db = await dbAs("alice", "STUDENT");
        await seedSession("creator1");
        await assertSucceeds(getDoc(doc(db, "liveSessions/s1")));
    });

    it("client cannot write to liveSessions directly", async () => {
        const db = await dbAs("creator1", "CREATOR");
        await seedSession("creator1");
        await assertFails(updateDoc(doc(db, "liveSessions/s1"), { status: "ENDED" }));
    });

    it("participant can read own participant row", async () => {
        const db = await dbAs("alice", "STUDENT");
        await seedSession("creator1");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "liveSessions/s1/participants/alice"), {
                userId: "alice", score: 0, joinedAt: Date.now()
            });
        });
        await assertSucceeds(getDoc(doc(db, "liveSessions/s1/participants/alice")));
    });

    it("non-host non-self student cannot read another participant's row", async () => {
        const db = await dbAs("alice", "STUDENT");
        await seedSession("creator1");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "liveSessions/s1/participants/bob"), {
                userId: "bob", score: 0, joinedAt: Date.now()
            });
        });
        await assertFails(getDoc(doc(db, "liveSessions/s1/participants/bob")));
    });

    it("host can read any participant row (leaderboard)", async () => {
        const db = await dbAs("creator1", "CREATOR");
        await seedSession("creator1");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "liveSessions/s1/participants/bob"), {
                userId: "bob", score: 5, joinedAt: Date.now()
            });
        });
        await assertSucceeds(getDoc(doc(db, "liveSessions/s1/participants/bob")));
    });

    it("client cannot write to a participant row directly", async () => {
        const db = await dbAs("alice", "STUDENT");
        await seedSession("creator1");
        await assertFails(setDoc(doc(db, "liveSessions/s1/participants/alice"), {
            userId: "alice", score: 999, joinedAt: Date.now()
        }));
    });
});

describe("battles collection", () => {
    async function seedBattle(p1Uid, p2Uid) {
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "battles/b1"), {
                battleId: "b1",
                testId: "t1",
                player1: { userId: p1Uid, displayName: "p1", score: 0, currentAnswerIndex: 0 },
                player2: { userId: p2Uid, displayName: "p2", score: 0, currentAnswerIndex: 0 },
                questionIds: ["q1", "q2"],
                totalQuestions: 2,
                perQuestionSeconds: 30,
                status: "IN_PROGRESS",
                createdAt: Date.now(),
                outcomeForPlayer1: "PENDING"
            });
        });
    }

    it("participant can read their battle", async () => {
        const db = await dbAs("alice", "STUDENT");
        await seedBattle("alice", "bob");
        await assertSucceeds(getDoc(doc(db, "battles/b1")));
    });

    it("non-participant cannot read someone else's battle", async () => {
        const db = await dbAs("eve", "STUDENT");
        await seedBattle("alice", "bob");
        await assertFails(getDoc(doc(db, "battles/b1")));
    });

    it("client cannot write to battles directly", async () => {
        const db = await dbAs("alice", "STUDENT");
        await seedBattle("alice", "bob");
        await assertFails(updateDoc(doc(db, "battles/b1"), {
            "player1.score": 999
        }));
    });
});

describe("battleQueue collection", () => {
    it("user can read own queue entry", async () => {
        const db = await dbAs("alice", "STUDENT");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "battleQueue/alice"), {
                userId: "alice", testId: "t1", joinedAt: Date.now()
            });
        });
        await assertSucceeds(getDoc(doc(db, "battleQueue/alice")));
    });

    it("user cannot read others' queue entries (no scraping)", async () => {
        const db = await dbAs("alice", "STUDENT");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "battleQueue/bob"), {
                userId: "bob", testId: "t1", joinedAt: Date.now()
            });
        });
        await assertFails(getDoc(doc(db, "battleQueue/bob")));
    });

    it("client cannot write to battleQueue directly (server-only)", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertFails(setDoc(doc(db, "battleQueue/alice"), {
            userId: "alice", testId: "t1", joinedAt: Date.now()
        }));
    });
});

describe("testAttempts collection", () => {
    it("user can create attempt with startedAt close to now", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertSucceeds(setDoc(doc(db, "testAttempts/a1"), {
            attemptId: "a1",
            userId: "alice",
            testId: "t1",
            status: "IN_PROGRESS",
            startedAt: Date.now(),
            answers: {}
        }));
    });

    it("user CANNOT backdate startedAt to inflate elapsed time", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertFails(setDoc(doc(db, "testAttempts/a1"), {
            attemptId: "a1",
            userId: "alice",
            testId: "t1",
            status: "IN_PROGRESS",
            startedAt: Date.now() - 60_000, // 60s in the past, > 30s allowance
            answers: {}
        }));
    });

    it("user CANNOT future-date startedAt", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertFails(setDoc(doc(db, "testAttempts/a1"), {
            attemptId: "a1",
            userId: "alice",
            testId: "t1",
            status: "IN_PROGRESS",
            startedAt: Date.now() + 60_000,
            answers: {}
        }));
    });

    it("user CANNOT create attempt with status SUBMITTED (must go through Cloud Function)", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertFails(setDoc(doc(db, "testAttempts/a1"), {
            attemptId: "a1",
            userId: "alice",
            testId: "t1",
            status: "SUBMITTED",
            startedAt: Date.now(),
            answers: {}
        }));
    });

    it("user CANNOT create attempt as another user", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertFails(setDoc(doc(db, "testAttempts/a1"), {
            attemptId: "a1",
            userId: "bob",
            testId: "t1",
            status: "IN_PROGRESS",
            startedAt: Date.now(),
            answers: {}
        }));
    });

    it("user CANNOT mutate startedAt or status on update (server-only)", async () => {
        const db = await dbAs("alice", "STUDENT");
        const seedTime = Date.now();
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "testAttempts/a1"), {
                attemptId: "a1",
                userId: "alice",
                testId: "t1",
                status: "IN_PROGRESS",
                startedAt: seedTime,
                answers: {}
            });
        });
        await assertFails(updateDoc(doc(db, "testAttempts/a1"), {
            startedAt: seedTime - 60_000
        }));
        await assertFails(updateDoc(doc(db, "testAttempts/a1"), {
            status: "SUBMITTED"
        }));
    });

    it("user CAN update answers map while attempt is IN_PROGRESS", async () => {
        const db = await dbAs("alice", "STUDENT");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "testAttempts/a1"), {
                attemptId: "a1",
                userId: "alice",
                testId: "t1",
                status: "IN_PROGRESS",
                startedAt: Date.now(),
                answers: {}
            });
        });
        await assertSucceeds(updateDoc(doc(db, "testAttempts/a1"), {
            "answers.q1": "B"
        }));
    });
});

describe("creatorRequests collection", () => {
    const { serverTimestamp } = require("firebase/firestore");

    it("user can submit own pending creator request with serverTimestamp", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertSucceeds(setDoc(doc(db, "creatorRequests/cr1"), {
            requestId: "cr1", userId: "alice", status: "PENDING",
            createdAt: serverTimestamp()
        }));
    });

    it("user cannot submit a creator request with client-set timestamp", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertFails(setDoc(doc(db, "creatorRequests/cr1"), {
            requestId: "cr1", userId: "alice", status: "PENDING",
            createdAt: 0
        }));
    });

    it("user cannot submit a creator request as someone else", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertFails(setDoc(doc(db, "creatorRequests/cr1"), {
            requestId: "cr1", userId: "bob", status: "PENDING",
            createdAt: serverTimestamp()
        }));
    });

    it("user cannot self-approve their own creator request", async () => {
        const db = await dbAs("alice", "STUDENT");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "creatorRequests/cr1"), {
                requestId: "cr1", userId: "alice", status: "PENDING", createdAt: new Date(0)
            });
        });
        await assertFails(updateDoc(doc(db, "creatorRequests/cr1"), { status: "APPROVED" }));
    });

    it("owner can approve creator requests", async () => {
        const db = await dbAs("admin", "OWNER");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "creatorRequests/cr1"), {
                requestId: "cr1", userId: "alice", status: "PENDING", createdAt: new Date(0)
            });
        });
        await assertSucceeds(updateDoc(doc(db, "creatorRequests/cr1"), { status: "APPROVED" }));
    });
});
