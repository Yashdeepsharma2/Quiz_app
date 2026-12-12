const test = require("node:test");
const assert = require("node:assert/strict");
const { createAdminNotificationHandlers } = require("../handlers/admin_notifications");

class FakeDocumentReference {
    constructor(db, path) {
        this.db = db;
        this.path = path;
        this.id = path.split("/").at(-1);
    }

    async get() {
        const value = this.db.documents.get(this.path);
        return new FakeDocumentSnapshot(this.id, value);
    }
}

class FakeDocumentSnapshot {
    constructor(id, value) {
        this.id = id;
        this.value = value;
        this.exists = value !== undefined;
        this.size = value === undefined ? 0 : 1;
        this.empty = value === undefined;
    }

    data() {
        return this.value === undefined ? undefined : structuredClone(this.value);
    }
}

class FakeQuery {
    constructor(db, collectionName, filters = [], limit = Infinity, startAfterId = null) {
        this.db = db;
        this.collectionName = collectionName;
        this.filters = filters;
        this.limitCount = limit;
        this.startAfterId = startAfterId;
    }

    where(field, operator, value) {
        return new FakeQuery(this.db, this.collectionName, [...this.filters, { field, operator, value }], this.limitCount, this.startAfterId);
    }

    orderBy() {
        return this;
    }

    limit(count) {
        return new FakeQuery(this.db, this.collectionName, this.filters, count, this.startAfterId);
    }

    startAfter(snapshot) {
        return new FakeQuery(this.db, this.collectionName, this.filters, this.limitCount, snapshot.id);
    }

    async get() {
        const prefix = `${this.collectionName}/`;
        let rows = [...this.db.documents.entries()]
            .filter(([path]) => path.startsWith(prefix) && !path.slice(prefix.length).includes("/"))
            .map(([path, value]) => ({ id: path.slice(prefix.length), value: structuredClone(value) }))
            .filter(({ value }) => this.filters.every(({ field, operator, value: expected }) => {
                if (operator === "==") return value[field] === expected;
                return false;
            }))
            .sort((a, b) => a.id.localeCompare(b.id));
        if (this.startAfterId) rows = rows.filter((row) => row.id > this.startAfterId);
        rows = rows.slice(0, this.limitCount);
        const docs = rows.map(({ id, value }) => new FakeDocumentSnapshot(id, value));
        return { docs, empty: docs.length === 0, size: docs.length };
    }
}

class FakeCollectionReference extends FakeQuery {
    constructor(db, collectionName) {
        super(db, collectionName);
        this.db = db;
        this.collectionName = collectionName;
    }

    doc(id) {
        return new FakeDocumentReference(this.db, `${this.collectionName}/${id}`);
    }
}

class FakeDb {
    constructor(seed = {}) {
        this.documents = new Map(Object.entries(seed).map(([path, value]) => [path, structuredClone(value)]));
    }

    collection(name) {
        return new FakeCollectionReference(this, name);
    }

    async runTransaction(callback) {
        const writes = [];
        const transaction = {
            get: (ref) => ref.get(),
            create: (ref, data) => writes.push({ ref, data })
        };
        const result = await callback(transaction);
        for (const { ref, data } of writes) {
            if (this.documents.has(ref.path)) {
                const error = new Error(`Document already exists: ${ref.path}`);
                error.code = "already-exists";
                throw error;
            }
            this.documents.set(ref.path, structuredClone(data));
        }
        return result;
    }
}

function makeAdmin() {
    return {
        firestore: {
            FieldValue: {
                serverTimestamp: () => "<server timestamp>",
                arrayRemove: (...values) => ({ arrayRemove: values })
            },
            FieldPath: { documentId: () => "__name__" }
        }
    };
}

function makeHandlers(seed = {}, options = {}) {
    const db = new FakeDb(seed);
    const pushes = [];
    const handlers = createAdminNotificationHandlers({
        db,
        admin: makeAdmin(),
        logger: { warn() {}, error() {} },
        sendPush: async (userIds, event) => pushes.push({ userIds, event }),
        ...options
    });
    return { db, pushes, ...handlers };
}

function notificationsFor(db, userId) {
    return [...db.documents.entries()]
        .filter(([path, value]) => path.startsWith("userNotifications/") && value.userId === userId)
        .map(([, value]) => value);
}

test("new moderation reports notify the owning creator and admins once with the right queue route", async () => {
    const { db, pushes, onReportCreated } = makeHandlers({
        "users/admin-1": { role: "OWNER", isBlocked: false, fcmTokens: [] },
        "users/creator-1": { role: "CREATOR", fcmTokens: [] }
    });

    const report = {
        reportId: "report-1",
        testId: "test-1",
        testOwnerId: "creator-1",
        reporterId: "student-1",
        status: "PENDING"
    };
    await onReportCreated("QUESTION", "report-1", report, "event-report-1");
    await onReportCreated("QUESTION", "report-1", report, "event-report-1");

    assert.equal(notificationsFor(db, "admin-1").length, 1);
    assert.equal(notificationsFor(db, "creator-1").length, 1);
    assert.equal(notificationsFor(db, "admin-1")[0].type, "ADMIN_MODERATION");
    assert.deepEqual(notificationsFor(db, "creator-1")[0].routing, {
        route: "review_reports",
        reportId: "report-1"
    });
    assert.equal(pushes.length, 1);
    assert.deepEqual(new Set(pushes[0].userIds), new Set(["admin-1", "creator-1"]));
});

test("creator, payout, and refund requests reach the right admin workflow queues", async () => {
    const { db, onCreatorRequestCreated, onPayoutRequestCreated, onRefundRequestCreated } = makeHandlers({
        "users/blocked": { role: "OWNER", isBlocked: true },
        "users/admin-1": { role: "OWNER", isBlocked: false }
    });

    await onCreatorRequestCreated("creator-request-1", { status: "PENDING" });
    await onPayoutRequestCreated("payout-request-1", { status: "PENDING", amount: 250 });
    await onRefundRequestCreated("refund-request-1", { status: "PENDING", amount: 80 });

    const adminRows = notificationsFor(db, "admin-1");
    assert.equal(notificationsFor(db, "blocked").length, 0);
    assert.equal(adminRows.length, 3);
    assert.ok(adminRows.some((row) => row.routing.route === "manage_creator_requests"));
    assert.ok(adminRows.some((row) => row.routing.route === "owner_payouts"));
    assert.ok(adminRows.some((row) => row.routing.route === "owner_refunds"));
});

test("moderation status transitions write an audit row and alert other admins, not the acting admin", async () => {
    const { db, pushes, onReportUpdated } = makeHandlers({
        "users/admin-1": { role: "OWNER", isBlocked: false },
        "users/admin-2": { role: "OWNER", isBlocked: false }
    });

    await onReportUpdated(
        "COMMENT",
        "comment-report-1",
        { status: "PENDING" },
        { status: "RESOLVED", updatedBy: "admin-1" },
        "event-status-1"
    );

    assert.equal(notificationsFor(db, "admin-1").length, 0);
    assert.equal(notificationsFor(db, "admin-2").length, 1);
    assert.deepEqual(notificationsFor(db, "admin-2")[0].routing, {
        route: "review_comment_reports",
        reportId: "comment-report-1"
    });
    assert.equal([...db.documents.keys()].filter((path) => path.startsWith("systemLogs/")).length, 1);
    assert.deepEqual(pushes[0].userIds, ["admin-2"]);
});

test("payments alert admins only on the transition to SUCCESS and keep a deduplicated system audit", async () => {
    const { db, pushes, onPaymentWritten } = makeHandlers({
        "users/admin-1": { role: "OWNER", isBlocked: false }
    });

    await onPaymentWritten("payment-1", { status: "PENDING" }, {
        status: "SUCCESS", amount: 249.5, userId: "student-1", itemId: "batch_batch-1",
        razorpayPaymentId: "pay_captured_1"
    });
    await onPaymentWritten("payment-1", { status: "SUCCESS" }, {
        status: "SUCCESS", amount: 249.5, userId: "student-1", itemId: "batch_batch-1",
        razorpayPaymentId: "pay_captured_1"
    });
    // The callable verifier and a delayed webhook may have written distinct
    // Firestore rows for the same Razorpay capture.
    await onPaymentWritten("webhook-payment-row", null, {
        status: "SUCCESS", amount: 249.5, userId: "student-1", itemId: "batch_batch-1",
        razorpayPaymentId: "pay_captured_1"
    });

    const alert = notificationsFor(db, "admin-1")[0];
    assert.equal(alert.type, "ADMIN_PAYMENT_RECEIVED");
    assert.match(alert.message, /₹249\.50/);
    assert.deepEqual(alert.routing, { route: "system_logs" });
    const logs = [...db.documents.values()].filter((value) => value.action === "PAYMENT_RECEIVED");
    assert.equal(logs.length, 1);
    assert.equal(pushes.length, 1);
});

test("payout settlement audit records fan out an owner notification to the audit screen", async () => {
    const { db, pushes, onSettlementAuditCreated } = makeHandlers({
        "users/admin-1": { role: "OWNER", isBlocked: false }
    });

    await onSettlementAuditCreated("settlement-1", {
        requestId: "request-1", creatorId: "creator-1", decision: "APPROVED", amount: 1000
    });

    const alert = notificationsFor(db, "admin-1")[0];
    assert.equal(alert.type, "ADMIN_SETTLEMENT");
    assert.deepEqual(alert.routing, { route: "system_logs", requestId: "request-1" });
    assert.match(alert.message, /₹1000\.00/);
    assert.deepEqual(pushes[0].userIds, ["admin-1"]);
});

test("paid and reverted payout audit events use accurate status-only wording", async () => {
    const { db, onSettlementAuditCreated } = makeHandlers({
        "users/admin-1": { role: "OWNER", isBlocked: false }
    });

    await onSettlementAuditCreated("paid-audit", {
        auditType: "PAYOUT", requestId: "request-paid", decision: "PAID", amount: 120
    });
    await onSettlementAuditCreated("reverted-audit", {
        auditType: "PAYOUT", requestId: "request-reverted", decision: "REVERTED", amount: 75
    });

    const notifications = notificationsFor(db, "admin-1");
    assert.equal(notifications[0].title, "Payout marked paid");
    assert.match(notifications[0].message, /payout was marked paid/);
    assert.equal(notifications[1].title, "Payout paid marker reverted");
    assert.match(notifications[1].message, /no transfer or earnings-ledger changes were made/);
    assert.deepEqual(notifications[1].routing, { route: "system_logs", requestId: "request-reverted" });
});

test("refund settlement audit events use refund wording and notify admins", async () => {
    const { db, onSettlementAuditCreated } = makeHandlers({
        "users/admin-1": { role: "OWNER", isBlocked: false }
    });

    await onSettlementAuditCreated("refund-audit-1", {
        auditType: "REFUND", refundRequestId: "refund-1", decision: "REFUNDED", amount: 59.99
    });

    const alert = notificationsFor(db, "admin-1")[0];
    assert.equal(alert.type, "ADMIN_SETTLEMENT");
    assert.equal(alert.title, "Refund settlement recorded");
    assert.match(alert.message, /refund was processed/);
    assert.deepEqual(alert.routing, { route: "system_logs", requestId: "refund-1" });
});

test("new creator publications notify followers once and draft content waits until published", async () => {
    const { db, pushes, onCreatorContentWritten } = makeHandlers({
        "users/creator-1": { role: "CREATOR", displayName: "Asha" },
        "creatorFollows/follower-1_creator-1": { userId: "follower-1", creatorId: "creator-1" },
        "creatorFollows/follower-2_creator-1": { userId: "follower-2", creatorId: "creator-1" },
        "creatorFollows/creator-1_creator-1": { userId: "creator-1", creatorId: "creator-1" }
    });

    await onCreatorContentWritten("tests", "test-1", null, {
        testId: "test-1", createdBy: "creator-1", title: "Algebra Basics"
    }, "publish-event-1");
    await onCreatorContentWritten("tests", "test-1", null, {
        testId: "test-1", createdBy: "creator-1", title: "Algebra Basics"
    }, "publish-event-1");

    assert.equal(notificationsFor(db, "follower-1").length, 1);
    assert.equal(notificationsFor(db, "follower-2").length, 1);
    assert.equal(notificationsFor(db, "creator-1").length, 0);
    assert.deepEqual(notificationsFor(db, "follower-1")[0].routing, {
        route: "take_quiz",
        testId: "test-1"
    });
    assert.equal(pushes.length, 1);

    await onCreatorContentWritten("contents", "content-1", null, {
        contentId: "content-1", createdBy: "creator-1", title: "Draft PDF", isPublished: false
    }, "draft-event");
    assert.equal(notificationsFor(db, "follower-1").length, 1);

    await onCreatorContentWritten("contents", "content-1", {
        contentId: "content-1", createdBy: "creator-1", title: "Draft PDF", isPublished: false
    }, {
        contentId: "content-1", createdBy: "creator-1", title: "Draft PDF", isPublished: true
    }, "publish-event-2");
    assert.equal(notificationsFor(db, "follower-1").length, 2);
    assert.deepEqual(notificationsFor(db, "follower-1")[1].routing, {
        route: "content_screen",
        contentId: "content-1"
    });
});

test("creator follower fan-out paginates beyond one Firestore read page", async () => {
    const seed = { "users/creator-1": { role: "CREATOR", displayName: "Asha" } };
    for (let i = 0; i < 252; i += 1) {
        const userId = `follower-${String(i).padStart(3, "0")}`;
        seed[`creatorFollows/${userId}_creator-1`] = { userId, creatorId: "creator-1" };
    }
    const { db, pushes, onCreatorContentWritten } = makeHandlers(seed);

    const result = await onCreatorContentWritten("batches", "batch-1", null, {
        batchId: "batch-1", createdBy: "creator-1", title: "Complete Banking Course"
    }, "publish-large-fanout");

    assert.equal(result.recipientCount, 252);
    assert.equal(result.notifiedCount, 252);
    assert.equal([...db.documents.entries()].filter(([path]) => path.startsWith("userNotifications/")).length, 252);
    assert.equal(pushes.length, 2);
    assert.equal(pushes.reduce((sum, push) => sum + push.userIds.length, 0), 252);
});
