/**
 * Test-only stand-in for the `razorpay` npm package.
 *
 * The real Razorpay SDK requires live API credentials and hits an
 * external HTTPS endpoint, neither of which work inside our emulator
 * test environment. This mock implements just the surface that the
 * `payments.js` handler reaches:
 *
 *   instance.orders.create({...})    -> { id, ... }
 *   instance.orders.fetch(orderId)   -> { id, amount, currency, status }
 *   instance.payments.fetch(paymentId) -> { id, order_id, status, ... }
 *   instance.payments.refund(paymentId, opts) -> { id, status, amount }
 *
 * Test code installs the mock by overriding `require.cache["razorpay"]`
 * BEFORE the first `require("../functions/handlers/payments")`. See
 * the `installRazorpayMock` helper at the bottom.
 */

class MockRazorpay {
    constructor({ key_id, key_secret }) {
        if (!key_id || !key_secret) {
            // Match the real SDK's behaviour so tests can verify that
            // razorpayKeys() validation fires before construction.
            throw new Error("Mock Razorpay: missing keys");
        }
        this.key_id = key_id;
        this.key_secret = key_secret;
        this.orders = new MockOrders();
        this.payments = new MockPayments();
    }
}

class MockOrders {
    constructor() {
        // Track all created orders so tests can assert against them.
        this.created = [];
        // Pre-seed orders that fetch() should return; tests populate
        // before exercising the handler.
        this.byId = new Map();
        // Force a specific failure mode by setting `this.nextCreateError`.
        this.nextCreateError = null;
    }

    async create(opts) {
        if (this.nextCreateError) {
            const err = this.nextCreateError;
            this.nextCreateError = null;
            throw err;
        }
        const id = `order_mock_${this.created.length + 1}`;
        const order = {
            id,
            amount: opts.amount,
            currency: opts.currency || "INR",
            receipt: opts.receipt,
            notes: opts.notes || {},
            status: "created"
        };
        this.created.push(order);
        this.byId.set(id, order);
        return order;
    }

    async fetch(orderId) {
        const o = this.byId.get(orderId);
        if (!o) {
            const err = new Error(`Mock Razorpay: order ${orderId} not found`);
            err.statusCode = 404;
            throw err;
        }
        return o;
    }
}

class MockPayments {
    constructor() {
        this.byId = new Map();
        // Forced-failure hooks the test can flip per-call.
        this.nextFetchError = null;
        this.nextRefundError = null;
        this.refunds = [];
    }

    seed(paymentId, payload) {
        this.byId.set(paymentId, { id: paymentId, ...payload });
    }

    async fetch(paymentId) {
        if (this.nextFetchError) {
            const err = this.nextFetchError;
            this.nextFetchError = null;
            throw err;
        }
        const p = this.byId.get(paymentId);
        if (!p) {
            const err = new Error(`Mock Razorpay: payment ${paymentId} not found`);
            err.statusCode = 404;
            throw err;
        }
        return p;
    }

    async refund(paymentId, opts) {
        if (this.nextRefundError) {
            const err = this.nextRefundError;
            this.nextRefundError = null;
            throw err;
        }
        const refundId = `rfnd_mock_${this.refunds.length + 1}`;
        const refund = {
            id: refundId,
            payment_id: paymentId,
            amount: opts && opts.amount,
            status: "processed"
        };
        this.refunds.push({ paymentId, opts, refund });
        return refund;
    }
}

/**
 * Installs the mock into Node's module cache so that any subsequent
 * `require("razorpay")` returns the mock class. Must be called BEFORE
 * the handler module under test is first loaded; if the handler was
 * already loaded with the real SDK in the cache, you also need to
 * delete that cache entry so it picks up the mock on next require.
 *
 * Returns the mock constructor so the test can poke at `mock.orders.byId`
 * etc. via `lastInstance` (set by the constructor each time it's invoked).
 */
function installRazorpayMock() {
    let lastInstance = null;
    const Wrapper = function (cfg) {
        const inst = new MockRazorpay(cfg);
        lastInstance = inst;
        return inst;
    };
    // Make `new MockRazorpay()` work by setting prototype chain.
    Wrapper.prototype = MockRazorpay.prototype;

    // Resolve `razorpay` against the functions/ directory so the
    // module path matches what payments.js sees.
    const path = require("path");
    const resolved = require.resolve("razorpay", {
        paths: [path.resolve(__dirname, "..", "..", "functions")]
    });

    require.cache[resolved] = {
        id: resolved,
        filename: resolved,
        loaded: true,
        exports: Wrapper,
        children: [],
        paths: []
    };

    // Force `payments.js` to re-evaluate against the mocked cache.
    const paymentsPath = require.resolve(
        "../../functions/handlers/payments",
        { paths: [__dirname] }
    );
    delete require.cache[paymentsPath];

    return {
        getLastInstance: () => lastInstance,
        // Convenience: most tests want to seed orders/payments on the
        // active instance, so callers can do
        // `mock.getLastInstance().payments.seed(...)`.
    };
}

/**
 * Sets `functions.config()` to return Razorpay creds. firebase-functions
 * v1 reads CLOUD_RUNTIME_CONFIG / FIREBASE_CONFIG; tests can shortcut by
 * setting CLOUD_RUNTIME_CONFIG before any `functions.config()` call.
 */
function setRazorpayTestConfig() {
    process.env.RAZORPAY_KEY_ID = "rzp_test_mock";
    process.env.RAZORPAY_KEY_SECRET = "rzp_test_mock_secret";
    process.env.RAZORPAY_WEBHOOK_SECRET = "rzp_test_mock_webhook";
    process.env.CLOUD_RUNTIME_CONFIG = JSON.stringify({
        razorpay: {
            key_id: "rzp_test_mock",
            key_secret: "rzp_test_mock_secret",
            webhook_secret: "rzp_test_mock_webhook"
        }
    });
}

module.exports = {
    MockRazorpay,
    installRazorpayMock,
    setRazorpayTestConfig
};
