package com.deanxworld.domain

import com.deanxworld.domain.catalog.RoleCatalog
import com.deanxworld.domain.catalog.SynthesisCatalog.ARCHITECT
import com.deanxworld.domain.catalog.SynthesisCatalog.ENGINEER
import com.deanxworld.domain.catalog.SynthesisCatalog.MATHEMATICIAN
import com.deanxworld.domain.catalog.SynthesisCatalog.PHYSICIST
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.engine.TimeScale.DAY_MS
import com.deanxworld.domain.model.NeedStatus
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.seed.SeedGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SynthesisPlannerTest {
    private val engine = SimulationEngine()
    private fun genesis(seed: Long = 7) = SeedGenerator.genesis(seed, nowRealMs = 0).snapshot
    private fun review(s: WorldSnapshot) = engine.advance(s, s.world.worldTimeMs + 30 * DAY_MS)
    private fun need(s: WorldSnapshot, roleId: String) = s.needs.single { it.roleId == roleId }

    @Test fun `need waits while parents are below level 5`() {
        val r = review(genesis().withNeeds(ENGINEER))
        assertEquals(NeedStatus.PENDING, need(r.snapshot, ENGINEER).status)
        assertEquals(200, r.snapshot.citizens.size)
    }

    @Test fun `ready parents seed a cohort of 10 and keep their roles`() {
        val start = genesis().withLevel(6).withNeeds(ENGINEER)
        val r = review(start)
        val s = r.snapshot
        val engineers = s.citizens.filter { it.roleId == ENGINEER }
        assertEquals(10, engineers.size)
        assertEquals(210, s.citizens.size)
        assertEquals(NeedStatus.SEEDED, need(s, ENGINEER).status)
        // Parents keep their roles: every seed is still in its original discipline.
        for (role in RoleCatalog.seedRoles) {
            assertEquals(
                start.citizens.count { it.roleId == role.id },
                s.citizens.count { it.roleId == role.id && it.isSeed },
            )
        }
        val byId = s.citizens.associateBy { it.id }
        for (e in engineers) {
            assertTrue(!e.isSeed)
            assertTrue(e.skillLevel >= 3) // half of the parents' average level (6), before any level-ups
            assertEquals(RoleCatalog.THINKER, byId.getValue(e.parentCitizenAId!!).roleId)
            assertEquals(RoleCatalog.MAKER, byId.getValue(e.parentCitizenBId!!).roleId)
        }
        assertTrue(s.roles.any { it.id == ENGINEER && it.tier == 1 })
        assertTrue(r.events.any { it.type == SimEventType.SPECIALIST_SEEDED })
    }

    @Test fun `at most two cohorts per review`() {
        val s = review(genesis().withLevel(6).withNeeds(ENGINEER, ARCHITECT, MATHEMATICIAN)).snapshot
        assertEquals(220, s.citizens.size)
        assertEquals(NeedStatus.PENDING, need(s, MATHEMATICIAN).status)
        val next = review(s).snapshot
        assertEquals(NeedStatus.SEEDED, need(next, MATHEMATICIAN).status)
        assertEquals(230, next.citizens.size)
    }

    @Test fun `cohort is trimmed to the room under 90 percent of the cap`() {
        // Cap 230 -> seeding stops at 207, so only 7 fit.
        val s = review(genesis().withLevel(6).withCap(230).withNeeds(ENGINEER)).snapshot
        assertEquals(207, s.citizens.size)
    }

    @Test fun `a tier 2 need raises needs for its missing parents first`() {
        val s = review(genesis().withLevel(6).withNeeds(PHYSICIST)).snapshot
        // Physicist = Natural Philosopher + Mathematician; both get seeded this review.
        assertEquals(NeedStatus.PENDING, need(s, PHYSICIST).status)
        assertEquals(NeedStatus.SEEDED, need(s, "NATURAL_PHILOSOPHER").status)
        assertEquals(NeedStatus.SEEDED, need(s, MATHEMATICIAN).status)
    }

    @Test fun `population never exceeds the cap over decades`() {
        var s = genesis().withCap(250)
        repeat(40) {
            s = engine.advance(s, s.world.worldTimeMs + 365 * DAY_MS).snapshot
            assertTrue("population ${s.citizens.size}", s.citizens.size <= 250)
        }
    }

    @Test fun `the default world seeds specialists on its own within 20 years`() {
        val s = engine.advance(genesis(), 20 * 365 * DAY_MS).snapshot
        assertTrue(s.citizens.count { !it.isSeed } > 0)
        assertTrue(s.citizens.size <= s.world.populationCap)
    }
}
