/**
 * Test-only stand-in for `@google/generative-ai`.
 *
 * The real Gemini SDK requires a live API key + a real HTTPS call,
 * neither of which we want in unit tests. This mock implements just
 * the surface that `functions/handlers/ai.js` reaches:
 *
 *   const { GoogleGenerativeAI } = require("@google/generative-ai");
 *   new GoogleGenerativeAI(key)
 *       .getGenerativeModel({ model })
 *       .generateContent(prompt) -> { response: { text(): string } }
 *
 * Tests install via `installGeminiMock(...)` BEFORE the handler module
 * is first loaded. Pass a `responder(prompt) => string` to control what
 * the mock returns per-call; defaults to a fixed canned reply.
 */

class MockGenerativeModel {
    constructor(modelName, responder) {
        this.modelName = modelName;
        this.responder = responder;
        // Tests can read this to assert prompts were built correctly.
        this.calls = [];
    }

    async generateContent(prompt) {
        this.calls.push(prompt);
        const text = this.responder(prompt);
        return {
            response: {
                text: () => text
            }
        };
    }
}

class MockGoogleGenerativeAI {
    constructor(apiKey) {
        if (!apiKey) {
            // Match the real SDK so the handler's "no key" branch is
            // tested without the mock changing behaviour.
            throw new Error("Mock Gemini: missing apiKey");
        }
        this.apiKey = apiKey;
        // Track the most recent model so tests can poke at .calls.
        this.lastModel = null;
    }

    getGenerativeModel(opts) {
        const model = new MockGenerativeModel(opts.model, this._responder);
        this.lastModel = model;
        return model;
    }
}

/**
 * Installs the mock. `responder` is a function `(prompt) => string` that
 * returns the canned response body. Pass a string for a fixed response,
 * or a function to vary by prompt content.
 *
 * Returns `{ getLastInstance, getLastModel }` so tests can introspect
 * what prompts the handler built and assert against them.
 */
function installGeminiMock(responder = "Mock Gemini response.") {
    const responderFn = typeof responder === "function"
        ? responder
        : () => responder;

    let lastInstance = null;
    const Wrapper = function (key) {
        const inst = new MockGoogleGenerativeAI(key);
        // Inject the responder onto the instance so each new model
        // gets the same one.
        inst._responder = responderFn;
        lastInstance = inst;
        return inst;
    };
    Wrapper.prototype = MockGoogleGenerativeAI.prototype;

    const path = require("path");
    const resolved = require.resolve("@google/generative-ai", {
        paths: [path.resolve(__dirname, "..", "..", "functions")]
    });

    require.cache[resolved] = {
        id: resolved,
        filename: resolved,
        loaded: true,
        exports: { GoogleGenerativeAI: Wrapper },
        children: [],
        paths: []
    };

    // Force ai.js to re-evaluate against the mocked cache. Critically,
    // we also reset the module-private `_genAI` cache on next require.
    const aiPath = require.resolve("../../functions/handlers/ai", {
        paths: [__dirname]
    });
    delete require.cache[aiPath];

    return {
        getLastInstance: () => lastInstance,
        getLastModel: () => lastInstance ? lastInstance.lastModel : null
    };
}

/**
 * Sets a fake Gemini API key in CLOUD_RUNTIME_CONFIG so the handler's
 * `getGenAI()` lookup succeeds. Tests that want to exercise the
 * "AI is not configured" branch should NOT call this.
 */
function setGeminiTestConfig() {
    const existing = process.env.CLOUD_RUNTIME_CONFIG
        ? JSON.parse(process.env.CLOUD_RUNTIME_CONFIG) : {};
    existing.gemini = { api_key: "mock_gemini_key" };
    process.env.CLOUD_RUNTIME_CONFIG = JSON.stringify(existing);
}

module.exports = {
    MockGoogleGenerativeAI,
    installGeminiMock,
    setGeminiTestConfig
};
