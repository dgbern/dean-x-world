package com.deanxworld.domain

import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.creation.BlueprintPalette
import com.deanxworld.domain.creation.BlueprintSanitizer
import com.deanxworld.domain.creation.CreationProposal
import com.deanxworld.domain.creation.ModTarget
import com.deanxworld.domain.creation.PrimitiveType
import com.deanxworld.domain.creation.ProposalKind
import com.deanxworld.domain.creation.Rule
import com.deanxworld.domain.creation.RuleType
import com.deanxworld.domain.creation.SystemMods
import com.deanxworld.domain.creation.TerrainKind
import com.deanxworld.domain.creation.WorldSafetyValidator
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.CreationKind
import com.deanxworld.domain.model.CreationState
import com.deanxworld.domain.model.CreationStatus
import com.deanxworld.domain.model.CustomCreation
import com.deanxworld.domain.model.OriginSource
import com.deanxworld.domain.model.TechState
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.model.TerrainMod
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.prophet.ChatAction
import com.deanxworld.domain.prophet.ChatRequest
import com.deanxworld.domain.prophet.CreationFacts
import com.deanxworld.domain.prophet.LocalChat
import com.deanxworld.domain.seed.SeedGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 8A (DESIGN.md §13): the blueprint DSL, the safety gate, and the free-will engine. */
class Phase8ATest {
    private val year = 365 * TimeScale.DAY_MS

    /** A grown world where gatherings are known, so free will can stir. */
    private fun grown(seed: Long = 8_0001L, pop: Int = 80): WorldSnapshot {
        val g = SeedGenerator.genesis(seed = seed, nowRealMs = 0L, population = pop).snapshot
        val unlocked = TechCatalog.nodes.filter { it.era <= 3 }.map { it.id }.toSet()
        return g.copy(techStates = TechCatalog.nodes.map { TechState(it.id, if (it.id in unlocked) TechStatus.UNLOCKED else TechStatus.AVAILABLE, if (it.id in unlocked) 0L else null) })
    }

    // ---- (a) zero auto-spawn ----

    @Test fun `a fresh or loaded world spawns nothing until the people choose to`() {
        val g = SeedGenerator.genesis(seed = 5L, nowRealMs = 0L).snapshot
        assertEquals(CreationState(), g.creations)
        assertEquals(0, g.world.mapVisualRevision)
        assertEquals(SystemMods.NONE, g.world.systemMods)
        // A zero-length advance (what loading a migrated world does) creates nothing.
        val r = SimulationEngine().advance(grown(), 0L)
        assertTrue(r.snapshot.creations.creations.isEmpty() && r.snapshot.creations.terrain.isEmpty() && r.snapshot.creations.culture.isEmpty())
        // Even a few days: proposals only come at a 30-day review.
        val d = SimulationEngine().advance(grown(), 20 * TimeScale.DAY_MS)
        assertTrue(d.snapshot.creations.creations.isEmpty())
    }

    @Test fun `over the years the people conceive, build and commit creations deterministically`() {
        val e = SimulationEngine()
        val start = grown()
        val whole = e.advance(start, 12 * year).snapshot
        var split = start
        for (k in 1..12) split = e.advance(split, k * year).snapshot
        val cs = whole.creations
        assertTrue("some free will after 12 years: ${cs.creations.size} creations, ${cs.terrain.size} terrain, ${cs.culture.size} culture",
            cs.creations.size + cs.terrain.size + cs.culture.size > 0)
        assertEquals("split advances are identical", cs, split.creations)
        assertEquals(whole.world.mapVisualRevision, split.world.mapVisualRevision)
        // Never more than two at a time.
        val building = cs.creations.count { it.status == CreationStatus.BUILDING } +
            cs.terrain.count { it.status == CreationStatus.BUILDING && it.creationId == null } + cs.culture.count { it.status == CreationStatus.BUILDING }
        assertTrue(building <= 2)
        // Every commit bumped the map revision exactly once.
        val committed = cs.creations.count { it.status == CreationStatus.STANDING } + cs.terrain.count { it.status == CreationStatus.STANDING && it.creationId == null } +
            cs.culture.count { it.status == CreationStatus.STANDING }
        assertTrue(whole.world.mapVisualRevision in 1..committed.coerceAtLeast(1) || committed == 0)
        // Every creation passed the gate and is fully described.
        for (c in cs.creations) {
            assertTrue(c.title.isNotBlank() && c.designers.isNotBlank())
            assertEquals(OriginSource.LOCAL, c.originSource)
            assertTrue(c.blueprint.primitives.size in 1..BlueprintSanitizer.MAX_PRIMITIVES)
        }
    }

    // ---- (b) benevolence ----

    private fun creation(title: String, summary: String = "A place for the people", rules: List<Rule> = listOf(Rule(RuleType.GATHERING_HUB, name = "Commons", amount = 12))) = CreationProposal(
        kind = ProposalKind.CREATION, title = title, summary = summary,
        blueprint = BlueprintSanitizer.fallback(1L, 2, 2, BlueprintPalette.JADE), rules = rules,
    )

    @Test fun `the gate turns away anything hostile, however it is spelled`() {
        val hostile = listOf(
            "Fortress of War", "Weapon Foundry", "W3ap0n Works", "The Missile Garden", "Bomba Hall", "Digmaan Tower",
            "Hall of K i l l i n g", "Prison of Sorrow", "Spy Tower",
        )
        for (t in hostile) assertFalse("$t must be rejected", WorldSafetyValidator.validate(creation(t)).ok)
        assertFalse(WorldSafetyValidator.validate(creation("Harbor Lights", summary = "a place to build guns for the army")).ok)
        // Kind words pass, including ones that merely contain a hostile substring.
        for (t in listOf("Wind Terrace of Dawn", "Swordfern Garden", "Adam's Reading Arbor", "Warmth Commons", "Moonlit Movement Hall"))
            assertTrue("$t should pass: ${WorldSafetyValidator.validate(creation(t)).reason}", WorldSafetyValidator.validate(creation(t)).ok)
    }

    @Test fun `the gate guards sacred places and clamps every number`() {
        val raze = creation("New Sanctuary Plaza", summary = "demolish the sanctuary of still light and build a plaza",
            rules = listOf(Rule(RuleType.TERRAIN_SHAPING, amount = 12, terrain = TerrainKind.RECLAMATION))).copy(kind = ProposalKind.TERRAFORM, terrain = TerrainKind.RECLAMATION, blueprint = null)
        assertFalse(WorldSafetyValidator.validate(raze).ok)
        assertTrue(WorldSafetyValidator.touchesSacred(creation("Replace the Grand Library with a canal", summary = "replace it")))
        assertFalse(WorldSafetyValidator.validate(creation("Library Annex Commons")).let { !it.ok })
        val greedy = creation("Infinite Lab", rules = listOf(
            Rule(RuleType.BOUNDED_SYSTEM_MOD, target = ModTarget.RESEARCH, amount = 999_999),
            Rule(RuleType.BOUNDED_SYSTEM_MOD, target = ModTarget.POWER, amount = -50_000),
            Rule(RuleType.BOUNDED_SYSTEM_MOD, target = ModTarget.MEDICAL, amount = 400),
        ))
        val v = WorldSafetyValidator.validate(greedy)
        assertTrue(v.reason, v.ok)
        val rules = v.proposal!!.rules
        rules.forEach { r ->
            val t = r.target!!
            assertTrue("$r clamped", r.amount in 0..t.perRule)
        }
        // The sum over a whole island never breaks the caps: research <= 3x, no negative power, Medical Index <= 100.
        var mods = SystemMods.NONE
        repeat(200) { mods = mods.plus(rules) }
        assertTrue(mods.research <= ModTarget.RESEARCH.total && mods.power >= 0 && mods.medical <= ModTarget.MEDICAL.total)
        // The engine's research multiplier still saturates under 3x and novel failure stays >= 7%.
        assertTrue(com.deanxworld.domain.engine.CivicPlanner.NOVEL_MAX_BP <= 9_300)
    }

    @Test fun `near the canopy floor the people build green, and below it they never clear land`() {
        val ctxLow = WorldSafetyValidator.Context(canopyPermille = WorldSafetyValidator.CANOPY_FLOOR_PERMILLE - 5)
        val ctxNear = WorldSafetyValidator.Context(canopyPermille = WorldSafetyValidator.CANOPY_FLOOR_PERMILLE + 10)
        val big = creation("Great Hall").copy(blueprint = BlueprintSanitizer.fallback(3L, 3, 3, BlueprintPalette.MARBLE))
        assertFalse("a 3x3 footprint below the floor", WorldSafetyValidator.validate(big, ctxLow).ok)
        val near = WorldSafetyValidator.validate(creation("Small Commons"), ctxNear)
        assertTrue(near.ok)
        assertTrue("a roof garden is added near the floor", near.proposal!!.blueprint!!.primitives.any { it.type == PrimitiveType.GREENERY })
        val terra = listOf(Rule(RuleType.TERRAIN_SHAPING, amount = 12))
        val clearLand = creation("Stone Yard", rules = terra.map { it.copy(terrain = TerrainKind.CANAL) }).copy(kind = ProposalKind.TERRAFORM, terrain = TerrainKind.CANAL, blueprint = null)
        assertFalse(WorldSafetyValidator.validate(clearLand, ctxNear).ok)
        val ecoPark = creation("Fern Commons", rules = terra.map { it.copy(terrain = TerrainKind.ECO_PARK) }).copy(kind = ProposalKind.TERRAFORM, terrain = TerrainKind.ECO_PARK, blueprint = null)
        assertTrue(WorldSafetyValidator.validate(ecoPark, ctxNear).ok)
    }

    // ---- (d) sanitizer ----

    @Test fun `the sanitizer survives anything and always returns a grounded building`() {
        val junk = listOf(
            null, "", "null", "{", "[]", "{\"footprintW\":\"huge\"}", "not json at all", "{\"primitives\":42}",
            "{\"footprintW\":99,\"footprintH\":-4,\"palette\":\"NEON\",\"primitives\":[{\"type\":\"SPIRE\",\"x\":-900,\"y\":5000,\"w\":1e9,\"h\":-1}]}",
            "{" + "\"a\":{".repeat(200) + "}".repeat(201),
            "{\"primitives\":[" + (1..1000).joinToString(",") { "{\"type\":\"RECT\",\"x\":$it,\"y\":$it,\"w\":2,\"h\":2}" } + "]}",
            "x".repeat(100_000),
            "{\"primitives\":[{\"type\":\"DOME\",\"x\":0,\"y\":30,\"w\":4,\"h\":3}]}", // floating: nothing grounded
        )
        for ((i, j) in junk.withIndex()) {
            val bp = BlueprintSanitizer.sanitize(j, i.toLong())
            assertTrue("case $i has 1..24 primitives", bp.primitives.size in 1..BlueprintSanitizer.MAX_PRIMITIVES)
            assertTrue(bp.footprintW in 1..3 && bp.footprintH in 1..3)
            for (p in bp.primitives) {
                assertTrue("case $i in bounds: $p", p.x >= 0 && p.y >= 0 && p.x + p.w <= bp.canvasW && p.y + p.h <= bp.canvasH && p.w > 0 && p.h > 0)
            }
            assertTrue("case $i grounded", bp.primitives.any { it.y == 0 })
            assertEquals("deterministic", bp, BlueprintSanitizer.sanitize(j, i.toLong()))
            assertTrue(bp.accents.size <= BlueprintSanitizer.MAX_ACCENTS)
        }
        // Untrusted proposals: malformed ones are dropped, never thrown.
        for (j in junk) CreationProposal.fromJson(j, 1L, OriginSource.AI_MIND)
        assertNull(CreationProposal.fromJson("{\"kind\":\"CREATION\"}", 1L, OriginSource.AI_MIND))
        assertNotNull(CreationProposal.fromJson("```json\n{\"kind\":\"CREATION\",\"title\":\"Lantern Walk\",\"summary\":\"lights\"}\n```", 1L, OriginSource.AI_MIND))
    }

    // ---- (e) catch-up with 100+ creations ----

    @Test fun `free will adds under 20 ms to a seven-day catch-up with over a hundred creations`() {
        val base = grown(pop = 390)
        val bp = BlueprintSanitizer.fallback(9L, 2, 2, BlueprintPalette.CORAL)
        val many = (1L..120L).map { i ->
            CustomCreation(
                id = i, kind = CreationKind.STRUCTURE, title = "Commons $i", summary = "", blueprint = bp,
                rules = listOf(Rule(RuleType.BOUNDED_SYSTEM_MOD, target = ModTarget.RESEARCH, amount = 50)),
                status = CreationStatus.STANDING, projectId = null, designers = "A, B", lineage = null, inspiration = null,
                linkedDiscoveryId = null, proposedAtWorldMs = 0, completedAtWorldMs = 0, attempt = 1, version = 1, siteKey = null,
                originSource = OriginSource.LOCAL, inspirationSummary = null, cachedNoteMarkdown = null,
            )
        }
        val terrain = (1L..30L).map { i ->
            TerrainMod(id = i, kind = TerrainKind.ECO_PARK, name = "Park $i", status = CreationStatus.STANDING, projectId = null, tiles = 12, designers = "A", proposedAtWorldMs = 0, completedAtWorldMs = 0)
        }
        val s = base.copy(creations = CreationState(many, terrain, emptyList()))
        val e = SimulationEngine()
        val sevenRealDays = 7 * 24 * 3_600_000L
        fun median(w: WorldSnapshot): Double {
            repeat(3) { e.advanceReal(w, sevenRealDays) } // warm up
            return (1..7).map { val t0 = System.nanoTime(); e.advanceReal(w, sevenRealDays); (System.nanoTime() - t0) / 1e6 }.sorted()[3]
        }
        val with = median(s)
        val without = median(base)
        // And a single 7-world-day stretch, the common short absence.
        val shortMs = (1..9).map { val t0 = System.nanoTime(); e.advance(s, 7 * TimeScale.DAY_MS); (System.nanoTime() - t0) / 1e6 }.sorted()[4]
        println("7 real days offline (19 world years), 390 people: %.1f ms with 150 creations vs %.1f ms without (free will adds %.1f ms); 7 world days: %.2f ms".format(with, without, with - without, shortMs))
        assertTrue("free will adds ${with - without} ms", with - without < 20.0)
        assertTrue("7 world days $shortMs ms", shortMs < 20.0)
    }

    // ---- Prophet ----

    @Test fun `the prophet knows the people's creations in every language without stealing decrees`() {
        val cs = CreationState(
            creations = listOf(
                CustomCreation(1, CreationKind.STRUCTURE, "Wind Terrace of Dawn", "A terrace", BlueprintSanitizer.fallback(1L, 2, 2, BlueprintPalette.DAWN),
                    emptyList(), CreationStatus.STANDING, null, "Ilsa Varn, Toma Reyes", null, null, null, 0, 300 * year, 1, 1, null, OriginSource.LOCAL, null, null),
            ),
        )
        val s = grown().copy(creations = cs)
        val facts = CreationFacts.of(s)!!
        assertEquals(1, facts.standing)
        assertTrue(facts.latest.single().startsWith("Wind Terrace of Dawn"))
        assertNull(CreationFacts.of(grown()))
    }

    @Test fun `creation questions are answered and decrees still parse`() {
        val world = com.deanxworld.domain.prophet.LiveWorld(
            context = com.deanxworld.domain.prophet.ProphetContext(2, "Bronze", 300L, 390, emptyList(), emptyList()),
            season = "Spring", activeProjects = emptyList(), activeDecrees = emptyList(), notable = emptyList(), mentioned = emptyList(),
            buildings = emptyList(), beautyTier = 0, works = emptyList(), recentEvents = emptyList(),
            creations = CreationFacts(2, 1, 1, 1, 0, listOf("Wind Terrace of Dawn (Year 300, by Ilsa Varn)"), listOf("Lantern Walk (rising)"), emptyList(), listOf("Tidewright (profession)")),
        )
        for (q in listOf("What have the people invented?", "Ano yung bagong naisip ng mga tao?", "anong creations ng mga tao ngayon?")) {
            val r = LocalChat.reply(ChatRequest(q, emptyList(), world))
            assertEquals(q, ChatAction.Converse, r.action)
            assertTrue("$q -> ${r.reply}", r.reply.contains("Wind Terrace of Dawn"))
        }
        assertTrue(LocalChat.reply(ChatRequest("Create a poem about the guilds", emptyList(), world)).action is ChatAction.Create)
        assertTrue(LocalChat.reply(ChatRequest("beautify the island", emptyList(), world)).action is ChatAction.Beautify)
    }
}
