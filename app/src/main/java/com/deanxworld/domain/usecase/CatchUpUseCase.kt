package com.deanxworld.domain.usecase

import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.WorldSnapshot
import kotlin.time.TimeSource

/**
 * Brings the world up to "now": deltaWorld = max(0, now - lastRealTimeMs) * timeScale.
 * Used on app start (offline catch-up) and for live ticks while the app is open.
 */
class CatchUpUseCase(private val session: WorldSession) {

    data class Report(
        val snapshot: WorldSnapshot,
        val realDeltaMs: Long,
        val worldDeltaMs: Long,
        val computeMs: Long,
        val steps: Int,
    )

    /**
     * @param liveTick true for the periodic tick while the app is open; it doesn't overwrite the
     *   "last catch-up" readout or log a CATCH_UP event.
     * @param pretendAwayMs debug only: rewind lastRealTimeMs first, as if the app had been closed that long.
     */
    suspend operator fun invoke(liveTick: Boolean = false, pretendAwayMs: Long = 0): Report = session.locked {
        val loaded = session.loadOrCreate()
        val now = session.clock.nowMs()
        val lastReal = loaded.world.lastRealTimeMs - pretendAwayMs.coerceAtLeast(0)
        val realDelta = (now - lastReal).coerceAtLeast(0)
        val worldDelta = TimeScale.realToWorldMs(realDelta, loaded.world.timeScale)

        val mark = TimeSource.Monotonic.markNow()
        val result = session.advance(loaded, loaded.world.worldTimeMs + worldDelta)
        val computeMs = mark.elapsedNow().inWholeMilliseconds

        val world = if (liveTick) {
            result.snapshot.world.copy(lastRealTimeMs = now)
        } else {
            result.snapshot.world.copy(
                lastRealTimeMs = now,
                lastCatchUpRealMs = realDelta,
                lastCatchUpWorldMs = worldDelta,
                lastCatchUpDurationMs = computeMs,
            )
        }
        val (settled, decreeEvents) = session.settleCommands(result.snapshot.copy(world = world))
        val snapshot = settled
        val events = if (liveTick) result.events + decreeEvents else result.events + decreeEvents + SimEvent(
            worldTimeMs = world.worldTimeMs,
            type = SimEventType.CATCH_UP,
            refId = null,
            message = "Away ${TimeScale.formatRealSpan(realDelta)} → simulated " +
                "${TimeScale.formatWorldSpan(worldDelta)} in $computeMs ms (${result.steps} steps)",
        )
        session.repository.saveSnapshot(snapshot, events, result.trials, result.retired)
        Report(snapshot, realDelta, worldDelta, computeMs, result.steps)
    }
}
