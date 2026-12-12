'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const envelope = require('../key_envelope');
const name = 'projects/test-only/locations/local/keyRings/test/cryptoKeys/test';
// Test-only in-memory KMS substitute; never used by application code.
function mockKms() {
    const master = crypto.randomBytes(32);
    return {
        async encrypt({ plaintext, additionalAuthenticatedData }) {
            const iv = crypto.randomBytes(12), c = crypto.createCipheriv('aes-256-gcm', master, iv);
            c.setAAD(additionalAuthenticatedData);
            const encrypted = Buffer.concat([c.update(plaintext), c.final()]);
            return [{ ciphertext: Buffer.concat([iv, c.getAuthTag(), encrypted]) }];
        },
        async decrypt({ ciphertext, additionalAuthenticatedData }) {
            const d = crypto.createDecipheriv('aes-256-gcm', master, ciphertext.subarray(0, 12));
            d.setAAD(additionalAuthenticatedData); d.setAuthTag(ciphertext.subarray(12, 28));
            return [{ plaintext: Buffer.concat([d.update(ciphertext.subarray(28)), d.final()]) }];
        }
    };
}
test('envelope encrypts with fresh keys and binds user and provider', async () => {
    const client = mockKms(), plaintext = Buffer.from('synthetic-test-key');
    const input = { client, keyName: name, uid: 'user-a', provider: 'gemini', plaintext };
    const first = await envelope.seal(input), second = await envelope.seal(input);
    assert.notEqual(first.ciphertext, second.ciphertext);
    assert.equal(JSON.stringify(first).includes(plaintext.toString()), false);
    assert.deepEqual(await envelope.open({ client, keyName: name, uid: 'user-a', provider: 'gemini', envelope: first }), plaintext);
    await assert.rejects(envelope.open({ client, keyName: name, uid: 'user-b', provider: 'gemini', envelope: first }), /Key storage unavailable/);
    await assert.rejects(envelope.open({ client, keyName: name, uid: 'user-a', provider: 'grok', envelope: first }), /Key storage unavailable/);
    const tampered = { ...first, tag: Buffer.alloc(16).toString('base64') };
    await assert.rejects(envelope.open({ client, keyName: name, uid: 'user-a', provider: 'gemini', envelope: tampered }), /Key storage unavailable/);
});
test('configuration and KMS failures fail closed without leaking provider errors', async () => {
    const base = { client: mockKms(), keyName: name, uid: 'user-a', provider: 'gemini', plaintext: Buffer.from('synthetic-test-key') };
    await assert.rejects(envelope.seal({ ...base, keyName: '' }), /Key storage unavailable/);
    await assert.rejects(envelope.seal({ ...base, provider: 'other' }), /Invalid key context/);
    await assert.rejects(envelope.seal({ ...base, client: { encrypt: async () => { throw new Error('synthetic-test-key'); } } }), e => e.message === 'Key storage unavailable.');
});
