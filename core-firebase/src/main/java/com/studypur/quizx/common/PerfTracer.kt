package com.studypur.quizx.common

import com.google.firebase.perf.FirebasePerformance
import com.google.firebase.perf.metrics.Trace

/**
 * Thin wrapper over [FirebasePerformance] that gives feature code a
 * single chokepoint for custom traces. Two reasons this exists:
 *
 *   1. Trace names are constants in [Names] so a typo in one feature
 *      doesn't fork the metric in the Firebase Console.
 *   2. A single suspend [time] helper handles start / stop / putAttribute
 *      cleanup safely across coroutine cancellation; feature code
 *      otherwise has to duplicate try/finally + `trace.stop()` logic
 *      everywhere it wants a measurement.
 *
 * Performance Monitoring is opt-in at the SDK level (debugger-attached
 * builds skip data collection by default per the SDK's own filter), so
 * tracing in dev / emulator runs is essentially a no-op call.
 */
object PerfTracer {

    /**
     * Canonical trace names. Adding a new measurement? Add the
     * constant here first so the dashboard groups the data correctly.
     * Keep names <=32 chars (Firebase requirement) and use snake_case.
     */
    object Names {
        /**
         * NOTE: cold-start latency comes from Firebase's automatic
         * `_app_start` trace, which the SDK records without any code
         * here. We keep this constant for future custom-trace work
         * (e.g. timing from auth-resolved to first dashboard render),
         * but it's currently unused.
         */
        const val COLD_START_TO_DASHBOARD = "cold_start_to_dashboard"

        /** DashboardViewModel.load — five parallel reads + UI bind. */
        const val DASHBOARD_LOAD = "dashboard_load"

        /** End-to-end submitTestAttempt round-trip from the client side. */
        const val QUIZ_SUBMIT = "quiz_submit"

        /** Razorpay order create CF round-trip. */
        const val PAYMENT_CREATE_ORDER = "payment_create_order"

        /** Search-suggestions query (separate trace from full search). */
        const val SEARCH_SUGGESTIONS = "search_suggestions"

        /** Avatar upload to Storage + URL writeback. */
        const val AVATAR_UPLOAD = "avatar_upload"
    }

    /**
     * Starts a custom trace. Caller MUST call [Trace.stop] — use [time]
     * for blocks where the cleanup is automatic.
     */
    fun start(name: String): Trace =
        FirebasePerformance.getInstance().newTrace(name).apply { start() }

    /**
     * Times the suspending [block] under [name]. Stops the trace
     * even if the block throws or its enclosing coroutine is
     * cancelled. Returns the block's result.
     *
     * Optional [attributes] are stamped onto the trace (name=value
     * pairs visible in the Console drill-down). Keep <=5 attributes
     * per trace and short string values — the SDK truncates anything
     * over 100 chars.
     */
    suspend inline fun <T> time(
        name: String,
        attributes: Map<String, String> = emptyMap(),
        block: () -> T
    ): T {
        val trace = start(name)
        attributes.forEach { (k, v) -> trace.putAttribute(k, v.take(100)) }
        return try {
            block()
        } finally {
            trace.stop()
        }
    }

    /**
     * Records a metric on the currently-running trace via name lookup.
     * Useful when the same trace tracks multiple counters (e.g.
     * dashboard_load with `cards_rendered` and `enrolled_batches`).
     */
    fun incrementMetric(trace: Trace, metric: String, value: Long = 1L) {
        trace.incrementMetric(metric, value)
    }
}
