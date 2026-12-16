package com.deanxworld.domain.engine

import com.deanxworld.domain.model.PrototypeTrial
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TrialOverride
import com.deanxworld.domain.model.WorldSnapshot

/**
 * Pure, deterministic, event-driven simulation.
 *
 * Instead of ticking every day, it jumps straight to the next interesting day: a project
 * completing (or a prototype rolling), a review boundary (level-ups, then Role-Synthesis), or the target. Work rates are constant between
 * those points, and all math is integer, so advance(a + b) == advance(a) then advance(b).
 */
class SimulationEngine(private val config: EngineConfig = EngineConfig()) {

    data class AdvanceResult(
        val snapshot: WorldSnapshot,
        val events: List<SimEvent>,
        val daysSimulated: Long,
        val steps: Int,
        val trials: List<PrototypeTrial> = emptyList(),
        /** True when a debug [TrialOverride] was spent on a roll. */
        val overrideUsed: Boolean = false,
        /** Phase 6A: citizens who retired, for the Hall of Elders. */
        val retired: List<com.deanxworld.domain.model.Elder> = emptyList(),
    )

    private val planner = RndPlanner(config)
    private val allocator = AttentionAllocator()
    private val resolver = ProgressResolver(config)
    private val synthesis = SynthesisPlanner(config)
    private val civic = CivicPlanner(config)
    private val utilities = UtilityPlanner(config)
    private val frontier = FrontierPlanner()
    private val transport = TransportPlanner(config)
    private val expeditions = ExpeditionPlanner()
    private val culture = CulturePlanner(config)
    private val freeWill = FreeWillPlanner(config)

    fun advance(snapshot: WorldSnapshot, targetWorldMs: Long, trialOverride: TrialOverride? = null): AdvanceResult {
        val s = SimState(snapshot)
        s.trialOverride = trialOverride
        val target = maxOf(targetWorldMs, s.worldTimeMs)
        val startDay = TimeScale.worldDay(s.worldTimeMs)
        val endDay = TimeScale.worldDay(target)
        val review = config.reviewIntervalDays
        var day = startDay
        var steps = 0

        while (true) {
            planner.plan(s)
            allocator.allocate(s)
            s.refreshModifiers()
            if (day >= endDay) break

            var next = minOf(endDay, (day / review + 1) * review)
            resolver.daysToNextCompletion(s)?.let { next = minOf(next, day + it) }

            resolver.applyWork(s, next - day)
            day = next
            s.worldTimeMs = day * TimeScale.DAY_MS
            resolver.resolveCompletions(s)
            if (day % review == 0L) {
                resolver.applyLevelUps(s)
                synthesis.review(s)
                civic.review(s)
                utilities.review(s)
                transport.review(s)
                expeditions.review(s)
                culture.review(s)
                frontier.review(s)
                freeWill.review(s)
            }
            steps++
        }

        s.worldTimeMs = target
        if (s.levelUps > 0) {
            s.log(SimEventType.CITIZEN_LEVEL_UP, null, "${s.levelUps} skill level-ups across the population")
        }
        return AdvanceResult(
            s.toSnapshot(target), s.events.toList(), endDay - startDay, steps, s.trials.toList(), s.overrideUsed, s.retired.toList(),
        )
    }

    /** Advance by a real-time delta at the world's time scale. */
    fun advanceReal(snapshot: WorldSnapshot, realDeltaMs: Long): AdvanceResult =
        advance(snapshot, snapshot.world.worldTimeMs + TimeScale.realToWorldMs(realDeltaMs, snapshot.world.timeScale))
}
