package com.deanxworld.domain

import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.usecase.AdvanceUseCase
import com.deanxworld.domain.usecase.CatchUpUseCase
import com.deanxworld.domain.usecase.ResetWorldUseCase
import com.deanxworld.domain.usecase.WorldSession
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatchUpUseCaseTest {
    private val hour = 3_600_000L
    private val clock = FakeClock(1_700_000_000_000L)
    private val repo = InMemoryWorldRepository()
    private val session = WorldSession(repo, SimulationEngine(), clock)
    private val catchUp = CatchUpUseCase(session)

    @Test fun `first launch creates the world`() = runTest {
        val r = catchUp()
        assertNotNull(repo.snapshot)
        assertEquals(200, r.snapshot.citizens.size)
        assertEquals(0L, r.worldDeltaMs)
        assertTrue(repo.events.value.any { it.type == SimEventType.WORLD_CREATED })
    }

    @Test fun `one real hour away advances 1000 world hours`() = runTest {
        catchUp()
        clock.now += hour
        val r = catchUp()
        assertEquals(hour, r.realDeltaMs)
        assertEquals(1000 * hour, r.worldDeltaMs)
        assertEquals(1000 * hour, r.snapshot.world.worldTimeMs)
        assertEquals(clock.now, r.snapshot.world.lastRealTimeMs)
        assertEquals(hour, r.snapshot.world.lastCatchUpRealMs)
        assertTrue(repo.events.value.last().type == SimEventType.CATCH_UP)
    }

    @Test fun `clock moving backwards never rewinds the world`() = runTest {
        catchUp()
        clock.now += hour
        val before = catchUp().snapshot.world.worldTimeMs
        clock.now -= 10 * hour
        val r = catchUp()
        assertEquals(0L, r.worldDeltaMs)
        assertEquals(before, r.snapshot.world.worldTimeMs)
    }

    @Test fun `pretend away simulates the given real time`() = runTest {
        catchUp()
        val r = catchUp(pretendAwayMs = 24 * hour)
        assertEquals(24 * hour, r.realDeltaMs)
        assertEquals(1000 * 24 * hour, r.snapshot.world.worldTimeMs)
    }

    @Test fun `live tick keeps the last catch-up readout`() = runTest {
        catchUp()
        clock.now += hour
        catchUp()
        clock.now += 5_000
        val r = catchUp(liveTick = true)
        assertEquals(hour, r.snapshot.world.lastCatchUpRealMs)
        assertEquals(1000 * (hour + 5_000), r.snapshot.world.worldTimeMs)
    }

    @Test fun `debug advance and reset`() = runTest {
        catchUp()
        val advanced = AdvanceUseCase(session)(TimeScale.YEAR_MS)
        assertEquals(TimeScale.YEAR_MS, advanced.world.worldTimeMs)
        assertEquals(clock.now, advanced.world.lastRealTimeMs)
        val reset = ResetWorldUseCase(session)(seed = 5)
        assertEquals(0L, reset.world.worldTimeMs)
        assertEquals(5L, reset.world.rngSeed)
    }
}
