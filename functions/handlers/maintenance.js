const { db, parseItemId } = require('../bootstrap');
const logger = require('firebase-functions/logger');

// Derived fields must also follow changes made by older versions of the app.
function searchPatch(collection, id, data) {
    if (collection === 'users') {
        if (!['CREATOR', 'OWNER'].includes(data.role)) return null;
        const searchName = (String(data.displayName || '').trim() || id).toLowerCase();
        return data.searchName === searchName ? null : { searchName };
    }
    const title_lowercase = String(data.title || '').trim().toLowerCase();
    return data.title_lowercase === title_lowercase ? null : { title_lowercase };
}

async function maintainSearch(change) {
    const doc = change.after;
    if (!doc.exists) return;
    const patch = searchPatch(doc.ref.parent.id, doc.id, doc.data());
    if (!patch) return;
    try {
        await doc.ref.update(patch, { lastUpdateTime: doc.updateTime });
    } catch (e) {
        if (e.code !== 9 && e.code !== 5) throw e; // superseded or deleted
    }
}

// Read-only financial audit. Never infer a capture from a local PENDING row,
// or reverse access merely because an older purchase of the same item was refunded.
async function auditPayments() {
    const now = Date.now();
    const since = new Date(now - 26 * 3600000);
    const counts = { checked: 0, pending: 0, fulfillment: 0, refund: 0 };
    for (const field of ['createdAt', 'updatedAt']) {
        const rows = db.collection('payments').where(field, '>=', since).stream();
        for await (const row of rows) {
            const p = row.data();
            if (field === 'updatedAt' && p.createdAt?.toMillis?.() >= since.getTime()) continue;
            counts.checked++;
            let issue;
            if (p.status === 'PENDING' && p.createdAt?.toMillis?.() < now - 3600000) issue = 'pending';
            if (['SUCCESS', 'REFUNDED'].includes(p.status)) {
                const ledger = await db.collection('earningsLedger').where('paymentId', '==', row.id).limit(2).get();
                if (p.status === 'REFUNDED') {
                    if (ledger.docs.some(d => d.get('status') === 'EARNED')) issue = 'refund';
                } else {
                    const { kind, rawId } = parseItemId(p.itemId);
                    const access = await db.collection(kind === 'batch' ? 'enrollments' : 'testAccess')
                        .doc(`${p.userId}_${rawId}`).get();
                    if (ledger.size !== 1 || !access.exists) issue = 'fulfillment';
                }
            }
            if (issue) {
                counts[issue]++;
                logger.warn('payment_reconciliation_required', { issue, paymentId: row.id });
            }
        }
    }
    logger.info('payment_reconciliation_summary', counts);
    return counts;
}
module.exports = { maintainSearch, searchPatch, auditPayments };
