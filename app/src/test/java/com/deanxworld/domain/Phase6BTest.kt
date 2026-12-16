package com.deanxworld.domain

import com.deanxworld.data.prophet.GeminiChat
import com.deanxworld.domain.catalog.FrontierCatalog
import com.deanxworld.domain.catalog.RoleCatalog
import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.EngineConfig
import com.deanxworld.domain.engine.FrontierPlanner
import com.deanxworld.domain.engine.Grid
import com.deanxworld.domain.engine.Institutions
import com.deanxworld.domain.engine.Medicine
import com.deanxworld.domain.engine.SimState
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.engine.SnapshotView
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.engine.UtilityPlanner
import com.deanxworld.domain.engine.WorldView
import com.deanxworld.domain.model.Citizen
import com.deanxworld.domain.model.CivicKey
import com.deanxworld.domain.model.CivicStatus
import com.deanxworld.domain.model.CivicWork
import com.deanxworld.domain.model.FrontierEffect
import com.deanxworld.domain.model.FrontierRecord
import com.deanxworld.domain.model.FrontierState
import com.deanxworld.domain.model.FrontierStatus
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.Role
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TechState
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.prophet.ChatAction
import com.deanxworld.domain.prophet.ChatRequest
import com.deanxworld.domain.prophet.FrontierFocus
import com.deanxworld.domain.prophet.ProphetRepository
import com.deanxworld.domain.prophet.ResearchAnswer
import com.deanxworld.domain.prophet.ResearchRequest
import com.deanxworld.domain.seed.SeedGenerator
import com.deanxworld.domain.usecase.CatchUpUseCase
import com.deanxworld.domain.usecase.ChatUseCase
import com.deanxworld.domain.usecase.FrontierPaperUseCase
import com.deanxworld.domain.usecase.IssueCommandUseCase
import com.deanxworld.domain.usecase.ReviseUseCase
import com.deanxworld.domain.usecase.WorldSession
import com.deanxworld.domain.repository.InMemoryChatRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.TimeSource

/** Phase 6B: utilities, medicine, the island's AI and Cloud Archive, the frontier (DESIGN.md §11). */
class Phase6BTest {
    private val engine = SimulationEngine()
    private val year = TimeScale.YEAR_MS
    private val sixB = TechCatalog.medicineIds + TechCatalog.utilityIds

    /** Like a migrated Year 2083 save: every pre-6B tech known, the 6B techs never seen, no facilities. */
    private fun migrated(population: Int = 380, extra: Set<String> = emptySet()): WorldSnapshot {
        val g = SeedGenerator.genesis(seed = 42, nowRealMs = 0, population = population).snapshot
        val specialists = SynthesisCatalog.recipes.map { Role(it.id, it.name, 1, it.parentA, it.parentB, 0) }
        return g.copy(
            world = g.world.copy(worldTimeMs = 2083 * year, currentEra = 5),
            roles = g.roles + specialists.filter { r -> g.roles.none { it.id == r.id } },
            citizens = g.citizens.mapIndexed { i, c ->
                c.copy(roleId = if (i % 3 == 0) specialists[i % specialists.size].id else c.roleId, skillLevel = 60, birthWorldMs = Citizen.UNKNOWN_BIRTH)
            },
            techStates = TechCatalog.nodes.filter { it.id !in sixB || it.id in extra }.map { TechState(it.id, TechStatus.UNLOCKED, 0) },
            projects = g.projects.filter { it.kind == ProjectKind.ARCHIVE },
            assignments = emptyList(),
        )
    }

    private fun withWorks(w: WorldSnapshot, vararg keys: CivicKey) =
        w.copy(civic = w.civic.copy(works = keys.map { CivicWork(it, it.label, CivicStatus.ESTABLISHED, null, 0, 0) }))

    private fun allOf(w: WorldSnapshot) = w.copy(techStates = TechCatalog.nodes.map { TechState(it.id, TechStatus.UNLOCKED, 0) })

    // ---- Discovery: level-triggered, no auto-spawn ----

    @Test fun `anatomy surfaces in a young world and in a migrated Year 2083 world, and nothing is spawned`() {
        val young = SeedGenerator.genesis(seed = 7, nowRealMs = 0).snapshot.let { g ->
            g.copy(techStates = g.techStates.map { if (it.techId in setOf("PHILOSOPHY", "WRITING") || TechCatalog.byId.getValue(it.techId).prerequisites.isEmpty()) it.copy(status = TechStatus.UNLOCKED) else it })
        }
        val y = engine.advance(young, young.world.worldTimeMs + 31 * TimeScale.DAY_MS).snapshot
        assertTrue(y.techStates.single { it.techId == "ANATOMY" }.status != TechStatus.LOCKED)

        val old = migrated()
        val r = engine.advance(old, old.world.worldTimeMs + 31 * TimeScale.DAY_MS)
        val st = r.snapshot.techStates.associateBy { it.techId }
        assertTrue(st.getValue("ANATOMY").status != TechStatus.LOCKED)
        assertTrue("water treatment is one step away", st.getValue("WATER_TREATMENT").status != TechStatus.LOCKED)
        assertEquals("deep branches stay locked", TechStatus.LOCKED, st.getValue("LONGEVITY_MEDICINE").status)
        assertTrue("no facility is spawned by migration", r.snapshot.civic.works.none { it.key.isFacility && it.status == CivicStatus.ESTABLISHED })
        assertTrue("no frontier while core research remains", r.snapshot.frontier.open.isEmpty() && r.snapshot.frontier.total == 0)
    }

    // ---- The grid ----

    @Test fun `a migrated world has no brownout because legacy supply covers legacy demand`() {
        val w = migrated()
        val g = Grid.status(SnapshotView(w))
        assertTrue(g.powerKnown)
        assertTrue("supply ${g.supplyKw} vs demand ${g.demandKw}", g.supplyKw > g.demandKw)
        assertEquals(10_000, g.throttleBp)
        assertEquals(10_000, SimState(w).throttleBp)
        val r = engine.advance(w, w.world.worldTimeMs + 31 * TimeScale.DAY_MS)
        assertTrue(r.events.none { it.type == SimEventType.GRID_STRAINED })
    }

    @Test fun `a short grid throttles gently, never below half speed, and power plants come first`() {
        val calm = migrated(population = 30, extra = setOf("HYDROELECTRIC_DAM", "NUCLEAR_POWER", "DATA_CENTERS", "WATER_TREATMENT"))
        val w = withWorks(calm, CivicKey.DATA_CENTER, CivicKey.ISLAND_AI, CivicKey.CLOUD_ARCHIVE, CivicKey.TEACHING_HOSPITAL)
        val g = Grid.status(SnapshotView(w))
        assertTrue(g.powerShort)
        assertEquals(Grid.MIN_THROTTLE_BP, g.throttleBp)
        assertEquals(Grid.MIN_THROTTLE_BP, SimState(w).throttleBp)
        // The shortage arrives between reviews: it is announced once, and power plants go first.
        val s = SimState(calm)
        val planner = UtilityPlanner(EngineConfig())
        planner.review(s)
        assertTrue(s.events.none { it.type == SimEventType.GRID_STRAINED })
        s.works.clear()
        for (k in listOf(CivicKey.DATA_CENTER, CivicKey.ISLAND_AI, CivicKey.CLOUD_ARCHIVE, CivicKey.TEACHING_HOSPITAL)) s.works[k] = CivicWork(k, k.label, CivicStatus.ESTABLISHED, null, 0, 0)
        s.refreshModifiers()
        assertEquals(Grid.MIN_THROTTLE_BP, s.throttleBp)
        planner.review(s)
        planner.review(s)
        assertEquals(1, s.events.count { it.type == SimEventType.GRID_STRAINED })
        assertTrue(s.events.any { it.type == SimEventType.GRID_STRAINED })
        val proposed = s.works.values.filter { it.status == CivicStatus.BUILDING }
        assertEquals(CivicKey.HYDRO_DAM, proposed.first().key)
        assertEquals(UtilityPlanner.GRID_PRIORITY, s.projects.first { it.id == proposed.first().projectId }.priority)
        // Grid techs come first in research while strained.
        assertTrue("HYDROELECTRIC_DAM" in com.deanxworld.domain.engine.RndPlanner.POWER_TECHS)
    }

    @Test fun `the island's AI waits for power headroom`() {
        val base = migrated(population = 30, extra = setOf("DATA_CENTERS"))
        val s = SimState(withWorks(base, CivicKey.DATA_CENTER))
        val planner = UtilityPlanner(EngineConfig())
        val tight = Grid.status(s)
        assertFalse(planner.ready(s, CivicKey.ISLAND_AI, tight) && Grid.status(s, Grid.loadKw.getValue(CivicKey.ISLAND_AI)).powerShort)
    }

    // ---- Caps ----

    private class Maxed(private val points: Int) : WorldView {
        override val population = 1
        override fun unlocked(techId: String) = true
        override fun established(key: CivicKey) = true
        override fun hasPolicy(key: String) = true
        override fun roleCount(roleId: String) = 1_000_000
        override fun effectPoints(effect: FrontierEffect) = points
    }

    @Test fun `every bonus saturates below its hard ceiling, with no negative or overflowing value`() {
        for (p in listOf(0, 1, 10, 1_000, 1_000_000, Int.MAX_VALUE)) {
            val w = Maxed(p)
            assertTrue(Institutions.speedBp(w) in 10_000 until 30_000)
            assertTrue(Grid.demandCutPct(w) in 0..Grid.MAX_DEMAND_CUT_PCT)
            assertTrue(Grid.genGainPct(w) in 0..Grid.MAX_GEN_GAIN_PCT)
            assertTrue(Grid.waterGainPct(w) in 0..Grid.MAX_WATER_GAIN_PCT)
            assertTrue(Medicine.index(w) in 0..100)
            assertTrue(Medicine.longevityYears(w) in 0..Medicine.MAX_LONGEVITY_YEARS.toInt())
            val g = Grid.status(w)
            assertTrue(g.demandKw >= 0 && g.supplyKw > 0 && g.waterLoad >= 0 && g.waterCapacity > 0)
            assertTrue(g.throttleBp in Grid.MIN_THROTTLE_BP..10_000)
            assertTrue(g.computeLoadPct in 0..100)
        }
    }

    @Test fun `even with the island's AI a novel prototype can still fail at least 7 percent of the time`() {
        val cap = minOf(EngineConfig().trialMaxBp, com.deanxworld.domain.engine.CivicPlanner.NOVEL_MAX_BP)
        assertTrue(cap + 700 <= 10_000)
        // Run many first attempts with the AI online: some must fail.
        val w = withWorks(allOf(migrated()), CivicKey.DATA_CENTER, CivicKey.ISLAND_AI, CivicKey.GRAND_LIBRARY)
        val r = engine.advance(w, w.world.worldTimeMs + 6 * year)
        val trials = r.trials
        if (trials.size >= 30) assertTrue("failures among ${trials.size} trials", trials.any { !it.succeeded })
    }

    // ---- Medicine ----

    @Test fun `once medicine is known some Thinkers and Civic Planners retrain into it`() {
        // Nobody practises medicine yet: the specialists of a pre-6B world.
        val w = migrated(extra = setOf("ANATOMY", "MICROBIOLOGY")).let { m ->
            m.copy(citizens = m.citizens.map { if (it.roleId == SynthesisCatalog.PHYSICIAN || it.roleId == SynthesisCatalog.LIFE_SCIENTIST) it.copy(roleId = RoleCatalog.THINKER) else it })
        }
        val s = SimState(w)
        val before = s.citizens.filter { it.roleId == RoleCatalog.THINKER }.associate { it.id to it.level }
        UtilityPlanner(EngineConfig()).review(s)
        val physicians = s.citizens.filter { it.roleId == SynthesisCatalog.PHYSICIAN && it.id in before }
        val scientists = s.citizens.filter { it.roleId == SynthesisCatalog.LIFE_SCIENTIST && it.id in before }
        assertTrue(physicians.isNotEmpty() && scientists.isNotEmpty())
        assertTrue("balanced, a few at a time", physicians.size <= 2 * UtilityPlanner.RETRAIN_PER_REVIEW)
        for (c in physicians + scientists) before[c.id]?.let { was ->
            assertEquals(maxOf(1, was * 60 / 100), c.level)
            assertTrue(c.catchUpLevel >= was * 85 / 100)
        }
        assertTrue(s.events.any { it.type == SimEventType.CITIZEN_RETRAINED })
        assertTrue(s.roles.any { it.id == SynthesisCatalog.PHYSICIAN })
    }

    @Test fun `longevity only moves forward and never brings an elder back`() {
        val noMed = migrated().let { m -> m.copy(citizens = m.citizens.map { it.copy(birthWorldMs = m.world.worldTimeMs - 70 * year) }) }
        val first = engine.advance(noMed, noMed.world.worldTimeMs + 20 * year)
        assertTrue(first.retired.isNotEmpty())
        val gone = first.retired.map { it.id }.toSet()
        val healed = first.snapshot.copy(techStates = TechCatalog.nodes.map { TechState(it.id, TechStatus.UNLOCKED, 0) })
        val before = Medicine.longevityYears(SnapshotView(first.snapshot))
        val after = Medicine.longevityYears(SnapshotView(healed))
        assertTrue(after >= before && after <= Medicine.MAX_LONGEVITY_YEARS)
        val second = engine.advance(healed, healed.world.worldTimeMs + 5 * year)
        assertTrue(second.snapshot.citizens.none { it.id in gone })
        // Monotonic as knowledge grows.
        var last = 0
        for (n in TechCatalog.medicineIds.indices) {
            val ids = TechCatalog.medicineIds.take(n + 1).toSet()
            val v = Medicine.longevityYears(SnapshotView(migrated(extra = ids)))
            assertTrue(v >= last); last = v
        }
    }

    // ---- The frontier ----

    @Test fun `frontier opens only for mature pairs, never duplicates, and stays grounded`() {
        val s = SimState(allOf(migrated()))
        val planner = FrontierPlanner()
        repeat(5) { planner.review(s) }
        assertEquals(FrontierPlanner.MAX_OPEN, s.frontierOpen.size)
        for (id in s.frontierOpen.keys) {
            val n = FrontierCatalog.node(id)!!
            assertTrue((n.disciplineA.capstones + n.disciplineB.capstones).all { s.unlocked(it) })
        }
        val lines = s.frontierOpen.keys.map { FrontierCatalog.node(it)!!.let { n -> n.pairId + n.mechanismKey } }
        assertEquals(lines.size, lines.toSet().size)
        // Without the capstones, nothing opens.
        val young = SimState(migrated().copy(techStates = TechCatalog.nodes.filter { it.era <= 2 }.map { TechState(it.id, TechStatus.UNLOCKED, 0) }))
        planner.review(young)
        assertTrue(young.frontierOpen.isEmpty())
        // Every name the frontier can ever produce is grounded.
        for (p in FrontierCatalog.pairs) for (m in p.mechanisms) for (d in 1..12) {
            val name = FrontierCatalog.node(FrontierCatalog.id(p.id, m.key, d))!!.name.lowercase()
            assertTrue(name, FrontierCatalog.forbidden.none { it in name })
        }
        assertTrue(FrontierCatalog.cost(2) > FrontierCatalog.cost(1))
    }

    @Test fun `a finished core tree pushes into the frontier and records abstracts`() {
        val w = allOf(migrated())
        val r = engine.advance(w, w.world.worldTimeMs + 4 * year)
        val f = r.snapshot.frontier
        assertTrue("breakthroughs: ${f.total}", f.total > 0)
        assertTrue(f.recent.size in 1..5)
        assertTrue(f.recent.all { it.status == FrontierStatus.UNLOCKED && !it.abstract.isNullOrBlank() })
        assertTrue(r.events.any { it.type == SimEventType.FRONTIER_BREAKTHROUGH })
        val ids = f.changed.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test fun `seven days away with 240 frontier breakthroughs stays under 20 ms`() {
        val pairs = FrontierCatalog.pairs
        val counts = pairs.associate { it.id to 20 }
        val depths = pairs.flatMap { p -> p.mechanisms.map { "${p.id}|${it.key}" to 7 } }.toMap()
        val big = withWorks(allOf(migrated()), CivicKey.DATA_CENTER, CivicKey.ISLAND_AI, CivicKey.CLOUD_ARCHIVE, CivicKey.HYDRO_DAM,
            CivicKey.NUCLEAR_PLANT, CivicKey.WATER_PLANT, CivicKey.TEACHING_HOSPITAL, CivicKey.GRAND_LIBRARY)
            .copy(frontier = FrontierState(depths = depths, pairCounts = counts, effectPoints = FrontierEffect.entries.associateWith { 48 }))
        assertTrue(big.frontier.total >= 200)
        val w = engine.advance(big, big.world.worldTimeMs + 60 * TimeScale.DAY_MS).snapshot
        assertTrue(Institutions.speedBp(SnapshotView(w)) < 30_000)
        val sevenDays = 7 * 24 * 3_600_000L
        repeat(20) { engine.advanceReal(w, sevenDays) } // JIT warm-up
        var best = Long.MAX_VALUE
        repeat(10) {
            val mark = TimeSource.Monotonic.markNow()
            engine.advanceReal(w, sevenDays)
            best = minOf(best, mark.elapsedNow().inWholeMilliseconds)
        }
        println("7-day catch-up, 380 people, ${w.frontier.total} frontier breakthroughs: $best ms")
        assertTrue("took $best ms", best < 20)
    }

    // ---- The Prophet ----

    @Test fun `focus is read from the Creator's words, offline, in English and Tagalog`() {
        assertEquals(listOf("AI", "MEDICINE"), FrontierFocus.parse("Focus the research on medicine and AI"))
        assertEquals(listOf("WATER"), FrontierFocus.parse("Let's prioritize water systems"))
        assertEquals(listOf("MEDICINE"), FrontierFocus.parse("unahin ang kalusugan"))
        assertNull(FrontierFocus.parse("How is the town doing?"))
        assertNull(FrontierFocus.parse("make the sanctuary a palace"))
        assertEquals(emptyList<String>(), FrontierFocus.parse("clear the focus, let them research freely"))
    }

    private val repo = InMemoryWorldRepository()
    private val commands = InMemoryCommandRepository()
    private val chatRepo = InMemoryChatRepository()
    private val session = WorldSession(repo, SimulationEngine(), FakeClock(1_700_000_000_000L), commands, chat = chatRepo)
    private val chat = ChatUseCase(session, IssueCommandUseCase(session), ReviseUseCase(session))

    @Test fun `gemini's optional frontierFocus is additive and older replies parse as before`() = runTest {
        CatchUpUseCase(session)()
        val w = session.locked { chat.liveWorld(session.loadOrCreate(), "x") }
        val req = ChatRequest("make the sanctuary a palace and focus on medicine", emptyList(), w)
        val both = GeminiChat.parse("""{"reply":"Yes.","actionType":"REMODEL","targetBuilding":"SANCTUARY","motif":"PALACE","frontierFocus":["Medicine","Artificial Intelligence"]}""", req)
        assertTrue(both.action is ChatAction.Remodel)
        assertEquals(listOf("MEDICINE", "AI"), both.frontierFocus)
        val old = GeminiChat.parse("""{"reply":"All is well.","actionType":"CONVERSE"}""", req)
        assertNull(old.frontierFocus)
        assertEquals(ChatAction.Converse, old.action)
        assertEquals(ChatAction.Beautify, GeminiChat.parse("""{"reply":"Yes.","actionType":"BEAUTIFY","frontierFocus":null}""", req).action)
        assertEquals(ChatAction.Answer("superheat"), GeminiChat.parse("""{"reply":"Here.","actionType":"ANSWER","topic":"superheat"}""", req).action)
        assertEquals(emptyList<String>(), GeminiChat.parse("""{"reply":"Balanced.","actionType":"CONVERSE","frontierFocus":[]}""", req).frontierFocus)
        val body = GeminiChat.body(req).toString()
        assertTrue(body.contains("frontierFocus"))
    }

    @Test fun `chat steers the frontier and persists the focus, and plain talk leaves it alone`() = runTest {
        CatchUpUseCase(session)()
        val talk = chat.send("How is the town doing?")
        assertEquals("CONVERSE", talk.reply.actionType)
        assertTrue(repo.snapshot!!.world.frontierFocusTags.isEmpty())
        val r = chat.send("Please focus the people's research on medicine")
        assertEquals(setOf("MEDICINE"), repo.snapshot!!.world.frontierFocusTags)
        assertTrue(r.reply.text.contains("Medicine"))
        chat.send("clear the focus")
        assertTrue(repo.snapshot!!.world.frontierFocusTags.isEmpty())
    }

    @Test fun `the live world carries a bounded systems summary`() = runTest {
        val big = withWorks(allOf(migrated()), CivicKey.DATA_CENTER, CivicKey.ISLAND_AI, CivicKey.CLOUD_ARCHIVE)
            .copy(frontier = FrontierState(
                pairCounts = FrontierCatalog.pairs.associate { it.id to 500 },
                recent = List(5) { FrontierRecord(FrontierCatalog.id("AI_MED", FrontierCatalog.pairs.first { p -> p.id == "AI_MED" }.mechanisms[0].key, it + 1), FrontierStatus.UNLOCKED, 0, 1, "a") },
            ))
        repo.snapshot = big
        val w = session.locked { chat.liveWorld(session.loadOrCreate(), "x") }
        val sys = w.systems!!
        assertTrue(sys.power!!.contains("MW"))
        assertTrue(sys.ai != null && sys.archive != null && sys.medicine != null)
        assertEquals(6_000, sys.frontier!!.total)
        assertTrue(sys.frontier!!.recentBreakthroughs.size <= 5)
        assertTrue(sys.frontier!!.byDiscipline.size <= 8)
        val json = GeminiChat.worldJson(w).toString()
        assertTrue("snapshot stays small: ${json.length}", json.length < 9_000)
    }

    // ---- Papers ----

    private class PaperProphet(val source: String) : ProphetRepository by com.deanxworld.domain.prophet.LocalProphetRepository() {
        var calls = 0
        override suspend fun research(request: ResearchRequest): ResearchAnswer {
            calls++
            return ResearchAnswer(request.topic, "# ${request.topic}\n\n## Abstract\nReal paper.", source)
        }
    }

    @Test fun `a gemini paper is cached forever, and offline gives an honest write-up that is not cached`() = runTest {
        val gem = PaperProphet("GEMINI")
        val s2 = WorldSession(repo, SimulationEngine(), FakeClock(0), commands, prophet = gem, chat = chatRepo)
        val pair = FrontierCatalog.pairs.first()
        val id = FrontierCatalog.id(pair.id, pair.mechanisms[0].key, 1)
        repo.snapshot = allOf(migrated()).copy(frontier = FrontierState(recent = listOf(FrontierRecord(id, FrontierStatus.UNLOCKED, 0, 1, "The abstract."))))
        val papers = FrontierPaperUseCase(s2)
        val a = papers.expand(id)
        assertEquals("GEMINI", a.source)
        assertFalse(a.cached)
        assertTrue(FrontierPaperUseCase.prompt(FrontierCatalog.node(id)!!, null).contains("never invent citations"))
        val b = papers.expand(id)
        assertTrue(b.cached)
        assertEquals(1, gem.calls)

        val offline = FrontierPaperUseCase(WorldSession(InMemoryWorldRepository().also { it.snapshot = repo.snapshot }, SimulationEngine(), FakeClock(0), commands, chat = chatRepo))
        val o = offline.expand(id)
        assertEquals("LOCAL", o.source)
        assertTrue(o.markdown.startsWith("# ") && o.markdown.contains("Written offline"))
    }
}

