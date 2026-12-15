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
) {
    val isEmpty: Boolean
        get() = elapsedWorldMs < MIN_WORTH_REPORTING_MS && techsUnlocked.isEmpty() && seeded.isEmpty() &&
            prototypeSuccesses.isEmpty() && prototypeFailures.isEmpty() && completedCommands.isEmpty()
}

/** Less than a world week away with nothing notable is not worth a briefing. */
const val MIN_WORTH_REPORTING_MS = 7L * 86_400_000L

data class CommandProgress(val command: ProphetCommand, val progressPct: Int, val note: String)
