# QuizX project docs

Companion documents for engineers, designers, lawyers, and reviewers.

## For engineers

- `../ARCHITECTURE.md` — repo-level architecture, conventions, observability.
- `../firestore-tests/` — Firestore security-rules test suite.
- `../functions/scripts/README.md` — one-shot data migrations.

## For designers

- `APP_ICON_BRIEF.md` — brief for the launcher + notification icon. Read
  this before opening Figma. The current icons in `app/src/main/res/`
  are placeholders that must be replaced before production launch.

## For Hindi reviewers

- `HINDI_REVIEW_NOTES.md` — what to check, what's intentionally
  loanwords, where the LLM was uncertain. Open with
  `core-ui/src/main/res/values-hi/strings.xml` side by side.

## For lawyers / counsel

- `legal/PRIVACY_POLICY_DRAFT.md` — engineer-drafted Privacy Policy that
  needs legal review before publishing.
- `legal/TERMS_OF_SERVICE_DRAFT.md` — engineer-drafted Terms of Service
  that needs legal review before publishing.

Each legal draft has an "Appendix — questions for counsel" section at
the bottom listing the open questions that the engineer-author could not
answer authoritatively.

## Pre-launch sign-off checklist

These items each require a human professional and cannot be cleared by
engineering alone:

- [ ] Privacy Policy reviewed and signed off by counsel.
- [ ] Terms of Service reviewed and signed off by counsel.
- [ ] Hindi translations reviewed by a native speaker.
- [ ] Designer-quality launcher icon replaces placeholder.
- [ ] Designer-quality notification icon replaces placeholder.
- [ ] Play Store Data Safety form filled out to match the Privacy Policy
      line by line (counsel + a Play Store-experienced operator).

These are tracked separately from the engineering pending list so the
engineering team isn't blocked, but they are gating for production
release.
