package com.studypur.quizx.config

import com.studypur.quizx.common.BuildConfig

/**
 * Canonical, read-only application config. Centralises BuildConfig fields and
 * cross-cutting policy values so feature code never has to import BuildConfig
 * directly or re-derive a magic number.
 *
 * Anything genuinely runtime-mutable (feature flags, A/B values, kill switches)
 * should NOT live here — fetch those from Firebase Remote Config and expose
 * via a separate facade later if needed.
 */
object AppConfig {
    const val APP_NAME: String = "QuizX"

    /** Semver version name, e.g. "1.0.0". */
    val versionName: String = BuildConfig.APP_VERSION_NAME

    /** Monotonic build number used by Play Store. */
    val versionCode: Int = BuildConfig.APP_VERSION_CODE

    /** True for debug-flavour builds; gates verbose logging + dev-only UI. */
    val isDebug: Boolean = BuildConfig.DEBUG

    /** Build identifier in "<name> (<code>)" form for crash/analytics keys. */
    val buildLabel: String = "$versionName ($versionCode)"

    /**
     * Timeout used by feature code for any long-running network/Firestore
     * operation. Use only as a hint for UI ("show retry after N seconds");
     * Firebase SDKs manage their own retries internally.
     */
    const val NETWORK_HINT_TIMEOUT_MS: Long = 15_000L

    /** Min and max supported per-question seconds for live + battle modes. */
    const val PER_QUESTION_SECONDS_MIN: Int = 5
    const val PER_QUESTION_SECONDS_MAX: Int = 600

    /** Bookmark / note text length caps so UI matches what rules implicitly tolerate. */
    const val NOTE_TITLE_MAX: Int = 120
    const val NOTE_BODY_MAX: Int = 4000
}
