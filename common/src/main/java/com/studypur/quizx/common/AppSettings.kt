package com.studypur.quizx.common

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppThemeMode {
    SYSTEM, LIGHT, DARK;

    companion object {
        fun parse(raw: String?): AppThemeMode =
            entries.firstOrNull { it.name == raw } ?: SYSTEM
    }
}

enum class AppLanguageMode(val tag: String?) {
    SYSTEM(null),
    ENGLISH("en"),
    HINDI("hi");

    companion object {
        fun parse(raw: String?): AppLanguageMode =
            entries.firstOrNull { it.name == raw } ?: SYSTEM
    }
}

data class AppSettingsState(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val languageMode: AppLanguageMode = AppLanguageMode.SYSTEM
)

object AppSettings {
    private const val PREFS = "app_settings"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_LANGUAGE_MODE = "language_mode"

    private val state = MutableStateFlow(AppSettingsState())
    @Volatile
    private var loaded = false

    fun observe(context: Context): StateFlow<AppSettingsState> {
        load(context)
        return state.asStateFlow()
    }

    fun current(context: Context): AppSettingsState {
        load(context)
        return state.value
    }

    fun setThemeMode(context: Context, mode: AppThemeMode) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        state.value = state.value.copy(themeMode = mode)
    }

    fun setLanguageMode(context: Context, mode: AppLanguageMode) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_LANGUAGE_MODE, mode.name).apply()
        state.value = state.value.copy(languageMode = mode)
    }

    private fun load(context: Context) {
        if (loaded) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        state.value = AppSettingsState(
            themeMode = AppThemeMode.parse(prefs.getString(KEY_THEME_MODE, null)),
            languageMode = AppLanguageMode.parse(prefs.getString(KEY_LANGUAGE_MODE, null))
        )
        loaded = true
    }
}
