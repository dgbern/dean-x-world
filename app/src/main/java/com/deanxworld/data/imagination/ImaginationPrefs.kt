package com.deanxworld.data.imagination

import android.content.Context
import com.deanxworld.domain.imagination.ImaginationBudget
import com.deanxworld.domain.imagination.ImaginationStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Phase 8B: the imagination mind's switch, daily limit and today's count, in private app preferences (no Room). */
class ImaginationPrefs(context: Context) : ImaginationStore {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<ImaginationBudget> = _state

    override fun read(): ImaginationBudget = _state.value

    override fun write(b: ImaginationBudget) {
        prefs.edit()
            .putBoolean("enabled", b.enabled).putInt("limit", b.dailyLimit).putInt("used", b.usedToday).putString("day", b.dayKey)
            .putLong("rest", b.restUntilMs).putLong("last", b.lastThoughtMs).putString("outcome", b.lastOutcome)
            .apply()
        _state.value = b
    }

    private fun load() = ImaginationBudget(
        enabled = prefs.getBoolean("enabled", true),
        dailyLimit = prefs.getInt("limit", ImaginationBudget.DEFAULT_LIMIT).coerceIn(0, ImaginationBudget.MAX_LIMIT),
        usedToday = prefs.getInt("used", 0),
        dayKey = prefs.getString("day", "") ?: "",
        restUntilMs = prefs.getLong("rest", 0),
        lastThoughtMs = prefs.getLong("last", 0),
        lastOutcome = prefs.getString("outcome", null),
    )

    companion object { const val FILE = "imagination_settings" }
}
