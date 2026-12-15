package com.deanxworld.domain

import com.deanxworld.data.prophet.GeminiProphetRepository
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.model.ArtifactFormat
import com.deanxworld.domain.model.CommandIntent
import com.deanxworld.domain.prophet.ArtifactRequest
import com.deanxworld.domain.prophet.ChatAction
import com.deanxworld.domain.prophet.ChatRequest
import com.deanxworld.domain.prophet.ResearchRequest
import com.deanxworld.domain.usecase.CatchUpUseCase
import com.deanxworld.domain.usecase.ChatUseCase
import com.deanxworld.domain.usecase.IssueCommandUseCase
import com.deanxworld.domain.usecase.ReviseUseCase
import com.deanxworld.domain.usecase.WorldSession
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Manual live check (RUN_GEMINI_LIVE=1): chat routing, a direct answer, and a commissioned report. */
class GeminiLiveResearchTest {
    @Test fun liveResearch(): Unit = runBlocking {
        assumeTrue(System.getenv("RUN_GEMINI_LIVE") == "1")
        val key = File("../local.properties").readLines().firstOrNull { it.startsWith("GEMINI_API_KEY=") }?.substringAfter('=')?.trim()
        assumeTrue(!key.isNullOrBlank())
        val session = WorldSession(InMemoryWorldRepository(), SimulationEngine(), FakeClock(1_700_000_000_000L), InMemoryCommandRepository())
        CatchUpUseCase(session)()
        val chat = ChatUseCase(session, IssueCommandUseCase(session), ReviseUseCase(session))
        val gemini = GeminiProphetRepository(key!!)
        val out = File("build/live-research").apply { mkdirs() }
        for (t in listOf("How is the town doing?", "have the people research solar water heaters for homes",
            "how do I measure compressor superheat on a split-type aircon?", "paano magtipid sa kuryente sa bahay?")) {
            val w = session.locked { chat.liveWorld(session.loadOrCreate(), t) }
            var start = System.nanoTime()
            val r = runCatching { gemini.converse(ChatRequest(t, emptyList(), w)) }
            println("[${(System.nanoTime() - start) / 1_000_000} ms] $t\n   -> ${r.getOrNull()?.let { "${it.action} | ${it.reply}" } ?: "FAILED: ${r.exceptionOrNull()?.message}"}")
            val a = r.getOrNull()?.action
            if (a is ChatAction.Answer) {
                start = System.nanoTime()
                val ans = runCatching { gemini.research(ResearchRequest(t, a.topic)) }
                println("   research [${(System.nanoTime() - start) / 1_000_000} ms]: ${ans.getOrNull()?.let { "${it.title} (${it.body.length} chars)" } ?: "FAILED: ${ans.exceptionOrNull()?.message}"}")
                ans.getOrNull()?.let { File(out, "answer-${a.topic.take(20).replace(Regex("\\W+"), "-")}.md").writeText(it.body) }
            }
        }
        val ctx = session.locked { session.prophetContext(session.loadOrCreate()) }
        val start = System.nanoTime()
        val d = runCatching {
            gemini.compose(ArtifactRequest(1, CommandIntent.COMMISSION, "report on solar water heaters for homes", "report", ArtifactFormat.MARKDOWN,
                "have the people research solar water heaters for homes", ctx, emptyList(), "Theoretical and Minimalist", 1))
        }
        println("commission [${(System.nanoTime() - start) / 1_000_000} ms]: ${d.getOrNull()?.let { "${it.title} | intro: ${it.intro} | ${it.content.length} chars" } ?: "FAILED: ${d.exceptionOrNull()?.message}"}")
        d.getOrNull()?.let { File(out, "commission.md").writeText(it.content) }
    }
}
