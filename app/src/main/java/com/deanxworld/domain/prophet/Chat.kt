package com.deanxworld.domain.prophet

import com.deanxworld.domain.model.Motif

/** Phase 5.2: one turn of the conversation, as the Prophet sees it. */
data class ChatTurn(val fromCreator: Boolean, val text: String)

/** A citizen the Prophet can talk about. [doing] is in plain words, e.g. "Researching Steam Power (40%)". */
data class CitizenFact(val name: String, val role: String, val level: Int, val doing: String, val style: String)

/** A building that can be remodeled. [key]: SANCTUARY, RESEARCH_HUB, ARCHIVE, MAKER_YARDS or LANDMARK:<projectId>. */
data class BuildingFact(
    val key: String,
    val name: String,
    /** Other words the Creator might use for it, lowercase (e.g. "sanctuary", "santuwaryo"). */
    val aliases: List<String>,
    val motif: Motif? = null,
    val tier: Int = 0,
    /** A remodel in progress: its motif and percent done. */
    val remodeling: Pair<Motif, Int>? = null,
)

/** A finished work the Creator may want revised. */
data class WorkFact(val commandId: Long, val title: String, val kind: String)

/** The live world, compact enough for every chat turn (DESIGN.md §8). */
data class LiveWorld(
    val context: ProphetContext,
    val season: String,
    /** e.g. "Research: Steam Power 40%", "Remodel: Prophet's Sanctuary as Palace 12%". */
    val activeProjects: List<String>,
    val activeDecrees: List<String>,
    val notable: List<CitizenFact>,
    /** Citizens the Creator named in this message. */
    val mentioned: List<CitizenFact>,
    val buildings: List<BuildingFact>,
    val beautyTier: Int,
    val works: List<WorkFact>,
    /** The last few chronicle lines, newest last. */
    val recentEvents: List<String>,
    /** Phase 6A: government, towns, library and elders. */
    val civic: CivicFacts? = null,
    /** Phase 6B: grid, medicine, AI/cloud and a bounded frontier summary; only what the people have discovered. */
    val systems: SystemsFacts? = null,
    /** Phase 7: transport, weather, festivals and expeditions; null until any exists. */
    val culture: CultureFacts? = null,
    /** Phase 7: the remodel styles this world knows (the six, plus any an expedition brought home). */
    val motifs: List<com.deanxworld.domain.model.Motif> = com.deanxworld.domain.model.Motif.base,
    /** Phase 8A: what the people conceived and built of their own free will; null until any exists. */
    val creations: CreationFacts? = null,
)

/** Phase 7: the island's travel and culture, compact for the Prophet. */
data class CultureFacts(
    val transport: List<String> = emptyList(),
    val transportTechs: List<String> = emptyList(),
    val weather: String? = null,
    val festival: String? = null,
    val expeditionUnderway: String? = null,
    val expeditionsReturned: List<String> = emptyList(),
    val newMotifs: List<String> = emptyList(),
    val parkFlora: List<String> = emptyList(),
    val mineralBoost: Boolean = false,
)

/** Phase 6B: the island's systems, compact for the Prophet. Every field is null until discovered. */
data class SystemsFacts(
    /** e.g. "Supply 312 MW vs demand 298 MW (ok)". */
    val power: String? = null,
    /** e.g. "Water/cooling 5,400 of 6,300 m³/day". */
    val water: String? = null,
    /** e.g. "Data Center compute load 75%". */
    val compute: String? = null,
    /** e.g. "Medical Index 64/100; lifespans +6 years". */
    val medicine: String? = null,
    /** e.g. "The Island's Own AI (online)". */
    val ai: String? = null,
    val archive: String? = null,
    /** e.g. "Research pace 1.8x (cap 3x)". */
    val researchPace: String? = null,
    val frontier: FrontierSummary? = null,
)

/** Bounded, whatever the world's age: counts per discipline, the work in hand, and the latest few. */
data class FrontierSummary(
    val total: Int,
    val byDiscipline: Map<String, Int>,
    val activeHypothesis: String?,
    val recentBreakthroughs: List<String>,
    val focus: List<String>,
)

/** Phase 6A: the island's civic life, compact for the Prophet. */
data class CivicFacts(
    /** e.g. "Constitutional Republic"; null before any government formed. */
    val government: String?,
    /** e.g. "President Koti Belmara (Organizer, level 100)". */
    val leader: String?,
    val seat: String?,
    val policies: List<String>,
    /** Towns and districts with their state, e.g. "Port Town (founded)", "Capitol District (building 40%)". */
    val towns: List<String>,
    /** e.g. "Grand Library (Institutional Memory: 12 lessons)". */
    val library: String,
    /** e.g. "Tenosus Arandel, Thinker, level 100, retired 2095; apprentice Niomim Kestrel". */
    val elders: List<String>,
    val elderCount: Int,
)

data class ChatRequest(val text: String, val history: List<ChatTurn>, val world: LiveWorld)

/** What the Prophet decided to do with the Creator's words. */
sealed interface ChatAction {
    val type: String
    data object Converse : ChatAction { override val type = "CONVERSE" }
    data class Remodel(val targetKey: String, val targetName: String, val motif: Motif, val projectTitle: String?) : ChatAction { override val type = "REMODEL" }
    data object Beautify : ChatAction { override val type = "BEAUTIFY" }
    data class Build(val structure: String) : ChatAction { override val type = "BUILD" }
    data class Research(val techId: String, val techName: String) : ChatAction { override val type = "RESEARCH" }
    data class Create(val form: String, val topic: String) : ChatAction { override val type = "CREATE" }
    data class Revise(val commandId: Long, val critique: String) : ChatAction { override val type = "REVISE" }
    /** Phase 5.3: real-world research or a practical deliverable, made by the people as a project. */
    data class Commission(val deliverable: String, val topic: String) : ChatAction { override val type = "COMMISSION" }
    /** Phase 5.3: a direct real-world answer, written right away into the chat. */
    data class Answer(val topic: String) : ChatAction { override val type = "ANSWER" }
}

/** Phase 5.3: a direct research question asked in chat. */
data class ResearchRequest(
    val question: String,
    val topic: String,
    /** The last few turns, for follow-up questions. */
    val history: List<ChatTurn> = emptyList(),
    val preferences: List<String> = emptyList(),
)

/** A clean deliverable: [body] is Markdown with no roleplay. */
data class ResearchAnswer(val title: String, val body: String, val source: String)

data class ChatReply(
    val reply: String,
    val action: ChatAction,
    /** Lasting taste the Creator expressed, as short rules; usually empty. */
    val tasteRules: List<String> = emptyList(),
    val summary: String? = null,
    /** "GEMINI" or "LOCAL". */
    val source: String,
    /** Phase 6B: FrontierDiscipline names the Creator asked to favour; empty clears; null leaves it as is. */
    val frontierFocus: List<String>? = null,
)
