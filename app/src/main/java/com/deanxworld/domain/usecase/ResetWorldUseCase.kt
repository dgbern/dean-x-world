package com.deanxworld.domain.usecase

import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.seed.SeedGenerator

/** Debug: wipe everything and start a new genesis. */
class ResetWorldUseCase(private val session: WorldSession) {
    suspend operator fun invoke(seed: Long? = null): WorldSnapshot = session.locked {
        val now = session.clock.nowMs()
        val genesis = SeedGenerator.genesis(seed = seed ?: now, nowRealMs = now)
        session.repository.replaceWorld(genesis.snapshot, genesis.events)
        genesis.snapshot
    }
}
