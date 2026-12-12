const test = require("node:test");
const assert = require("node:assert/strict");
const { createReportManagementHandlers } = require("../handlers/report_management");

class FakeHttpsError extends Error {
    constructor(code, message) {
        super(message);
        this.code = code;
    }
}

class FakeDocumentReference {
    constructor(db, path) {
        this.db = db;
        this.path = path;
        this.id = path.split("/").at(-1);
    }

    collection(name) {
        return new FakeCollectionReference(this.db, `${this.path}/${name}`);
    }

    async get() {
        const value = this.db.documents.get(this.path);
        return {
            id: this.id,
            exists: value !== undefined,
            data: () => value === undefined ? undefined : structuredClone(value)
        };
    }

    async set(value) {
        this.db.documents.set(this.path, structuredClone(value));
    }

    async update(patch) {
        const value = this.db.documents.get(this.path);
        if (!value) throw new Error(`Missing fake document: ${this.path}`);
        this.db.documents.set(this.path, { ...value, ...structuredClone(patch) });
    }

    async delete() {
        this.db.documents.delete(this.path);
    }
}

class FakeCollectionReference {
    constructor(db, path) {
        this.db = db;
        this.path = path;
    }

    doc(id) {
        const value = id || `auto-${++this.db.autoId}`;
        return new FakeDocumentReference(this.db, `${this.path}/${value}`);
    }
}

class FakeDb {
    constructor(seed) {
        this.documents = new Map(Object.entries(seed).map(([path, value]) => [path, structuredClone(value)]));
        this.autoId = 0;
    }

    collection(name) {
        return new FakeCollectionReference(this, name);
    }

    async runTransaction(callback) {
        const writes = [];
        const transaction = {
            get: (ref) => ref.get(),
            update: (ref, value) => writes.push({ kind: "update", ref, value }),
            set: (ref, value) => writes.push({ kind: "set", ref, value }),
            delete: (ref) => writes.push({ kind: "delete", ref })
        };
        const result = await callback(transaction);
        for (const write of writes) {
            if (write.kind === "update") await write.ref.update(write.value);
            else if (write.kind === "delete") await write.ref.delete();
            else await write.ref.set(write.value);
        }
        return result;
    }
}

function makeAdmin() {
    const serverTimestamp = () => "<server timestamp>";
    return {
        firestore: {
            FieldValue: {
                serverTimestamp,
                arrayRemove: (...values) => ({ arrayRemove: values })
            }
        }
    };
}

function makeSeed() {
    return {
        "reportedQuestions/r1": {
            reportId: "r1", questionId: "q1", testId: "t1", testOwnerId: "creator",
            reporterId: "student", reason: "Wrong answer", status: "PENDING"
        },
        "reportedComments/c1": {
            reportId: "c1", commentId: "comment1", questionId: "q1", testId: "t1",
            testOwnerId: "creator", reporterId: "student", reason: "Spam", status: "PENDING"
        },
        "questions/q1": { questionId: "q1", testId: "t1" },
        "discussion_comments/comment1": { commentId: "comment1", questionId: "q1", text: "Spam" },
        "tests/t1": { testId: "t1", createdBy: "creator" },
        "users/creator": { userId: "creator", role: "CREATOR", isBlocked: false, displayName: "Asha Creator" },
        "users/student": { userId: "student", role: "STUDENT", isBlocked: false, displayName: "Ravi Student" },
        "users/intruder": { userId: "intruder", role: "STUDENT", isBlocked: false, displayName: "Intruder" }
    };
}

function makeHandlers(seed = makeSeed()) {
    const db = new FakeDb(seed);
    const pushes = [];
    const handlers = createReportManagementHandlers({
        db,
        admin: makeAdmin(),
        HttpsError: FakeHttpsError,
        enforceRateLimit: async () => {},
        sendPush: async (...args) => pushes.push(args)
    });
    return { db, pushes, ...handlers };
}

test("moderator status changes are atomic with a reporter notification and push", async () => {
    const { db, pushes, updateReportStatus } = makeHandlers();

    const result = await updateReportStatus("creator", {
        reportType: "QUESTION", reportId: "r1", status: "RESOLVED"
    });

    assert.deepEqual(result, { success: true, changed: true });
    assert.equal(db.documents.get("reportedQuestions/r1").status, "RESOLVED");
    assert.equal(db.documents.get("reportedQuestions/r1").updatedBy, "creator");
    const notification = db.documents.get("userNotifications/auto-1");
    assert.equal(notification.userId, "student");
    assert.equal(notification.type, "REPORT_STATUS");
    assert.match(notification.message, /resolved/);
    assert.deepEqual(notification.routing, { route: "my_reports" });
    assert.deepEqual(pushes, [["student", "Report status updated", "Your question report is now resolved."]]);
});

test("status changes reject unrelated users and reporter self-notifications are skipped", async () => {
    const { db, pushes, updateReportStatus } = makeHandlers();

    await assert.rejects(
        updateReportStatus("intruder", { reportType: "QUESTION", reportId: "r1", status: "RESOLVED" }),
        (error) => error instanceof FakeHttpsError && error.code === "permission-denied"
    );
    assert.equal(db.documents.get("reportedQuestions/r1").status, "PENDING");

    db.documents.set("reportedQuestions/r1", {
        ...db.documents.get("reportedQuestions/r1"), reporterId: "creator"
    });
    const result = await updateReportStatus("creator", {
        reportType: "QUESTION", reportId: "r1", status: "RESOLVED"
    });
    assert.equal(result.changed, true);
    assert.equal(db.documents.has("userNotifications/auto-1"), false);
    assert.equal(pushes.length, 0);
});

test("repeating a status is idempotent and does not send duplicate notifications", async () => {
    const { db, pushes, updateReportStatus } = makeHandlers();
    await updateReportStatus("creator", { reportType: "QUESTION", reportId: "r1", status: "RESOLVED" });
    const result = await updateReportStatus("creator", { reportType: "QUESTION", reportId: "r1", status: "RESOLVED" });

    assert.equal(result.changed, false);
    assert.equal([...db.documents.keys()].filter((path) => path.startsWith("userNotifications/")).length, 1);
    assert.equal(pushes.length, 1);
});

test("creator replies create a conversation row and notify the reporter", async () => {
    const { db, pushes, replyToReport } = makeHandlers();
    const result = await replyToReport("creator", {
        reportType: "QUESTION", reportId: "r1", message: "Thanks, I am checking the answer key."
    });

    assert.equal(result.success, true);
    const reply = db.documents.get(`reportedQuestions/r1/replies/${result.replyId}`);
    assert.equal(reply.senderId, "creator");
    assert.equal(reply.senderName, "Asha Creator");
    assert.equal(reply.senderRole, "CREATOR");
    assert.equal(reply.message, "Thanks, I am checking the answer key.");
    const notification = [...db.documents.entries()].find(([path]) => path.startsWith("userNotifications/"))[1];
    assert.equal(notification.userId, "student");
    assert.equal(notification.type, "REPORT_REPLY");
    assert.deepEqual(notification.routing, { route: "my_reports" });
    assert.deepEqual(pushes, [["student", "New reply to your report", "Asha Creator replied to your question report.", "my_reports"]]);
});

test("reporters can reply back and the creator is notified", async () => {
    const { db, pushes, replyToReport } = makeHandlers();
    await replyToReport("student", {
        reportType: "COMMENT", reportId: "c1", message: "Thank you for reviewing this."
    });

    const reply = db.documents.get("reportedComments/c1/replies/auto-1");
    assert.equal(reply.senderRole, "STUDENT");
    assert.equal(reply.senderName, "Ravi Student");
    const notification = [...db.documents.entries()].find(([path]) => path.startsWith("userNotifications/"))[1];
    assert.equal(notification.userId, "creator");
    assert.equal(notification.type, "REPORT_REPLY");
    assert.deepEqual(notification.routing, { route: "review_comment_reports" });
    assert.deepEqual(pushes, [["creator", "New reply to your report", "Ravi Student replied to your comment report.", "review_comment_reports"]]);
});

test("reply permissions and message size are enforced", async () => {
    const { replyToReport } = makeHandlers();
    await assert.rejects(
        replyToReport("intruder", { reportType: "QUESTION", reportId: "r1", message: "Hello" }),
        (error) => error instanceof FakeHttpsError && error.code === "permission-denied"
    );
    await assert.rejects(
        replyToReport("student", { reportType: "QUESTION", reportId: "r1", message: "  " }),
        (error) => error instanceof FakeHttpsError && error.code === "invalid-argument"
    );
    await assert.rejects(
        replyToReport("student", { reportType: "QUESTION", reportId: "r1", message: "x".repeat(2001) }),
        (error) => error instanceof FakeHttpsError && error.code === "invalid-argument"
    );
});

test("comment resolution atomically deletes the offending comment and rejects question-only statuses", async () => {
    const { db, updateReportStatus } = makeHandlers();
    await updateReportStatus("creator", { reportType: "COMMENT", reportId: "c1", status: "RESOLVED" });
    assert.equal(db.documents.get("reportedComments/c1").status, "RESOLVED");
    assert.equal(db.documents.has("discussion_comments/comment1"), false);
    await assert.rejects(
        updateReportStatus("creator", { reportType: "COMMENT", reportId: "c1", status: "RE_EVALUATING" }),
        (error) => error instanceof FakeHttpsError && error.code === "invalid-argument"
    );
});

test("a reporter reply reopens a closed report so the creator queue can continue the conversation", async () => {
    const seed = makeSeed();
    seed["reportedQuestions/r1"].status = "RESOLVED";
    const { db, pushes, replyToReport } = makeHandlers(seed);
    const result = await replyToReport("student", {
        reportType: "QUESTION", reportId: "r1", message: "I have an additional detail."
    });

    assert.equal(result.reopened, true);
    assert.equal(db.documents.get("reportedQuestions/r1").status, "PENDING");
    assert.equal(db.documents.get("reportedQuestions/r1").updatedBy, "student");
    const notification = [...db.documents.entries()].find(([path]) => path.startsWith("userNotifications/"))[1];
    assert.deepEqual(notification.routing, { route: "review_reports" });
    assert.deepEqual(pushes, [["creator", "New reply to your report", "Ravi Student replied to your question report.", "review_reports"]]);
});
