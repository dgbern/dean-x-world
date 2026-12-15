package com.deanxworld.domain

import com.deanxworld.data.prophet.GeminiChat
import com.deanxworld.data.prophet.GeminiProtocol
import com.deanxworld.data.prophet.GeminiResearch
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.ArtifactFormat
import com.deanxworld.domain.model.CommandIntent
import com.deanxworld.domain.model.CommandStatus
import com.deanxworld.domain.catalog.RoleCatalog
import com.deanxworld.domain.prophet.ChatAction
import com.deanxworld.domain.prophet.ChatRequest
import com.deanxworld.domain.prophet.LocalChat
import com.deanxworld.domain.prophet.ResearchRequest
import com.deanxworld.domain.repository.InMemoryChatRepository
import com.deanxworld.domain.text.Markdown
import com.deanxworld.domain.text.Markdown.Block
import com.deanxworld.domain.usecase.AdvanceUseCase
import com.deanxworld.domain.usecase.ArtifactUseCase
import com.deanxworld.domain.usecase.CatchUpUseCase
import com.deanxworld.domain.usecase.ChatUseCase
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

/** Phase 5.3: real-world research, clean deliverables and the Markdown they are written in. */
class DeliverableTest {
    private val clock = FakeClock(1_700_000_000_000L)
    private val repo = InMemoryWorldRepository()
    private val commands = InMemoryCommandRepository()
    private val chatRepo = InMemoryChatRepository()
    private val session = WorldSession(repo, SimulationEngine(), clock, commands, chat = chatRepo)
    private val chat = ChatUseCase(session, IssueCommandUseCase(session), ReviseUseCase(session))

    @Test fun `markdown blocks are parsed for screen and pdf`() {
        val md = """
            # Solar Water Heaters
            Intro line one
            continues here.

            ## Steps
            1. Measure the roof
            2. Pick a **flat-plate** or `evacuated tube` unit
              - check the warranty
            - [ ] call an installer
            - [x] read the manual

            > Prices vary by city.

            ```kotlin
            fun main() = println("hi")
            ```
            ---
            Roses are red  
            violets are blue
        """.trimIndent()
        val b = Markdown.parse(md)
        assertEquals(Block.Heading(1, "Solar Water Heaters"), b[0])
        assertEquals(Block.Paragraph("Intro line one continues here."), b[1])
        assertEquals(Block.Heading(2, "Steps"), b[2])
        assertEquals(Block.Item("1.", "Measure the roof", 0, true), b[3])
        assertEquals(Block.Item("•", "check the warranty", 1, false), b[5])
        assertEquals("☐", (b[6] as Block.Item).marker)
        assertEquals("☑", (b[7] as Block.Item).marker)
        assertEquals(Block.Quote("Prices vary by city."), b[8])
        assertEquals(Block.Code("kotlin", listOf("fun main() = println(\"hi\")")), b[9])
        assertEquals(Block.Rule, b[10])
        assertEquals(Block.Paragraph("Roses are red\nviolets are blue"), b[11])
        val spans = Markdown.spans((b[4] as Block.Item).text)
        assertTrue(spans.any { it.bold && it.text == "flat-plate" })
        assertTrue(spans.any { it.code && it.text == "evacuated tube" })
        assertEquals("see docs and snake_case_name", Markdown.plain("see [docs](https://x.y) and snake_case_name"))
    }

    @Test fun `in-world research stays in the tech tree, real-world work becomes a commission or an answer`() {
        assertNull(LocalChat.commissionIn("research steam power"))
        assertEquals("report" to "solar water heaters for homes", LocalChat.commissionIn("have the people research solar water heaters for homes"))
        assertEquals("guide" to "starting a sari-sari store", LocalChat.commissionIn("write a guide on starting a sari-sari store"))
        assertEquals("report" to "heat pumps in the philippines", LocalChat.commissionIn("magpagawa ng ulat tungkol sa heat pumps in the philippines"))
        assertEquals("report" to "vrf maintenance", LocalChat.commissionIn("research vrf maintenance"))
        assertEquals("measure compressor superheat", LocalChat.knowledgeTopic("how do I measure compressor superheat?"))
        assertEquals("magtipid sa kuryente", LocalChat.knowledgeTopic("paano magtipid sa kuryente"))
        assertNull("island questions are status, not research", LocalChat.knowledgeTopic("what are the people doing?"))
        assertNull(LocalChat.commissionIn("write a poem about the stars"))
    }

    @Test fun `gemini chat can commission or answer, and offline answers stay honest`() = runTest {
        CatchUpUseCase(session)()
        val w = session.locked { chat.liveWorld(session.loadOrCreate(), "x") }
        val req = ChatRequest("have the people research heat pumps", emptyList(), w)
        val c = GeminiChat.parse("""{"reply":"The scholars begin.","actionType":"COMMISSION","deliverable":"Full report","topic":"heat pumps"}""", req)
        assertEquals(ChatAction.Commission("report", "heat pumps"), c.action)
        val a = GeminiChat.parse("""{"reply":"Here it is, Creator.","actionType":"ANSWER","topic":"superheat"}""", req)
        assertEquals(ChatAction.Answer("superheat"), a.action)
        assertTrue(GeminiChat.body(req).getJSONObject("systemInstruction").toString().contains("COMMISSION"))
        val offline = LocalChat.research(ResearchRequest("how do I measure superheat", "measure superheat"))
        assertTrue(offline.body.startsWith("# Measure superheat"))
        assertTrue(offline.body.contains("Offline draft"))
        assertFalse(offline.body.contains("Creator"))
    }

    @Test fun `gemini research text becomes a titled deliverable`() {
        val r = ResearchRequest("explain superheat", "superheat")
        val wrapped = GeminiResearch.parse("```markdown\n# Superheat, Explained\n\n## What it is\n- a\n```", r)
        assertEquals("Superheat, Explained", wrapped.title)
        assertTrue(wrapped.body.startsWith("# Superheat"))
        val bare = GeminiResearch.parse("Superheat is the temperature above saturation.\n\n```\ncode\n```", r)
        assertEquals("Superheat", bare.title)
        assertTrue(bare.body.startsWith("# Superheat\n\n"))
        assertTrue(bare.body.contains("```\ncode\n```"))
        val body = GeminiResearch.body(r).toString()
        assertTrue(body.contains("No roleplay"))
        assertTrue(body.contains("\"minimal\""))
    }

    @Test fun `a direct question gets a clean answer in chat and starts no project`() = runTest {
        CatchUpUseCase(session)()
        val r = chat.send("how do I measure compressor superheat?")
        assertEquals("ANSWER", r.reply.actionType)
        assertNull(r.snapshot)
        assertTrue(commands.all.value.isEmpty())
        val saved = chatRepo.messages.value.last()
        assertNotNull(saved.body)
        assertEquals("Measure compressor superheat", saved.title)
        assertFalse("intro and deliverable are kept apart", saved.body!!.contains(saved.text))
    }

    @Test fun `a commission is a scholars' project whose finished work is clean markdown with the intro apart`() = runTest {
        CatchUpUseCase(session)()
        val r = chat.send("have the people research solar water heaters for homes")
        assertEquals("COMMISSION", r.reply.actionType)
        val cmd = commands.all.value.single()
        assertEquals(CommandIntent.COMMISSION, cmd.intent)
        val project = r.snapshot!!.projects.single { it.id == cmd.projectId }
        assertEquals(RoleCatalog.THINKER, project.requiredRoleId)
        assertTrue(project.title.startsWith("Commission: Report on"))

        var years = 0
        while (commands.all.value.single().status == CommandStatus.ACTIVE && years < 20) { AdvanceUseCase(session)(365 * TimeScale.DAY_MS); years++ }
        assertEquals(CommandStatus.COMPLETED, commands.all.value.single().status)
        ArtifactUseCase(session).generatePending()
        val art = commands.artifacts(cmd.id).single()
        assertEquals(ArtifactFormat.MARKDOWN, art.format)
        assertTrue(art.content.startsWith("# "))
        assertNotNull(art.intro)
        assertFalse(art.content.contains("Creator"))
        assertTrue(art.intro!!.contains("Creator"))
    }

    @Test fun `gemini commission drafts keep the intro out of the content`() {
        val req = com.deanxworld.domain.prophet.ArtifactRequest(
            commandId = 1, intent = CommandIntent.COMMISSION, subject = "report on heat pumps", form = "report",
            format = ArtifactFormat.MARKDOWN, decreeText = "have the people research heat pumps",
            context = com.deanxworld.domain.prophet.ProphetContext(1, "Bronze", 10, 50, emptyList(), emptyList()),
            team = emptyList(), dominantStyle = "Theoretical and Minimalist", version = 1,
        )
        val body = GeminiProtocol.composeBody(req).toString()
        assertTrue(body.contains("intro"))
        assertTrue(body.contains("No roleplay"))
        val d = GeminiProtocol.parseDraft("""{"title":"# Heat Pumps","intro":"Behold, Creator.","content":"# Heat Pumps\n\n## Basics\n- efficient"}""", req)
        assertEquals("Heat Pumps", d.title)
        assertEquals("Behold, Creator.", d.intro)
        assertFalse(d.content.contains("Behold"))
    }
}
