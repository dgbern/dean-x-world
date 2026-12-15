package com.deanxworld.domain

import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.seed.SeedGenerator
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.TimeSource

/** CLAUDE.md rule 3: catch-up must take under 500 ms even for days of offline time. */
class PerformanceTest {
    private val engine = SimulationEngine()
    private val sevenRealDays = 7 * 24 * 3_600_000L

    private fun timeCatchUp(population: Int): Long {
        val g = SeedGenerator.genesis(seed = 99, nowRealMs = 0, population = population).snapshot
        engine.advanceReal(g, sevenRealDays) // JIT warm-up
        val mark = TimeSource.Monotonic.markNow()
        engine.advanceReal(g, sevenRealDays)
        return mark.elapsedNow().inWholeMilliseconds
    }

    @Test fun `seven real days offline at 200 citizens is under 500 ms`() {
        val ms = timeCatchUp(200)
        println("7-day catch-up, 200 citizens: $ms ms")
        assertTrue("took $ms ms", ms < 500)
    }

    @Test fun `seven real days offline from a 20-year Phase 2 world is under 500 ms`() {
        // A mature world with seeded specialists, needs and prototype retries in play.
        val g = SeedGenerator.genesis(seed = 99, nowRealMs = 0).snapshot
        val mature = engine.advance(g, 20 * 365 * 86_400_000L).snapshot
        engine.advanceReal(mature, sevenRealDays) // JIT warm-up
        val mark = TimeSource.Monotonic.markNow()
        engine.advanceReal(mature, sevenRealDays)
        val ms = mark.elapsedNow().inWholeMilliseconds
        println("7-day catch-up from a 20-year world: $ms ms")
        assertTrue("took $ms ms", ms < 500)
    }

    @Test fun `seven real days offline at 2000 citizens is under 500 ms`() {
        val ms = timeCatchUp(2000)
        println("7-day catch-up, 2000 citizens: $ms ms")
        assertTrue("took $ms ms", ms < 500)
    }
}
