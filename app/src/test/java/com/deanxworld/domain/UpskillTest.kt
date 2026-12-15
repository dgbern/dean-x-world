package com.deanxworld.domain

import com.deanxworld.domain.catalog.RoleCatalog
import com.deanxworld.domain.catalog.SynthesisCatalog.ENGINEER
import com.deanxworld.domain.engine.EngineConfig
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.engine.TimeScale.DAY_MS
import com.deanxworld.domain.model.NeedStatus
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.seed.SeedGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Above 90% of the cap, needs are met by upskilling, never by new citizens. */
class UpskillTest {
    private val engine = SimulationEngine()
    private val config = EngineConfig()
    private fun genesis() = SeedGenerator.genesis(7, nowRealMs = 0).snapshot.withLevel(6).withCap(210)

    @Test fun `missing role near the cap cross-trains the two best parent-role citizens`() {
        val r = engine.advance(genesis().withNeeds(ENGINEER), 30 * DAY_MS)
        val s = r.snapshot
        assertEquals(200, s.citizens.size)
        val engineers = s.citizens.filter { it.roleId == ENGINEER }
        assertEquals(config.crossTrainCount, engineers.size)
        assertTrue(engineers.all { it.isSeed }) // existing citizens, retrained
        assertEquals(NeedStatus.UPSKILLED, s.needs.single().status)
        assertTrue(r.events.any { it.type == SimEventType.CITIZEN_UPSKILLED })
        assertTrue(s.roles.any { it.id == ENGINEER })
    }

    @Test fun `existing holders of the role get one level of XP`() {
        // Make the first two Thinkers engineers already.
        val base = genesis().let { g ->
            val ids = g.citizens.filter { it.roleId == RoleCatalog.THINKER }.take(2).map { it.id }.toSet()
            g.copy(citizens = g.citizens.map { if (it.id in ids) it.copy(roleId = ENGINEER) else it })
        }
        val control = engine.advance(base, 30 * DAY_MS).snapshot
        val upskilled = engine.advance(base.withNeeds(ENGINEER), 30 * DAY_MS).snapshot
        assertEquals(200, upskilled.citizens.size)
        val before = control.citizens.associateBy { it.id }
        for (c in upskilled.citizens.filter { it.roleId == ENGINEER }) {
            assertEquals(before.getValue(c.id).skillXp + config.xpPerLevel * c.skillLevel, c.skillXp)
        }
    }
}
