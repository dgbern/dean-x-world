package com.deanxworld.domain

import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.RndPlanner
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.CommandIntent
import com.deanxworld.domain.model.CommandStatus
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectOrigin
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.usecase.AdvanceUseCase
import com.deanxworld.domain.usecase.ArtifactUseCase
import com.deanxworld.domain.usecase.CatchUpUseCase
import com.deanxworld.domain.usecase.IssueCommandUseCase
import com.deanxworld.domain.usecase.WorldSession
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DecreeTest {
    private val clock = FakeClock(1_700_000_000_000L)
    private val repo = InMemoryWorldRepository()
    private val commands = InMemoryCommandRepository()
    private val session = WorldSession(repo, SimulationEngine(), clock, commands)
    private val catchUp = CatchUpUseCase(session)
    private val advance = AdvanceUseCase(session)
    private val issue = IssueCommandUseCase(session)
    private val year = 365 * TimeScale.DAY_MS

    @Test fun `research decree opens the target's open prerequisites at command priority`() = runTest {
        catchUp()
        val r = issue("Research steam power")
        assertEquals(CommandIntent.RESEARCH, r.command.intent)
        assertEquals(CommandStatus.ACTIVE, r.command.status)
        val decreed = r.snapshot.projects.filter { it.status == ProjectStatus.ACTIVE && it.origin == ProjectOrigin.USER_COMMAND }
        assertTrue("some decreed research must start", decreed.isNotEmpty())
        assertTrue(decreed.all { it.priority == RndPlanner.DECREE_PRIORITY })
        // Every decreed project is a prerequisite path to Steam Power.
        val path = HashSet<String>()
        fun walk(id: String) { if (path.add(id)) TechCatalog.byId.getValue(id).prerequisites.forEach(::walk) }
        walk("STEAM_POWER")
        assertTrue(decreed.all { it.techId in path })
        // Decreed projects are staffed immediately.
        assertTrue(decreed.all { p -> r.snapshot.assignments.any { it.projectId == p.id } })
        assertTrue(repo.events.value.any { it.type == SimEventType.COMMAND_ISSUED })
    }

    @Test fun `research decree is fulfilled once the tech is unlocked`() = runTest {
        catchUp()
        issue("Research writing")
        var years = 0
        while (commands.all.value.single().status == CommandStatus.ACTIVE && years < 40) {
            advance(year)
            years++
        }
        val c = commands.all.value.single()
        assertEquals(CommandStatus.COMPLETED, c.status)
        assertEquals(TechStatus.UNLOCKED, repo.snapshot!!.techStates.single { it.techId == "WRITING" }.status)
        assertTrue(repo.events.value.any { it.type == SimEventType.COMMAND_COMPLETED })
        assertTrue("focus is cleared after fulfilment", repo.snapshot!!.focusTechIds.isEmpty())
    }

    @Test fun `decreed research arrives sooner on average`() = runTest {
        // Same seeds and time, with and without the decree; compare the unlock day.
        suspend fun unlockDay(seed: Long, tech: String, withDecree: Boolean): Long {
            val r = InMemoryWorldRepository()
            val s = WorldSession(r, SimulationEngine(), FakeClock(seed), InMemoryCommandRepository())
            CatchUpUseCase(s)()
            if (withDecree) IssueCommandUseCase(s)("Research ${TechCatalog.byId.getValue(tech).name}")
            AdvanceUseCase(s)(60 * year)
            return r.snapshot!!.techStates.single { it.techId == tech }.unlockedAtWorldMs ?: Long.MAX_VALUE / 8
        }
        val seeds = (1L..6L).map { 1_700_000_000_000L + it * 7_919 }
        for (tech in listOf("STEAM_POWER", "UNIVERSITIES")) {
            val decreed = seeds.sumOf { unlockDay(it, tech, true) / TimeScale.DAY_MS }
            val free = seeds.sumOf { unlockDay(it, tech, false) / TimeScale.DAY_MS }
            println("$tech: decreed ${decreed / seeds.size} d vs free ${free / seeds.size} d")
            assertTrue("$tech decreed $decreed vs free $free", decreed < free)
        }
    }

    @Test fun `build decree creates a construction project that is staffed and completes`() = runTest {
        catchUp()
        val r = issue("Build a sanctuary")
        val p = r.snapshot.projects.single { it.id == r.command.projectId }
        assertEquals(ProjectKind.CONSTRUCTION, p.kind)
        assertEquals(ProjectOrigin.USER_COMMAND, p.origin)
        assertEquals("Build: Sanctuary", p.title)
        assertTrue("builders are drafted", r.snapshot.assignments.count { it.projectId == p.id } > 0)
        var years = 0
        while (commands.all.value.single().status == CommandStatus.ACTIVE && years < 20) {
            advance(year)
            years++
        }
        assertEquals(CommandStatus.COMPLETED, commands.all.value.single().status)
        ArtifactUseCase(session).generatePending()
        val c = commands.all.value.single()
        assertNotNull(c.artifact)
        assertTrue(c.artifact!!.contains("Sanctuary"))
    }

    @Test fun `create decree yields a poem`() = runTest {
        catchUp()
        issue("Write a poem about the stars")
        repeat(10) { if (commands.all.value.single().status == CommandStatus.ACTIVE) advance(year) }
        assertEquals(CommandStatus.COMPLETED, commands.all.value.single().status)
        ArtifactUseCase(session).generatePending()
        assertTrue(commands.all.value.single().artifact!!.contains("the stars"))
    }

    @Test fun `already-known tech is fulfilled at once and unknown text is rejected`() = runTest {
        catchUp()
        advance(year)
        val known = repo.snapshot!!.techStates.first { it.status == TechStatus.UNLOCKED }
        val name = TechCatalog.byId.getValue(known.techId).name
        assertEquals(CommandStatus.COMPLETED, issue("Research $name").command.status)
        val before = repo.snapshot!!.projects.size
        val r = issue("dance wildly")
        assertEquals(CommandStatus.REJECTED, r.command.status)
        assertEquals(before, r.snapshot.projects.size)
    }

    @Test fun `split invariant holds with an active decree`() = runTest {
        catchUp()
        issue("Research steam power")
        issue("Build a tower")
        val base = repo.snapshot!!
        val engine = SimulationEngine()
        val whole = engine.advance(base, base.world.worldTimeMs + 3 * year).snapshot
        val half = engine.advance(base, base.world.worldTimeMs + year + 17 * TimeScale.DAY_MS).snapshot
        val split = engine.advance(half, base.world.worldTimeMs + 3 * year).snapshot
        assertEquals(whole.world, split.world)
        assertEquals(whole.projects, split.projects)
        assertEquals(whole.assignments.toSet(), split.assignments.toSet())
        assertEquals(whole.citizens, split.citizens)
    }
}
