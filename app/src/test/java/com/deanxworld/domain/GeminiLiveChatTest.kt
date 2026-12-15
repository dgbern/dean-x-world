package com.deanxworld.domain

import com.deanxworld.data.prophet.GeminiProphetRepository
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.prophet.ChatRequest
import com.deanxworld.domain.usecase.CatchUpUseCase
import com.deanxworld.domain.usecase.ChatUseCase
import com.deanxworld.domain.usecase.IssueCommandUseCase
import com.deanxworld.domain.usecase.ReviseUseCase
import com.deanxworld.domain.usecase.WorldSession
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Manual check against the real Gemini API: skipped unless RUN_GEMINI_LIVE=1. Reads the key from
 * local.properties at run time (never from source). Prints each reply, its action and latency.
 */
class GeminiLiveChatTest {
    @Test fun liveChat() = runBlocking {
        assumeTrue(System.getenv("RUN_GEMINI_LIVE") == "1")
        val key = File("../local.properties").readLines().firstOrNull { it.startsWith("GEMINI_API_KEY=") }?.substringAfter('=')?.trim()
        assumeTrue(!key.isNullOrBlank())
        val session = WorldSession(InMemoryWorldRepository(), SimulationEngine(), FakeClock(1_700_000_000_000L), InMemoryCommandRepository())
        CatchUpUseCase(session)()
        val chat = ChatUseCase(session, IssueCommandUseCase(session), ReviseUseCase(session))
        val gemini = GeminiProphetRepository(key!!)
        val name = session.locked { session.loadOrCreate() }.citizens.first().name
        for (t in listOf("How is the town doing?", "Anong ginagawa ni $name?", "improve the sanctuary, make it look like a palace", "gawin mong palasyo yung sanctuary", "make it nicer")) {
            val w = session.locked { chat.liveWorld(session.loadOrCreate(), t) }
            val start = System.nanoTime()
            val r = runCatching { gemini.converse(ChatRequest(t, emptyList(), w)) }
            val ms = (System.nanoTime() - start) / 1_000_000
            println("[$ms ms] $t\n   -> ${r.getOrNull()?.let { "${it.action} | ${it.reply}" } ?: "FAILED: ${r.exceptionOrNull()?.message}"}")
        }
    }
}
