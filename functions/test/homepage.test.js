const test = require("node:test");
const assert = require("node:assert/strict");
const { createHomepageHandler } = require("../handlers/homepage");

class FakeQuery {
    constructor(db, collection, filters = [], order = null, max = Infinity) {
        this.db = db;
        this.collectionName = collection;
        this.filters = filters;
        this.order = order;
        this.max = max;
    }

    where(field, operator, expected) {
        return new FakeQuery(
            this.db,
            this.collectionName,
            [...this.filters, { field, operator, expected }],
            this.order,
            this.max
        );
    }

    orderBy(field, direction = "asc") {
        return new FakeQuery(this.db, this.collectionName, this.filters, { field, direction }, this.max);
    }

    limit(max) {
        return new FakeQuery(this.db, this.collectionName, this.filters, this.order, max);
    }

    doc(id) {
        return {
            get: async () => {
                const value = this.db.rows(this.collectionName).find((row) => row.id === id);
                return value
                    ? { id, exists: true, data: () => value.data }
                    : { id, exists: false, data: () => undefined };
            }
        };
    }

    async get() {
        let rows = this.db.rows(this.collectionName).filter((row) => this.filters.every((filter) => {
            const value = row.data[filter.field];
            if (value === undefined || value === null) return false;
            switch (filter.operator) {
                case "==": return value === filter.expected;
                case ">=": return value >= filter.expected;
                case "<=": return value <= filter.expected;
                default: throw new Error(`Unsupported fake Firestore operator: ${filter.operator}`);
            }
        }));
        if (this.order) {
            const { field, direction } = this.order;
            rows = rows.filter((row) => row.data[field] !== undefined);
            rows.sort((left, right) => {
                const a = left.data[field];
                const b = right.data[field];
                const compared = a < b ? -1 : a > b ? 1 : left.id.localeCompare(right.id);
                return direction === "desc" ? -compared : compared;
            });
        }
        rows = rows.slice(0, this.max);
        const docs = rows.map((row) => ({ id: row.id, data: () => row.data }));
        return {
            docs,
            size: docs.length,
            forEach(callback) { docs.forEach(callback); }
        };
    }
}

class FakeDb {
    constructor(seed = {}) {
        this.collections = new Map();
        for (const [collection, rows] of Object.entries(seed)) {
            this.collections.set(collection, rows.map(([id, data]) => ({ id, data })));
        }
    }

    rows(collection) {
        return this.collections.get(collection) || [];
    }

    collection(name) {
        return new FakeQuery(this, name);
    }
}

function makeResponse() {
    return {
        statusCode: 200,
        headers: {},
        body: undefined,
        set(name, value) {
            this.headers[name.toLowerCase()] = value;
            return this;
        },
        status(code) {
            this.statusCode = code;
            return this;
        },
        send(body) {
            this.body = body;
            return this;
        },
        json(body) {
            this.body = body;
            return this;
        }
    };
}

function makeRequest(url, { method = "GET", headers = {} } = {}) {
    const normalized = Object.fromEntries(Object.entries(headers).map(([key, value]) => [key.toLowerCase(), value]));
    return {
        url,
        method,
        protocol: "https",
        headers: normalized,
        get(name) { return normalized[name.toLowerCase()] || ""; }
    };
}

function seedDb() {
    return new FakeDb({
        homepage_banners: [
            ["future", {
                bannerId: "future", title: "Coming soon", imageUrl: "https://images.example/future.png",
                isActive: true, startsAt: Date.now() + 60_000, sortOrder: 0
            }],
            ["live", {
                bannerId: "live", title: "Banking offer", subtitle: "Join today",
                imageUrl: "https://images.example/live.png", linkType: "URL",
                linkValue: "javascript:alert(1)", isActive: true, startsAt: 0, endsAt: 0, sortOrder: 5
            }],
            ["inactive", {
                bannerId: "inactive", title: "Hidden", imageUrl: "https://images.example/hidden.png",
                isActive: false, startsAt: 0, endsAt: 0, sortOrder: 1
            }]
        ],
        batches: [
            ["batch-title", {
                title: "Banking Foundation", description: "Start preparing",
                examName: "IBPS", title_lowercase: "banking foundation", examName_lowercase: "ibps",
                purchaseCount: 10, thumbnailUrl: "https://images.example/batch.png",
                isPaid: true, price: 599, discountedPrice: 499, internalSecret: "not-public"
            }],
            ["batch-exam", {
                title: "Railway Complete", examName: "Banking PO",
                title_lowercase: "railway complete", examName_lowercase: "banking po",
                purchaseCount: 2, isPaid: false, internalSecret: "also-not-public"
            }]
        ],
        tests: [
            ["test-title", {
                title: "Banking Mock 1", description: "Practice now", examName: "IBPS",
                title_lowercase: "banking mock 1", examName_lowercase: "ibps",
                attemptCount: 4, duration: 60, totalQuestions: 100,
                thumbnailUrl: "javascript:alert(1)", internalSecret: "test-secret"
            }],
            ["test-exam", {
                title: "Complete Practice Set", examName: "Banking Clerk",
                title_lowercase: "complete practice set", examName_lowercase: "banking clerk",
                attemptCount: 1, duration: 30, totalQuestions: 50
            }]
        ]
    });
}

test("server-renders the homepage, filters scheduled banners, and uses safe links", async () => {
    const handler = createHomepageHandler(seedDb());
    const response = makeResponse();
    await handler(makeRequest("/", { headers: { host: "quizx.studypur.com" } }), response);

    assert.equal(response.statusCode, 200);
    assert.match(response.body, /Prepare smarter for your next exam/);
    assert.match(response.body, /Banking offer/);
    assert.doesNotMatch(response.body, /Coming soon/);
    assert.doesNotMatch(response.body, /Hidden/);
    assert.doesNotMatch(response.body, /javascript:alert/);
    assert.match(response.body, /₹499/);
    assert.match(response.body, /property="og:image"/);
    assert.equal(response.headers["x-content-type-options"], "nosniff");
});

test("JSON search matches titles and exam names for batches and tests without leaking private fields", async () => {
    const handler = createHomepageHandler(seedDb());
    const response = makeResponse();
    await handler(makeRequest("/home.json?q=banking", { headers: { host: "quizx.studypur.com" } }), response);

    assert.equal(response.statusCode, 200);
    assert.deepEqual(response.body.batches.map((row) => row.id), ["batch-title", "batch-exam"]);
    assert.deepEqual(response.body.tests.map((row) => row.id), ["test-title", "test-exam"]);
    assert.equal(response.body.query, "banking");
    assert.equal("internalSecret" in response.body.batches[0], false);
    assert.equal("internalSecret" in response.body.tests[0], false);
    assert.equal("thumbnailUrl" in response.body.tests[0] && response.body.tests[0].thumbnailUrl.startsWith("javascript:"), false);
});

test("share cards return escaped metadata and a usable fallback image", async () => {
    const db = new FakeDb({
        tests: [["test-1", {
            title: '<img src=x onerror="alert(1)">', description: "A useful test",
            totalQuestions: 40, duration: 30, privateNotes: "must not leave server"
        }]]
    });
    const handler = createHomepageHandler(db);
    const response = makeResponse();
    await handler(makeRequest("/s/test/test-1", { headers: { host: "quizx.studypur.com" } }), response);

    assert.equal(response.statusCode, 200);
    assert.match(response.body, /property="og:title" content="&lt;img/);
    assert.match(response.body, /https:\/\/quizx\.studypur\.com\/quizx-share-card\.png/);
    assert.match(response.body, /summary_large_image/);
    assert.doesNotMatch(response.body, /privateNotes|must not leave server/);
    assert.doesNotMatch(response.body, /<img src=x onerror/);
});

test("invalid Host values fall back to the configured QuizX origin", async () => {
    const handler = createHomepageHandler(new FakeDb());
    const response = makeResponse();
    await handler(makeRequest("/s/batch/missing", {
        headers: { host: 'quizx.example" onmouseover="alert(1)' }
    }), response);
    assert.equal(response.statusCode, 404);
    assert.match(response.body, /https:\/\/quizx\.studypur\.com/);
    assert.doesNotMatch(response.body, /onmouseover/);
});

test("unsupported methods and unknown paths fail with the right status", async () => {
    const handler = createHomepageHandler(new FakeDb());
    const methodResponse = makeResponse();
    await handler(makeRequest("/", { method: "POST" }), methodResponse);
    assert.equal(methodResponse.statusCode, 405);
    assert.equal(methodResponse.headers.allow, "GET, HEAD");

    const pathResponse = makeResponse();
    await handler(makeRequest("/unknown"), pathResponse);
    assert.equal(pathResponse.statusCode, 404);
});
