package com.deanxworld.domain

import com.deanxworld.data.prophet.GeminiChat
import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.CivicPlanner
import com.deanxworld.domain.engine.ExpeditionPlanner
import com.deanxworld.domain.engine.Grid
import com.deanxworld.domain.engine.Institutions
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.engine.SnapshotView
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.engine.TransportPlanner
import com.deanxworld.domain.engine.TrialResolver
import com.deanxworld.domain.engine.Weather
import com.deanxworld.domain.engine.WorldView
import com.deanxworld.domain.model.Citizen
import com.deanxworld.domain.model.CivicKey
import com.deanxworld.domain.model.CivicStatus
import com.deanxworld.domain.model.CivicWork
import com.deanxworld.domain.model.ExpeditionStatus
import com.deanxworld.domain.model.FrontierEffect
import com.deanxworld.domain.model.Government
import com.deanxworld.domain.model.GovernmentForm
import com.deanxworld.domain.model.Motif
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.Role
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TechState
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.prophet.ChatAction
import com.deanxworld.domain.prophet.ChatRequest
import com.deanxworld.domain.prophet.LocalChat
import com.deanxworld.domain.prophet.ProphetRepository
import com.deanxworld.domain.prophet.ResearchAnswer
import com.deanxworld.domain.prophet.ResearchRequest
import com.deanxworld.domain.repository.InMemoryChatRepository
import com.deanxworld.domain.seed.SeedGenerator
import com.deanxworld.domain.usecase.BulletinUseCase
import com.deanxworld.domain.usecase.CatchUpUseCase
import com.deanxworld.domain.usecase.ChatUseCase
import com.deanxworld.domain.usecase.CultureView
import com.deanxworld.domain.usecase.IssueCommandUseCase
import com.deanxworld.domain.usecase.ReviseUseCase
import com.deanxworld.domain.usecase.WorldSession
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.TimeSource

/** Phase 7: transport, harbor, airport, weather, festivals, newspapers and expeditions (DESIGN.md §12). */
class Phase7Test {
    private val engine = SimulationEngine()
    private val year = TimeScale.YEAR_MS
    private val seven = TechCatalog.transportIds + TechCatalog.cultureIds
    private val sixB = TechCatalog.medicineIds + TechCatalog.utilityIds

    /** Like Dean's migrated Year 320 world: everything before Phase 7 known, six towns, a Republic, no Phase 7 anything. */
    private fun migrated(population: Int = 390, known: (String) -> Boolean = { it !in seven }): WorldSnapshot {
        val g = SeedGenerator.genesis(seed = 320, nowRealMs = 0, population = population).snapshot
        val specialists = SynthesisCatalog.recipes.map { Role(it.id, it.name, 1, it.parentA, it.parentB, 0) }
        val citizens = g.citizens.mapIndexed { i, c ->
            c.copy(roleId = if (i % 3 == 0) specialists[i % specialists.size].id else c.roleId, skillLevel = 40, birthWorldMs = Citizen.UNKNOWN_BIRTH)
        }
        val leader = citizens.first()
        return g.copy(
            world = g.world.copy(worldTimeMs = 320 * year + 100 * TimeScale.DAY_MS, currentEra = 5),
            roles = g.roles + specialists.filter { r -> g.roles.none { it.id == r.id } },
            citizens = citizens,
            techStates = TechCatalog.nodes.map { TechState(it.id, if (known(it.id)) TechStatus.UNLOCKED else TechStatus.LOCKED, if (known(it.id)) 0 else null) },
            projects = g.projects.filter { it.kind == ProjectKind.ARCHIVE },
            assignments = emptyList(),
            civic = g.civic.copy(
                government = Government(GovernmentForm.REPUBLIC, leader.id, leader.name, 0, 0, 0, nextElectionWorldMs = 330 * year),
                works = TransportPlanner.TOWNS.mapIndexed { i, k -> CivicWork(k, k.label, CivicStatus.ESTABLISHED, null, i.toLong(), i.toLong()) },
            ),
        )
    }

    private fun with(w: WorldSnapshot, vararg keys: CivicKey) = w.copy(
        civic = w.civic.copy(works = w.civic.works + keys.mapIndexed { i, k -> CivicWork(k, k.label, CivicStatus.ESTABLISHED, null, 10L + i, 10L + i) }),
    )

    private fun all(w: WorldSnapshot) = w.copy(techStates = TechCatalog.nodes.map { TechState(it.id, TechStatus.UNLOCKED, 0) })

    // ---- Latent discovery ----

    @Test fun `a mature world surfaces entry transport, harbor, flight and press as one-step hypotheses, and spawns nothing`() {
        val w = migrated()
        val r = engine.advance(w, w.world.worldTimeMs + 31 * TimeScale.DAY_MS)
        val st = r.snapshot.techStates.associateBy { it.techId }
        for (id in listOf("CARTWRIGHTS", "BOATBUILDING", "GLIDERS", "NEWSPAPERS", "METEOROLOGY", "WIND_SOLAR")) {
            assertTrue("$id surfaces", st.getValue(id).status != TechStatus.LOCKED)
        }
        for (id in listOf("STONE_ROADS", "POWERED_FLIGHT", "AVIATION", "MARITIME_ENGINEERING")) {
            assertEquals("$id waits for its own prerequisites", TechStatus.LOCKED, st.getValue(id).status)
        }
        val s = r.snapshot
        assertTrue("no transport work is spawned", s.civic.works.none { it.key.isTransport })
        assertTrue("no expedition is spawned", s.expeditions.isEmpty())
        assertTrue("no vehicles without a network", CultureView.scene(s).roadTier == 0 && CultureView.scene(s).harbor == 0 && !CultureView.scene(s).airport)
        assertTrue(s.world.unlockedMotifs.isEmpty() && s.world.floraPalettes.isEmpty())
        // Phase 7 core work comes before the open-ended frontier.
        assertTrue("frontier waits for the core tree", s.frontier.open.isEmpty() && s.frontier.total == 0)
        assertTrue("the people research Phase 7", s.projects.any { it.techId in seven })
        for (k in CultureView.TRANSPORT) assertFalse(k.name, TransportPlanner(com.deanxworld.domain.engine.EngineConfig()).ready(com.deanxworld.domain.engine.SimState(w), k))
    }

    @Test fun `modes emerge in whatever order the people find them`() {
        // Trams before motorcars: electric motors known, no combustion engine.
        val trams = migrated(known = { it !in seven && it != "INTERNAL_COMBUSTION" || it == "CARTWRIGHTS" || it == "STONE_ROADS" })
        val r = engine.advance(trams, trams.world.worldTimeMs + 31 * TimeScale.DAY_MS).snapshot.techStates.associateBy { it.techId }
        assertTrue(r.getValue("ELECTRIC_TRAMS").status != TechStatus.LOCKED)
        assertEquals(TechStatus.LOCKED, r.getValue("MOTOR_VEHICLES").status)
        // A harbor needs no aircraft, and aircraft need no harbor.
        assertTrue("MARITIME_ENGINEERING" !in TechCatalog.byId.getValue("AVIATION").prerequisites)
        assertTrue("AVIATION" !in TechCatalog.byId.getValue("MARITIME_ENGINEERING").prerequisites)
        // No upper era bound: every Phase 7 node is reachable from a fully mature world.
        val done = all(migrated())
        for (id in seven) assertTrue(TechCatalog.byId.getValue(id).prerequisites.all { p -> done.techStates.any { it.techId == p } })
    }

    @Test fun `first gliders and engines are long shots, and every novel vehicle keeps a 7 percent failure floor`() {
        assertTrue(TrialResolver.PIONEER_CAP_BP.getValue("GLIDERS") < TrialResolver.PIONEER_CAP_BP.getValue("POWERED_FLIGHT"))
        assertTrue(CivicPlanner.NOVEL_MAX_BP + 700 <= 10_000)
        for (id in TechCatalog.transportIds.filter { it in TechCatalog.prototypeIds }) assertTrue(id, TechCatalog.byId.getValue(id).isPrototype)
        // Real trial and error: across several worlds, first glider attempts often fail.
        var first = 0
        var firstFails = 0
        for (seed in 1..6) {
            val w = migrated(known = { it !in seven || it == "BOATBUILDING" }).let { it.copy(world = it.world.copy(rngSeed = seed.toLong(), rngState = seed * 7919L)) }
            val r = engine.advance(w, w.world.worldTimeMs + 4 * year)
            val gliders = r.trials.filter { it.techId == "GLIDERS" }
            gliders.firstOrNull { it.attempt == 1 }?.let { t ->
                first++
                if (!t.succeeded) firstFails++
                assertTrue("first glider odds ${t.chanceBp}", t.chanceBp <= TrialResolver.PIONEER_CAP_BP.getValue("GLIDERS"))
            }
        }
        assertTrue("some worlds tried gliders: $first", first >= 3)
        assertTrue("at least one first glider failed to lift ($firstFails of $first)", firstFails >= 1)
    }

    // ---- Transport works ----

    @Test fun `roads, harbor and airport are proposed only when known and needed, two at a time`() {
        val w = all(migrated())
        val r = engine.advance(w, w.world.worldTimeMs + 2 * 31 * TimeScale.DAY_MS).snapshot
        val building = r.civic.works.filter { it.key.isTransport }
        assertTrue(building.isNotEmpty())
        assertTrue(building.count { it.status == CivicStatus.BUILDING } <= TransportPlanner.MAX_ACTIVE)
        assertEquals(CivicKey.CART_TRACKS, building.first().key)
        // The seaport only follows a working dock; the dock needs Port Town.
        val noPort = all(migrated()).let { it.copy(civic = it.civic.copy(works = it.civic.works.filter { w -> w.key != CivicKey.PORT_TOWN })) }
        val s = com.deanxworld.domain.engine.SimState(noPort)
        val tp = TransportPlanner(com.deanxworld.domain.engine.EngineConfig())
        assertFalse(tp.ready(s, CivicKey.WOODEN_DOCK))
        assertFalse(tp.ready(s, CivicKey.SEAPORT))
        // Fifty years on, a mature world has its whole network, with construction projects only (no research slots).
        val later = engine.advance(w, w.world.worldTimeMs + 50 * year).snapshot
        for (k in CultureView.TRANSPORT) assertTrue("$k built", later.civic.established(k))
        assertTrue(later.projects.filter { it.title.startsWith(CivicPlanner.CIVIC_PREFIX) }.all { it.kind == ProjectKind.CONSTRUCTION && it.techId == null })
    }

    // ---- Weather and the grid ----

    @Test fun `weather is deterministic, gentle, and only ever adds supply`() {
        val seed = 1797320969088L
        assertEquals(Weather.kind(seed, 12_345), Weather.kind(seed, 12_345))
        val kinds = (0 until 3650).map { Weather.kind(seed, it.toLong()) }.toSet()
        assertTrue("all three skies occur: $kinds", kinds.size == 3)
        var prev = Weather.forGrid(seed, 0)
        for (d in 30L until 3650L step 30) {
            val a = Weather.forGrid(seed, d)
            assertTrue(a.damBonusPct in 0..Weather.MAX_DAM_BONUS_PCT && a.renewableBonusPct in 0..Weather.MAX_RENEWABLE_BONUS_PCT)
            assertTrue("rolling average moves slowly", kotlin.math.abs(a.rain - prev.rain) < 400)
            prev = a
        }
        // Constant within a review period, so split advances stay identical.
        assertEquals(Weather.forGrid(seed, 60), Weather.forGrid(seed, 89))
    }

    @Test fun `weather cycles raise no false grid-strain alerts and never flap`() {
        // A healthy grid with a dam and renewables: years of rain, wind and calm, and no alert.
        val healthy = with(all(migrated()), CivicKey.HYDRO_DAM)
        val r = engine.advance(healthy, healthy.world.worldTimeMs + 3 * year)
        assertTrue(r.events.none { it.type == SimEventType.GRID_STRAINED })
        // Weather adds, never subtracts.
        val g = Grid.status(SnapshotView(healthy))
        assertTrue(g.weatherKw >= 0)
        assertTrue(g.supplyKw - g.weatherKw > 0)
        // A grid short even in calm weather is reported once, however the weather swings after.
        val short = with(migrated(population = 30, known = { it !in seven || it == "WIND_SOLAR" }), CivicKey.DATA_CENTER, CivicKey.ISLAND_AI, CivicKey.CLOUD_ARCHIVE, CivicKey.TEACHING_HOSPITAL)
        val sg = Grid.status(SnapshotView(short))
        if (sg.calmPowerShort) {
            val rs = engine.advance(short, short.world.worldTimeMs + 3 * year)
            assertTrue("announced at most once: ${rs.events.count { it.type == SimEventType.GRID_STRAINED }}", rs.events.count { it.type == SimEventType.GRID_STRAINED } <= 1)
        }
    }

    // ---- Expeditions ----

    private class Maxed(private val points: Int) : WorldView {
        override val population = 1
        override fun unlocked(techId: String) = true
        override fun established(key: CivicKey) = true
        override fun hasPolicy(key: String) = true
        override fun roleCount(roleId: String) = 1_000_000
        override fun effectPoints(effect: FrontierEffect) = points
        override fun mineralBoost() = true
    }

    @Test fun `rare minerals speed research but never past the 3x cap`() {
        for (p in listOf(0, 10, 1_000_000, Int.MAX_VALUE)) assertTrue(Institutions.speedBp(Maxed(p)) in 10_000 until 30_000)
    }

    @Test fun `expeditions sail one at a time, come home, and grant bounded payoffs`() {
        val w = with(all(migrated()), CivicKey.WOODEN_DOCK, CivicKey.SEAPORT, CivicKey.AIRPORT)
        val r = engine.advance(w, w.world.worldTimeMs + 40 * year)
        val s = r.snapshot
        val departed = r.events.filter { it.type == SimEventType.EXPEDITION_DEPARTED }
        val returned = r.events.filter { it.type == SimEventType.EXPEDITION_RETURNED }
        assertTrue("several voyages: ${departed.size}", departed.size >= 3)
        assertTrue(departed.size - returned.size in 0..1)
        departed.zipWithNext().forEach { (a, b) -> assertTrue(b.worldTimeMs - a.worldTimeMs >= ExpeditionPlanner.COOLDOWN_DAYS * TimeScale.DAY_MS) }
        assertTrue(s.expeditions.count { it.status == ExpeditionStatus.UNDERWAY } <= 1)
        assertTrue(s.world.unlockedMotifs.all { m -> Motif.entries.single { it.name == m }.fromExpedition })
        assertTrue(s.world.floraPalettes.all { it in ExpeditionPlanner.FLORA_PALETTES.indices })
        assertTrue(s.world.mineralBoostUntilWorldMs <= s.world.worldTimeMs + ExpeditionPlanner.BOOST_DAYS * TimeScale.DAY_MS)
        assertTrue(s.expeditions.size <= com.deanxworld.domain.model.Expedition.KEEP)
        assertTrue(s.expeditions.filter { it.status == ExpeditionStatus.RETURNED }.all { it.payoff != null && !it.finding.isNullOrBlank() })
        // Motifs from abroad join the six, and none of the six is lost.
        assertTrue(Motif.available(s.world.unlockedMotifs).containsAll(Motif.base))
        // Without a government (too few people to form one), no one sends them.
        val small = with(all(migrated(population = 100)), CivicKey.WOODEN_DOCK, CivicKey.AIRPORT)
        val noGov = small.copy(civic = small.civic.copy(government = null))
        assertTrue(engine.advance(noGov, noGov.world.worldTimeMs + 5 * year).events.none { it.type == SimEventType.EXPEDITION_DEPARTED })
    }

    @Test fun `split advances stay identical with festivals, weather and expeditions`() {
        val w = with(all(migrated(population = 120)), CivicKey.WOODEN_DOCK, CivicKey.HYDRO_DAM)
        val end = w.world.worldTimeMs + 12 * year
        val whole = engine.advance(w, end).snapshot
        var s = w
        var t = w.world.worldTimeMs
        var i = 0
        while (t < end) { t = minOf(end, t + (17 + (i++ % 5) * 41) * TimeScale.DAY_MS + 3_600_000L * (i % 7)); s = engine.advance(s, t).snapshot }
        assertEquals(whole.world, s.world)
        assertEquals(whole.expeditions, s.expeditions)
        assertEquals(whole.citizens, s.citizens)
    }

    // ---- Festivals ----

    @Test fun `festivals follow genuine milestones, and the greatest one wins`() {
        val w = migrated()
        val s = com.deanxworld.domain.engine.SimState(w)
        s.worldTimeMs = w.world.worldTimeMs
        s.log(SimEventType.LEADER_CHOSEN, "1", "x")
        assertEquals("Election Day Festival", s.festivalName)
        s.log(SimEventType.TECH_UNLOCKED, "POWERED_FLIGHT", "Unlocked Powered Flight")
        assertEquals("First Flight Festival", s.festivalName)
        s.log(SimEventType.EXPEDITION_RETURNED, "1", "home")
        assertEquals("a smaller festival never cuts a greater one short", "First Flight Festival", s.festivalName)
        assertEquals(2, s.events.count { it.type == SimEventType.FESTIVAL })
        // No gatherings yet: no festivals.
        val young = com.deanxworld.domain.engine.SimState(migrated(known = { false }))
        young.log(SimEventType.ERA_ADVANCED, "1", "x")
        assertTrue(young.events.none { it.type == SimEventType.FESTIVAL })
    }

    // ---- Newspapers ----

    private fun events(): List<SimEvent> = listOf(
        SimEvent(1, 330 * year, SimEventType.TECH_UNLOCKED, "RADIO", "Unlocked Radio Broadcasting"),
        SimEvent(2, 330 * year + 2 * TimeScale.DAY_MS, SimEventType.FESTIVAL, "BREAKTHROUGH", "The people hold the Festival of Radio Broadcasting: citizens gather in the plazas"),
        SimEvent(3, 330 * year + 40 * TimeScale.DAY_MS, SimEventType.EXPEDITION_DEPARTED, "1", "The Wayfinder Expedition sails for the Coral Reaches, sent by the President X and led by Y (200 days)"),
        SimEvent(4, 300 * year, SimEventType.TECH_UNLOCKED, "WHEEL", "Unlocked The Wheel"),
    )

    @Test fun `bulletins are deterministic local templates that only appear once the press exists`() {
        val before = migrated()
        assertTrue(CultureView.bulletins(before, events()).isEmpty())
        val press = before.copy(techStates = before.techStates.map { if (it.techId == "NEWSPAPERS" || it.techId == "RADIO") it.copy(status = TechStatus.UNLOCKED, unlockedAtWorldMs = 329 * year) else it })
        val a = CultureView.bulletins(press, events())
        assertEquals(a, CultureView.bulletins(press, events()))
        assertEquals(2, a.size)
        assertTrue(a.none { b -> b.items.any { it.contains("Wheel") } || b.headline.contains("WHEEL") })
        assertTrue(a.last().headline.contains("RADIO") || a.last().headline.contains("FESTIVAL"))
        val offline = CultureView.offlineArticle(a.first())
        assertTrue(offline.startsWith("# ") && offline.contains("offline edition"))
    }

    private class ArticleProphet(val source: String) : ProphetRepository by com.deanxworld.domain.prophet.LocalProphetRepository() {
        var calls = 0
        override suspend fun research(request: ResearchRequest): ResearchAnswer { calls++; return ResearchAnswer(request.topic, "# Island news\n\nA real article.", source) }
    }

    private val repo = InMemoryWorldRepository()
    private val commands = InMemoryCommandRepository()
    private val chatRepo = InMemoryChatRepository()

    @Test fun `a full article is fetched on tap, cached forever, and offline is honest and not cached`() = runTest {
        val b = CultureView.Bulletin("12", "The Island Herald", "Year 331, spring", "FIRST FLIGHT FESTIVAL DRAWS CROWDS", listOf("Unlocked Powered Flight"), false)
        assertTrue(BulletinUseCase.prompt(b).contains("without inventing"))
        val gem = ArticleProphet("GEMINI")
        val uc = BulletinUseCase(WorldSession(repo, SimulationEngine(), FakeClock(0), commands, prophet = gem, chat = chatRepo))
        val a = uc.expand(b)
        assertEquals("GEMINI", a.source)
        assertFalse(a.cached)
        assertTrue(uc.expand(b).cached)
        assertEquals(1, gem.calls)
        val off = BulletinUseCase(WorldSession(InMemoryWorldRepository(), SimulationEngine(), FakeClock(0), commands, chat = chatRepo)).expand(b)
        assertEquals("LOCAL", off.source)
        assertFalse(off.cached)
    }

    // ---- The Prophet ----

    private val session = WorldSession(repo, SimulationEngine(), FakeClock(1_700_000_000_000L), commands, chat = chatRepo)
    private val chat = ChatUseCase(session, IssueCommandUseCase(session), ReviseUseCase(session))

    @Test fun `the live world knows transport, weather, festivals and expeditions, compactly`() = runTest {
        val w = with(all(migrated()), CivicKey.CART_TRACKS, CivicKey.WOODEN_DOCK, CivicKey.AIRPORT)
            .let { it.copy(world = it.world.copy(festivalName = "Harbor Festival", festivalKind = "OPENING", festivalUntilWorldMs = it.world.worldTimeMs + 1, unlockedMotifs = setOf("CORAL_STONE"))) }
        repo.snapshot = w
        val live = session.locked { chat.liveWorld(session.loadOrCreate(), "x") }
        val c = live.culture!!
        assertTrue(c.transport.contains("Airport") && c.transport.contains("Wooden Dock"))
        assertEquals("Harbor Festival", c.festival)
        assertNotNull(c.weather)
        assertTrue(Motif.CORAL_STONE in live.motifs && Motif.TIDE_DOME !in live.motifs)
        val json = GeminiChat.worldJson(live).toString()
        assertTrue(json.contains("\"culture\"") && json.contains("availableMotifs") && json.contains("CORAL_STONE"))
        assertTrue("snapshot stays small: ${json.length}", json.length < 9_000)
    }

    @Test fun `older prophet intents parse exactly as before, and unknown styles are refused politely`() = runTest {
        CatchUpUseCase(session)()
        val w = session.locked { chat.liveWorld(session.loadOrCreate(), "x") }
        val req = ChatRequest("make the sanctuary a palace", emptyList(), w)
        assertTrue(GeminiChat.parse("""{"reply":"Yes.","actionType":"REMODEL","targetBuilding":"SANCTUARY","motif":"PALACE"}""", req).action is ChatAction.Remodel)
        assertEquals(ChatAction.Converse, GeminiChat.parse("""{"reply":"Hi.","actionType":"CONVERSE"}""", req).action)
        assertEquals(ChatAction.Beautify, GeminiChat.parse("""{"reply":"Yes.","actionType":"BEAUTIFY"}""", req).action)
        assertEquals(ChatAction.Answer("superheat"), GeminiChat.parse("""{"reply":"Here.","actionType":"ANSWER","topic":"superheat"}""", req).action)
        assertTrue(GeminiChat.parse("""{"reply":"Yes.","actionType":"COMMISSION","deliverable":"report","topic":"chiller maintenance"}""", req).action is ChatAction.Commission)
        assertEquals(listOf("MEDICINE"), GeminiChat.parse("""{"reply":"Yes.","actionType":"CONVERSE","frontierFocus":["Medicine"]}""", req).frontierFocus)
        // A style the people have never seen: Gemini's REMODEL becomes CONVERSE; the local Prophet explains.
        val coral = ChatRequest("make the sanctuary coral stone", emptyList(), w)
        assertEquals(ChatAction.Converse, GeminiChat.parse("""{"reply":"Yes.","actionType":"REMODEL","targetBuilding":"SANCTUARY","motif":"CORAL_STONE"}""", coral).action)
        val local = LocalChat.reply(coral)
        assertEquals(ChatAction.Converse, local.action)
        assertTrue(local.reply.contains("expedition"))
        // Once an expedition brings it home, it works.
        val known = ChatRequest("make the sanctuary coral stone", emptyList(), w.copy(motifs = Motif.available(setOf("CORAL_STONE"))))
        assertTrue(LocalChat.reply(known).action is ChatAction.Remodel)
        assertTrue(GeminiChat.body(req).toString().contains("availableMotifs"))
    }

    // ---- Performance ----

    @Test fun `seven days away with every Phase 7 system running stays under 20 ms`() {
        val w0 = with(all(migrated()), *CultureView.TRANSPORT.toTypedArray(), CivicKey.HYDRO_DAM)
        val w = engine.advance(w0, w0.world.worldTimeMs + 3 * year).snapshot
        assertTrue(w.expeditions.isNotEmpty())
        val sevenDays = 7 * 24 * 3_600_000L
        repeat(30) { engine.advanceReal(w, sevenDays) } // JIT warm-up
        var best = Long.MAX_VALUE
        repeat(10) {
            val mark = TimeSource.Monotonic.markNow()
            engine.advanceReal(w, sevenDays)
            best = minOf(best, mark.elapsedNow().inWholeMilliseconds)
        }
        println("7-day catch-up, 390 people, full Phase 7 world: $best ms")
        assertTrue("took $best ms", best < 20)
    }
}
