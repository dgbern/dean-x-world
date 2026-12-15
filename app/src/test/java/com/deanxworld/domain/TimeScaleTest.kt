package com.deanxworld.domain

import com.deanxworld.domain.engine.TimeScale
import org.junit.Assert.assertEquals
import org.junit.Test

class TimeScaleTest {
    private val hour = 3_600_000L

    @Test fun `one real hour is about 41_67 world days`() {
        val days = TimeScale.realToWorldMs(hour).toDouble() / TimeScale.DAY_MS
        assertEquals(41.67, days, 0.01)
    }

    @Test fun `one real day is about 2_74 world years`() {
        val years = TimeScale.realToWorldMs(24 * hour).toDouble() / TimeScale.YEAR_MS
        assertEquals(2.74, years, 0.01)
    }

    @Test fun `negative real delta clamps to zero`() {
        assertEquals(0L, TimeScale.realToWorldMs(-5_000))
    }

    @Test fun `calendar is one-based`() {
        assertEquals(1L to 1L, TimeScale.calendar(0))
        assertEquals(2L to 1L, TimeScale.calendar(TimeScale.YEAR_MS))
        assertEquals("Year 1, Day 11", TimeScale.formatWorld(10 * TimeScale.DAY_MS))
    }
}
