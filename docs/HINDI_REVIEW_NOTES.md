# Hindi translation review — for native reviewer

This document is the brief for the Hindi reviewer who will go through
`core-ui/src/main/res/values-hi/strings.xml` before launch.

## Status

The current Hindi strings were machine-translated and then self-reviewed by
an LLM with broad Hindi training data. **They are not native-quality.** Self-
review caught the worst grammatical issues but cannot catch tone, regional
preferences, or app-context conventions.

## Process for the reviewer

1. Open `core-ui/src/main/res/values-hi/strings.xml` and the matching
   `core-ui/src/main/res/values/strings.xml` side-by-side. Each `<string>` tag
   has a `name` attribute that's identical between the two files.
2. For each row, check that the Hindi reads naturally for the intended
   context (button label, dialog title, empty-state message, etc.). The
   English file's path is the authoritative meaning.
3. Edit the Hindi `<string>` values directly. Do not change `name`
   attributes.
4. After editing, open the app on an Android device with system language
   set to Hindi (Settings → System → Languages → हिन्दी) to spot-check
   that nothing overflows or breaks layout.

## Self-flagged areas of doubt

The LLM self-review noticed these items but could not resolve them:

- **`app_name`** is currently "क्विज़-एक्स". Consider keeping the Latin
  brand mark "QuizX" instead (Indian users are comfortable with
  Latin-script brand names; Devanagari can feel "translated" rather than
  branded).
- **Loanwords retained on purpose**: ओटीपी, ईमेल, बुकमार्क, सेव, एडिट,
  रिफ़्रेश, लॉग आउट, क्रिएटर, लाइव क्विज़, कोड, सेशन, पासवर्ड. Indian
  app users recognise these better than Sanskrit-derived equivalents.
  Confirm with the reviewer whether this matches the target audience.
- **Sentence ending punctuation**: some strings end with the Devanagari
  full stop (`।`), others without. Pick one and normalise.
- **Formality register**: currently using polite plural ("आपका",
  "शामिल हों"). Indian app convention is mostly polite for system
  prompts; confirm this matches your brand voice.

## Strings the reviewer should pay extra attention to

These read awkwardly in self-review and likely still aren't right:

- `dashboard_join_live_subtitle` — "कोड डालकर लाइव सेशन में शामिल हों।"
  ("Join a live session by entering the code.") Tighter rephrasings are
  welcome.
- `bookmarks_empty_description` — verbose; the English is short.
- `live_join_hint` — uses "अक्षर" for "character"; could be "वर्ण" if
  more formal tone is desired.
- `notes_body_hint` — currently "विवरण" ("description"). Should it be
  "विवरण" or "मुख्य पाठ" or "नोट का विवरण"?
- `auth_login_send_link` — "मैजिक लिंक भेजें" mixes English loan
  ("मैजिक लिंक") with Hindi verb. If the brand voice prefers Hindi-only
  product terminology, alternatives like "सत्यापन लिंक भेजें" might fit.

## What the reviewer should NOT change

- The `name` attribute of any `<string>` (it's the lookup key).
- The XML structure, header comment, or file encoding.
- Escape sequences like `\'` (these are XML/Android-required, not
  optional).

## Once review is complete

The reviewer should:

1. Make their changes directly in `values-hi/strings.xml`.
2. Remove the "STATUS" block from the file's header comment (replace
   with a short "Reviewed by <name> on <date>" line).
3. Update this file's "Status" section to reflect that review is done.
