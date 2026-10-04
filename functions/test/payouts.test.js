const test = require("node:test");
const assert = require("node:assert/strict");
const { createPayoutHandlers } = require("../handlers/payouts");

class FakeHttpsError extends Error {
    constructor(code, message) {
        super(message);
        this.code = code;
    }
}

class FakeDocumentSnapshot {
    constructor(ref, value) {
        this.ref = ref;
        this.id = ref.id;
        this.value = value;
        this.exists = value !== undefined;
    }

    data() {
        return this.value === undefined ? undefined : structuredClone(this.value);
    }
}

class FakeDocumentReference {
    constructor(db, path) {
        this.db = db;
        this.path = path;
        this.id = path.split("/").at(-1);
    }

    async get() {
        return new FakeDocumentSnapshot(this, this.db.documents.get(this.path));
    }
}

class FakeQuery {
    constructor(db, collectionName, filters = []) {
        this.db = db;
        this.collectionName = collectionName;
        this.filters = filters;
    }

    where(field, operator, value) {
        return new FakeQuery(this.db, this.collectionName, [...this.filters, { field, operator, value }]);
    }

    orderBy() {
        return this;
    }

    async get() {
        const prefix = `${this.collectionName}/`;
        const docs = [...this.db.documents.entries()]
            .filter(([path]) => path.startsWith(prefix) && !path.slice(prefix.length).includes("/"))
            .filter(([, value]) => this.filters.every(({ field, operator, value: expected }) => {
                return operator === "==" && value[field] === expected;
            }))
            .map(([path, value]) => new FakeDocumentSnapshot(
                new FakeDocumentReference(this.db, path), value
            ));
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
        const documentId = id || `auto-${++this.db.autoId}`;
        return new FakeDocumentReference(this.db, `${this.collectionName}/${documentId}`);
    }
}

class FakeDb {
    constructor(seed = {}) {
        this.documents = new Map(Object.entries(seed).map(([path, data]) => [path, structuredClone(data)]));
        this.autoId = 0;
    }

    collection(name) {
        return new FakeCollectionReference(this, name);
    }

    async runTransaction(callback) {
        const writes = [];
        const tx = {
            get: async (ref) => ref instanceof FakeQuery ? ref.get() : ref.get(),
            create: (ref, data) => writes.push({ type: "create", ref, data }),
            set: (ref, data) => writes.push({ type: "set", ref, data }),
            update: (ref, data) => writes.push({ type: "update", ref, data })
        };
        const result = await callback(tx);
        for (const write of writes) {
            const exists = this.documents.has(write.ref.path);
            if (write.type === "create") {
                if (exists) throw new Error(`Document already exists: ${write.ref.path}`);
                this.documents.set(write.ref.path, structuredClone(write.data));
            } else if (write.type === "set") {
                this.documents.set(write.ref.path, structuredClone(write.data));
            } else {
                if (!exists) throw new Error(`Missing document: ${write.ref.path}`);
                this.documents.set(write.ref.path, {
                    ...this.documents.get(write.ref.path),
                    ...structuredClone(write.data)
                });
            }
        }
        return result;
    }
}

function makeHandlers(seed) {
    const db = new FakeDb(seed);
    const handlers = createPayoutHandlers({
        functions: { https: { HttpsError: FakeHttpsError } },
        admin: { firestore: { FieldValue: { serverTimestamp: () => "<server timestamp>" } } },
        db,
        enforceRateLimit: async () => {},
        requirePermission: async () => {}
    });
    return { db, ...handlers };
}

test("payout approval splits ledger value and atomically records audit, system log, and creator notification", async () => {
    const { db, processPayoutApproval } = makeHandlers({
        "payoutRequests/request-1": { requestId: "request-1", creatorId: "creator-1", amount: 100, status: "PENDING" },
        "earningsLedger/entry-1": { entryId: "entry-1", creatorId: "creator-1", creatorShare: 150, status: "EARNED", createdAt: 1 }
    });

    const result = await processPayoutApproval("owner-1", { requestId: "request-1", decision: "APPROVED" });

    assert.deepEqual(result, { success: true, decision: "APPROVED", auditId: "request-1_approved" });
    assert.equal(db.documents.get("payoutRequests/request-1").status, "APPROVED");
    assert.equal(db.documents.get("payoutRequests/request-1").processedBy, "owner-1");
    assert.equal(db.documents.get("earningsLedger/entry-1").status, "SETTLED");
    assert.equal(db.documents.get("earningsLedger/entry-1").creatorShare, 100);

    const remainder = [...db.documents.entries()].find(([path, row]) =>
        path.startsWith("earningsLedger/") && path !== "earningsLedger/entry-1" && row.status === "EARNED"
    );
    assert.ok(remainder);
    assert.equal(remainder[1].creatorShare, 50);

    const audit = db.documents.get("settlementAudits/request-1_approved");
    assert.equal(audit.settlementStatus, "SETTLED");
    assert.equal(audit.settledAmount, 100);
    assert.deepEqual(audit.ledgerEntryIds, ["entry-1"]);
    assert.deepEqual(audit.remainderEntryIds, [remainder[1].entryId]);

    const log = db.documents.get("systemLogs/payout_request-1_approved");
    assert.equal(log.action, "PAYOUT_SETTLED");
    assert.equal(log.metadata.settledAmount, 100);
    const notification = [...db.documents.values()].find((row) => row.userId === "creator-1");
    assert.equal(notification.type, "EARNING");
    assert.deepEqual(notification.routing, { route: "my_earnings" });
});

test("payout rejection leaves the earnings ledger untouched and records an audit plus creator notice", async () => {
    const { db, processPayoutApproval } = makeHandlers({
        "payoutRequests/request-2": { requestId: "request-2", creatorId: "creator-2", amount: 75, status: "PENDING" },
        "earningsLedger/entry-2": { entryId: "entry-2", creatorId: "creator-2", creatorShare: 75, status: "EARNED" }
    });

    await processPayoutApproval("owner-1", { requestId: "request-2", decision: "REJECTED" });

    assert.equal(db.documents.get("payoutRequests/request-2").status, "REJECTED");
    assert.equal(db.documents.get("earningsLedger/entry-2").status, "EARNED");
    const audit = db.documents.get("settlementAudits/request-2_rejected");
    assert.equal(audit.settlementStatus, "REJECTED");
    assert.equal(audit.settledAmount, 0);
    assert.deepEqual(audit.ledgerEntryIds, []);
    assert.equal(db.documents.get("systemLogs/payout_request-2_rejected").action, "PAYOUT_REJECTED");
    const notification = [...db.documents.values()].find((row) => row.userId === "creator-2");
    assert.match(notification.message, /rejected/);
});

test("a payout cannot be decided twice or settle more than its requested amount", async () => {
    const { db, processPayoutApproval } = makeHandlers({
        "payoutRequests/request-3": { requestId: "request-3", creatorId: "creator-3", amount: 100, status: "PENDING" },
        "earningsLedger/entry-3": { entryId: "entry-3", creatorId: "creator-3", creatorShare: 50, status: "EARNED" }
    });

    await assert.rejects(
        processPayoutApproval("owner-1", { requestId: "request-3", decision: "APPROVED" }),
        (error) => error.code === "failed-precondition"
    );
    assert.equal(db.documents.get("payoutRequests/request-3").status, "PENDING");
    assert.equal(db.documents.has("settlementAudits/request-3_approved"), false);
    assert.equal(db.documents.get("earningsLedger/entry-3").status, "EARNED");

    db.documents.get("payoutRequests/request-3").status = "APPROVED";
    await assert.rejects(
        processPayoutApproval("owner-1", { requestId: "request-3", decision: "APPROVED" }),
        (error) => error.code === "failed-precondition"
    );
});

test("marking a specific approved payout paid requires reviewed payout details and records the reference", async () => {
    const ledger = { entryId: "entry-paid", creatorId: "creator-4", creatorShare: 125.5, status: "SETTLED" };
    const { db, markPayoutPaid } = makeHandlers({
        "payoutRequests/request-4": { requestId: "request-4", creatorId: "creator-4", amount: 125.5, status: "APPROVED" },
        "creatorPayoutDetails/creator-4": { creatorId: "creator-4", upiId: "creator@upi", bankDetails: "" },
        "earningsLedger/entry-paid": ledger
    });

    const result = await markPayoutPaid("owner-1", {
        requestId: "request-4",
        paymentReference: "UTR-2026-0427",
        verifiedPayoutDetails: true
    });

    assert.equal(result.success, true);
    assert.equal(result.requestId, "request-4");
    assert.equal(result.status, "PAID");
    const request = db.documents.get("payoutRequests/request-4");
    assert.equal(request.status, "PAID");
    assert.equal(request.paidBy, "owner-1");
    assert.equal(request.paymentReference, "UTR-2026-0427");
    assert.equal(request.payoutVerificationConfirmed, true);
    assert.deepEqual(db.documents.get("earningsLedger/entry-paid"), ledger);

    const audit = [...db.documents.values()].find((row) => row.decision === "PAID");
    assert.equal(audit.auditType, "PAYOUT");
    assert.equal(audit.requestId, "request-4");
    assert.equal(audit.paymentReference, "UTR-2026-0427");
    assert.equal(audit.payoutDestinationReviewed, true);
    assert.equal(audit.ledgerChanged, false);
    const systemLog = [...db.documents.values()].find((row) => row.action === "PAYOUT_MARKED_PAID");
    assert.equal(systemLog.targetId, "request-4");
    assert.equal(systemLog.metadata.paymentReference, "UTR-2026-0427");
    const notification = [...db.documents.values()].find((row) => row.userId === "creator-4");
    assert.match(notification.message, /marked paid/);
});

test("mark paid rejects unverified destinations, missing transfer confirmation, invalid references, and non-approved requests", async () => {
    const { db, markPayoutPaid } = makeHandlers({
        "payoutRequests/request-5": { requestId: "request-5", creatorId: "creator-5", amount: 40, status: "APPROVED" },
        "payoutRequests/request-6": { requestId: "request-6", creatorId: "creator-6", amount: 25, status: "PENDING" },
        "creatorPayoutDetails/creator-5": { creatorId: "creator-5", upiId: "creator-five@upi", bankDetails: "" },
        "creatorPayoutDetails/creator-6": { creatorId: "creator-6", upiId: "creator-six@upi", bankDetails: "" }
    });

    const validReference = { requestId: "request-5", paymentReference: "UTR-123", verifiedPayoutDetails: true };
    await assert.rejects(
        markPayoutPaid("owner-1", { ...validReference, verifiedPayoutDetails: false }),
        (error) => error.code === "failed-precondition"
    );
    await assert.rejects(
        markPayoutPaid("owner-1", { ...validReference, paymentReference: "x" }),
        (error) => error.code === "invalid-argument"
    );
    await assert.rejects(
        markPayoutPaid("owner-1", { ...validReference, requestId: "request-6" }),
        (error) => error.code === "failed-precondition"
    );
    await assert.rejects(
        markPayoutPaid("owner-1", { ...validReference, requestId: "request-7" }),
        (error) => error.code === "not-found"
    );
    assert.equal(db.documents.get("payoutRequests/request-5").status, "APPROVED");

    db.documents.delete("creatorPayoutDetails/creator-5");
    await assert.rejects(
        markPayoutPaid("owner-1", validReference),
        (error) => error.code === "failed-precondition"
    );
});

test("reverting PAID to APPROVED requires an audit reason and does not reverse transfer or ledger state", async () => {
    const ledger = { entryId: "entry-revert", creatorId: "creator-8", creatorShare: 90, status: "SETTLED" };
    const request = {
        requestId: "request-8",
        creatorId: "creator-8",
        amount: 90,
        status: "PAID",
        paymentReference: "BANK-REF-88",
        paidBy: "owner-1"
    };
    const { db, revertPayoutPaid } = makeHandlers({
        "payoutRequests/request-8": request,
        "earningsLedger/entry-revert": ledger
    });

    const result = await revertPayoutPaid("owner-2", {
        requestId: "request-8",
        reason: "Transfer confirmation was attached to the wrong request."
    });

    assert.equal(result.success, true);
    assert.equal(result.status, "APPROVED");
    assert.equal(result.ledgerChanged, false);
    const updatedRequest = db.documents.get("payoutRequests/request-8");
    assert.equal(updatedRequest.status, "APPROVED");
    assert.equal(updatedRequest.paymentReference, "BANK-REF-88");
    assert.equal(updatedRequest.payoutStatusRevertedBy, "owner-2");
    assert.deepEqual(db.documents.get("earningsLedger/entry-revert"), ledger);

    const audit = [...db.documents.values()].find((row) => row.decision === "REVERTED");
    assert.equal(audit.previousStatus, "PAID");
    assert.equal(audit.settlementStatus, "APPROVED");
    assert.equal(audit.reason, "Transfer confirmation was attached to the wrong request.");
    assert.equal(audit.paymentReference, "BANK-REF-88");
    assert.equal(audit.ledgerChanged, false);
    const systemLog = [...db.documents.values()].find((row) => row.action === "PAYOUT_PAYMENT_STATUS_REVERTED");
    assert.equal(systemLog.targetId, "request-8");
    assert.equal(systemLog.metadata.ledgerChanged, false);
    assert.match(systemLog.description, /ledger remains settled/);
    const notification = [...db.documents.values()].find((row) => row.userId === "creator-8");
    assert.match(notification.message, /status-only correction/);
    assert.match(notification.message, /does not reverse a transfer/);
});

test("revert rejects a short reason or a request that is not paid", async () => {
    const { db, revertPayoutPaid } = makeHandlers({
        "payoutRequests/request-9": { requestId: "request-9", creatorId: "creator-9", amount: 10, status: "APPROVED" }
    });

    await assert.rejects(
        revertPayoutPaid("owner-1", { requestId: "request-9", reason: "oops" }),
        (error) => error.code === "invalid-argument"
    );
    await assert.rejects(
        revertPayoutPaid("owner-1", { requestId: "request-9", reason: "Confirmed correction reason." }),
        (error) => error.code === "failed-precondition"
    );
    assert.equal(db.documents.get("payoutRequests/request-9").status, "APPROVED");
});
