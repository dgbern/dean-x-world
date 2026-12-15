package com.deanxworld.ui

import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.ScaleStyle
import com.deanxworld.domain.seed.SeedGenerator
import com.deanxworld.ui.world.island.Bake
import com.deanxworld.ui.world.island.Crowd
import com.deanxworld.ui.world.island.IslandGenerator
import com.deanxworld.ui.world.island.Kind
import com.deanxworld.ui.world.island.Pose
import com.deanxworld.ui.world.island.RoadType
import com.deanxworld.ui.world.island.SpriteFor
import com.deanxworld.ui.world.island.Sprites
import com.deanxworld.ui.world.island.Tile
import com.deanxworld.ui.world.island.Town
import com.deanxworld.ui.world.island.TownInputs
import com.deanxworld.ui.world.island.TownPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.TimeSource

/** Phase 5: the pixel-art island is deterministic, grows with technology, and shows every citizen at work. */
class IslandTest {
    private val dean = 1797320969088L

    private fun inputs(era: Int, scale: ScaleStyle = ScaleStyle.MINIMALIST, pop: Int = 300) = TownInputs(
        unlocked = TechCatalog.nodes.filter { it.era <= era }.map { it.id }.toSet(),
        era = era, population = pop, avgLevel = 20, years = 50, civicPlanners = 10, civicLevel = 200, architects = 10,
        scale = scale, buildingTechProjects = emptyMap(), sites = emptyList(), landmarks = emptyList(),
    )

    private fun plan(inp: TownInputs, seed: Long = dean): Town = TownPlanner(IslandGenerator.generate(seed), inp).plan()
    private fun Town.count(k: Kind) = structures.count { it.kind == k }

    @Test fun `the same seed always makes the same island and town`() {
        val a = IslandGenerator.generate(dean)
        val b = IslandGenerator.generate(dean)
        assertTrue(a.ascii() == b.ascii())
        assertEquals(plan(inputs(2)).structures, plan(inputs(2)).structures)
        assertFalse(a.ascii() == IslandGenerator.generate(7).ascii())
    }

    @Test fun `islands have land in the middle, sea at the edges, and rivers`() {
        for (seed in listOf(dean, 1L, 7L, 42L, 2026L)) {
            val m = IslandGenerator.generate(seed)
            assertTrue("seed $seed centre", m[IslandGenerator.CX, IslandGenerator.CY].isLand)
            assertEquals(Tile.DEEP, m[0, 0])
            assertEquals(Tile.DEEP, m[m.w - 1, m.h - 1])
            assertTrue("seed $seed has land", m.count(Tile.GRASS) + m.count(Tile.FOREST) > m.w * m.h / 6)
        }
        assertTrue(IslandGenerator.generate(dean).count(Tile.RIVER) > 40)
    }

    @Test fun `era 0 is huts, a campfire and dirt paths`() {
        val t = plan(inputs(0, pop = 40))
        assertTrue(t.count(Kind.HUT) > 0)
        assertTrue(t.count(Kind.CAMPFIRE) > 0)
        assertEquals(RoadType.DIRT, t.roadType)
        assertEquals(0, t.count(Kind.WINDMILL) + t.count(Kind.SERVER_TOWER) + t.count(Kind.STREETLIGHT))
    }

    @Test fun `each era adds its own buildings`() {
        val e2 = plan(inputs(2))
        assertEquals(RoadType.STONE, e2.roadType)
        assertTrue(e2.count(Kind.WINDMILL) > 0)
        assertTrue(e2.count(Kind.STEAM_WORKS) > 0)
        assertEquals(0, e2.count(Kind.POWER_POLE))

        val e3 = plan(inputs(3))
        assertTrue(e3.count(Kind.POWER_POLE) > 0 && e3.wires.isNotEmpty())
        assertTrue(e3.count(Kind.STREETLIGHT) > 0)

        val e4 = plan(inputs(4))
        assertTrue(e4.count(Kind.SERVER_TOWER) > 0)
        assertTrue(e4.conduitRoads.isNotEmpty())

        val e5 = plan(inputs(5))
        assertEquals(1, e5.count(Kind.LAUNCHPAD))
        assertEquals(1, e5.count(Kind.MEGASTRUCTURE))
        assertTrue(e5.count(Kind.FUSION_PLANT) > 0)
    }

    @Test fun `a building tech being researched shows as scaffolding`() {
        val t = plan(inputs(1).copy(buildingTechProjects = mapOf("STEAM_POWER" to 77L)))
        val s = t.structures.single { it.projectId == 77L }
        assertTrue(s.scaffold)
        assertEquals(Kind.STEAM_WORKS, s.kind)
    }

    @Test fun `decreed buildings stand as permanent landmarks, and sites while they are built`() {
        val t = plan(inputs(2).copy(
            landmarks = listOf(TownInputs.Decreed(39, "The Sanctuary of Slender Stone", 1L, "Theoretical, Minimalist")),
            sites = listOf(TownInputs.Decreed(40, "Great Observatory Dome", null, null)),
        ))
        val lm = t.structures.single { it.projectId == 39L }
        assertEquals(Kind.LANDMARK, lm.kind)
        assertEquals("The Sanctuary of Slender Stone", lm.title)
        assertEquals(Kind.SITE, t.structures.single { it.projectId == 40L }.kind)
        // Adding another decree later does not move the first.
        val later = plan(inputs(3).copy(landmarks = listOf(
            TownInputs.Decreed(39, "The Sanctuary of Slender Stone", 1L, null), TownInputs.Decreed(50, "Hall of Echoes", 2L, null),
        )))
        val again = later.structures.single { it.projectId == 39L }
        assertEquals(lm.x to lm.y, again.x to again.y)
    }

    @Test fun `the dominant style changes the town's decor`() {
        val zen = plan(inputs(2, ScaleStyle.MINIMALIST))
        val grand = plan(inputs(2, ScaleStyle.MONUMENTAL))
        assertTrue(zen.count(Kind.ZEN_STONE) > 0)
        assertEquals(0, zen.count(Kind.OBELISK))
        assertTrue(grand.count(Kind.OBELISK) > 0)
        assertTrue(grand.count(Kind.ARCH) > 0)
    }

    @Test fun `the town grows with its people`() {
        val small = plan(inputs(1, pop = 40))
        val big = plan(inputs(1, pop = 600))
        assertTrue("${small.houses.size} vs ${big.houses.size}", big.houses.size > small.houses.size)
    }

    @Test fun `every citizen walks to their real project`() {
        val engine = SimulationEngine()
        val g = SeedGenerator.genesis(seed = 11, nowRealMs = 0).snapshot
        val s = engine.advance(g, 3 * 365 * 86_400_000L).snapshot
        val town = TownPlanner(IslandGenerator.generate(s.world.rngSeed), TownInputs.of(s)).plan()
        val walkers = Crowd.of(s, town)
        assertEquals(s.citizens.size, walkers.size)
        val active = s.projects.filter { it.status == ProjectStatus.ACTIVE }.map { it.id }.toSet()
        for (w in walkers) {
            val assigned = s.assignments.filter { it.citizenId == w.citizenId && it.projectId in active }.map { it.projectId }
            if (assigned.isEmpty()) assertEquals(null, w.projectId) else assertTrue(w.projectId in assigned)
        }
        // They move, and stay on the island.
        val p = Pose()
        val m = town.map
        for (w in walkers.take(40)) for (t in listOf(0f, 7f, 31f, 90f)) {
            w.pose(t, p)
            assertTrue(m[(p.x / 4).toInt().coerceIn(0, m.w - 1), (p.y / 4).toInt().coerceIn(0, m.h - 1)] != Tile.DEEP)
        }
    }

    @Test fun `all sprites are well formed`() {
        assertTrue(Sprites.CAMPFIRE.isNotEmpty())
        val t = plan(inputs(5, ScaleStyle.MONUMENTAL).copy(landmarks = listOf(TownInputs.Decreed(1, "Pagoda of Winds", 1L, null))))
        for (s in t.structures) for (f in 0..1) {
            val sp = SpriteFor.of(s, true, f) ?: continue
            assertEquals(sp.w * sp.h, sp.px.size)
        }
    }

    @Test fun `building the island is fast enough to run off the main thread`() {
        repeat(2) { Bake.of(plan(inputs(5))) } // warm-up
        val mark = TimeSource.Monotonic.markNow()
        val town = plan(inputs(5, ScaleStyle.MONUMENTAL))
        Bake.of(town)
        val ms = mark.elapsedNow().inWholeMilliseconds
        println("island + town + bake: $ms ms, ${town.structures.size} structures")
        assertTrue("took $ms ms", ms < 1500)
    }
}
