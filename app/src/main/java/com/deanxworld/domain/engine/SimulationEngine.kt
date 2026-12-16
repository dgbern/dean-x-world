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

    /** Phase 8B: the result of adopting an outside idea; [rejected] says why it was dropped. */
    data class Adoption(val snapshot: WorldSnapshot?, val events: List<com.deanxworld.domain.model.SimEvent>, val rejected: String?)

    /**
     * Phase 8B: makes an AI-imagined idea a real free-will project at the current moment, through
     * the same safety gate as local ideas. Pure: no time passes and nothing calls out.
     */
    fun adopt(snapshot: WorldSnapshot, proposal: com.deanxworld.domain.creation.CreationProposal): Adoption {
        val s = SimState(snapshot)
        val why = freeWill.adopt(s, proposal)
        if (why != null) return Adoption(null, emptyList(), why)
        planner.plan(s)
        allocator.allocate(s)
        return Adoption(s.toSnapshot(s.worldTimeMs), s.events.toList(), null)
    }

    /** Phase 8B: whether free will has room for one more idea right now (no cost, no side effects). */
    fun freeWillHasRoom(snapshot: WorldSnapshot): Boolean {
        val s = SimState(snapshot)
        return s.unlocked("GATHERINGS") && s.population >= FreeWillPlanner.MIN_POPULATION && freeWill.active(s) < FreeWillPlanner.MAX_ACTIVE
    }

    /** Advance by a real-time delta at the world's time scale. */
    fun advanceReal(snapshot: WorldSnapshot, realDeltaMs: Long): AdvanceResult =
        advance(snapshot, snapshot.world.worldTimeMs + TimeScale.realToWorldMs(realDeltaMs, snapshot.world.timeScale))
}
