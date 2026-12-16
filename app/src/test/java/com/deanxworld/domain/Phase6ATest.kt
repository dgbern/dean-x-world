package com.deanxworld.domain

import com.deanxworld.domain.catalog.RoleCatalog
import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.CivicPlanner
import com.deanxworld.domain.engine.EngineConfig
import com.deanxworld.domain.engine.Governance
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.engine.TrialMath
import com.deanxworld.domain.engine.DecreePlanner
import com.deanxworld.domain.model.Citizen
import com.deanxworld.domain.model.CivicKey
import com.deanxworld.domain.model.CivicStatus
import com.deanxworld.domain.model.GovernmentForm
import com.deanxworld.domain.model.Lesson
import com.deanxworld.domain.model.MethodStyle
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.Role
import com.deanxworld.domain.model.RootCause
import com.deanxworld.domain.model.ScaleStyle
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TechState
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.seed.Families
import com.deanxworld.domain.seed.SeedGenerator
import com.deanxworld.ui.world.island.IslandGenerator
import com.deanxworld.ui.world.island.Kind
import com.deanxworld.ui.world.island.TownInputs
import com.deanxworld.ui.world.island.TownPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.TimeSource

/** Phase 6A: emergent government, towns, Institutional Memory and generations (DESIGN.md §10). */
class Phase6ATest {
    private val engine = SimulationEngine()
    private val year = TimeScale.YEAR_MS

    /** A mature world like a migrated v6 save: year [years], every tech known, ages unknown. */
    private fun mature(years: Long = 2083, population: Int = 380, scale: (Long) -> ScaleStyle = { if (it % 9 < 4) ScaleStyle.MONUMENTAL else ScaleStyle.MINIMALIST }): WorldSnapshot {
        val g = SeedGenerator.genesis(seed = 42, nowRealMs = 0, population = population).snapshot
        val now = years * year
        val specialists = SynthesisCatalog.recipes.map { Role(it.id, it.name, 1, it.parentA, it.parentB, 0) }
        val roles = g.roles + specialists.filter { r -> g.roles.none { it.id == r.id } }
        return g.copy(
            world = g.world.copy(worldTimeMs = now, currentEra = 5, citizenIdHigh = 0),
            roles = roles,
            citizens = g.citizens.mapIndexed { i, c ->
                c.copy(
                    roleId = if (i % 3 == 0) specialists[i % specialists.size].id else c.roleId,
                    skillLevel = 60, surname = "", birthWorldMs = Citizen.UNKNOWN_BIRTH, scaleStyle = scale(c.id),
                )
            },
            techStates = TechCatalog.byId.values.map { TechState(it.id, TechStatus.UNLOCKED, 0) },
            projects = g.projects.filter { it.kind == ProjectKind.ARCHIVE },
            assignments = emptyList(),
        )
    }

    @Test fun `migrated ages are staggered adults relative to now and nobody retires on the first tick`() {
        val w = mature()
        val r = engine.advance(w, w.world.worldTimeMs + TimeScale.DAY_MS * 31)
        assertEquals(0, r.retired.size)
        assertEquals(w.citizens.size, r.snapshot.citizens.size)
        val ages = r.snapshot.citizens.map { CivicPlanner.ageYears(it, r.snapshot.world.worldTimeMs) }
        assertTrue(ages.all { it in 18..56 })
        assertTrue("ages are spread out", ages.toSet().size > 30)
        assertTrue(r.snapshot.citizens.all { it.surname.isNotEmpty() && it.surname == Families.forExisting(it.id) })
        // The migration's SQL formula and the engine's agree.
        r.snapshot.citizens.take(20).forEach { c ->
            assertEquals(w.world.worldTimeMs - Families.staggeredAge(c.id) * year, c.birthWorldMs)
        }
    }

    @Test fun `civic works are level-triggered, not scripted by era`() {
        // Same tech, too few people: no port, no districts that need a crowd, no government.
        val small = mature(population = 60)
        val r = engine.advance(small, small.world.worldTimeMs + 5 * year)
        val keys = r.snapshot.civic.works.map { it.key }.toSet()
        assertTrue(CivicKey.PORT_TOWN !in keys && CivicKey.RESIDENTIAL_PARKS !in keys)
        assertNull(r.snapshot.civic.government)
        // Grow the same world past the thresholds and the next reviews propose them.
        val grown = r.snapshot.copy(citizens = r.snapshot.citizens + mature().citizens.drop(60).map { it.copy(birthWorldMs = r.snapshot.world.worldTimeMs - 30 * year) })
        val r2 = engine.advance(grown, grown.world.worldTimeMs + 3 * year)
        val keys2 = r2.snapshot.civic.works.map { it.key }.toSet()
        assertTrue(keys2.toString(), CivicKey.PORT_TOWN in keys2 && CivicKey.RESIDENTIAL_PARKS in keys2)
        assertNotNull(r2.snapshot.civic.government)
        assertTrue(r2.events.any { it.type == SimEventType.CIVIC_PROPOSED })
    }

    @Test fun `the form of government follows who leads the people`() {
        val mono = engine.advance(mature(scale = { ScaleStyle.MONUMENTAL }), 2083 * year + 4 * year).snapshot
        assertEquals(GovernmentForm.MONARCHY, mono.civic.government?.form)
        val mini = mature(scale = { ScaleStyle.MINIMALIST }).let { w -> w.copy(citizens = w.citizens.map { it.copy(methodStyle = MethodStyle.THEORETICAL) }) }
        assertEquals(GovernmentForm.TECHNOCRACY, engine.advance(mini, mini.world.worldTimeMs + 4 * year).snapshot.civic.government?.form)
        val civic = mature().let { w ->
            w.copy(citizens = w.citizens.mapIndexed { i, c -> if (i % 4 == 0) c.copy(roleId = if (i % 8 == 0) RoleCatalog.ORGANIZER else SynthesisCatalog.CIVIC_PLANNER) else c })
        }
        val rep = engine.advance(civic, civic.world.worldTimeMs + 8 * year).snapshot.civic.government
        assertEquals(GovernmentForm.REPUBLIC, rep?.form)
        assertNotNull(rep?.nextElectionWorldMs)
        assertTrue(rep!!.leaderName.contains(' '))
    }

    @Test fun `towns, the seat of government and the heritage zone are built and established`() {
        val w = mature()
        val r = engine.advance(w, w.world.worldTimeMs + 6 * year)
        val civic = r.snapshot.civic
        for (k in CivicKey.entries) assertEquals("$k", CivicStatus.ESTABLISHED, civic.work(k)?.status)
        // The Knowledge Archive evolves; there is exactly one library.
        val town = TownPlanner(IslandGenerator.generate(w.world.rngSeed), TownInputs.of(r.snapshot)).plan()
        assertEquals(1, town.structures.count { it.kind == Kind.LIBRARY })
        assertEquals("Grand Library", town.structures.single { it.kind == Kind.LIBRARY }.title)
        assertEquals(1, town.structures.count { it.kind == Kind.SEAT })
        assertTrue(town.structures.any { it.heritage && it.kind == Kind.HUT })
        assertTrue(town.structures.any { it.heritage && it.kind == Kind.WINDMILL })
        assertEquals(1, town.structures.count { it.kind == Kind.MUSEUM })
    }

    @Test fun `new towns leave every older building and road where it was`() {
        val later = engine.advance(mature(), 2083 * year + 6 * year).snapshot
        val map = IslandGenerator.generate(later.world.rngSeed)
        val before = TownInputs.of(later.copy(civic = com.deanxworld.domain.model.CivicState()))
        val t0 = TownPlanner(map, before).plan()
        val t1 = TownPlanner(map, before.copy(civic = TownInputs.of(later).civic)).plan()
        t0.roads.forEachIndexed { i, r -> assertTrue("road $i moved", r.tiles.contentEquals(t1.roads[i].tiles)) }
        val after = t1.structures.map { Triple(it.x, it.y, it.kind) }.toSet()
        // Phase 8A free-will creations are placed after the civic layer (DESIGN.md §13.F), so removing
        // every civic work at once (t0) can shift them; with the civic layer fixed they never move.
        val moved = t0.structures.filter {
            it.kind != Kind.TREE && it.kind != Kind.CREATION && it.kind != Kind.TERRAIN && it.kind.ordinal > Kind.ECO_TOWER.ordinal && Triple(it.x, it.y, it.kind) !in after
        }
        assertTrue("moved: $moved", moved.isEmpty())
        // The terrain is the seed's own, untouched.
        assertEquals(IslandGenerator.generate(later.world.rngSeed).ascii(), map.ascii())
    }

    @Test fun `veterans retire into the Hall of Elders and hand their craft to an apprentice`() {
        val w = mature().let { m -> m.copy(citizens = m.citizens.map { it.copy(surname = "Arandel", birthWorldMs = m.world.worldTimeMs - 70 * year) }) }
        val r = engine.advance(w, w.world.worldTimeMs + 20 * year)
        assertTrue(r.retired.isNotEmpty())
        assertEquals(w.citizens.size, r.snapshot.citizens.size) // one apprentice for each veteran
        val e = r.retired.first()
        val apprentice = r.snapshot.citizens.single { it.id == e.apprenticeId }
        assertEquals(e.id, apprentice.mentorId)
        assertEquals(e.fullName, apprentice.mentorName)
        assertEquals(e.roleId, apprentice.roleId)
        assertTrue(apprentice.skillLevel < e.level)
        // Ids are never reused, even after the veteran left the citizen list.
        val ids = r.snapshot.citizens.map { it.id } + r.retired.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(r.snapshot.world.citizenIdHigh >= ids.max())
    }

    @Test fun `apprentices catch up at a bounded pace`() {
        val w = mature().let { m ->
            m.copy(citizens = m.citizens.mapIndexed { i, c -> if (i == 0) c.copy(skillLevel = 10, catchUpLevel = 40, mentorId = 999, mentorName = "Old Master") else c })
        }
        val r = engine.advance(w, w.world.worldTimeMs + 2 * year)
        val a = r.snapshot.citizens.first { it.id == w.citizens[0].id }
        assertTrue("caught up some: ${a.skillLevel}", a.skillLevel > 10)
        assertTrue("never past the mentor's mark at once: ${a.skillLevel}", a.skillLevel <= 60)
    }

    @Test fun `institutional memory helps, but a novel prototype keeps a failure floor`() {
        val node = TechCatalog.byId.getValue("ROCKETRY")
        val math = TrialMath(EngineConfig())
        val team = List(10) { com.deanxworld.domain.engine.Member(SynthesisCatalog.ROCKET_SCIENTIST, 5, MethodStyle.EXPERIMENTAL, ScaleStyle.MONUMENTAL) }
        val b = math.breakdown(node, team, 5, 0) { true }
        val lessons = RootCause.entries.map { Lesson("X_$it", it, 9, 0, 0) }
        assertEquals(0, CivicPlanner.memoryBonusBp(lessons, node, b, 5, 5, grandLibrary = false, openStacks = false, grants = false))
        val bonus = CivicPlanner.memoryBonusBp(lessons, node, b, 5, 5, grandLibrary = true, openStacks = true, grants = true)
        assertTrue(bonus in 1..CivicPlanner.MEMORY_CAP_BP)
        // However much is remembered, a first attempt at something new can still fail at least 7% of the time.
        assertTrue(CivicPlanner.NOVEL_MAX_BP <= 9_300)
        assertTrue(minOf(EngineConfig().trialMaxBp, CivicPlanner.NOVEL_MAX_BP) + 700 <= 10_000)
    }

    @Test fun `decrees are shaped by the government of the day`() {
        val w = mature()
        val base = DecreePlanner.addProject(w, ProjectKind.CONSTRUCTION, "Build: a tower").second
        fun under(form: GovernmentForm) = DecreePlanner.addProject(
            w.copy(civic = w.civic.copy(government = com.deanxworld.domain.model.Government(form, 1, "Ada Arandel", 0, 0, 0))),
            ProjectKind.CONSTRUCTION, "Build: a tower",
        ).second
        assertEquals(base.maxAssignees * 125 / 100, under(GovernmentForm.MONARCHY).maxAssignees)
        assertEquals(base.workRequired * 90 / 100, under(GovernmentForm.TECHNOCRACY).workRequired)
        assertTrue(Governance.relay(com.deanxworld.domain.model.Government(GovernmentForm.REPUBLIC, 1, "Ada Arandel", 0, 0, 0))!!.contains("President Ada Arandel"))
    }

    @Test fun `seven days away in a mature 380-person world stays under 20 ms`() {
        val w = engine.advance(mature(), 2083 * year + 2 * year).snapshot
        val sevenDays = 7 * 24 * 3_600_000L
        repeat(20) { engine.advanceReal(w, sevenDays) } // JIT warm-up
        var best = Long.MAX_VALUE
        repeat(10) {
            val mark = TimeSource.Monotonic.markNow()
            engine.advanceReal(w, sevenDays)
            best = minOf(best, mark.elapsedNow().inWholeMilliseconds)
        }
        println("7-day catch-up, mature 380-person world: $best ms")
        assertTrue("took $best ms", best < 20)
    }
}
