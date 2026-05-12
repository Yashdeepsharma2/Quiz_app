package com.studypur.quizx.api.discovery

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

data class ActivityItem(
    val id: String,
    val title: String,
    val type: String, // "BATCH" or "TEST"
    val timestamp: Long = System.currentTimeMillis()
)

object RecentActivityCache {
    private const val PREFS_NAME = "RecentActivityPrefs"
    private const val KEY_RECENT_ACTIVITY = "RecentActivity"
    private const val MAX_ITEMS = 10

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun addActivity(context: Context, item: ActivityItem) {
        val prefs = getPrefs(context)
        val jsonStr = prefs.getString(KEY_RECENT_ACTIVITY, "[]")
        val type = object : TypeToken<MutableList<ActivityItem>>() {}.type
        val list: MutableList<ActivityItem> = Gson().fromJson(jsonStr, type) ?: mutableListOf()

        // Remove existing if it matches ID to move it to the top
        list.removeAll { it.id == item.id }

        list.add(0, item)

        if (list.size > MAX_ITEMS) {
            list.removeAt(list.size - 1)
        }

        prefs.edit().putString(KEY_RECENT_ACTIVITY, Gson().toJson(list)).apply()
    }

    fun getRecentActivity(context: Context): List<ActivityItem> {
        val prefs = getPrefs(context)
        val jsonStr = prefs.getString(KEY_RECENT_ACTIVITY, "[]")
        val type = object : TypeToken<List<ActivityItem>>() {}.type
        return Gson().fromJson(jsonStr, type) ?: emptyList()
    }
}
