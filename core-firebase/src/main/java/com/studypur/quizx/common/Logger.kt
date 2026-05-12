package com.studypur.quizx.common

import android.util.Log
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.studypur.quizx.core.firebase.BuildConfig

/**
 * Lightweight logging facade.
 *
 * - Logcat output is suppressed below WARN in release builds so log strings
 *   don't leak through `adb logcat` on signed APKs.
 * - WARN/ERROR are always forwarded to Crashlytics (`log` for breadcrumbs,
 *   `recordException` for non-fatal exceptions). Use [setUserId] / [setKey]
 *   to attach context that will appear on Crashlytics reports.
 *
 * Usage:
 * ```
 * Logger.d("BatchVM", "loaded ${list.size} batches")
 * Logger.e("Payment", "verifyPayment failed", throwable)
 * ```
 */
object Logger {
    private const val DEFAULT_TAG = "QuizX"
    private val crashlytics by lazy { FirebaseCrashlytics.getInstance() }

    fun v(tag: String = DEFAULT_TAG, message: String) {
        if (BuildConfig.DEBUG) Log.v(tag, message)
    }

    fun d(tag: String = DEFAULT_TAG, message: String) {
        if (BuildConfig.DEBUG) Log.d(tag, message)
    }

    fun i(tag: String = DEFAULT_TAG, message: String) {
        if (BuildConfig.DEBUG) Log.i(tag, message)
        crashlytics.log("[$tag] $message")
    }

    fun w(tag: String = DEFAULT_TAG, message: String, throwable: Throwable? = null) {
        Log.w(tag, message, throwable)
        crashlytics.log("W [$tag] $message")
        if (throwable != null) crashlytics.recordException(throwable)
    }

    fun e(tag: String = DEFAULT_TAG, message: String, throwable: Throwable? = null) {
        Log.e(tag, message, throwable)
        crashlytics.log("E [$tag] $message")
        if (throwable != null) crashlytics.recordException(throwable)
    }

    // ----- Structured-fields overloads ---------------------------------------
    //
    // Pass key→value pairs alongside the human-readable message; the
    // formatter stamps them into the log line as `key=value` and
    // also pushes each pair onto Crashlytics as a custom key for the
    // active session (so the next non-fatal records them as
    // attributes the Console can group by).
    //
    // The pairs argument is `vararg` so callers don't have to build
    // a Map at every call site:
    //
    //     Logger.iStructured("Payment", "verifyPayment ok",
    //         "orderId" to orderId, "amount" to amount)
    //
    // Values are stringified with toString(); skip them entirely if
    // null so we don't surface "key=null" noise.

    fun dStructured(tag: String = DEFAULT_TAG, message: String, vararg fields: Pair<String, Any?>) {
        if (BuildConfig.DEBUG) Log.d(tag, formatStructured(message, fields))
    }

    fun iStructured(tag: String = DEFAULT_TAG, message: String, vararg fields: Pair<String, Any?>) {
        val line = formatStructured(message, fields)
        if (BuildConfig.DEBUG) Log.i(tag, line)
        crashlytics.log("[$tag] $line")
        applyFieldsToCrashlytics(fields)
    }

    fun wStructured(
        tag: String = DEFAULT_TAG,
        message: String,
        throwable: Throwable? = null,
        vararg fields: Pair<String, Any?>
    ) {
        val line = formatStructured(message, fields)
        Log.w(tag, line, throwable)
        crashlytics.log("W [$tag] $line")
        applyFieldsToCrashlytics(fields)
        if (throwable != null) crashlytics.recordException(throwable)
    }

    fun eStructured(
        tag: String = DEFAULT_TAG,
        message: String,
        throwable: Throwable? = null,
        vararg fields: Pair<String, Any?>
    ) {
        val line = formatStructured(message, fields)
        Log.e(tag, line, throwable)
        crashlytics.log("E [$tag] $line")
        applyFieldsToCrashlytics(fields)
        if (throwable != null) crashlytics.recordException(throwable)
    }

    private fun formatStructured(message: String, fields: Array<out Pair<String, Any?>>): String {
        if (fields.isEmpty()) return message
        val sb = StringBuilder(message)
        for ((k, v) in fields) {
            if (v == null) continue
            sb.append(' ').append(k).append('=').append(v.toString())
        }
        return sb.toString()
    }

    /**
     * Pushes structured fields onto Crashlytics' custom-keys table so
     * the next recorded exception groups by them. The Crashlytics SDK
     * only stores the latest value per key (best-effort attribute
     * tagging, not a true event log).
     */
    private fun applyFieldsToCrashlytics(fields: Array<out Pair<String, Any?>>) {
        for ((k, v) in fields) {
            if (v == null) continue
            when (v) {
                is Boolean -> crashlytics.setCustomKey(k, v)
                is Int -> crashlytics.setCustomKey(k, v)
                is Long -> crashlytics.setCustomKey(k, v)
                is Float -> crashlytics.setCustomKey(k, v)
                is Double -> crashlytics.setCustomKey(k, v)
                else -> crashlytics.setCustomKey(k, v.toString())
            }
        }
    }

    /** Attach a stable user identifier so Crashlytics reports can be grouped per user. */
    fun setUserId(userId: String?) {
        crashlytics.setUserId(userId.orEmpty())
    }

    /** Attach a custom key/value visible on Crashlytics reports. */
    fun setKey(key: String, value: String) {
        crashlytics.setCustomKey(key, value)
    }

    fun setKey(key: String, value: Boolean) {
        crashlytics.setCustomKey(key, value)
    }

    fun setKey(key: String, value: Int) {
        crashlytics.setCustomKey(key, value)
    }

    /**
     * Records the currently visible screen so crash reports include the last
     * route the user was on. Wire from your nav controller's destination
     * changed listener.
     */
    fun setScreen(route: String?) {
        crashlytics.setCustomKey("screen", route.orEmpty())
        if (BuildConfig.DEBUG) Log.v(DEFAULT_TAG, "screen -> $route")
        crashlytics.log("nav: $route")
    }
}
