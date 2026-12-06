package com.personal.freellm.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Look & feel plus the user's custom instructions for the agent. */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)

    /** "system", "light" or "dark". */
    var themeMode by mutableStateOf(prefs.getString("theme_mode", "system") ?: "system")
        private set
    var dynamicColor by mutableStateOf(prefs.getBoolean("dynamic_color", true))
        private set
    var customInstructions by mutableStateOf(prefs.getString("custom_instructions", "") ?: "")
        private set

    fun updateThemeMode(mode: String) {
        themeMode = mode
        prefs.edit().putString("theme_mode", mode).apply()
    }

    fun updateDynamicColor(on: Boolean) {
        dynamicColor = on
        prefs.edit().putBoolean("dynamic_color", on).apply()
    }

    fun updateCustomInstructions(text: String) {
        customInstructions = text
        prefs.edit().putString("custom_instructions", text).apply()
    }
}
