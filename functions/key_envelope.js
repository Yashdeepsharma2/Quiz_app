'use strict';

// Internal building block only. No callable or persistence path uses this module.
// The caller must authorize the account/provider and provide the real KMS client.
const crypto = require('node:crypto');

function context(uid, provider) {
    if (typeof uid !== 'string' || !uid || uid.length > 128 ||
        typeof provider !== 'string' || !['gemini', 'openai', 'you', 'grok'].includes(provider)) {
        throw new Error('Invalid key context.');
    }
    return Buffer.from(JSON.stringify(['quizx-user-key-v1', uid, provider]), 'utf8');
}
function cryptoKeyName(name) {
    if (typeof name !== 'string' || !/^projects\/[^/]+\/locations\/[^/]+\/keyRings\/[^/]+\/cryptoKeys\/[^/]+$/.test(name)) {
        throw new Error('Key storage unavailable.');
    }
    return name;
}
async function seal({ client, keyName, uid, provider, plaintext }) {
    const aad = context(uid, provider);
    cryptoKeyName(keyName);
    if (!Buffer.isBuffer(plaintext) || plaintext.length < 1 || plaintext.length > 4096) {
        throw new Error('Invalid key input.');
    }
    const dek = crypto.randomBytes(32);
    try {
        const nonce = crypto.randomBytes(12);
        const cipher = crypto.createCipheriv('aes-256-gcm', dek, nonce);
        cipher.setAAD(aad);
        const ciphertext = Buffer.concat([cipher.update(plaintext), cipher.final()]);
        const tag = cipher.getAuthTag();
        const [result] = await client.encrypt({ name: keyName, plaintext: dek, additionalAuthenticatedData: aad });
        if (!result?.ciphertext || !Buffer.from(result.ciphertext).length) throw new Error();
        return { version: 1, keyName, ciphertext: ciphertext.toString('base64'), nonce: nonce.toString('base64'),
            tag: tag.toString('base64'), wrappedKey: Buffer.from(result.ciphertext).toString('base64') };
    } catch (_) {
        throw new Error('Key storage unavailable.');
    } finally { dek.fill(0); }
}
async function open({ client, keyName, uid, provider, envelope }) {
    const aad = context(uid, provider);
    try {
        if (!envelope || envelope.version !== 1) throw new Error();
        const name = cryptoKeyName(keyName);
        if (envelope.keyName !== name) throw new Error();
        const [result] = await client.decrypt({ name, ciphertext: Buffer.from(envelope.wrappedKey, 'base64'), additionalAuthenticatedData: aad });
        const dek = Buffer.from(result.plaintext || []);
        try {
            if (dek.length !== 32) throw new Error();
            const nonce = Buffer.from(envelope.nonce, 'base64');
            const tag = Buffer.from(envelope.tag, 'base64');
            if (nonce.length !== 12 || tag.length !== 16) throw new Error();
            const decipher = crypto.createDecipheriv('aes-256-gcm', dek, nonce);
            decipher.setAAD(aad);
            decipher.setAuthTag(tag);
            return Buffer.concat([decipher.update(Buffer.from(envelope.ciphertext, 'base64')), decipher.final()]);
        } finally { dek.fill(0); }
    } catch (_) { throw new Error('Key storage unavailable.'); }
}
module.exports = { seal, open };
