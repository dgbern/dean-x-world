package com.deanxworld.domain.usecase

import com.deanxworld.domain.model.WorldSnapshot

/** Debug: push in-world time forward without touching the real-time anchor. */
class AdvanceUseCase(private val session: WorldSession) {
    suspend operator fun invoke(worldMs: Long): WorldSnapshot = session.locked {
        val loaded = session.loadOrCreate()
        val result = session.advance(loaded, loaded.world.worldTimeMs + worldMs.coerceAtLeast(0))
        val (snapshot, decreeEvents) = session.settleCommands(result.snapshot)
        session.repository.saveSnapshot(snapshot, result.events + decreeEvents, result.trials, result.retired)
        snapshot
    }
}
