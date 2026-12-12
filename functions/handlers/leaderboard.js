const crypto = require('node:crypto');

// Only this projection may be read by other students. One best score per test.
function entryId(testId, userId) {
    return crypto.createHash('sha256').update(JSON.stringify([testId, userId])).digest('hex');
}

function bestEntry({ testId, userId, score, timeTaken }, current) {
    if (!testId || !userId || !Number.isFinite(score) || !Number.isFinite(timeTaken)) return null;
    if (current && (current.score > score || (current.score === score && current.timeTaken <= timeTaken))) return null;
    return { testId, userId, score, timeTaken };
}
module.exports = { entryId, bestEntry };
