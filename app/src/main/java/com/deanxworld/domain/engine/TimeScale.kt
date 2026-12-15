package com.deanxworld.domain.engine

/** Real ↔ in-world time conversion and calendar math. */
object TimeScale {
    const val DEFAULT_SCALE = 1000
    const val DAY_MS = 86_400_000L
    const val DAYS_PER_YEAR = 365L
    const val YEAR_MS = DAY_MS * DAYS_PER_YEAR

    /** Elapsed real time converted to world time. Negative deltas (clock moved back) clamp to 0. */
    fun realToWorldMs(realDeltaMs: Long, scale: Int = DEFAULT_SCALE): Long =
        if (realDeltaMs <= 0) 0 else realDeltaMs * scale

    fun worldDay(worldTimeMs: Long): Long = worldTimeMs / DAY_MS

    /** 1-based year and day-of-year, e.g. "Year 3, Day 120". */
    fun calendar(worldTimeMs: Long): Pair<Long, Long> {
        val day = worldDay(worldTimeMs)
        return (day / DAYS_PER_YEAR + 1) to (day % DAYS_PER_YEAR + 1)
    }

    fun formatWorld(worldTimeMs: Long): String {
        val (y, d) = calendar(worldTimeMs)
        return "Year $y, Day $d"
    }

    fun formatWorldSpan(worldMs: Long): String {
        val days = worldMs / DAY_MS
        if (days == 0L) return "${worldMs / 3_600_000L} hours"
        if (days == 1L) return "1 day"
        return if (days >= DAYS_PER_YEAR) "%.2f years".format(days.toDouble() / DAYS_PER_YEAR) else "$days days"
    }

    fun formatRealSpan(realMs: Long): String {
        val s = realMs / 1000
        return when {
            s >= 86_400 -> "${s / 86_400}d ${(s % 86_400) / 3600}h"
            s >= 3600 -> "${s / 3600}h ${(s % 3600) / 60}m"
            s >= 60 -> "${s / 60}m ${s % 60}s"
            else -> "${s}s"
        }
    }
}
