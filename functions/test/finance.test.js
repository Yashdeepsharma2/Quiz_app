const test = require("node:test");
const assert = require("node:assert/strict");
const { createFinanceHandlers } = require("../handlers/finance");

class FakeHttpsError extends Error {
    constructor(code, message) {
        super(message);
        this.code = code;
    }
}

class FakeTimestamp {
    constructor(millis) { this.millis = millis; }
    toMillis() { return this.millis; }
    static fromMillis(millis) { return new FakeTimestamp(millis); }
}

function millis(value) {
    if (value && typeof value.toMillis === "function") return value.toMillis();
    if (value instanceof Date) return value.getTime();
    if (typeof value === "number") return value;
    return 0;
}

class FakeDocumentSnapshot {
    constructor(ref, value) {
        this.ref = ref;
        this.id = ref.id;
        this.value = value;
        this.exists = value !== undefined;
    }
    data() { return this.value === undefined ? undefined : structuredClone(this.value); }
}

class FakeDocumentReference {
    constructor(db, path) {
        this.db = db;
        this.path = path;
        this.id = path.split("/").at(-1);
    }
    async get() { return new FakeDocumentSnapshot(this, this.db.documents.get(this.path)); }
}

class FakeQuery {
    constructor(db, collectionName, filters = [], orders = [], limit = Infinity, cursor = null) {
        this.db = db;
        this.collectionName = collectionName;
        this.filters = filters;
        this.orders = orders;
        this.limitCount = limit;
        this.cursor = cursor;
    }
    where(field, operator, value) {
        return new FakeQuery(this.db, this.collectionName, [...this.filters, { field, operator, value }], this.orders, this.limitCount, this.cursor);
    }
    orderBy(field, direction = "asc") {
        return new FakeQuery(this.db, this.collectionName, this.filters, [...this.orders, { field, direction }], this.limitCount, this.cursor);
    }
    limit(count) {
        return new FakeQuery(this.db, this.collectionName, this.filters, this.orders, count, this.cursor);
    }
    startAfter(snapshot) {
        return new FakeQuery(this.db, this.collectionName, this.filters, this.orders, this.limitCount, snapshot);
    }
    async get() {
        const prefix = `${this.collectionName}/`;
        let docs = [...this.db.documents.entries()]
            .filter(([path]) => path.startsWith(prefix) && !path.slice(prefix.length).includes("/"))
            .map(([path, value]) => new FakeDocumentSnapshot(
                new FakeDocumentReference(this.db, path), value
            ))
            .filter((doc) => this.filters.every(({ field, operator, value }) => {
                const actual = field === "__name__" ? doc.id : doc.value?.[field];
                const left = field === "createdAt" ? millis(actual) : actual;
                const right = field === "createdAt" ? millis(value) : value;
                if (operator === "==") return left === right;
                if (operator === ">=") return left >= right;
                if (operator === "<=") return left <= right;
                return false;
            }));
        docs.sort((a, b) => {
            for (const { field, direction } of this.orders) {
                const left = field === "__name__" ? a.id : a.value?.[field];
                const right = field === "__name__" ? b.id : b.value?.[field];
                const leftValue = field === "createdAt" ? millis(left) : left;
                const rightValue = field === "createdAt" ? millis(right) : right;
                const compare = typeof leftValue === "number" && typeof rightValue === "number"
                    ? leftValue - rightValue
                    : String(leftValue).localeCompare(String(rightValue));
                if (compare !== 0) return direction === "desc" ? -compare : compare;
            }
            return 0;
        });
        if (this.cursor) {
            const cursorIndex = docs.findIndex((doc) => doc.id === this.cursor.id);
            if (cursorIndex >= 0) docs = docs.slice(cursorIndex + 1);
        }
        docs = docs.slice(0, this.limitCount);
        return { docs, size: docs.length, empty: docs.length === 0 };
    }
}

class FakeCollectionReference extends FakeQuery {
    constructor(db, name) { super(db, name); this.db = db; this.collectionName = name; }
    doc(id) { return new FakeDocumentReference(this.db, `${this.collectionName}/${id}`); }
}

class FakeDb {
    constructor(seed = {}) {
        this.documents = new Map(Object.entries(seed).map(([path, data]) => [path, structuredClone(data)]));
    }
    collection(name) { return new FakeCollectionReference(this, name); }
}

function createHandlers(seed = {}, permissionResults = []) {
    const db = new FakeDb(seed);
    const permissionCalls = [];
    const handlers = createFinanceHandlers({
        db,
        admin: { firestore: { Timestamp: FakeTimestamp, FieldPath: { documentId: () => "__name__" } } },
        functions: { https: { HttpsError: FakeHttpsError } },
        enforceRateLimit: async () => {},
        requirePermission: async (_uid, permission) => {
            permissionCalls.push(permission);
            if (permissionResults.length && !permissionResults.includes(permission)) {
                throw new FakeHttpsError("permission-denied", `Requires ${permission}`);
            }
        },
        logger: { error() {} }
    });
    return { db, permissionCalls, ...handlers };
}

const now = Date.now();
const day = 24 * 60 * 60 * 1000;

function transaction(id, status, amount, createdAt, overrides = {}) {
    return {
        paymentId: id,
        userId: `user-${id}`,
        itemId: "batch_demo",
        amount,
        status,
        razorpayOrderId: `order-${id}`,
        razorpayPaymentId: `pay-${id}`,
        createdAt,
        ...overrides
    };
}

test("finance dashboard summarizes payment status, revenue, ledger balances, and recent rows", async () => {
    const { getFinanceDashboard, permissionCalls } = createHandlers({
        "payments/success-1": transaction("success-1", "SUCCESS", 100, now - day),
        "payments/pending-1": transaction("pending-1", "PENDING", 30, now - day),
        "payments/refund-1": transaction("refund-1", "REFUNDED", 50, now - 2 * day),
        "earningsLedger/entry-earned": {
            creatorId: "creator-1", totalAmount: 100, razorpayFee: 2, gstOnFee: 0.36,
            netAmount: 97.64, creatorShare: 78.112, ownerShare: 19.528, status: "EARNED",
            createdAt: now - day
        },
        "earningsLedger/entry-settled": {
            creatorId: "creator-1", totalAmount: 50, razorpayFee: 1, gstOnFee: 0.18,
            netAmount: 48.82, creatorShare: 39.056, ownerShare: 9.764, status: "SETTLED",
            createdAt: now - day
        },
        "earningsLedger/entry-refunded": {
            creatorId: "creator-1", totalAmount: 20, razorpayFee: 0, gstOnFee: 0,
            netAmount: 0, creatorShare: 0, ownerShare: 0, status: "REFUNDED",
            createdAt: now - day
        }
    });

    const result = await getFinanceDashboard("owner-1");

    assert.equal(result.allTime.transactionCount, 3);
    assert.equal(result.allTime.successfulCount, 1);
    assert.equal(result.allTime.pendingCount, 1);
    assert.equal(result.allTime.refundedCount, 1);
    assert.equal(result.allTime.grossRevenue, 150);
    assert.equal(result.allTime.refundAmount, 50);
    assert.equal(result.allTime.netRevenue, 100);
    assert.equal(result.ledger.creatorEarnings, 117.17);
    assert.equal(result.ledger.availableEarnings, 78.11);
    assert.equal(result.ledger.settledEarnings, 39.06);
    assert.equal(result.recentTransactions.length, 3);
    assert.deepEqual(permissionCalls, ["VIEW_TRANSACTIONS"]);
});

test("transaction table filters by status and returns a forward cursor", async () => {
    const seed = {};
    for (let i = 0; i < 5; i += 1) {
        seed[`payments/payment-${i}`] = transaction(
            `payment-${i}`,
            i === 2 ? "PENDING" : "SUCCESS",
            10 + i,
            now - i * 1000
        );
    }
    const { getFinanceTransactions } = createHandlers(seed);
    const first = await getFinanceTransactions("owner-1", { status: "SUCCESS", pageSize: 2 });
    const second = await getFinanceTransactions("owner-1", {
        status: "SUCCESS", pageSize: 2, cursorId: first.nextCursor
    });

    assert.equal(first.rows.length, 2);
    assert.equal(first.hasMore, true);
    assert.equal(second.rows.length, 2);
    assert.equal(second.hasMore, false);
    assert.ok(first.rows.every((row) => row.status === "SUCCESS"));
    assert.equal(new Set([...first.rows, ...second.rows].map((row) => row.documentId)).size, 4);
});

test("creator earnings summary and sheet expose active, available, settled, and refunded shares", async () => {
    const { getCreatorEarnings, getCreatorEarningsSheet } = createHandlers({
        "users/creator-1": { displayName: "Asha Sharma", role: "CREATOR" },
        "earningsLedger/earned": {
            creatorId: "creator-1", totalAmount: 100, razorpayFee: 2, gstOnFee: 0.36,
            netAmount: 97.64, creatorShare: 78, ownerShare: 19.64, status: "EARNED", createdAt: new FakeTimestamp(now)
        },
        "earningsLedger/settled": {
            creatorId: "creator-1", totalAmount: 50, razorpayFee: 1, gstOnFee: 0.18,
            netAmount: 48.82, creatorShare: 39, ownerShare: 9.82, status: "SETTLED", createdAt: now - 1000
        },
        "earningsLedger/refunded": {
            creatorId: "creator-1", totalAmount: 20, creatorShare: 16, status: "REFUNDED", createdAt: now - 2000
        }
    });

    const summary = await getCreatorEarnings("owner-1");
    const sheet = await getCreatorEarningsSheet("owner-1", { creatorId: "creator-1", pageSize: 2 });

    assert.equal(summary.creators[0].creatorName, "Asha Sharma");
    assert.equal(summary.creators[0].totalSales, 170);
    assert.equal(summary.creators[0].creatorEarnings, 117);
    assert.equal(summary.creators[0].availableEarnings, 78);
    assert.equal(summary.creators[0].settledEarnings, 39);
    assert.equal(summary.creators[0].refundedCreatorShare, 16);
    assert.equal(sheet.summary.entryCount, 3);
    assert.equal(sheet.rows.length, 2);
    assert.equal(sheet.hasMore, true);
});

test("revenue reports aggregate sale, refund, creator, and platform amounts within the requested dates", async () => {
    const fromMillis = now - 10 * day;
    const toMillis = now;
    const { getRevenueReport } = createHandlers({
        "payments/payment-success": transaction("payment-success", "SUCCESS", 100, now - 2 * day),
        "payments/payment-refunded": transaction("payment-refunded", "REFUNDED", 40, now - 5 * day, {
            updatedAt: now - day
        }),
        "payments/payment-outside": transaction("payment-outside", "SUCCESS", 99, now - 20 * day),
        "earningsLedger/entry-active": {
            creatorId: "creator-1", totalAmount: 100, razorpayFee: 2, gstOnFee: 0.36,
            netAmount: 97.64, creatorShare: 78, ownerShare: 19.64, status: "EARNED",
            createdAt: now - 2 * day
        },
        "earningsLedger/entry-old": {
            creatorId: "creator-1", totalAmount: 100, creatorShare: 78, ownerShare: 19,
            status: "SETTLED", createdAt: now - 20 * day
        }
    });

    const report = await getRevenueReport("owner-1", { fromMillis, toMillis });

    assert.equal(report.grossRevenue, 140);
    assert.equal(report.refundAmount, 40);
    assert.equal(report.netRevenue, 100);
    assert.equal(report.successfulPayments, 1);
    assert.equal(report.refundedPayments, 1);
    assert.equal(report.creatorEarnings, 78);
    assert.equal(report.platformShare, 19.64);
    assert.equal(report.gatewayFees, 2.36);
    assert.equal(report.daily.length, 3);
});

test("raw finance export is permission-gated and requires a bounded date range", async () => {
    const { exportFinanceTransactions } = createHandlers({
        "payments/payment-1": transaction("payment-1", "SUCCESS", 15, now - day)
    }, ["EXPORT_FINANCIAL_REPORTS"]);

    await assert.rejects(
        exportFinanceTransactions("staff-1", { pageSize: 10 }),
        (error) => error.code === "invalid-argument"
    );
    const result = await exportFinanceTransactions("staff-1", {
        fromMillis: now - 2 * day,
        toMillis: now,
        pageSize: 10
    });
    assert.equal(result.rows.length, 1);
    assert.equal(result.rows[0].paymentId, "payment-1");
});
