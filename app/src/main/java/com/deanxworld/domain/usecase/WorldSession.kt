package com.deanxworld.domain.usecase

import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.repository.WorldRepository
import com.deanxworld.domain.seed.SeedGenerator
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Shared by the use cases: one lock so catch-up, live ticks and debug actions never interleave,
 * and lazy genesis when no world exists yet.
 */
class WorldSession(
    val repository: WorldRepository,
    val engine: SimulationEngine,
    val clock: Clock,
) {
    private val mutex = Mutex()

    suspend fun <T> locked(block: suspend () -> T): T = mutex.withLock { block() }

    /** Must be called while holding the lock. */
    suspend fun loadOrCreate(): WorldSnapshot {
        repository.loadSnapshot()?.let { return it }
        val now = clock.nowMs()
        val genesis = SeedGenerator.genesis(seed = now, nowRealMs = now)
        repository.replaceWorld(genesis.snapshot, genesis.events)
        return genesis.snapshot
    }
}
