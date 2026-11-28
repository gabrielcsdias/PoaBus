package dev.poabus.data

import android.content.Context

enum class ThemeMode { SYSTEM, LIGHT, DARK }

object Prefs {
    private const val FILE = "poabus_prefs"
    private const val KEY_THEME = "theme_mode"

    fun theme(context: Context): ThemeMode {
        val raw = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getString(KEY_THEME, ThemeMode.SYSTEM.name)
        return runCatching { ThemeMode.valueOf(raw ?: ThemeMode.SYSTEM.name) }
            .getOrDefault(ThemeMode.SYSTEM)
    }

    fun setTheme(context: Context, mode: ThemeMode) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME, mode.name)
            .apply()
    }
}
