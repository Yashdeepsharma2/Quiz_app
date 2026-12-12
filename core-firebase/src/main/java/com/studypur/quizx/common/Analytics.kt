package com.studypur.quizx.common

import android.os.Bundle
import com.google.firebase.analytics.FirebaseAnalytics

/**
 * Thin facade around [FirebaseAnalytics] with typed helpers for the events
 * that matter to the business. Using helpers (rather than scattered
 * `logEvent("foo", ...)` calls) keeps event names + parameter keys consistent,
 * which is what makes Analytics dashboards usable later.
 *
 * Naming convention: snake_case event names, ≤ 40 chars; param values ≤ 100 chars.
 * (Firebase rejects out-of-spec calls silently — we keep this in mind here.)
 */
object Analytics {

    private val fa by lazy { FirebaseAnalytics.getInstance(com.google.firebase.FirebaseApp.getInstance().applicationContext) }

    object Event {
        const val LOGIN_START = "login_start"
        const val LOGIN_SUCCESS = "login_success"
        const val LOGIN_FAILURE = "login_failure"
        const val SCREEN_VIEW = FirebaseAnalytics.Event.SCREEN_VIEW
        const val BATCH_VIEW = "batch_view"
        const val BATCH_ENROLL_FREE = "batch_enroll_free"
        const val BATCH_PURCHASE_START = "batch_purchase_start"
        const val PURCHASE_SUCCESS = "purchase_success"
        const val PURCHASE_FAILURE = "purchase_failure"
        const val TEST_START = "test_start"
        const val TEST_SUBMIT = "test_submit"
        const val SEARCH = FirebaseAnalytics.Event.SEARCH
        const val CONTENT_OPEN = "content_open"
        const val BATTLE_QUEUE_JOIN = "battle_queue_join"
        const val BATTLE_MATCHED = "battle_matched"
        const val BATTLE_COMPLETED = "battle_completed"
        const val BATTLE_FORFEIT = "battle_forfeit"
        const val LIVE_SESSION_CREATED = "live_session_created"
        const val LIVE_SESSION_JOINED = "live_session_joined"
        const val LIVE_SESSION_STARTED = "live_session_started"
        const val LIVE_SESSION_ENDED = "live_session_ended"
        const val BOOKMARK_ADD = "bookmark_add"
        const val BOOKMARK_REMOVE = "bookmark_remove"
        const val NOTE_CREATE = "note_create"
        const val NOTE_DELETE = "note_delete"
        const val QUIZ_DUPLICATED = "quiz_duplicated"
        const val QUIZ_CLONED_TO_SERIES = "quiz_cloned_to_series"
        const val QUIZ_DELETED = "quiz_deleted"
    }

    object Param {
        const val METHOD = "method"           // "phone" | "email"
        const val ITEM_ID = "item_id"         // batch_<id> / test_<id>
        const val ITEM_TYPE = "item_type"     // "batch" | "test"
        const val PRICE = "price"
        const val SCORE = "score"
        const val OUTCOME = "outcome"         // "correct" | "wrong" | "skipped" rollups
        const val CONTENT_TYPE = "content_type" // PDF / VIDEO / TEXT / LIVE
        const val SCREEN_NAME = FirebaseAnalytics.Param.SCREEN_NAME
        const val ERROR_CODE = "error_code"
        const val ERROR_MESSAGE = "error_message"
    }

    // ----- Generic -----------------------------------------------------------

    fun screenView(route: String?) {
        if (route.isNullOrBlank()) return
        fa.logEvent(Event.SCREEN_VIEW, Bundle().apply {
            putString(Param.SCREEN_NAME, route)
        })
    }

    /**
     * Records time spent on a single screen as a custom Analytics
     * event so the dashboard can group time-on-screen by route.
     * Fired by the Navigation destination-changed listener when the
     * user leaves a screen — `route` is the screen they're leaving
     * and `durationMs` is how long they spent there.
     *
     * Sub-second visits (e.g. flicker through a route during a
     * popUpTo() rebuild) are dropped to keep the dashboard signal
     * clean — those aren't real "views" from the user's perspective.
     */
    fun screenTime(route: String?, durationMs: Long) {
        if (route.isNullOrBlank()) return
        if (durationMs < 1000L) return
        // Cap at 30min to bin out backgrounded sessions where the
        // user dropped the app and came back hours later — those
        // would otherwise pollute average-time dashboards. The
        // process-lifecycle observer below (Activity.onStop) clears
        // the timer so this cap mainly catches ANR-like cases.
        val durationSec = (durationMs.coerceAtMost(30 * 60_000L) / 1000L).toInt()
        fa.logEvent("screen_time", Bundle().apply {
            putString(Param.SCREEN_NAME, route)
            putInt("duration_sec", durationSec)
        })
    }

    @Suppress("UNUSED_PARAMETER")
    fun setUserId(userId: String?) {
        fa.setUserId(null)
    }

    fun setUserProperty(key: String, value: String?) {
        fa.setUserProperty(key, value)
    }

    // ----- Auth --------------------------------------------------------------

    fun loginStart(method: String) = log(Event.LOGIN_START, Param.METHOD to method)

    fun loginSuccess(method: String) = log(Event.LOGIN_SUCCESS, Param.METHOD to method)

    fun loginFailure(method: String, message: String?) = log(
        Event.LOGIN_FAILURE,
        Param.METHOD to method,
        Param.ERROR_MESSAGE to message?.take(100)
    )

    // ----- Discovery / commerce ---------------------------------------------

    fun batchView(batchId: String) = log(
        Event.BATCH_VIEW,
        Param.ITEM_ID to batchId,
        Param.ITEM_TYPE to "batch"
    )

    fun contentOpen(contentId: String, contentType: String) = log(
        Event.CONTENT_OPEN,
        Param.ITEM_ID to contentId,
        Param.CONTENT_TYPE to contentType
    )

    fun search(query: String) = log(
        Event.SEARCH,
        FirebaseAnalytics.Param.SEARCH_TERM to query.take(100)
    )

    fun batchEnrollFree(batchId: String) = log(
        Event.BATCH_ENROLL_FREE,
        Param.ITEM_ID to batchId
    )

    fun purchaseStart(itemId: String, price: Double) = log(
        Event.BATCH_PURCHASE_START,
        Param.ITEM_ID to itemId,
        Param.PRICE to price
    )

    fun purchaseSuccess(itemId: String, price: Double) = log(
        Event.PURCHASE_SUCCESS,
        Param.ITEM_ID to itemId,
        Param.PRICE to price
    )

    fun purchaseFailure(itemId: String, price: Double, code: Int?, message: String?) = log(
        Event.PURCHASE_FAILURE,
        Param.ITEM_ID to itemId,
        Param.PRICE to price,
        Param.ERROR_CODE to code,
        Param.ERROR_MESSAGE to message?.take(100)
    )

    // ----- Test engine ------------------------------------------------------

    fun testStart(testId: String) = log(Event.TEST_START, Param.ITEM_ID to testId)

    // ----- Battles ----------------------------------------------------------

    fun battleQueueJoin(testId: String) = log(Event.BATTLE_QUEUE_JOIN, Param.ITEM_ID to testId)

    fun battleMatched(testId: String, battleId: String) = log(
        Event.BATTLE_MATCHED,
        Param.ITEM_ID to testId,
        "battle_id" to battleId
    )

    fun battleCompleted(battleId: String, outcome: String) = log(
        Event.BATTLE_COMPLETED,
        "battle_id" to battleId,
        Param.OUTCOME to outcome
    )

    fun battleForfeit(battleId: String) = log(Event.BATTLE_FORFEIT, "battle_id" to battleId)

    // ----- Live sessions ----------------------------------------------------

    fun liveSessionCreated(sessionId: String, testId: String) = log(
        Event.LIVE_SESSION_CREATED,
        "session_id" to sessionId,
        Param.ITEM_ID to testId
    )

    fun liveSessionJoined(sessionId: String) = log(
        Event.LIVE_SESSION_JOINED,
        "session_id" to sessionId
    )

    fun liveSessionStarted(sessionId: String) = log(
        Event.LIVE_SESSION_STARTED,
        "session_id" to sessionId
    )

    fun liveSessionEnded(sessionId: String, totalQuestions: Int) = log(
        Event.LIVE_SESSION_ENDED,
        "session_id" to sessionId,
        "total_questions" to totalQuestions
    )

    // ----- Personal artefacts ----------------------------------------------

    fun bookmarkAdded(questionId: String) = log(Event.BOOKMARK_ADD, "question_id" to questionId)
    fun bookmarkRemoved(questionId: String) = log(Event.BOOKMARK_REMOVE, "question_id" to questionId)
    fun noteCreated(noteId: String) = log(Event.NOTE_CREATE, "note_id" to noteId)
    fun noteDeleted(noteId: String) = log(Event.NOTE_DELETE, "note_id" to noteId)

    // ----- Creator CRUD ----------------------------------------------------

    fun quizDuplicated(sourceTestId: String, newTestId: String) = log(
        Event.QUIZ_DUPLICATED,
        "source_test_id" to sourceTestId,
        "new_test_id" to newTestId
    )
    fun quizClonedToSeries(sourceTestId: String, newTestId: String, seriesId: String) = log(
        Event.QUIZ_CLONED_TO_SERIES,
        "source_test_id" to sourceTestId,
        "new_test_id" to newTestId,
        "series_id" to seriesId
    )
    fun quizDeleted(testId: String) = log(Event.QUIZ_DELETED, Param.ITEM_ID to testId)

    /**
     * Client-side submission event. The actual score is computed server-side
     * by `submitTestAttempt`; if you want score in Analytics, log it from the
     * post-submit screen (QuizResult) once the server result loads.
     */
    fun quizStorage(cloudWrites: Int, queued: Boolean) = log(
        "quiz_storage", "progress_writes" to cloudWrites, "sync_pending" to queued
    )

    fun testSubmit(testId: String) = log(Event.TEST_SUBMIT, Param.ITEM_ID to testId)

    // ----- Internals --------------------------------------------------------

    private fun log(name: String, vararg params: Pair<String, Any?>) {
        val bundle = Bundle()
        // Only anonymous operational counters. Do not forward identifiers,
        // user input, provider messages or purchase details.
        for ((key, value) in params) {
            when (key) {
                "progress_writes", "total_questions" -> if (value is Int) bundle.putLong(key, value.toLong())
                "sync_pending" -> if (value is Boolean) bundle.putString(key, value.toString())
            }
        }
        fa.logEvent(name, bundle)
    }
}
