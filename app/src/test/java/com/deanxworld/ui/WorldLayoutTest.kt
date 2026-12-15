package com.deanxworld.ui

import com.deanxworld.domain.FakeClock
import com.deanxworld.domain.InMemoryCommandRepository
import com.deanxworld.domain.InMemoryWorldRepository
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.usecase.AdvanceUseCase
import com.deanxworld.domain.usecase.CatchUpUseCase
import com.deanxworld.domain.usecase.IssueCommandUseCase
import com.deanxworld.domain.usecase.WorldSession
import com.deanxworld.ui.world.WorldLayout
import com.deanxworld.ui.world.Zone
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldLayoutTest {
    private val repo = InMemoryWorldRepository()
    private val session = WorldSession(repo, SimulationEngine(), FakeClock(1_700_000_000_000L), InMemoryCommandRepository())

    @Test fun `every citizen gets one walker and decreed buildings get a site`() = runTest {
        CatchUpUseCase(session)()
        AdvanceUseCase(session)(2 * 365 * TimeScale.DAY_MS)
        val r = IssueCommandUseCase(session)("Build a sanctuary")
        val layout = WorldLayout.of(r.snapshot)
        assertEquals(r.snapshot.citizens.size, layout.walkers.size)
        assertEquals(r.snapshot.citizens.map { it.id }.toSet(), layout.walkers.map { it.citizenId }.toSet())
        val site = layout.sites.single()
        assertEquals("Sanctuary", site.title)
        val builders = r.snapshot.assignments.filter { it.projectId == site.projectId }.map { it.citizenId }.toSet()
        assertTrue(builders.isNotEmpty())
        assertTrue(layout.walkers.filter { it.citizenId in builders }.all { it.cx == site.x && it.cy == site.y })
        // Researchers are in a district, not all at the sanctuary.
        assertTrue(layout.teamCount.keys.any { it != Zone.SANCTUARY })
    }

    @Test fun `layout is deterministic`() = runTest {
        CatchUpUseCase(session)()
        val s = repo.snapshot!!
        assertEquals(WorldLayout.of(s), WorldLayout.of(s))
    }

    @Test fun `prototypes go to the test area`() {
        assertEquals(Zone.PROTOTYPE_AREA, WorldLayout.zoneFor(ProjectKind.PROTOTYPE, "MAKER"))
        assertEquals(Zone.MAKER_YARDS, WorldLayout.zoneFor(ProjectKind.RESEARCH, "MAKER"))
        assertEquals(Zone.RESEARCH_HUB, WorldLayout.zoneFor(ProjectKind.RESEARCH, "THINKER"))
    }

    @Test fun `layout of a big world is quick`() = runTest {
        CatchUpUseCase(session)()
        val s = repo.snapshot!!
        val t0 = System.nanoTime()
        repeat(20) { WorldLayout.of(s) }
        val ms = (System.nanoTime() - t0) / 1_000_000 / 20
        assertTrue("layout took $ms ms", ms < 16)
    }
}
