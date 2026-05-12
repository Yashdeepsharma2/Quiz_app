package com.studypur.quizx.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.studypur.quizx.R
import com.studypur.quizx.app.MainActivity

/**
 * Home-screen widget showing the user's current login streak + coin
 * balance. Both values are mirrored into a SharedPreferences slot
 * by the dashboard ViewModel after every load — see
 * [WidgetStateCache.write] — so the widget can render without
 * touching Firestore from its background context (which would need
 * its own AppCheck / auth dance and slow the widget update).
 *
 * Tap → opens the app's MainActivity (deep-link to dashboard handled
 * by the existing route reset logic).
 *
 * Refresh interval is 30 minutes (the framework minimum is
 * 30 min for `updatePeriodMillis`); a same-process tickle from the
 * dashboard load also forces an update via [requestUpdate].
 */
class StreakWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val cache = WidgetStateCache.read(context)
        appWidgetIds.forEach { id ->
            val views = RemoteViews(context.packageName, R.layout.widget_streak)
            views.setTextViewText(R.id.widget_streak_count, cache.streak.toString())
            views.setTextViewText(R.id.widget_coin_count, cache.coins.toString())

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pi = PendingIntent.getActivity(
                context,
                id,
                launchIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            views.setOnClickPendingIntent(R.id.widget_root, pi)

            appWidgetManager.updateAppWidget(id, views)
        }
    }

    companion object {
        /**
         * Forces every installed instance of this widget to redraw
         * with the latest [WidgetStateCache] values. Called from
         * [DashboardViewModel] after a successful load so the widget
         * picks up streak changes without waiting for the 30-minute
         * `updatePeriodMillis` tick.
         */
        fun requestUpdate(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(
                ComponentName(context, StreakWidgetProvider::class.java)
            )
            if (ids.isNotEmpty()) {
                val intent = Intent(context, StreakWidgetProvider::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
                context.sendBroadcast(intent)
            }
        }
    }
}
