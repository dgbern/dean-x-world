package com.deanxworld.domain

import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.EngineConfig
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.engine.TimeScale.DAY_MS
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.seed.SeedGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SimulationEngineTest {
    private val engine = SimulationEngine()
    private val config = EngineConfig()
    private fun genesis(seed: Long = 7) = SeedGenerator.genesis(seed, nowRealMs = 0).snapshot

    @Test fun `same seed and delta give identical state`() {
        val a = engine.advance(genesis(), 2_000 * DAY_MS).snapshot
        val b = engine.advance(genesis(), 2_000 * DAY_MS).snapshot
        assertEquals(a, b)
    }

    @Test fun `different seeds diverge`() {
        val a = engine.advance(genesis(1), 2_000 * DAY_MS).snapshot
        val b = engine.advance(genesis(2), 2_000 * DAY_MS).snapshot
        assertNotEquals(a.citizens.map { it.name }, b.citizens.map { it.name })
    }

    @Test fun `split advances equal one big advance`() {
        val whole = engine.advance(genesis(), 1_000 * DAY_MS).snapshot
        val first = engine.advance(genesis(), 400 * DAY_MS).snapshot
        val split = engine.advance(first, 1_000 * DAY_MS).snapshot
        assertEquals(whole, split)
    }

    @Test fun `many small uneven advances equal one big advance`() {
        val target = 3_650 * DAY_MS + 12_345
        val whole = engine.advance(genesis(), target).snapshot
        var s = genesis()
        var t = 0L
        var step = 1L
        while (t < target) {
            t = minOf(target, t + step * 7_919_113L) // odd, non-day-aligned steps
            s = engine.advance(s, t).snapshot
            step++
        }
        assertEquals(whole, s)
    }

    @Test fun `split advances stay identical with seeding, upskilling and prototypes`() {
        // Cap 260 makes the run cross the 90% line, so both seeding and upskilling happen.
        val start = genesis().withCap(260)
        val target = 25 * 365 * DAY_MS + 777
        val whole = engine.advance(start, target)
        var s = start
        var t = 0L
        val trials = ArrayList<com.deanxworld.domain.model.PrototypeTrial>()
        while (t < target) {
            t = minOf(target, t + 211 * DAY_MS + 13_579)
            val r = engine.advance(s, t)
            trials += r.trials
            s = r.snapshot
        }
        assertEquals(whole.snapshot, s)
        assertEquals(whole.trials, trials)
        assertTrue("prototypes rolled", whole.trials.isNotEmpty())
        assertTrue("specialists seeded", whole.snapshot.citizens.any { !it.isSeed })
        assertTrue(whole.snapshot.citizens.size <= 260)
    }

    @Test fun `attention bandwidth is never exceeded and nobody idles`() {
        var s = genesis()
        repeat(40) { i ->
            s = engine.advance(s, (i + 1) * 97 * DAY_MS).snapshot
            assertBandwidth(s)
        }
    }

    private fun assertBandwidth(s: WorldSnapshot) {
        val projects = s.projects.associateBy { it.id }
        val perCitizen = s.assignments.groupBy { it.citizenId }
        for (c in s.citizens) {
            val list = perCitizen[c.id].orEmpty()
            val research = list.count { projects.getValue(it.projectId).kind != ProjectKind.ARCHIVE }
            val archive = list.count { projects.getValue(it.projectId).kind == ProjectKind.ARCHIVE }
            assertTrue("citizen ${c.id} over bandwidth", research <= c.focusBandwidth)
            assertTrue("citizen ${c.id} idle", list.isNotEmpty())
            if (research >= c.focusBandwidth) assertEquals(0, archive)
        }
        s.assignments.groupBy { it.projectId }.forEach { (pid, list) ->
            val p = projects.getValue(pid)
            assertEquals(ProjectStatus.ACTIVE, p.status)
            assertTrue(list.size <= p.maxAssignees)
        }
        // Phase 6A: civic works are their own stream and don't take research slots.
        val active = s.projects.count {
            it.status == ProjectStatus.ACTIVE && it.kind != ProjectKind.ARCHIVE && !it.title.startsWith(com.deanxworld.domain.engine.CivicPlanner.CIVIC_PREFIX) &&
                // Phase 8A: free-will builds are the people's own stream too (at most two at a time).
                !it.title.startsWith(com.deanxworld.domain.engine.FreeWillPlanner.PREFIX)
        }
        assertTrue(active <= config.maxConcurrentResearch)
    }

    @Test fun `autonomous R&D unlocks the tree in prerequisite order`() {
        // 20 real days ≈ 55 in-world years.
        val result = engine.advanceReal(genesis(), 20 * 24 * 3_600_000L)
        val s = result.snapshot
        val unlocked = s.techStates.filter { it.status == TechStatus.UNLOCKED }.associateBy { it.techId }
        val early = TechCatalog.nodes.filter { it.era <= 2 }
        assertTrue("whole Eras 0-2 tree unlocked", early.all { it.id in unlocked })
        for (node in TechCatalog.nodes.filter { it.id in unlocked }) {
            val at = unlocked.getValue(node.id).unlockedAtWorldMs!!
            for (p in node.prerequisites) assertTrue(unlocked.getValue(p).unlockedAtWorldMs!! <= at)
        }
        assertTrue(s.world.currentEra >= 2)
        assertTrue(result.events.any { it.type == SimEventType.ERA_ADVANCED })
        assertTrue(s.citizens.all { it.skillLevel > 1 })
    }

    @Test fun `first unlock happens within the first real day but not instantly`() {
        val hour = 3_600_000L
        val oneHour = engine.advanceReal(genesis(), hour).snapshot
        assertEquals(0, oneHour.techStates.count { it.status == TechStatus.UNLOCKED })
        val oneDay = engine.advanceReal(genesis(), 24 * hour).snapshot
        assertTrue(oneDay.techStates.count { it.status == TechStatus.UNLOCKED } >= 8)
    }

    @Test fun `advancing to the past or present is a no-op on time`() {
        val g = engine.advance(genesis(), 10 * DAY_MS).snapshot
        val back = engine.advance(g, 0).snapshot
        assertEquals(g.world.worldTimeMs, back.world.worldTimeMs)
        assertEquals(g, back)
    }
}
