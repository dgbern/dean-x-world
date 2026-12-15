package com.deanxworld.domain.prophet

import com.deanxworld.domain.model.ProphetCommand

/** What the Prophet understood a decree to mean. */
sealed interface Decree {
    /** One line the Prophet says back to the user. */
    val reply: String

    data class Research(val techId: String, val techName: String, override val reply: String) : Decree
    data class Build(val structure: String, override val reply: String) : Decree
    data class Create(val form: String, val topic: String, override val reply: String) : Decree
    data class Unknown(override val reply: String) : Decree
}

/** Compact facts about the world the Prophet may use; also the Phase 4 JSON summary for an LLM. */
data class ProphetContext(
    val era: Int,
    val eraName: String,
    val worldYear: Long,
    val population: Int,
    val unlockedTechNames: List<String>,
    val availableTechNames: List<String>,
)

/**
 * The single bridge between the user and the civilization (DESIGN.md 2B).
 * Phase 3 ships [LocalProphetRepository] (rule-based, offline). Phase 4 can add a remote
 * implementation behind this same interface; the simulation never calls it from its loop.
 */
interface ProphetRepository {
    /** Parse a decree. Must not block on the network in the local implementation. */
    suspend fun interpret(text: String, context: ProphetContext): Decree

    /** The Executive Digest's spoken summary. */
    suspend fun brief(digest: DigestSummary, context: ProphetContext): String

    /** The finished work for a completed BUILD or CREATE decree (a dedication, a poem). */
    suspend fun compose(command: ProphetCommand, context: ProphetContext): String
}
