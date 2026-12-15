package com.deanxworld.domain.engine

import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.WorldSnapshot

/**
 * Pure, deterministic, event-driven simulation.
 *
 * Instead of ticking every day, it jumps straight to the next interesting day: a project
 * completing, a level-up review boundary, or the target. Work rates are constant between
 * those points, and all math is integer, so advance(a + b) == advance(a) then advance(b).
 */
class SimulationEngine(private val config: EngineConfig = EngineConfig()) {

    data class AdvanceResult(
        val snapshot: WorldSnapshot,
        val events: List<SimEvent>,
        val daysSimulated: Long,
        val steps: Int,
    )

    private val planner = RndPlanner(config)
    private val allocator = AttentionAllocator()
    private val resolver = ProgressResolver(config)

    fun advance(snapshot: WorldSnapshot, targetWorldMs: Long): AdvanceResult {
        val s = SimState(snapshot)
        val target = maxOf(targetWorldMs, s.worldTimeMs)
        val startDay = TimeScale.worldDay(s.worldTimeMs)
        val endDay = TimeScale.worldDay(target)
        val review = config.reviewIntervalDays
        var day = startDay
        var steps = 0

        while (true) {
            planner.plan(s)
            allocator.allocate(s)
            if (day >= endDay) break

            var next = minOf(endDay, (day / review + 1) * review)
            resolver.daysToNextCompletion(s)?.let { next = minOf(next, day + it) }

            resolver.applyWork(s, next - day)
            day = next
            s.worldTimeMs = day * TimeScale.DAY_MS
            resolver.resolveCompletions(s)
            if (day % review == 0L) resolver.applyLevelUps(s)
            steps++
        }

        s.worldTimeMs = target
        if (s.levelUps > 0) {
            s.log(SimEventType.CITIZEN_LEVEL_UP, null, "${s.levelUps} skill level-ups across the population")
        }
        return AdvanceResult(s.toSnapshot(target), s.events.toList(), endDay - startDay, steps)
    }

    /** Advance by a real-time delta at the world's time scale. */
    fun advanceReal(snapshot: WorldSnapshot, realDeltaMs: Long): AdvanceResult =
        advance(snapshot, snapshot.world.worldTimeMs + TimeScale.realToWorldMs(realDeltaMs, snapshot.world.timeScale))
}
