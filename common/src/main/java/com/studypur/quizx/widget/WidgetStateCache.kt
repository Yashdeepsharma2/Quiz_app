package com.studypur.quizx.widget

import android.content.Context

/**
 * SharedPreferences-backed mirror of the gamification values the
 * widget needs. Decoupled from Firestore on purpose — the widget
 * runs in a background process / restricted context and shouldn't
 * try to do its own auth + AppCheck dance.
 *
 * Single writer (the dashboard ViewModel after a successful load);
 * single reader (the widget provider on update).
 */
object WidgetStateCache {

    var onChanged: (Context) -> Unit = {}

    private const val PREFS = "quizx_widget_state"
    private const val KEY_STREAK = "streak"
    private const val KEY_COINS = "coins"

    data class Snapshot(val streak: Int, val coins: Int)

    fun read(context: Context): Snapshot {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return Snapshot(
            streak = prefs.getInt(KEY_STREAK, 0),
            coins = prefs.getInt(KEY_COINS, 0)
        )
    }

    fun write(context: Context, streak: Int, coins: Int) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_STREAK, streak)
            .putInt(KEY_COINS, coins)
            .apply()
        onChanged(context.applicationContext)
    }
}
