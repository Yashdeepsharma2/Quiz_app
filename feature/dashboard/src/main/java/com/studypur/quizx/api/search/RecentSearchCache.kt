package com.studypur.quizx.api.search

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

object RecentSearchCache {
    private const val PREFS_NAME = "RecentSearchPrefs"
    private const val KEY_RECENT_SEARCHES = "RecentSearches"
    private const val MAX_SEARCHES = 5

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun addSearchQuery(context: Context, query: String) {
        if (query.isBlank()) return

        val prefs = getPrefs(context)
        val jsonStr = prefs.getString(KEY_RECENT_SEARCHES, "[]")
        val type = object : TypeToken<MutableList<String>>() {}.type
        val list: MutableList<String> = Gson().fromJson(jsonStr, type) ?: mutableListOf()

        list.remove(query)
        list.add(0, query)

        if (list.size > MAX_SEARCHES) {
            list.removeAt(list.size - 1)
        }

        prefs.edit().putString(KEY_RECENT_SEARCHES, Gson().toJson(list)).apply()
    }

    fun getRecentSearches(context: Context): List<String> {
        val prefs = getPrefs(context)
        val jsonStr = prefs.getString(KEY_RECENT_SEARCHES, "[]")
        val type = object : TypeToken<List<String>>() {}.type
        return Gson().fromJson(jsonStr, type) ?: emptyList()
    }

    /**
     * Removes a single entry from the recent-searches list. Used when
     * the user taps the X on a recent-search chip. Idempotent: a
     * remove of an entry that's already gone is a no-op.
     */
    fun removeSearchQuery(context: Context, query: String) {
        if (query.isBlank()) return
        val prefs = getPrefs(context)
        val jsonStr = prefs.getString(KEY_RECENT_SEARCHES, "[]")
        val type = object : TypeToken<MutableList<String>>() {}.type
        val list: MutableList<String> = Gson().fromJson(jsonStr, type) ?: mutableListOf()
        if (list.remove(query)) {
            prefs.edit().putString(KEY_RECENT_SEARCHES, Gson().toJson(list)).apply()
        }
    }

    /** Clears the entire recent-searches list (used by "Clear all"). */
    fun clearAll(context: Context) {
        getPrefs(context).edit().remove(KEY_RECENT_SEARCHES).apply()
    }
}
