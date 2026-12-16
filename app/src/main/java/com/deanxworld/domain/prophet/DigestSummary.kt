package com.deanxworld.domain.prophet

import com.deanxworld.domain.model.ProphetCommand

/** Everything the Executive Digest reports for the span since the user last read it. */
data class DigestSummary(
    val elapsedWorldMs: Long,
    val fromWorldMs: Long,
    val toWorldMs: Long,
    val era: Int,
    val eraName: String,
    val erasEntered: List<String>,
    val techsUnlocked: List<String>,
    /** Event messages, e.g. "10 Engineers seeded from Thinker + Maker". */
    val seeded: List<String>,
    val upskilled: List<String>,
    val prototypeSuccesses: List<String>,
    val prototypeFailures: List<String>,
    val levelUps: Int,
    val activeCommands: List<CommandProgress>,
    val completedCommands: List<ProphetCommand>,
    /** Phase 6A: civic news (towns proposed and founded, government, elections). */
    val civic: List<String> = emptyList(),
    /** Phase 6A: policies the government passed on its own. */
    val policies: List<String> = emptyList(),
    val retirements: List<String> = emptyList(),
    /** e.g. "Constitutional Republic under President Koti Belmara". */
    val government: String? = null,
    /** Phase 8A/8B: the people's own creations, terrain and culture (AI-imagined ones carry FreeWillPlanner.AI_TAG). */
    val creations: List<String> = emptyList(),
) {
    val isEmpty: Boolean
        get() = elapsedWorldMs < MIN_WORTH_REPORTING_MS && techsUnlocked.isEmpty() && seeded.isEmpty() &&
            prototypeSuccesses.isEmpty() && prototypeFailures.isEmpty() && completedCommands.isEmpty() &&
            civic.isEmpty() && policies.isEmpty() && retirements.isEmpty() && creations.isEmpty()
}

/** Less than a world week away with nothing notable is not worth a briefing. */
const val MIN_WORTH_REPORTING_MS = 7L * 86_400_000L

data class CommandProgress(val command: ProphetCommand, val progressPct: Int, val note: String)
