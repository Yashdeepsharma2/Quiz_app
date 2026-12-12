# Points 11–15 — local progress, not complete

## 11 Results
Synthetic Firestore handler checks cover grading examples, idempotent duplicate submission, concurrent submission and rank calculation. 9 relevant tests passed as part of a 17-test targeted run. They exercise extracted handlers and synthetic data, not HTTP/App Check or a safe end-to-end attempt lifecycle. Current results read mutable question data; release policy, historical snapshots and certificate verification remain unresolved. See `PHASES11_13_PREFLIGHT.md`.

## 12 Batches and entitlements
Three existing free-enrollment handler tests passed on demo Firestore, but do **not** establish security: current implementation converts missing/invalid prices to zero and lacks the required verified publication/access checks. The tests include legacy fixture behavior and should not be treated as approved behavior. A coordinated access-mode, verified linkage, published-status, client and Rules migration is required; no production data was altered.

## 13 Payments
No real payment provider was contacted and no provider config was used. Existing Node unit/mocked suite passes; this is not proof of payment signatures, webhook security, entitlement correctness or real provider integration. Financial changes remain out of scope here; see `PHASES14_20_STATUS.md`.

## 14 Live/team
Fixed a live-join race: after code lookup the transaction now re-reads the session and rejects a deleted/closed lobby or changed code before participant creation/rejoin. Fake Firestore unit test covers the three failure cases and successful join; five existing join tests pass on real demo Firestore emulator. The narrow fix does not establish live entitlement, code secrecy, timer/scoring integrity, or client behavior on state changes. The separately existing team join fix and activity Rules do not fix broad team root/member access. No meeting or external provider was contacted.

## 15 Study
Added emulator regression for cross-user read/update/delete of notes and bookmarks and filtered list isolation. Existing ownership Rules passed; this does not establish complete study-tool input validation, referenced-content access, sync or offline security.

## Verification
Firestore Rules **76 passing**; targeted Firestore handler suite **17 passing** (rank, free-enrollment legacy cases, attempt submission and live join); full Node mocked/unit suite **81 passing**. Firestore handlers were invoked directly, not deployed callable endpoints. An Admin metadata warning occurred in the emulator environment without credentials. Android build, Storage Rules, full Functions emulator and provider integration remain unverified. No deployment, production data or real provider calls; all points remain incomplete.
