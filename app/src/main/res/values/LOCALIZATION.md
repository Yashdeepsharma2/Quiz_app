# Localization status

QuizX ships with English (`values/strings.xml`) as the canonical source
and a Hindi locale stub at `values-hi/strings.xml`. This file tracks
which strings have been extracted from hardcoded `Text("...")` calls
into the resource system, and which still live inline.

## Coverage as of this commit

| Layer | Status |
|---|---|
| `values/strings.xml` | 106 entries covering navigation, auth, dashboard, profile, bookmarks, notes, live quiz, notifications, payment snackbars, force-update gate, battle history, resume-live prompt, and pagination footers |
| `values-hi/strings.xml` | Stub — system strings only; needs translator |
| Composables migrated to `stringResource()` | BookmarksScreen (load-more footer), QuizHistory (load-more footer), ReviewReports (load-more footer), BatchDetail (Materials/Quizzes/Buy/Enroll buttons), MainActivity (force-update gate, session snackbar), DashboardScreen (resume-live dialog) |
| Composables still using inline `Text("...")` | Creator-side admin screens (~110 strings), owner-side dashboards (~35), most error states embedded inline |

## Why a partial migration is shipped

Two independent activities are needed to actually deliver localization:

1. **Mechanical extraction** — pull every hardcoded literal into
   `strings.xml` with a sensible name. Code-only work, can be done
   without translator review. ~1-2 days remaining for the 200+
   creator/owner/error strings still inline.

2. **Translation** — produce `values-hi/strings.xml` (and other locales)
   matching every key. Needs a translator who understands the product
   context — "Resume" alone could be `फिर से शुरू करें` (start again)
   or `जारी रखें` (continue), and the right choice depends on the user's
   mental model. **Not a code task.**

The current commit handles the user-facing 30% that gets the highest
traffic + makes `values-hi/` actually usable. Creator/owner admin
screens remain inline because (a) those users are typically more
comfortable with English, and (b) a half-migrated admin surface is
worse than a fully-English one for the operators using it.

## How to extend

When adding a new user-facing string:

1. Add it to `values/strings.xml` with a prefixed key: `<feature>_<purpose>`,
   e.g. `bookmarks_share_action`. Follow the comment-grouped layout already
   established in the file.

2. Reference via `stringResource(R.string.bookmarks_share_action)` instead
   of `Text("Share")`. Add the import:
   `import androidx.compose.ui.res.stringResource`.

3. For format strings with parameters, use positional placeholders
   (`%1$s`, `%2$d`) and pass arguments to `stringResource`. Example:
   `stringResource(R.string.batch_detail_buy_format, priceText)`.

4. NEVER concatenate localized + non-localized strings (`"You have " +
   stringResource(...)`). Always use a single format string.

When translating to a new locale:

1. Copy `values/strings.xml` to `values-<lang>/strings.xml` (e.g.
   `values-hi/`, `values-bn/`, `values-ta/`).

2. Replace each `<string>` body. Preserve the `name=` attribute exactly,
   keep ordering/comments, and respect format-string positional
   placeholders.

3. Test on a device with the target locale set in system settings.

## Inline-string audit

Run from repo root:

```bash
grep -rho 'Text("[A-Z][^"]\{2,\}"' feature/ \
    | sort -u | wc -l
```

Returns the current count of inline literals that should be migrated.
