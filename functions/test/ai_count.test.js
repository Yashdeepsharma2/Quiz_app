'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { HttpsError } = require('firebase-functions/v1').https;
const bootstrap = require.resolve('../bootstrap');
require.cache[bootstrap] = { id: bootstrap, filename: bootstrap, loaded: true, exports: {
    functions: { https: { HttpsError } }, db: {},
    requireRole: async () => {}, enforceRateLimit: async () => {}
} };
let prompt;
const sdk = require.resolve('@google/generative-ai');
require.cache[sdk] = { id: sdk, filename: sdk, loaded: true, exports: {
    GoogleGenerativeAI: class {
        getGenerativeModel() { return { generateContent: async input => {
            prompt = input;
            return { response: { text: () => '[]' } };
        } }; }
    }
} };
process.env.GEMINI_API_KEY = 'synthetic-test-only';
const { generateAIQuestions } = require('../handlers/ai');

test('question count defaults or clamps correctly with a mock provider', async () => {
    for (const [count, expected] of [[0, 1], [-3, 1], [1, 1], [50, 50], [999, 50], [undefined, 5], ['invalid', 5]]) {
        await generateAIQuestions('synthetic-user', { topic: 'test', count });
        assert.match(prompt, new RegExp(`^Generate ${expected} multiple-choice questions`));
    }
});
