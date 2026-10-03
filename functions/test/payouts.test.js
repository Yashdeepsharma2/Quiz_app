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
