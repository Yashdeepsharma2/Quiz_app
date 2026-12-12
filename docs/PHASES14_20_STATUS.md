# Phases 14–20: partial work, not complete

Focused local inspection only; no PHP, production data, payment/meeting/AI provider calls, or deployment. Existing uncommitted work remains. Prior phases 7–13 remain incomplete and their server authorization, snapshot, catalog and access-mode foundations are prerequisites for several of these phases.

| Phase | Existing evidence | Remaining security/verification work |
|---|---|---|
| 14 purchases | `functions/handlers/payments.js`, `enrollments.js`; Rules deny direct writes to enrollments/testAccess. | Full entitlement, coupon, expiry, demo/access-mode policy and transaction/emulator coverage are not established. Free-enrollment code currently has no verified publication check. No provider was called. |
| 15 live | `functions/handlers/live_sessions.js` implements a host-paced lobby/question/reveal flow. | No proven integration with the incomplete server-authoritative attempt/access engine. Existing `liveSessions` Rules broadly allow active-user reads; private access and timing must be reviewed. |
| 16 chat | Team room activity and attachment logic in `team_quiz.js`, `media.js`; no full independent chat inventory established here. | Room membership, attachment privacy, message validation and bounded listeners need end-to-end review and Rules tests. Do not claim chat isolation. |
| 17 team | `functions/handlers/team_quiz.js`; `firestore.rules` teamQuizRooms. | A local fix rechecks lobby status and join code inside the join transaction; restores memberIds on rejoin and avoids repeated join activity for an already-active member. Room/member Rules still allow all active authenticated users to read roots/members, so private-room acceptance is unmet. Code generation, expiry, capacity, access, scoring, emulator concurrency and attempt-engine integration remain incomplete. |
| 18 battle | `functions/handlers/battles.js`, `gamification.js` and battle Rules. | State/timer, result/ranking integrity, reward and privacy rules require a dedicated end-to-end audit; no acceptance claim. |
| 19 materials | `firestore.rules` contents/drivePdfs, `functions/handlers/media.js`, `feature/content/.../SecurePdfViewer.kt`. | Publication, entitlement, protected delivery and unauthorized direct-access security require coordinated review and emulator tests. Viewer presence is not proof of protected storage. |
| 20 study tools | `feature/bookmarks`, `feature/notes`, tasks, and `firestore.rules` bookmarks/notes. | Ownership Rules exist, but input/reference validation, concurrency, study-tool coverage and emulator isolation are not fully established. Do not claim all listed tools exist or are secure. |

## Local fix and tests

`functions/handlers/team_quiz.js` now reads room and member in the join transaction, rejecting a room that started, disappeared or changed code after lookup; rejoining restores the memberIds array, and repeated active joins no longer create another join activity. `functions/test/team_join.test.js` uses fake Firestore, not the emulator, to exercise closed-room rejection, rejoin and duplicate event behavior. It does not cover real Firestore isolation, Rules, capacity, or code security.

Commands: `node --test functions/test/team_join.test.js` 2/2; `npm test --prefix functions` 79/79; `git diff --check` passed. Firestore emulator JAR remains absent. No Android or Rules security test was run. This change must not be treated as a completion or deployment-readiness claim for any phase.
