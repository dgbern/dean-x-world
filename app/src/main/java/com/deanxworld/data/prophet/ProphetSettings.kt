package com.deanxworld.data.prophet

import android.content.Context
import com.deanxworld.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Where the Prophet's Gemini key comes from: an override typed on the Debug screen (kept in
 * private app storage, excluded from backups) or else BuildConfig.GEMINI_API_KEY from the
 * gitignored local.properties. Also the on/off switch for the remote Prophet.
 */
class ProphetSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    data class State(val enabled: Boolean, val hasOverride: Boolean, val hasBuiltInKey: Boolean, val keyHint: String)

    private val _state = MutableStateFlow(read())
    val state: StateFlow<State> = _state

    fun apiKey(): String? = (prefs.getString(KEY_OVERRIDE, null)?.takeIf { it.isNotBlank() } ?: BuildConfig.GEMINI_API_KEY)
        .takeIf { it.isNotBlank() }

    fun enabled(): Boolean = prefs.getBoolean(KEY_ENABLED, true)

    fun setEnabled(on: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, on).apply()
        _state.value = read()
    }

    fun setOverride(key: String?) {
        prefs.edit().apply { if (key.isNullOrBlank()) remove(KEY_OVERRIDE) else putString(KEY_OVERRIDE, key.trim()) }.apply()
        _state.value = read()
    }

    private fun read(): State {
        val override = prefs.getString(KEY_OVERRIDE, null)?.takeIf { it.isNotBlank() }
        val key = override ?: BuildConfig.GEMINI_API_KEY
        return State(
            enabled = prefs.getBoolean(KEY_ENABLED, true),
            hasOverride = override != null,
            hasBuiltInKey = BuildConfig.GEMINI_API_KEY.isNotBlank(),
            keyHint = if (key.length >= 4) "…" + key.takeLast(4) else "none",
        )
    }

    companion object {
        const val FILE = "prophet_settings"
        private const val KEY_OVERRIDE = "gemini_api_key_override"
        private const val KEY_ENABLED = "gemini_enabled"
    }
}
