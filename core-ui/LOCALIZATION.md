# Localization

`src/main/res/values` and `src/main/res/values-hi` contain shared copy and feature labels. Import `com.studypur.quizx.core.ui.R` in feature modules. New labels must be present in both locales; run `python3 scripts/check_android_sources.py` from the repo root.

Check pluralization, interpolated scores, dialogs, snackbars, accessibility labels and truncation on Android in both languages. Resource parity is not a guarantee that every dynamic message has been extracted or reviewed by a native speaker.
