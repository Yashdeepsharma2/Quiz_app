package com.studypur.quizx.common

import android.util.Log
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.studypur.quizx.core.firebase.BuildConfig

/** Logcat is debug-only. Never send caller text, fields, identities or exception
 * messages to Crashlytics: these can contain URLs, account or checkout data. */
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
    }

    fun w(tag: String = DEFAULT_TAG, message: String, throwable: Throwable? = null) {
        if (BuildConfig.DEBUG) Log.w(tag, message, throwable)
        else report("Warning", throwable)
    }

    fun e(tag: String = DEFAULT_TAG, message: String, throwable: Throwable? = null) {
        if (BuildConfig.DEBUG) Log.e(tag, message, throwable)
        else report("Error", throwable)
    }

    private fun report(level: String, failure: Throwable?) {
        if (failure == null) {
            crashlytics.log(level)
            return
        }
        // Keep grouping by failure type and stack, without cause or suppressed exceptions.
        val sanitized = RuntimeException("$level: ${failure.javaClass.simpleName}")
        sanitized.stackTrace = failure.stackTrace
        crashlytics.recordException(sanitized)
    }

    fun dStructured(tag: String = DEFAULT_TAG, message: String, vararg fields: Pair<String, Any?>) {
        if (BuildConfig.DEBUG) Log.d(tag, formatStructured(message, fields))
    }

    fun iStructured(tag: String = DEFAULT_TAG, message: String, vararg fields: Pair<String, Any?>) {
        if (BuildConfig.DEBUG) Log.i(tag, formatStructured(message, fields))
    }

    fun wStructured(
        tag: String = DEFAULT_TAG,
        message: String,
        throwable: Throwable? = null,
        vararg fields: Pair<String, Any?>
    ) {
        if (BuildConfig.DEBUG) Log.w(tag, formatStructured(message, fields), throwable)
        else report("Warning", throwable)
    }

    fun eStructured(
        tag: String = DEFAULT_TAG,
        message: String,
        throwable: Throwable? = null,
        vararg fields: Pair<String, Any?>
    ) {
        if (BuildConfig.DEBUG) Log.e(tag, formatStructured(message, fields), throwable)
        else report("Error", throwable)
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

    // Clear any identifier retained from older versions, even after an upgrade.
    @Suppress("UNUSED_PARAMETER")
    fun setUserId(userId: String?) {
        crashlytics.setUserId("")
    }

    fun setKey(key: String, value: String) {
        if (key == "app_version") crashlytics.setCustomKey(key, value)
    }

    fun setKey(key: String, value: Boolean) {
        if (key == "debug_build" || key == "is_offline") crashlytics.setCustomKey(key, value)
    }

    fun setScreen(route: String?) {
        if (BuildConfig.DEBUG) Log.v(DEFAULT_TAG, "screen -> $route")
    }
}
