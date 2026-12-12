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
    deleteField,
    getDoc,
    getDocs,
    query,
    where,
    orderBy,
    serverTimestamp,
    arrayUnion,
    arrayRemove,
    writeBatch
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
        await setDoc(doc(ctx.firestore(), `users/${uid}`), { userId: uid, role, isBlocked: false });
    });
    return env.authenticatedContext(uid).firestore();
}

describe("users collection", () => {
    it("requires auth, denies listing and cross-profile reads even for privileged roles", async () => {
        await dbAs("creator", "CREATOR");
        await assertFails(getDoc(doc(await dbAs(null), "users/creator")));
        for (const role of ["STUDENT", "OWNER"]) {
            const db = await dbAs("alice", role);
            await assertFails(getDoc(doc(db, "users/creator")));
            await assertFails(getDocs(collection(db, "users")));
        }
    });

    it("no client bootstrap, privileged field mutations, deletes or field removal", async () => {
        const fresh = env.authenticatedContext("fresh").firestore();
        await assertFails(setDoc(doc(fresh, "users/fresh"), { role: "STUDENT", isBlocked: false }));
        await assertFails(setDoc(doc(fresh, "users/fresh"), { displayName: "new" }));
        const db = await dbAs("alice");
        const ref = doc(db, "users/alice");
        for (const field of ["role", "isBlocked", "accountStatus", "admin", "claims", "email", "emailVerified",
            "verified", "activeSessions", "permissions", "userId", "phone", "createdAt"]) {
            await assertFails(updateDoc(ref, { [field]: "changed", displayName: "test" }));
        }
        await assertFails(setDoc(ref, { displayName: "only" }));
        await assertFails(deleteDoc(ref));
        await assertSucceeds(updateDoc(ref, { displayName: "test" }));
    });

    it("validates changed profile names without blocking unrelated updates to legacy profiles", async () => {
        const db = await dbAs("alice");
        const ref = doc(db, "users/alice");
        await assertSucceeds(updateDoc(ref, { displayName: "नाम Alice", searchName: "नाम alice" }));
        for (const value of ["", "   ", "x".repeat(33), 123, null]) {
            await assertFails(updateDoc(ref, { displayName: value }));
        }
        for (const value of ["", "   ", "x".repeat(129), 123, null]) {
            await assertFails(updateDoc(ref, { searchName: value }));
        }
        await env.withSecurityRulesDisabled(async ctx => {
            await updateDoc(doc(ctx.firestore(), "users/alice"), { displayName: "legacy name " + "x".repeat(40) });
        });
        await assertSucceeds(updateDoc(ref, { fcmTokens: arrayUnion("synthetic-token") }));
        await assertSucceeds(updateDoc(ref, { displayName: "Alice", searchName: "alice" }));
        await assertFails(updateDoc(ref, { displayName: deleteField() }));
    });

    it("only allows supported favourite categories on the user's own profile", async () => {
        const alice = await dbAs("alice");
        const bob = await dbAs("bob");
        const ref = doc(alice, "users/alice");
        await assertSucceeds(updateDoc(ref, { favouriteCategories: ["SSC", "UPSC"] }));
        await assertSucceeds(updateDoc(ref, { favouriteCategories: [] }));
        for (const value of ["SSC", ["Other"], Array(7).fill("SSC"), null]) {
            await assertFails(updateDoc(ref, { favouriteCategories: value }));
        }
        await assertFails(updateDoc(doc(bob, "users/alice"), { favouriteCategories: ["SSC"] }));
    });

    it("blocked, missing or invalid status cannot read protected data or reactivate", async () => {
        const db = env.authenticatedContext("locked").firestore();
        for (const fields of [{}, { isBlocked: true }, { isBlocked: "false" },
            { isBlocked: false, accountStatus: "BLOCKED" }, { isBlocked: false, accountStatus: "OTHER" }]) {
            await env.withSecurityRulesDisabled(async ctx => {
                await setDoc(doc(ctx.firestore(), "users/locked"), { role: "OWNER", ...fields });
            });
            await assertFails(getDoc(doc(db, "users/locked")));
            await assertFails(getDoc(doc(db, "tests/item")));
            await assertFails(updateDoc(doc(db, "users/locked"), { isBlocked: false, accountStatus: "ACTIVE" }));
        }
    });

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

describe("question parent integrity", () => {
    it("allows author edits and copies with new IDs but not reparenting existing public questions", async () => {
        const author = await dbAs("author", "CREATOR");
        const other = await dbAs("other", "CREATOR");
        await env.withSecurityRulesDisabled(async ctx => {
            const db = ctx.firestore();
            await setDoc(doc(db, "tests/t1"), { createdBy: "author" });
            await setDoc(doc(db, "tests/t2"), { createdBy: "author" });
            await setDoc(doc(db, "tests/other"), { createdBy: "other" });
            await setDoc(doc(db, "questions/q1"), { testId: "t1", questionId: "q1", section: "a" });
        });
        const ref = doc(author, "questions/q1");
        await assertSucceeds(updateDoc(ref, { section: "b" }));
        await assertFails(updateDoc(ref, { testId: "t2" }));
        await assertFails(updateDoc(ref, { testId: "other" }));
        await assertFails(updateDoc(ref, { testId: deleteField() }));
        await assertFails(updateDoc(doc(other, "questions/q1"), { section: "c" }));
        await assertSucceeds(setDoc(doc(author, "questions/copy"), { testId: "t2", questionId: "copy", section: "b" }));
        await assertFails(setDoc(ref, { testId: "t2", questionId: "q1" }));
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

    it("private results are owner-only, leaderboard projections are readable", async () => {
        const db = await dbAs("alice", "STUDENT");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "results/r1"), {
                resultId: "r1", userId: "bob", testId: "t1", score: 80
            });
        });
        await assertFails(getDoc(doc(db, "results/r1")));
        await assertSucceeds(getDoc(doc(await dbAs("bob", "STUDENT"), "results/r1")));
        await assertSucceeds(getDoc(doc(db, "leaderboard/r1")));
        await assertFails(setDoc(doc(db, "leaderboard/r1"), { score: 42 }));
    });
});

describe("creator follows", () => {
    it("requires the current client's deterministic follow id and blocks duplicates under arbitrary IDs", async () => {
        const alice = await dbAs("alice");
        const payload = () => ({ followId: "alice_creator", userId: "alice", creatorId: "creator", createdAt: serverTimestamp() });
        await assertSucceeds(setDoc(doc(alice, "creatorFollows/alice_creator"), payload()));
        await assertFails(setDoc(doc(alice, "creatorFollows/another-id"), payload()));
        await assertFails(setDoc(doc(alice, "creatorFollows/alice_"), { userId: "alice", creatorId: "", createdAt: serverTimestamp() }));
        await assertFails(setDoc(doc(alice, "creatorFollows/alice_alice"), { userId: "alice", creatorId: "alice", createdAt: serverTimestamp() }));
        // Legacy documents remain removable by their owner even if their ID differs.
        await env.withSecurityRulesDisabled(async ctx => {
            await setDoc(doc(ctx.firestore(), "creatorFollows/legacy-id"), { userId: "alice", creatorId: "creator" });
        });
        await assertSucceeds(deleteDoc(doc(alice, "creatorFollows/legacy-id")));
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
        await assertSucceeds(getDoc(doc(creatorDb, "reportedQuestions", reportRef.id)));
        const queue = await assertSucceeds(getDocs(query(
            collection(creatorDb, "reportedQuestions"),
            where("status", "in", ["PENDING", "RE_EVALUATING"]),
            where("testOwnerId", "==", "creator"),
            orderBy("timestamp", "desc")
        )));
        assert.equal(queue.size, 1);

        const otherDb = await dbAs("other", "STUDENT");
        await assertFails(getDoc(doc(otherDb, "reportedQuestions", reportRef.id)));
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

describe("personal study data isolation", () => {
    it("denies other users read, update and delete of notes and bookmarks", async () => {
        const alice = await dbAs("alice");
        const bob = await dbAs("bob");
        await setDoc(doc(alice, "notes/a"), { userId: "alice", body: "synthetic", createdAt: serverTimestamp(), updatedAt: serverTimestamp() });
        await setDoc(doc(alice, "bookmarks/alice_q"), { userId: "alice", bookmarkType: "QUESTION", questionId: "q", createdAt: serverTimestamp(), inRevisionSet: false });
        for (const name of ["notes/a", "bookmarks/alice_q"]) {
            const ref = doc(bob, name);
            await assertFails(getDoc(ref));
            await assertFails(deleteDoc(ref));
            await assertFails(updateDoc(ref, name.startsWith("notes/") ? { body: "changed", updatedAt: serverTimestamp() } : { inRevisionSet: true }));
        }
        await assertSucceeds(getDocs(query(collection(alice, "notes"), where("userId", "==", "alice"))));
        await assertFails(getDocs(query(collection(bob, "notes"), where("userId", "==", "alice"))));
        await assertFails(getDocs(query(collection(bob, "bookmarks"), where("userId", "==", "alice"))));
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

    it("non-member cannot read another participant's row", async () => {
        const db = await dbAs("alice", "STUDENT");
        await seedSession("creator1");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "liveSessions/s1/participants/bob"), {
                userId: "bob", score: 0, joinedAt: Date.now()
            });
        });
        await assertFails(getDoc(doc(db, "liveSessions/s1/participants/bob")));
    });

    it("active participants can query the leaderboard, but outsiders and departed participants cannot", async () => {
        const alice = await dbAs("alice", "STUDENT");
        const outsider = await dbAs("outsider", "STUDENT");
        await seedSession("creator1");
        await env.withSecurityRulesDisabled(async (ctx) => {
            const adminDb = ctx.firestore();
            await setDoc(doc(adminDb, "liveSessions/s1/participants/alice"), { userId: "alice", score: 4, left: false });
            await setDoc(doc(adminDb, "liveSessions/s1/participants/bob"), { userId: "bob", score: 5, left: false });
        });
        const leaderboard = (db) => query(collection(db, "liveSessions/s1/participants"), orderBy("score", "desc"));
        await assertSucceeds(getDocs(leaderboard(alice)));
        await assertFails(getDocs(leaderboard(outsider)));
        await env.withSecurityRulesDisabled(async (ctx) => {
            await updateDoc(doc(ctx.firestore(), "liveSessions/s1/participants/alice"), { left: true });
        });
        await assertFails(getDocs(leaderboard(alice)));
        await assertFails(getDoc(doc(alice, "liveSessions/s1/participants/bob")));
        await assertSucceeds(getDoc(doc(alice, "liveSessions/s1/participants/alice")));
    });

    it("orphan participant rows are not accessible after the session is removed", async () => {
        const alice = await dbAs("alice", "STUDENT");
        const host = await dbAs("creator1", "CREATOR");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "liveSessions/s1/participants/alice"), { userId: "alice", score: 0, left: false });
        });
        await assertFails(getDoc(doc(alice, "liveSessions/s1/participants/alice")));
        await assertFails(getDocs(collection(alice, "liveSessions/s1/participants")));
        await assertFails(getDocs(collection(host, "liveSessions/s1/participants")));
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
        await assertSucceeds(getDocs(query(collection(db, "liveSessions/s1/participants"), orderBy("score", "desc"))));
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

describe('role authority and private records', () => {
    it('denies direct application, staff and audit access even for applicants and Owners', async () => {
        for (const path of ['creatorRequests/r', 'staffPermissions/alice', 'systemLogs/l']) {
            await env.withSecurityRulesDisabled(ctx => setDoc(doc(ctx.firestore(), path),
                { userId: 'alice', status: 'PENDING', privateNotes: 'fixture' }));
            for (const db of [await dbAs(null), await dbAs('alice'), await dbAs('other', 'CREATOR'), await dbAs('admin', 'OWNER')]) {
                await assertFails(getDoc(doc(db, path)));
                await assertFails(getDocs(collection(db, path.split('/')[0])));
                await assertFails(setDoc(doc(db, path + 'new'), { userId: 'alice' }));
                await assertFails(updateDoc(doc(db, path), { status: 'APPROVED' }));
                await assertFails(deleteDoc(doc(db, path)));
            }
        }
    });
    it('ignores claims after demotion and denies blocked Owners and client projections', async () => {
        const db = env.authenticatedContext('u', { role: 'OWNER', admin: true }).firestore();
        const profile = doc(db, 'users/u');
        await dbAs('u', 'OWNER');
        for (const key of ['role','isBlocked','accountStatus','claims','creatorRequestStatus','creatorRequestId','isCreatorApproved','deleted']) {
            await assertFails(updateDoc(profile, { [key]: 'forged' }));
        }
        const batch = doc(db, 'batches/b');
        await assertSucceeds(setDoc(batch, { createdBy: 'u' }));
        await dbAs('u');
        await assertFails(updateDoc(batch, { name: 'no' }));
        await env.withSecurityRulesDisabled(ctx => setDoc(doc(ctx.firestore(), 'users/u'), { role: 'OWNER', isBlocked: true }));
        await assertFails(getDoc(profile));
        await assertFails(getDoc(batch));
        await assertFails(updateDoc(batch, { name: 'no' }));
    });
});

describe("creatorRequests collection", () => {
    const { serverTimestamp } = require("firebase/firestore");

    it("even a valid application requires a callable", async () => {
        const db = await dbAs("alice", "STUDENT");
        await assertFails(setDoc(doc(db, "creatorRequests/cr1"), {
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

    it("owner cannot bypass transactional review", async () => {
        const db = await dbAs("admin", "OWNER");
        await env.withSecurityRulesDisabled(async (ctx) => {
            await setDoc(doc(ctx.firestore(), "creatorRequests/cr1"), {
                requestId: "cr1", userId: "alice", status: "PENDING", createdAt: new Date(0)
            });
        });
        await assertFails(updateDoc(doc(db, "creatorRequests/cr1"), { status: "APPROVED" }));
    });
});

describe("YouTube live access", () => {
    it("keeps stream IDs outside the catalog and checks enrollment unless preview is enabled", async () => {
        const teacher = await dbAs("teacher", "CREATOR");
        const student = await dbAs("student");
        const other = await dbAs("other");
        await env.withSecurityRulesDisabled(async ctx => {
            const db = ctx.firestore();
            await setDoc(doc(db, "chapters/c"), { subjectId: "s" });
            await setDoc(doc(db, "subjects/s"), { batchId: "b" });
            await setDoc(doc(db, "enrollments/student_b"), { userId: "student", batchId: "b" });
        });
        const batch = writeBatch(teacher);
        const content = doc(teacher, "contents/class");
        batch.set(content, { createdBy: "teacher", chapterId: "c", type: "LIVE",
            videoUrl: "youtube:live", isFreePreview: false });
        batch.set(doc(teacher, "youtubeStreams/class"), { videoId: "abc123_XY-z" });
        await assertSucceeds(batch.commit());
        await assertSucceeds(getDoc(doc(student, "youtubeStreams/class")));
        await assertFails(getDoc(doc(other, "youtubeStreams/class")));
        await assertFails(getDocs(collection(student, "youtubeStreams")));
        await assertFails(updateDoc(doc(student, "youtubeStreams/class"), { videoId: "abc123_XY-z" }));
        await assertSucceeds(updateDoc(content, { isFreePreview: true }));
        await assertSucceeds(getDoc(doc(other, "youtubeStreams/class")));
        await assertFails(deleteDoc(content));
        const removal = writeBatch(teacher);
        removal.delete(content);
        removal.delete(doc(teacher, "youtubeStreams/class"));
        await assertSucceeds(removal.commit());
    });
});

describe('Cloudinary private media references', () => {
    it('only the test creator can query solution references in the editor', async () => {
        const author = await dbAs('author', 'CREATOR');
        const other = await dbAs('other', 'CREATOR');
        await setDoc(doc(author, 'tests/mediaTest'), { createdBy: 'author' });
        await setDoc(doc(author, 'questionsPrivate/mediaQ'), {
            testId: 'mediaTest', explanationImage: 'private-reference'
        });
        const solutions = db => query(collection(db, 'questionsPrivate'), where('testId', '==', 'mediaTest'));
        await assertSucceeds(getDocs(solutions(author)));
        await assertFails(getDocs(solutions(other)));
        await assertFails(getDocs(solutions(await dbAs('student'))));
    });

    it('only active room members can list the attachment feed', async () => {
        const member = await dbAs('member');
        const outsider = await dbAs('outsider');
        const feed = db => collection(db, 'teamQuizRooms/r1/activity');
        const membership = 'teamQuizRooms/r1/members/member';
        await env.withSecurityRulesDisabled(async ctx => {
            const db = ctx.firestore();
            await setDoc(doc(db, membership), { left: false });
            await setDoc(doc(feed(db), 'photo'), { attachment: 'private-id', createdAt: 1 });
        });
        // A dangling membership must not authorize access to orphaned activity.
        await assertFails(getDocs(feed(member)));
        await env.withSecurityRulesDisabled(ctx => setDoc(doc(ctx.firestore(), 'teamQuizRooms/r1'), { ownerId: 'member' }));
        await assertSucceeds(getDocs(query(feed(member), orderBy('createdAt', 'desc'))));
        await assertFails(getDocs(feed(outsider)));
        await assertFails(setDoc(doc(feed(member), 'forged'), { attachment: 'fake' }));
        await env.withSecurityRulesDisabled(ctx => updateDoc(doc(ctx.firestore(), membership), { left: true }));
        await assertFails(getDocs(feed(member)));
        await env.withSecurityRulesDisabled(async ctx => {
            const db = ctx.firestore();
            await updateDoc(doc(db, membership), { left: false });
            await deleteDoc(doc(db, 'teamQuizRooms/r1'));
        });
        await assertFails(getDocs(feed(member)));
    });
});

describe('Google Drive PDF links', () => {
    it('permits a single enrolled read but not link listing or changing the destination host', async () => {
        const teacher = await dbAs('teacher', 'CREATOR');
        const student = await dbAs('student');
        const other = await dbAs('other');
        await env.withSecurityRulesDisabled(async ctx => {
            const db = ctx.firestore();
            await setDoc(doc(db, 'chapters/c'), { subjectId: 's' });
            await setDoc(doc(db, 'subjects/s'), { batchId: 'b' });
            await setDoc(doc(db, 'enrollments/student_b'), { userId: 'student', batchId: 'b' });
        });
        const content = doc(teacher, 'contents/notes');
        const link = doc(teacher, 'drivePdfs/notes');
        const batch = writeBatch(teacher);
        batch.set(content, { type: 'PDF', fileUrl: 'drive:pdf', isFreePreview: false, createdBy: 'teacher', chapterId: 'c' });
        batch.set(link, { url: 'https://drive.usercontent.google.com/download?export=download&id=abcdef123456&resourcekey=0-test' });
        await assertSucceeds(batch.commit());
        await assertSucceeds(getDoc(doc(student, 'drivePdfs/notes')));
        await assertFails(getDoc(doc(other, 'drivePdfs/notes')));
        await assertFails(getDocs(collection(student, 'drivePdfs')));
        await assertFails(updateDoc(link, { url: 'https://example.org/notes.pdf' }));
        await assertSucceeds(updateDoc(content, { isFreePreview: true }));
        await assertSucceeds(getDoc(doc(other, 'drivePdfs/notes')));
        await assertFails(deleteDoc(content));
        await assertSucceeds(writeBatch(teacher).delete(link).delete(content).commit());
    });
});
