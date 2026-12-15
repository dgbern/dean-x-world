package com.deanxworld.domain

import com.deanxworld.data.prophet.GeminiChat
import com.deanxworld.data.prophet.GeminiProphetRepository
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.ChatRole
import com.deanxworld.domain.model.CommandIntent
import com.deanxworld.domain.model.CommandStatus
import com.deanxworld.domain.model.Motif
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.RemodelStatus
import com.deanxworld.domain.prophet.ChatAction
import com.deanxworld.domain.prophet.ChatRequest
import com.deanxworld.domain.prophet.ChatTurn
import com.deanxworld.domain.prophet.LiveWorld
import com.deanxworld.domain.prophet.LocalChat
import com.deanxworld.domain.repository.InMemoryChatRepository
import com.deanxworld.domain.usecase.ArtifactUseCase
import com.deanxworld.domain.usecase.AdvanceUseCase
import com.deanxworld.domain.usecase.CatchUpUseCase
import com.deanxworld.domain.usecase.ChatUseCase
import com.deanxworld.domain.usecase.IssueCommandUseCase
import com.deanxworld.domain.usecase.ReviseUseCase
import com.deanxworld.domain.usecase.WorldSession
import com.deanxworld.ui.world.island.IslandGenerator
import com.deanxworld.ui.world.island.Kind
import com.deanxworld.ui.world.island.TownInputs
import com.deanxworld.ui.world.island.TownPlanner
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 5.2: the conversational Prophet, offline and through Gemini's JSON, and REMODEL end to end. */
class ConversationTest {
    private val clock = FakeClock(1_700_000_000_000L)
    private val repo = InMemoryWorldRepository()
    private val commands = InMemoryCommandRepository()
    private val chatRepo = InMemoryChatRepository()
    private val session = WorldSession(repo, SimulationEngine(), clock, commands, chat = chatRepo)
    private val issue = IssueCommandUseCase(session)
    private val chat = ChatUseCase(session, issue, ReviseUseCase(session))
    private val year = 365 * TimeScale.DAY_MS

    private suspend fun world(text: String): LiveWorld {
        CatchUpUseCase(session)()
        return session.locked { chat.liveWorld(session.loadOrCreate(), text) }
    }

    private suspend fun local(text: String, history: List<ChatTurn> = emptyList()) =
        LocalChat.reply(ChatRequest(text, history, world(text)))

    @Test fun `language follows the Creator`() {
        assertEquals(LocalChat.Lang.EN, LocalChat.language("How is the town doing?"))
        assertEquals(LocalChat.Lang.TL, LocalChat.language("Anong ginagawa ni Shilaese ngayon?"))
        assertEquals(LocalChat.Lang.TAGLISH, LocalChat.language("gawin mong palace yung sanctuary please, make it look grand"))
    }

    @Test fun `offline prophet remodels in English and Tagalog`() = runTest {
        for (t in listOf("improve the sanctuary, make it look like a palace", "gawin mong palasyo yung sanctuary", "Turn the library into a zen pavilion")) {
            val r = local(t)
            assertTrue("$t -> ${r.action}", r.action is ChatAction.Remodel)
        }
        val a = local("improve the sanctuary, make it look like a palace").action as ChatAction.Remodel
        assertEquals("SANCTUARY", a.targetKey)
        assertEquals(Motif.PALACE, a.motif)
        assertEquals(Motif.ZEN_PAVILION, (local("Turn the library into a zen pavilion").action as ChatAction.Remodel).motif)
        val tl = local("gawin mong palasyo yung sanctuary")
        assertTrue(tl.reply, tl.reply.contains("Lumikha") || tl.reply.contains("Creator"))
    }

    @Test fun `offline prophet asks instead of refusing, and remembers what we were talking about`() = runTest {
        val ask = local("upgrade the sanctuary")
        assertEquals(ChatAction.Converse, ask.action)
        assertTrue(ask.reply, ask.reply.contains("Palace"))
        val follow = local("make it a palace", listOf(ChatTurn(true, "upgrade the sanctuary"), ChatTurn(false, ask.reply)))
        assertEquals("SANCTUARY", (follow.action as ChatAction.Remodel).targetKey)
        val vague = local("hmm, something nice")
        assertEquals(ChatAction.Converse, vague.action)
        assertFalse(vague.reply.contains("did not understand"))
    }

    @Test fun `offline prophet answers status and citizen questions from live data`() = runTest {
        val w = world("x")
        val status = local("How is the town doing?")
        assertEquals(ChatAction.Converse, status.action)
        assertTrue(status.reply, status.reply.contains("${w.context.population} people"))
        val someone = repo.loadSnapshot()!!.citizens.first()
        val who = local("Anong ginagawa ni ${someone.name}?")
        assertEquals(ChatAction.Converse, who.action)
        assertTrue(who.reply, who.reply.contains(someone.name))
        assertTrue(local("pagandahin mo ang buong isla").action is ChatAction.Beautify)
        assertTrue(local("magtayo ng tore ng orasan").action is ChatAction.Build)
    }

    @Test fun `gemini chat request is fast and well formed`() = runTest {
        val w = world("x")
        val body = GeminiChat.body(ChatRequest("make it a palace", listOf(ChatTurn(false, "Welcome"), ChatTurn(true, "hi"), ChatTurn(true, "the sanctuary"), ChatTurn(false, "Yes?")), w))
        val cfg = body.getJSONObject("generationConfig")
        assertEquals("minimal", cfg.getJSONObject("thinkingConfig").getString("thinkingLevel"))
        assertEquals("application/json", cfg.getString("responseMimeType"))
        val roles = (0 until body.getJSONArray("contents").length()).map { body.getJSONArray("contents").getJSONObject(it).getString("role") }
        assertEquals(listOf("user", "model", "user"), roles)
        assertTrue(body.getJSONObject("systemInstruction").toString().contains("SANCTUARY"))
    }

    @Test fun `gemini chat replies become safe actions`() = runTest {
        val w = world("x")
        val req = ChatRequest("gawin mong palasyo yung sanctuary", emptyList(), w)
        val r = GeminiChat.parse("""{"reply":"Masusunod, Lumikha.","actionType":"REMODEL","targetBuilding":"SANCTUARY","tasteRules":[]}""", req)
        assertEquals(Motif.PALACE, (r.action as ChatAction.Remodel).motif) // read from the Creator's words
        val bad = GeminiChat.parse("""{"reply":"Which one?","actionType":"REMODEL","targetBuilding":"MOON_BASE","motif":"PALACE"}""", ChatRequest("make the moon base a palace", emptyList(), w))
        assertEquals(ChatAction.Converse, bad.action)
        val talk = GeminiChat.parse("""{"reply":"All is well.","actionType":"CONVERSE","tasteRules":["Prefer gold trim on monuments"]}""", req)
        assertEquals(listOf("Prefer gold trim on monuments"), talk.tasteRules)
    }

    @Test fun `daily quota errors are recognised so the app stops retrying`() {
        val err = JSONObject("""{"code":429,"details":[{"@type":"type.googleapis.com/google.rpc.QuotaFailure","violations":[{"quotaId":"GenerateRequestsPerDayPerProjectPerModel-FreeTier"}]},{"@type":"type.googleapis.com/google.rpc.RetryInfo","retryDelay":"63696s"}]}""")
        assertEquals(63_696_000L, GeminiProphetRepository.quotaRetryMs(err))
        val perMinute = JSONObject("""{"code":429,"details":[{"violations":[{"quotaId":"GenerateRequestsPerMinutePerProjectPerModel"}]},{"retryDelay":"7s"}]}""")
        assertEquals(null, GeminiProphetRepository.quotaRetryMs(perMinute))
    }

    @Test fun `a remodel launches from conversation, completes, and transforms the island`() = runTest {
        CatchUpUseCase(session)()
        val talk = chat.send("How is the town doing?")
        assertEquals("CONVERSE", talk.reply.actionType)
        assertTrue(commands.all.value.isEmpty())

        val r = chat.send("gawin mong palasyo yung sanctuary")
        assertEquals("REMODEL", r.reply.actionType)
        assertEquals("LOCAL", r.reply.source)
        assertEquals(4, chatRepo.messages.value.size)
        assertEquals(listOf(ChatRole.CREATOR, ChatRole.PROPHET, ChatRole.CREATOR, ChatRole.PROPHET), chatRepo.messages.value.map { it.role })
        val cmd = commands.all.value.single()
        assertEquals(CommandIntent.REMODEL, cmd.intent)
        val row = chatRepo.remodelRows.value.single()
        assertEquals(Motif.PALACE, row.motif)
        assertEquals(1, row.tier)
        val snap = r.snapshot!!
        assertTrue("builders on it", snap.assignments.any { it.projectId == row.projectId })

        // While it runs, the Sanctuary shows the remodel under way.
        val during = TownPlanner(IslandGenerator.generate(snap.world.rngSeed), TownInputs.of(snap, emptyMap(), chatRepo.remodelRows.value)).plan()
        val sanctuary = during.structures.single { it.remodelKey == "SANCTUARY" }
        assertEquals(Motif.PALACE, sanctuary.remodelMotif)
        assertEquals(null, sanctuary.motif)

        var years = 0
        while (commands.all.value.single().status == CommandStatus.ACTIVE && years < 20) { AdvanceUseCase(session)(year); years++ }
        assertEquals(CommandStatus.COMPLETED, commands.all.value.single().status)
        assertEquals(RemodelStatus.DONE, chatRepo.remodelRows.value.single().status)
        val after = repo.loadSnapshot()!!
        val inp = TownInputs.of(after, emptyMap(), chatRepo.remodelRows.value)
        assertTrue("a remodel is not a new landmark", inp.landmarks.isEmpty())
        val town = TownPlanner(IslandGenerator.generate(after.world.rngSeed), inp).plan()
        val palace = town.structures.single { it.remodelKey == "SANCTUARY" }
        assertEquals(Motif.PALACE, palace.motif)
        assertEquals(1, palace.tier)
        assertTrue(palace.kind == Kind.TEMPLE || palace.kind == Kind.STANDING_STONES)
        assertTrue(after.projects.single { it.id == row.projectId }.status == ProjectStatus.COMPLETED)

        ArtifactUseCase(session).generatePending()
        assertNotNull(commands.all.value.single().artifact)

        // The next remodel of the same building is tier 2.
        chat.send("make the sanctuary a citadel")
        assertEquals(2, chatRepo.remodelRows.value.last().tier)
    }
}
