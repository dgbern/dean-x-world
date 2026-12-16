package com.deanxworld.domain

import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.imagination.ImaginationBudget
import com.deanxworld.domain.imagination.ImaginationMind
import com.deanxworld.domain.imagination.ImaginationStore
import com.deanxworld.domain.imagination.MindException
import com.deanxworld.domain.model.OriginSource
import com.deanxworld.domain.model.TechState
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.prophet.ChatAction
import com.deanxworld.domain.prophet.ChatRequest
import com.deanxworld.domain.prophet.CreationFacts
import com.deanxworld.domain.prophet.LocalChat
import com.deanxworld.domain.prophet.ResearchAnswer
import com.deanxworld.domain.prophet.ResearchRequest
import com.deanxworld.domain.repository.InMemoryChatRepository
import com.deanxworld.domain.seed.SeedGenerator
import com.deanxworld.domain.usecase.AdvanceUseCase
import com.deanxworld.domain.usecase.CatchUpUseCase
import com.deanxworld.domain.usecase.ChatUseCase
import com.deanxworld.domain.usecase.CreationNoteUseCase
import com.deanxworld.domain.usecase.FrontierPaperUseCase
import com.deanxworld.domain.usecase.ImaginationUseCase
import com.deanxworld.domain.usecase.IssueCommandUseCase
import com.deanxworld.domain.usecase.ReviseUseCase
import com.deanxworld.domain.usecase.WorldSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** Phase 8B (DESIGN.md §14): the AI imagination mind, its budget, its safety and its notes. */
class Phase8BTest {
    private val start = 1_800_000_000_000L
    private val clock = FakeClock(start)
    private val repo = InMemoryWorldRepository()
    private val chatRepo = InMemoryChatRepository()
    private val session = WorldSession(repo, SimulationEngine(), clock, InMemoryCommandRepository(), chat = chatRepo)
    private val store = ImaginationStore.InMemory()
    private val zone = ZoneId.of("Asia/Manila")

    private class FakeMind(var reply: () -> String) : ImaginationMind {
        var calls = 0
        override suspend fun imagine(system: String, prompt: String): String { calls++; return reply() }
    }

    private val good = """{"kind":"CREATION","title":"Lantern Bridge Garden","summary":"a garden of lanterns where neighbours meet at dusk",
        "inspiration":"the glow of the harbor at night","designers":["nobody real"],
        "rules":[{"type":"GATHERING_HUB","name":"Dusk Circle","amount":20},{"type":"CULTURAL_TRADITION","name":"Night of Lanterns"}],
        "blueprint":{"w":2,"h":2,"palette":"MOONLIT","primitives":[{"t":"RECT","x":1,"y":0,"w":10,"h":8},{"t":"GREENERY","x":0,"y":8,"w":12,"h":2},
        {"t":"ANIMATED_ACCENT","x":6,"y":10,"k":"LANTERN"}]}}"""

    private suspend fun grownWorld(): WorldSnapshot {
        val g = SeedGenerator.genesis(seed = 4242L, nowRealMs = start, population = 120).snapshot
        val w = g.copy(techStates = TechCatalog.nodes.map { TechState(it.id, if (it.era <= 3) TechStatus.UNLOCKED else TechStatus.AVAILABLE, if (it.era <= 3) 0L else null) },
            world = g.world.copy(lastRealTimeMs = start))
        repo.replaceWorld(w, emptyList())
        return w
    }

    private fun useCase(mind: ImaginationMind?, online: Boolean = true) = ImaginationUseCase(session, { mind }, store, { online }, { zone })

    @Test fun `an AI idea becomes a real, staged project credited to real citizens`() = runTest {
        grownWorld()
        val mind = FakeMind { good }
        val o = useCase(mind).think(manual = true)
        assertTrue(o.note, o is ImaginationUseCase.Outcome.Adopted)
        val s = repo.snapshot!!
        val c = s.creations.creations.single()
        assertEquals("Lantern Bridge Garden", c.title)
        assertEquals(OriginSource.AI_MIND, c.originSource)
        assertTrue("credited to a citizen", s.citizens.any { c.designers.contains(it.name) })
        assertTrue(s.projects.any { it.id == c.projectId && it.title.startsWith("Free will: ") })
        assertTrue(repo.events.value.any { it.message.contains(com.deanxworld.domain.engine.FreeWillPlanner.AI_TAG) })
        assertEquals(1, store.budget.usedToday)
        // The Prophet sees it as an AI item.
        val f = CreationFacts.of(s)!!
        assertEquals(1, f.aiCount)
        assertTrue(f.latestAi.single().startsWith("Lantern Bridge Garden"))
    }

    @Test fun `malformed or hostile replies are dropped without a crash or a change`() = runTest {
        val before = grownWorld()
        val replies = listOf(
            "", "not json", "{", "```json\n{\"kind\":\"CREATION\"}\n```", "{\"kind\":\"WAR\",\"title\":\"x\"}",
            good.replace("Lantern Bridge Garden", "Cannon Fortress"),
            good.replace("a garden of lanterns", "an arsenal of w3ap0ns"),
            """{"kind":"TERRAFORM","title":"Harbor Canal","summary":"replace the seaport with a canal","terrain":"CANAL","rules":[{"type":"TERRAIN_SHAPING","terrain":"CANAL","amount":30}]}""",
            """{"kind":"CREATION","title":"Infinite Lab","summary":"research","rules":[{"type":"BOUNDED_SYSTEM_MOD","target":"RESEARCH","amount":99999999}],"blueprint":{"primitives":"nope"}}""",
            "{" + "\"a\":[".repeat(500) + "]".repeat(500) + "}",
        )
        var i = 0
        val mind = FakeMind { replies[i++] }
        val uc = useCase(mind)
        var adopted = 0
        repeat(replies.size) {
            store.budget = store.budget.copy(lastThoughtMs = 0)
            val o = uc.think(manual = true)
            if (o is ImaginationUseCase.Outcome.Adopted) {
                adopted++
                // Only the clamped research idea may pass, and then within the caps.
                val c = repo.snapshot!!.creations.creations.last()
                assertEquals("Infinite Lab", c.title)
                c.rules.forEach { r -> r.target?.let { t -> assertTrue(r.amount <= t.perRule) } }
                repo.replaceWorld(before, emptyList())
            }
        }
        assertTrue("at most the clamped one", adopted <= 1)
        assertEquals(replies.size, mind.calls)
        assertTrue(repo.snapshot!!.creations.creations.none { it.title.contains("Cannon") || it.title.contains("Canal") })
    }

    @Test fun `the daily budget, pausing and rests hold, and none of it can starve the Prophet's chat`() = runTest {
        grownWorld()
        val mind = FakeMind { good }
        val uc = useCase(mind)
        // Paused or limit 0: no call at all.
        uc.setEnabled(false); assertTrue(uc.think(manual = true) is ImaginationUseCase.Outcome.Skipped)
        uc.setEnabled(true); uc.setLimit(0); assertTrue(uc.think(manual = true) is ImaginationUseCase.Outcome.Skipped)
        assertEquals(0, mind.calls)
        uc.setLimit(99); assertEquals(ImaginationBudget.MAX_LIMIT, uc.budget().dailyLimit)
        uc.setLimit(2)
        // Offline: no call.
        assertTrue(useCase(mind, online = false).think(manual = true) is ImaginationUseCase.Outcome.Skipped)
        // A daily-quota 429 rests the mind until local midnight, quietly.
        val quota = FakeMind { throw MindException(MindException.Kind.QUOTA_DAY, "429", 3_600_000) }
        val q = useCase(quota)
        assertTrue(q.think(manual = true) is ImaginationUseCase.Outcome.Failed)
        assertTrue(q.think(manual = true) is ImaginationUseCase.Outcome.Skipped)
        assertEquals(1, quota.calls)
        assertEquals(0, uc.budget().usedToday) // a refused call is not a thought
        // The next local day it may think again, and the count starts over.
        clock.now += 24 * 3_600_000L
        assertTrue(uc.think(manual = true) is ImaginationUseCase.Outcome.Adopted)
        assertEquals(1, uc.budget().usedToday)
        // Automatic thoughts keep at least three minutes apart.
        assertTrue(uc.think(manual = false) is ImaginationUseCase.Outcome.Skipped)

        // While a thought is out on the network, chat still answers at once: the world lock is free.
        clock.now += 24 * 3_600_000L
        val gate = CompletableDeferred<String>()
        val slow = object : ImaginationMind { override suspend fun imagine(system: String, prompt: String) = gate.await() }
        val chat = ChatUseCase(session, IssueCommandUseCase(session), ReviseUseCase(session))
        val thought = async { useCase(slow).think(manual = true) }
        yield()
        val reply = chat.send("How is the town doing?")
        assertTrue(reply.reply.text.isNotBlank())
        assertFalse(thought.isCompleted)
        gate.complete("garbage")
        assertTrue(thought.await() is ImaginationUseCase.Outcome.Dropped)
    }

    @Test fun `no thought is ever spent by ticks or catch-up`() = runTest {
        grownWorld()
        val mind = FakeMind { good }
        val uc = useCase(mind)
        clock.now += 30L * 24 * 3_600_000L
        CatchUpUseCase(session)()
        AdvanceUseCase(session)(5 * 365 * TimeScale.DAY_MS)
        repeat(20) { clock.now += 5_000; CatchUpUseCase(session)(liveTick = true) }
        assertEquals(0, mind.calls)
        assertEquals(0, uc.calls)
        assertTrue(repo.snapshot!!.creations.creations.none { it.originSource == OriginSource.AI_MIND })
    }

    @Test fun `a thought is not spent when the people already have two ideas under way`() = runTest {
        grownWorld()
        var n = 0
        val names = listOf("Lantern Garden North", "Lantern Garden South", "Lantern Garden East")
        val mind = FakeMind { good.replace("Lantern Bridge Garden", names[n++]) }
        val uc = useCase(mind)
        assertTrue(uc.think(manual = true) is ImaginationUseCase.Outcome.Adopted)
        assertTrue(uc.think(manual = true) is ImaginationUseCase.Outcome.Adopted)
        val o = uc.think(manual = true)
        assertTrue(o.note, o is ImaginationUseCase.Outcome.Skipped)
        assertEquals(2, mind.calls)
    }

    @Test fun `story notes are cached from Gemini only, and offline notes are honest`() = runTest {
        grownWorld()
        useCase(FakeMind { good }).think(manual = true)
        val id = repo.snapshot!!.creations.creations.single().id
        // Offline (the local Prophet): an honest note, not cached.
        val offline = CreationNoteUseCase(session).note("C:$id")!!
        assertEquals(FrontierPaperUseCase.LOCAL, offline.source)
        assertTrue(offline.markdown.contains("Lantern Bridge Garden") && offline.markdown.contains("Offline note"))
        assertEquals(null, repo.snapshot!!.creations.creations.single().cachedNoteMarkdown)
        // With Gemini: cached, then served from the cache.
        var asked = 0
        val gemini = object : com.deanxworld.domain.prophet.ProphetRepository by com.deanxworld.domain.prophet.LocalProphetRepository() {
            override suspend fun research(request: ResearchRequest): ResearchAnswer { asked++; return ResearchAnswer("Note", "# Lantern Bridge Garden\n\nA story.", FrontierPaperUseCase.GEMINI) }
        }
        val s2 = WorldSession(repo, SimulationEngine(), clock, InMemoryCommandRepository(), gemini, chatRepo)
        val n1 = CreationNoteUseCase(s2).note("C:$id")!!
        val n2 = CreationNoteUseCase(s2).note("C:$id")!!
        assertEquals(FrontierPaperUseCase.GEMINI, n1.source)
        assertTrue(n2.cached)
        assertEquals(1, asked)
        assertEquals("# Lantern Bridge Garden\n\nA story.", repo.snapshot!!.creations.creations.single().cachedNoteMarkdown)
        assertEquals(null, CreationNoteUseCase(s2).note("C:999999"))
    }

    @Test fun `the Prophet answers about AI ideas in English, Filipino and Taglish, and decrees still parse`() {
        val world = com.deanxworld.domain.prophet.LiveWorld(
            context = com.deanxworld.domain.prophet.ProphetContext(3, "Industrial", 320L, 390, emptyList(), emptyList()),
            season = "Summer", activeProjects = emptyList(), activeDecrees = emptyList(), notable = emptyList(), mentioned = emptyList(),
            buildings = emptyList(), beautyTier = 0, works = emptyList(), recentEvents = emptyList(),
            creations = CreationFacts(3, 1, 0, 1, 1, listOf("Lantern Bridge Garden (Year 320, by Mara Quill)"), emptyList(),
                listOf("Lantern Bridge Garden (Year 320, by Mara Quill)"), emptyList()),
        )
        for (q in listOf("Ano yung bagong naisip ng mga tao?", "What did the people's imagination come up with?", "ano bagong creations nila?")) {
            val r = LocalChat.reply(ChatRequest(q, emptyList(), world))
            assertEquals(q, ChatAction.Converse, r.action)
            assertTrue("$q -> ${r.reply}", r.reply.contains("Lantern Bridge Garden"))
        }
        assertTrue(LocalChat.reply(ChatRequest("gawin mong palasyo yung sanctuary", emptyList(), world.copy(buildings = listOf(
            com.deanxworld.domain.prophet.BuildingFact("SANCTUARY", "Prophet's Sanctuary", listOf("sanctuary")))))).action is ChatAction.Remodel)
        assertTrue(LocalChat.reply(ChatRequest("beautify the island", emptyList(), world)).action is ChatAction.Beautify)
        assertTrue(LocalChat.reply(ChatRequest("have the people research solar water heaters for homes", emptyList(), world)).action is ChatAction.Commission)
    }
}
