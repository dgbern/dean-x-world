package com.deanxworld.domain.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Phase 7: what the sky is doing over the island today (a visual state; the grid uses [Weather.rolling]). */
enum class WeatherKind(val label: String) { CLEAR("Clear"), RAIN("Rain"), WINDY("Windy") }

/** Thirty-day averages, 0..1000 each, and what they add to the grid. */
data class WeatherAvg(val rain: Int, val wind: Int, val sun: Int) {
    /** Extra hydro output from a wet month: 0..[Weather.MAX_DAM_BONUS_PCT] %. */
    val damBonusPct get() = rain * Weather.MAX_DAM_BONUS_PCT / 1_000
    /** Wind and sun above the renewables' guaranteed floor: 0..[Weather.MAX_RENEWABLE_BONUS_PCT] %. */
    val renewableBonusPct get() = (wind + sun) / 2 * Weather.MAX_RENEWABLE_BONUS_PCT / 1_000

    companion object { val CALM = WeatherAvg(0, 0, 0) }
}

/**
 * Phase 7 (DESIGN.md §12.D): weather is a pure function of the world's seed and the day, so the
 * engine stores nothing, catch-up costs nothing, and the island shows the same sky the grid used.
 * Weather only ever adds to the grid (rain for the dam, wind and sun for renewables), from a
 * 30-day rolling average, so it can neither cause a shortage nor make one flap on and off.
 */
object Weather {
    const val SPELL_DAYS = 2L
    const val WINDOW_DAYS = 30
    const val MAX_DAM_BONUS_PCT = 15
    const val MAX_RENEWABLE_BONUS_PCT = 40

    private fun noise(seed: Long, spell: Long, salt: Long): Int {
        var z = seed xor (spell * -0x61c8864680b583ebL) xor salt
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        z = z xor (z ushr 31)
        return ((z ushr 40) % 1_000).toInt()
    }

    private fun season(day: Long) = 2 * PI * (Math.floorMod(day, 365L)) / 365.0

    /** 0..1000: the wet season peaks mid-year; spells of [SPELL_DAYS] days. */
    fun rain(seed: Long, day: Long): Int {
        val spell = Math.floorDiv(day, SPELL_DAYS)
        return (300 + 250 * sin(season(day) - PI / 2) + (noise(seed, spell, 0x5241494EL) - 500) * 0.8).toInt().coerceIn(0, 1_000)
    }

    /** 0..1000: windiest at the turn of the seasons. */
    fun wind(seed: Long, day: Long): Int {
        val spell = Math.floorDiv(day, SPELL_DAYS)
        return (350 + 200 * cos(2 * season(day)) + (noise(seed, spell, 0x57494E44L) - 500) * 0.7).toInt().coerceIn(0, 1_000)
    }

    fun kind(seed: Long, day: Long): WeatherKind {
        val r = rain(seed, day)
        return when {
            r >= RAIN_AT -> WeatherKind.RAIN
            wind(seed, day) >= WINDY_AT -> WeatherKind.WINDY
            else -> WeatherKind.CLEAR
        }
    }

    /** Whether it rained in the last few days (Builders and Engineers check drains and bridges after rain). */
    fun rainedRecently(seed: Long, day: Long, days: Int = 3): Boolean = (0 until days).any { kind(seed, day - it) == WeatherKind.RAIN }

    /**
     * The grid reads weather once per 30-day review period (the average of the 30 days before it),
     * so supply is constant between reviews and split advances stay identical.
     */
    fun gridDay(day: Long): Long = Math.floorDiv(day, WINDOW_DAYS.toLong()) * WINDOW_DAYS

    fun forGrid(seed: Long, day: Long): WeatherAvg = rolling(seed, gridDay(day))

    /** The last [WINDOW_DAYS] days, averaged: changes slowly, by design. */
    fun rolling(seed: Long, day: Long): WeatherAvg {
        var r = 0
        var w = 0
        for (d in day - WINDOW_DAYS + 1..day) { r += rain(seed, d); w += wind(seed, d) }
        r /= WINDOW_DAYS
        w /= WINDOW_DAYS
        return WeatherAvg(r, w, (1_000 - r).coerceIn(0, 1_000))
    }

    const val RAIN_AT = 620
    const val WINDY_AT = 640
}
