package com.deanxworld.domain

import com.deanxworld.data.prophet.GeminiProtocol
import com.deanxworld.domain.catalog.RoleCatalog
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.CommandIntent
import com.deanxworld.domain.model.CommandStatus
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ScaleStyle
import com.deanxworld.domain.prophet.Decree
import com.deanxworld.domain.prophet.LocalProphetRepository
import com.deanxworld.domain.usecase.AdvanceUseCase
import com.deanxworld.domain.usecase.ArtifactUseCase
import com.deanxworld.domain.usecase.CatchUpUseCase
import com.deanxworld.domain.usecase.IssueCommandUseCase
import com.deanxworld.domain.usecase.WorldSession
import com.deanxworld.ui.world.island.Crowd
import com.deanxworld.ui.world.island.IslandGenerator
import com.deanxworld.ui.world.island.Kind
import com.deanxworld.ui.world.island.RoadType
import com.deanxworld.ui.world.island.RoamContext
import com.deanxworld.ui.world.island.Roaming
import com.deanxworld.ui.world.island.TownInputs
import com.deanxworld.ui.world.island.TownPlanner
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 5.1: the island-wide Beautify decree. */
class BeautifyTest {
    private val clock = FakeClock(1_700_000_000_000L)
    private val repo = InMemoryWorldRepository()
    private val commands = InMemoryCommandRepository()
    private val session = WorldSession(repo, SimulationEngine(), clock, commands)
    private val year = 365 * TimeScale.DAY_MS

    @Test fun `offline parser recognizes island-wide improvement and leaves other decrees alone`() {
        val p = LocalProphetRepository()
        for (t in listOf("Beautify the world", "Upgrade the island", "Improve the town!", "Make the island greener", "beautification")) {
            assertTrue(t, p.parse(t) is Decree.Beautify)
        }
        assertTrue(p.parse("Build a sanctuary") is Decree.Build)
        assertTrue(p.parse("Research steam power") is Decree.Research)
        assertTrue(p.parse("Write a poem about the island") is Decree.Create)
    }

    @Test fun `gemini BEAUTIFY intent parses`() {
        val d = GeminiProtocol.parseDecree("""{"intent":"BEAUTIFY","reply":"Every hand will help."}""")
        assertTrue(d is Decree.Beautify)
        assertEquals("Every hand will help.", d.reply)
    }

    @Test fun `beautify decree mobilizes many roles, completes, and is written up`() = runTest {
        CatchUpUseCase(session)()
        val r = IssueCommandUseCase(session)("Beautify the world")
        assertEquals(CommandIntent.BEAUTIFY, r.command.intent)
        val p = r.snapshot.projects.single { it.id == r.command.projectId }
        assertEquals(ProjectKind.CONSTRUCTION, p.kind)
        assertNull("open to every role", p.requiredRoleId)
        assertTrue(p.title.startsWith(TownInputs.BEAUTIFY_PREFIX))
        val team = r.snapshot.assignments.filter { it.projectId == p.id }.map { a -> r.snapshot.citizens.first { it.id == a.citizenId }.roleId }.toSet()
        assertTrue("several roles join: $team", team.size >= 2)

        var years = 0
        while (commands.all.value.single().status == CommandStatus.ACTIVE && years < 20) { AdvanceUseCase(session)(year); years++ }
        assertEquals(CommandStatus.COMPLETED, commands.all.value.single().status)
        val snap = repo.loadSnapshot()!!
        val inp = TownInputs.of(snap)
        assertEquals(1, inp.beautyTier)
        assertNull(inp.beautifyProjectId)
        assertTrue("not a landmark", inp.landmarks.none { it.projectId == p.id })
        ArtifactUseCase(session).generatePending()
        assertNotNull(commands.all.value.single().artifact)
    }

    private fun inputs(era: Int, tier: Int, active: Long? = null) = TownInputs(
        unlocked = TechCatalog.nodes.filter { it.era <= era }.map { it.id }.toSet(),
        era = era, population = 300, avgLevel = 20, years = 50, civicPlanners = 10, civicLevel = 200, architects = 10,
        scale = ScaleStyle.MINIMALIST, buildingTechProjects = emptyMap(), sites = emptyList(), landmarks = emptyList(),
        beautyTier = tier, beautifyProjectId = active,
    )

    @Test fun `each beautification tier makes the island visibly lovelier`() {
        val map = IslandGenerator.generate(1797320969088L)
        fun town(t: Int) = TownPlanner(map, inputs(0, t)).plan()
        val t0 = town(0)
        val t3 = town(3)
        fun c(tn: com.deanxworld.ui.world.island.Town, vararg k: Kind) = tn.structures.count { it.kind in k }
        assertTrue(c(t3, Kind.PARK, Kind.FOUNTAIN) > c(t0, Kind.PARK, Kind.FOUNTAIN))
        assertTrue(c(t3, Kind.FLOWERS) > c(t0, Kind.FLOWERS))
        assertTrue(c(t3, Kind.TREE) > c(t0, Kind.TREE))
        assertEquals(0, c(t0, Kind.STREETLIGHT))
        assertTrue("lanterns at tier 3", c(t3, Kind.STREETLIGHT) > 0)
        assertEquals(RoadType.DIRT, t0.roadType); assertEquals(RoadType.STONE, t3.roadType)
        for (t in 0..4) assertTrue(c(town(t + 1), Kind.PARK, Kind.FOUNTAIN) >= c(town(t), Kind.PARK, Kind.FOUNTAIN))
    }

    @Test fun `while a beautify decree runs, every role finds a job on its own beat`() {
        val snap = SimulationEngine().advance(com.deanxworld.domain.seed.SeedGenerator.genesis(seed = 42, nowRealMs = 0).snapshot, 3 * year).snapshot
        val town = TownPlanner(IslandGenerator.generate(42L), inputs(2, 0, active = 999L)).plan()
        val ctx = RoamContext(town)
        assertTrue(ctx.markers.size > 20)
        val plans = Crowd.plans(snap, town)
        assertTrue(plans.all { it.beautify })
        val roaming = Roaming().apply { update(ctx, plans) }
        val seen = HashMap<String, Int>()
        repeat(3000) { i ->
            roaming.step(0.1f, i * 0.1f)
            if (i % 50 == 0) roaming.roamers.values.forEach { r ->
                if (r.doing.contains("Beautify")) seen.merge(r.plan.roleId, 1, Int::plus)
            }
        }
        for (role in listOf(RoleCatalog.BUILDER, RoleCatalog.STORYTELLER)) {
            if (plans.any { it.roleId == role }) assertTrue("$role helps: $seen", (seen[role] ?: 0) > 0)
        }
        assertTrue("many roles help: $seen", seen.size >= 3)
    }
}
