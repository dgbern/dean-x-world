package com.deanxworld.domain.prophet

import com.deanxworld.domain.model.ArtifactFormat
import com.deanxworld.domain.model.CommandIntent

/** What the Prophet understood a decree to mean. */
sealed interface Decree {
    /** One line the Prophet says back to the user. */
    val reply: String

    data class Research(val techId: String, val techName: String, override val reply: String) : Decree
    data class Build(val structure: String, override val reply: String) : Decree
    /** [form] is e.g. poem, thesis or program; a program becomes software work. */
    data class Create(val form: String, val topic: String, override val reply: String) : Decree {
        val isCode: Boolean get() = form in LocalProphetRepository.CODE_FORMS
    }
    /** Phase 5.1: improve the whole island; every role pitches in. */
    data class Beautify(val scope: String, override val reply: String) : Decree
    /** Phase 5.2: rebuild an existing building in a new motif. */
    data class Remodel(val targetKey: String, val targetName: String, val motif: com.deanxworld.domain.model.Motif, val title: String, override val reply: String) : Decree
    /** Phase 5.3: real-world research or a practical deliverable, e.g. ("report", "solar water heaters"). */
    data class Commission(val deliverable: String, val topic: String, override val reply: String) : Decree
    data class Unknown(override val reply: String) : Decree
}

/** Compact facts about the world the Prophet may use; serialized as JSON for the LLM. */
data class ProphetContext(
    val era: Int,
    val eraName: String,
    val worldYear: Long,
    val population: Int,
    val unlockedTechNames: List<String>,
    val availableTechNames: List<String>,
    /** Techs not yet known: (id, name). Lets the Prophet map a decree to a tech id. */
    val openTechs: List<Pair<String, String>> = emptyList(),
    /** Role name to head count, largest first. */
    val roleCounts: List<Pair<String, Int>> = emptyList(),
    /** Phase 4: the Creator's learned taste. */
    val preferences: List<String> = emptyList(),
)

/** A citizen who worked on a finished decree. */
data class Contributor(val name: String, val role: String, val level: Int)

/** Everything needed to write one version of a decree's finished work. */
data class ArtifactRequest(
    val commandId: Long,
    val intent: CommandIntent,
    /** e.g. "poem about the stars", "Sanctuary", "Steam Power". */
    val subject: String,
    /** e.g. poem, thesis, program, dedication. */
    val form: String,
    val format: ArtifactFormat,
    val decreeText: String,
    val context: ProphetContext,
    val team: List<Contributor>,
    /** e.g. "Theoretical and Monumental". */
    val dominantStyle: String,
    val version: Int,
    val previousDraft: String? = null,
    val critique: String? = null,
)

/** [intro]: Phase 5.3, the Prophet's in-character presentation, kept out of the clean [content]. */
data class ArtifactDraft(val title: String, val content: String, val format: ArtifactFormat, val source: String, val intro: String? = null)

/**
 * The single bridge between the user and the civilization (DESIGN.md 2B).
 * [LocalProphetRepository] is rule-based and offline; the Gemini implementation lives in the data
 * layer and falls back to it. The simulation never calls the Prophet from its loop.
 */
interface ProphetRepository {
    /** Parse a decree. */
    suspend fun interpret(text: String, context: ProphetContext): Decree

    /** The Executive Digest's spoken summary. */
    suspend fun brief(digest: DigestSummary, context: ProphetContext): String

    /** The finished work of a completed decree, or a revision of it. */
    suspend fun compose(request: ArtifactRequest): ArtifactDraft

    /** Concise, reusable taste rules hidden in the Creator's critique. */
    suspend fun extractPreferences(critique: String, subject: String, existing: List<String>): List<String>

    /** Phase 5.2: one turn of the conversation: a reply in character and, maybe, an action. */
    suspend fun converse(request: ChatRequest): ChatReply = LocalChat.reply(request)

    /** Phase 5.3: a direct real-world answer as a clean Markdown deliverable. */
    suspend fun research(request: ResearchRequest): ResearchAnswer = LocalChat.research(request)
}
