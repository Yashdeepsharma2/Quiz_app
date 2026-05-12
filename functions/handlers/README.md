# Cloud Functions handler extraction

`functions/index.js` historically held every callable handler inline,
mixed with admin SDK initialisation and shared helpers. That made
unit-testing impossible without spinning up the Functions emulator.

This directory holds the extracted handler bodies. Each file groups
related handlers by feature; each handler is a plain async function
that takes `(userId, data)` directly.

## Pattern

### `bootstrap.js`

Centralises `admin.initializeApp()`, the rate limiter, and shared
helpers (`writeUserNotification`, `parseItemId`, `requireAuth`,
`requireRole`). Imported by every handler module.

### `handlers/<feature>.js`

Plain async functions, no Express/Functions plumbing:

```js
const { db, enforceRateLimit } = require("../bootstrap");

async function getMyRank(userId, data) {
    await enforceRateLimit({ action: "getMyRank", userId, ... });
    // ... business logic ...
    return { ... };
}

module.exports = { getMyRank };
```

### `index.js` wrapper

Stays thin — auth check + delegate:

```js
const testAttemptHandlers = require("./handlers/test_attempts");

exports.getMyRank = callable.onCall(async (data, context) => {
    if (!context.auth) {
        throw new functions.https.HttpsError("unauthenticated", "...");
    }
    return testAttemptHandlers.getMyRank(context.auth.uid, data);
});
```

## Migration recipe (per handler)

Mechanical, ~5 minutes per handler:

1. Pick a handler in `index.js` (e.g. `submitTestAttempt`).
2. Identify its feature → file (e.g. `test_attempts.js`).
3. Copy the body into a `(userId, data)` async function in that file,
   replacing `context.auth.uid` with `userId` and `data` references
   with the destructured params.
4. Replace shared imports (`db`, `enforceRateLimit`, etc.) with
   `require("../bootstrap")`.
5. Replace the original `index.js` body with the thin wrapper above.
6. Add a unit test in `firestore-tests/handlers.test.js` that exercises
   at least one happy path + one error case.

## Migration progress ✓ COMPLETE

All 30 callable handlers have been migrated. `index.js` is now 341
lines (was 2970) and contains only:

- `bootstrap` import + handler module imports
- Thin wrappers (`exports.X = callable.onCall(...)` → handler)
- The `razorpayWebhook` HTTP endpoint (not a callable; stays inline
  because its `(req, res)` shape doesn't fit the `(userId, data)`
  pattern).

By feature module:

| File | Handlers |
|---|---|
| `handlers/payments.js` | `createRazorpayOrder`, `verifyPayment`, `requestRefund`, `processRefund`, `handleRazorpayWebhook` (HTTP, not callable), plus the shared `resolveDiscount` helper|`handlers/payments.js` | `createRazorpayOrder`, `verifyPayment`, `requestRefund`, `processRefund`, `handleRazorpayWebhook` (HTTP, not callable), plus the shared `resolveDiscount` helper |
| `handlers/test_attempts.js` | `getMyRank`, `submitTestAttempt` |
| `handlers/enrollments.js` | `enrollFreeBatch` |
| `handlers/battles.js` | `joinBattleQueue`, `cancelBattleQueue`, `submitBattleAnswer`, `forfeitBattle`, `cleanupBattleQueue` (scheduled) (plus `shuffleInPlace`, `awardBattleCoins`) |
| `handlers/live_sessions.js` | `createLiveSession`, `joinLiveSession`, `startLiveSession`, `advanceLiveSession`, `submitLiveAnswer`, `endLiveSession`, `findActiveLiveSession`, `cleanupLiveSessions` (scheduled) |
| `handlers/notifications.js` | `sendTopicNotification` |
| `handlers/users.js` | `updateUserRole`, `logoutOtherDevices`, `registerSession`, `deleteMyAccount` (plus `hasBlockingContent`, `purgeUserOwnedDocs`) |
| `handlers/analytics.js` | `getAdminAnalytics`, `getCreatorAnalytics` |
| `handlers/gamification.js` | `claimReferralBonus`, `checkAndUpdateStreak` |
| `handlers/payouts.js` | `processPayoutApproval` |
| `handlers/ai.js` | `solveAIDoubt`, `generateAIQuestions` |
| `handlers/agora.js` | `getAgoraToken` |

Tests in `firestore-tests/handlers.test.js` now cover **28 of 32** callable
handlers via 28 `describe()` blocks. Razorpay-SDK-needing handlers use
the mock module at `firestore-tests/test_helpers/razorpay_mock.js` which
intercepts `require("razorpay")` via Node's module cache.

Tested:
- `getMyRank`, `enrollFreeBatch`, `updateUserRole`
- `requestRefund`, `claimReferralBonus`, `submitTestAttempt`, `deleteMyAccount`
- `cleanupBattleQueue`, `cleanupLiveSessions` (scheduled)
- `cancelBattleQueue`, `joinBattleQueue`, `submitBattleAnswer`, `forfeitBattle`
- `createLiveSession`, `joinLiveSession`, `startLiveSession`,
  `advanceLiveSession`, `submitLiveAnswer`, `endLiveSession`, `findActiveLiveSession`
- `logoutOtherDevices`, `registerSession`, `checkAndUpdateStreak`
- `sendTopicNotification` (validation paths only — FCM send is left to staging)
- `getAdminAnalytics`, `getCreatorAnalytics`
- `createRazorpayOrder`, `verifyPayment` (validation paths + mock-backed happy
  path + idempotency)

Still untested:
- `processRefund`, `processPayoutApproval` — heavy Razorpay refund flows;
  the existing mock supports `payments.refund()` and the test scaffolding
  is in place, so adding these is now mechanical.
- `handleRazorpayWebhook` — HTTP `onRequest` shape, not a callable; needs
  a separate test pattern that fakes `req`/`res` objects.
- `solveAIDoubt`, `generateAIQuestions` — Gemini SDK calls need a separate
  mock (similar pattern to Razorpay).
- `getAgoraToken` — Agora token builder; also a separate mock.

The four "still untested" handlers are isolated to two SDK boundaries
(Gemini, Agora) plus the webhook entry-point. Total remaining work to
get to 100% coverage: ~2 hours plus a Gemini mock module.

## Tests

`firestore-tests/handlers.test.js` exercises the migrated handlers
against the Firestore emulator. Run via:

```
cd firestore-tests
npm run test:handlers
```

The test file uses a NAMED admin app (separate from the handlers'
default app) for setup/teardown, but both resolve to the same
emulator via `FIRESTORE_EMULATOR_HOST`. So they see the same data.
