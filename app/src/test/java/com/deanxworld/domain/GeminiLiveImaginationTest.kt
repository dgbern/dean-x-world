package com.deanxworld.domain

import com.deanxworld.data.imagination.GeminiImaginationMind
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.imagination.ImaginationStore
import com.deanxworld.domain.model.TechState
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.seed.SeedGenerator
import com.deanxworld.domain.usecase.ImaginationUseCase
import com.deanxworld.domain.usecase.WorldSession
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Manual check of the Phase 8B imagination mind against the real Gemini API: skipped unless
 * RUN_GEMINI_LIVE=1. Reads the key from local.properties at run time (never from source).
 * Three thoughts; prints each outcome, the idea and its latency.
 */
class GeminiLiveImaginationTest {
    @Test fun liveThoughts() = runBlocking {
        assumeTrue(System.getenv("RUN_GEMINI_LIVE") == "1")
        val key = File("../local.properties").readLines().firstOrNull { it.startsWith("GEMINI_API_KEY=") }?.substringAfter('=')?.trim()
        assumeTrue(!key.isNullOrBlank())
        val repo = InMemoryWorldRepository()
        val clock = FakeClock(1_800_000_000_000L)
        val session = WorldSession(repo, SimulationEngine(), clock, InMemoryCommandRepository())
        val g = SeedGenerator.genesis(seed = 1797320969088L, nowRealMs = clock.now, population = 390).snapshot
        repo.replaceWorld(g.copy(techStates = TechCatalog.nodes.map { TechState(it.id, TechStatus.UNLOCKED, 0L) }), emptyList())
        val store = ImaginationStore.InMemory()
        val uc = ImaginationUseCase(session, { GeminiImaginationMind(key!!) }, store)
        repeat(3) { i ->
            clock.now += 10 * 60_000L
            if (i == 2) { // make room for the third idea
                val s = repo.snapshot!!
                repo.replaceWorld(s.copy(creations = com.deanxworld.domain.model.CreationState()), emptyList())
            }
            val t0 = System.nanoTime()
            val o = uc.think(manual = true)
            val ms = (System.nanoTime() - t0) / 1_000_000
            val c = repo.snapshot!!.creations
            println("[$ms ms] ${o::class.simpleName}: ${o.note}")
            (c.creations.lastOrNull()?.let { "  ${it.title} | ${it.summary} | rules ${it.rules.map { r -> r.describe() }} | ${it.blueprint.primitives.size} shapes, ${it.blueprint.palette}" }
                ?: c.terrain.lastOrNull()?.let { "  terrain ${it.name} ${it.kind}" } ?: c.culture.lastOrNull()?.let { "  culture ${it.name} ${it.type}" })?.let(::println)
        }
    }
}
