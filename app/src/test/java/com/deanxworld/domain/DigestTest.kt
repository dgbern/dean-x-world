package com.deanxworld.domain

import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.usecase.CatchUpUseCase
import com.deanxworld.domain.usecase.DigestUseCase
import com.deanxworld.domain.usecase.IssueCommandUseCase
import com.deanxworld.domain.usecase.WorldSession
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DigestTest {
    private val clock = FakeClock(1_700_000_000_000L)
    private val repo = InMemoryWorldRepository()
    private val commands = InMemoryCommandRepository()
    private val session = WorldSession(repo, SimulationEngine(), clock, commands)
    private val catchUp = CatchUpUseCase(session)
    private val digest = DigestUseCase(session)

    @Test fun `digest covers time away and resets once read`() = runTest {
        catchUp()
        digest.markRead()
        IssueCommandUseCase(session)("Research steam power")
        clock.now += 7 * 24 * 3_600_000L // a real week = ~19 world years
        catchUp()
        val d = digest.build()
        assertEquals(7 * 24 * 3_600_000L * 1000, d.summary.elapsedWorldMs)
        assertTrue(d.summary.techsUnlocked.isNotEmpty())
        assertTrue(d.summary.levelUps > 0)
        assertTrue(d.summary.prototypeSuccesses.size + d.summary.prototypeFailures.size > 0)
        assertTrue(d.speech.startsWith("Creator, "))
        assertTrue(d.speech.contains("years have passed"))
        assertTrue(d.summary.activeCommands.size + d.summary.completedCommands.size == 1)

        digest.markRead()
        val again = digest.build().summary
        assertEquals(0L, again.elapsedWorldMs)
        assertTrue(again.techsUnlocked.isEmpty())
        assertTrue(again.completedCommands.isEmpty())
    }

    @Test fun `digest of an idle moment is empty`() = runTest {
        catchUp()
        digest.markRead()
        assertTrue(digest.build().summary.isEmpty)
    }

    @Test fun `building the digest after a long absence is fast`() = runTest {
        catchUp()
        clock.now += 30L * 24 * 3_600_000L
        catchUp()
        val t0 = System.nanoTime()
        digest.build()
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertTrue("digest took $ms ms", ms < 500)
        assertTrue(TimeScale.formatWorldSpan(30L * 24 * 3_600_000L * 1000).endsWith("years"))
    }
}
