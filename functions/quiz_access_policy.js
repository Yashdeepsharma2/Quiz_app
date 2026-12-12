'use strict';

// Pure, unwired policy only. `links` must be derived from authoritative
// server-side batch membership reads, never from a request body. A caller
// must perform reads and writes atomically and re-check actor and links.
const { canManage, published } = require('./discovery_policy');
const MODES = Object.freeze(['STANDALONE', 'BATCH_ONLY']);

function validLinks(links) {
    return !!links && links.verified === true && Number.isSafeInteger(links.count) && links.count >= 0;
}
function planLegacyClassification(row, links) {
    if (!row || typeof row !== 'object' || Array.isArray(row)) return { action: 'review' };
    // Preserve every explicit value, including unknown values: never overwrite
    // ambiguous existing data during a migration.
    if (row.accessMode !== undefined && row.accessMode !== null) return { action: 'unchanged' };
    if (!validLinks(links) || links.count < 1) return { action: 'review' };
    return { action: 'classify', accessMode: 'BATCH_ONLY' };
}
function canChangeMode(profile, uid, row, nextMode, links) {
    if (!canManage(profile, uid, row) || !MODES.includes(nextMode) || !validLinks(links)) return false;
    if (row.deleted === true || row.isDeleted === true) return false;
    return nextMode !== 'BATCH_ONLY' || links.count > 0;
}
function canListStandalone(row) {
    return published(row) && row.accessMode === 'STANDALONE';
}
function batchOnlyAvailable(row, links) {
    // This checks publication and link availability only. It is NOT an
    // entitlement or demo authorization check and must never grant attempts.
    return published(row) && row.accessMode === 'BATCH_ONLY' && validLinks(links) && links.count > 0;
}
// Discovery only: link must be established by trusted server-side reads for
// this specific quiz and batch. This does not authorize content or attempts.
function canShowQuizInBatch(row, batch, link) {
    if (!published(row) || !published(batch) || !MODES.includes(row.accessMode)) return false;
    return !!link && link.verified === true && link.matches === true;
}
module.exports = { MODES, planLegacyClassification, canChangeMode, canListStandalone, batchOnlyAvailable, canShowQuizInBatch };
