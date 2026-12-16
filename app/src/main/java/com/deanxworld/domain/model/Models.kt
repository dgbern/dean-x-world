package com.deanxworld.domain.model

/** Single-row world clock and global simulation state. */
data class WorldState(
    /** In-world milliseconds since genesis. */
    val worldTimeMs: Long,
    /** Wall-clock millis at the last save; drives offline catch-up. */
    val lastRealTimeMs: Long,
    val timeScale: Int,
    val rngSeed: Long,
    val rngState: Long,
    val currentEra: Int,
    /** Hard cap for need-based seeding; seeding stops at 90% of it, upskilling takes over. */
    val populationCap: Int,
    val lastCatchUpRealMs: Long = 0,
    val lastCatchUpWorldMs: Long = 0,
    val lastCatchUpDurationMs: Long = 0,
    /** World time the user last read the Prophet's Executive Digest up to. */
    val lastDigestWorldMs: Long = 0,
    /** Phase 6A: the highest citizen id ever used, so a retired citizen's id is never reused. */
    val citizenIdHigh: Long = 0,
    /** Phase 6B: frontier disciplines the Creator asked the people to favour (FrontierDiscipline names). */
    val frontierFocusTags: Set<String> = emptySet(),
    /** Phase 7: the festival under way (or the last one), until when it lasts, and why it was held. */
    val festivalName: String = "",
    val festivalKind: String = "",
    val festivalUntilWorldMs: Long = 0,
    /** Phase 7: remodel motifs and park flora palettes brought home by expeditions (names / indices). */
    val unlockedMotifs: Set<String> = emptySet(),
    val floraPalettes: Set<Int> = emptySet(),
    /** Phase 7: rare minerals from an expedition speed research until then (still under the 3x cap). */
    val mineralBoostUntilWorldMs: Long = 0,
    /** Phase 7: when the last expedition set out (0 = never). */
    val lastExpeditionWorldMs: Long = 0,
    /** Phase 8A: bumped whenever a creation or terrain project is committed; the island re-bakes on it. */
    val mapVisualRevision: Int = 0,
    /** Phase 8A: the O(1) aggregate of every standing creation's bounded system modifiers. */
    val systemMods: com.deanxworld.domain.creation.SystemMods = com.deanxworld.domain.creation.SystemMods.NONE,
    /** Phase 8A: green canopy share of the land in per mille, as the island last measured it (-1 = unknown). */
    val canopyPermille: Int = -1,
    /** Phase 8A: when the people last conceived a free-will project (0 = never). */
    val lastFreeWillWorldMs: Long = 0,
)

data class Role(
    val id: String,
    val name: String,
    val tier: Int,
    /** Filled by Role-Synthesis in Phase 2; null for seed disciplines. */
    val parentRoleAId: String? = null,
    val parentRoleBId: String? = null,
    val createdAtWorldMs: Long = 0,
)

/** Creative Friction, method axis. */
enum class MethodStyle { THEORETICAL, EXPERIMENTAL }

/** Creative Friction, scale axis. */
enum class ScaleStyle { MINIMALIST, MONUMENTAL }

data class Citizen(
    val id: Long,
    val name: String,
    val roleId: String,
    val skillLevel: Int,
    val skillXp: Long,
    val focusBandwidth: Int,
    val bornAtWorldMs: Long,
    val isSeed: Boolean,
    val methodStyle: MethodStyle = Styles.methodFor(id),
    val scaleStyle: ScaleStyle = Styles.scaleFor(id),
    /** Set for specialists born through Role-Synthesis; null for seeds. */
    val parentCitizenAId: Long? = null,
    val parentCitizenBId: Long? = null,
    /** Phase 6A: family name. */
    val surname: String = "",
    /** Phase 6A: the clock their age runs on ([bornAtWorldMs] is when they joined the world). */
    val birthWorldMs: Long = UNKNOWN_BIRTH,
    /** Phase 6A: the veteran they apprenticed under (an elder's or citizen's id) and that mentor's full name. */
    val mentorId: Long? = null,
    val mentorName: String? = null,
    /** Phase 6A: an apprentice's catch-up target level (0 = none); bounded bonus XP until reached. */
    val catchUpLevel: Int = 0,
) {
    val fullName: String get() = if (surname.isEmpty()) name else "$name $surname"

    companion object {
        const val UNKNOWN_BIRTH = Long.MIN_VALUE
    }
}

/** Deterministic default styles; the v1 -> v2 migration uses the same formula in SQL. */
object Styles {
    fun methodFor(id: Long) = if (id % 2 == 0L) MethodStyle.THEORETICAL else MethodStyle.EXPERIMENTAL
    fun scaleFor(id: Long) = if ((id / 2) % 2 == 0L) ScaleStyle.MINIMALIST else ScaleStyle.MONUMENTAL
}

enum class TechStatus { LOCKED, AVAILABLE, RESEARCHING, UNLOCKED }

/** Persisted progress for one node of the static [com.deanxworld.domain.catalog.TechCatalog]. */
data class TechState(
    val techId: String,
    val status: TechStatus,
    val unlockedAtWorldMs: Long? = null,
)

/**
 * A research node. [Core] nodes are the static [com.deanxworld.domain.catalog.TechCatalog];
 * Phase 6B [Frontier] nodes are discovered procedurally, kept in Room's `frontier_tech_node`,
 * and fully described by their id (see [com.deanxworld.domain.catalog.FrontierCatalog]).
 */
sealed interface TechNode {
    val id: String
    val name: String
    val era: Int
    /** Work points: 100 = one focus-day of a level-1 specialist. */
    val cost: Long
    val disciplineRoleId: String
    val prerequisites: List<String>
    /** Synthesized specialist that helps this tech (Phase 2). Not a hard requirement. */
    val specialistRoleId: String?
    /** A second specialist whose absence can be the root cause of a failed prototype. */
    val retrySpecialistRoleId: String?
    /** Hands-on techs roll for success when their work is done. */
    val isPrototype: Boolean

    /** Static definition of a tech node (lives in code, not in Room). */
    data class Core(
        override val id: String,
        override val name: String,
        override val era: Int,
        override val cost: Long,
        override val disciplineRoleId: String,
        override val prerequisites: List<String>,
        override val specialistRoleId: String? = null,
        override val retrySpecialistRoleId: String? = null,
        override val isPrototype: Boolean = false,
    ) : TechNode

    /** Phase 6B: one step of a real-world engineering line, born of two mature disciplines. */
    data class Frontier(
        override val id: String,
        override val name: String,
        override val cost: Long,
        override val disciplineRoleId: String,
        override val specialistRoleId: String?,
        override val retrySpecialistRoleId: String?,
        override val isPrototype: Boolean,
        val pairId: String,
        val disciplineA: FrontierDiscipline,
        val disciplineB: FrontierDiscipline,
        val mechanismKey: String,
        val mechanism: String,
        val depth: Int,
        val effect: FrontierEffect,
    ) : TechNode {
        override val era: Int get() = 5
        override val prerequisites: List<String> get() = emptyList()
        /** Institutional Memory keeps frontier lessons per discipline pair, so it never grows without bound. */
        val lessonKey: String get() = "F:$pairId"
    }
}

/** Phase 6B: the mature branches a frontier pair draws on, each opened by its capstone core techs. */
enum class FrontierDiscipline(val label: String, val capstones: List<String>, val seedRoleId: String, val specialistRoleId: String, val keywords: List<String>) {
    MATERIALS("Materials", listOf("STEEL_CONSTRUCTION", "ELECTRONICS"), "MAKER", "MATERIALS_SCIENTIST", listOf("material", "concrete", "alloy", "battery", "batteries")),
    CIVIL("Civil & Structural", listOf("CIVIL_ENGINEERING", "STEEL_CONSTRUCTION"), "BUILDER", "ARCHITECT", listOf("civil", "structur", "bridge", "building")),
    AI("Artificial Intelligence", listOf("ARTIFICIAL_INTELLIGENCE"), "THINKER", "AI_ARCHITECT", listOf(" ai ", "artificial intelligence", "machine learning")),
    MEDICINE("Medicine", listOf("TEACHING_HOSPITALS"), "OBSERVER", "PHYSICIAN", listOf("medic", "health", "hospital", "doctor", "disease", "gamot", "kalusugan")),
    THERMODYNAMICS("Thermodynamics", listOf("INTERNAL_COMBUSTION", "ELECTRIC_GRID"), "MAKER", "MECHANICAL_ENGINEER", listOf("thermo", "heat", "cooling", "engine")),
    COMPUTING("Computing", listOf("DATA_CENTERS"), "THINKER", "SYSTEMS_ENGINEER", listOf("comput", "data center", "software", "server")),
    NUCLEAR("Nuclear Engineering", listOf("NUCLEAR_POWER"), "THINKER", "PHYSICIST", listOf("nuclear", "reactor", "fission")),
    BIOLOGY("Life Sciences", listOf("GENETICS"), "OBSERVER", "LIFE_SCIENTIST", listOf("biolog", "life science", "gene", "genetic", "biotech")),
    WATER("Water Systems", listOf("WATER_RECYCLING"), "BUILDER", "CHEMIST", listOf("water", "tubig", "desalin", "sanitation")),
    ROBOTICS("Robotics", listOf("ROBOTICS"), "MAKER", "SYSTEMS_ENGINEER", listOf("robot")),
    MANUFACTURING("Manufacturing", listOf("INDUSTRIAL_ORGANIZATION", "PRECISION_TOOLS"), "MAKER", "MECHANICAL_ENGINEER", listOf("manufactur", "factory", "factories", "production")),
    ENERGY("Energy & Grid", listOf("HYDROELECTRIC_DAM", "ELECTRIC_GRID"), "BUILDER", "ELECTRICAL_ENGINEER", listOf("energy", "power", "grid", "solar", "electric", "kuryente")),
    AEROSPACE("Aerospace", listOf("ROCKETRY"), "MAKER", "AEROSPACE_ENGINEER", listOf("aerospace", "space", "satellite", "rocket", "flight")),
}

/** Phase 6B: what a frontier breakthrough improves; every effect saturates (DESIGN.md §11). */
enum class FrontierEffect(val label: String) {
    RESEARCH("research speed"), DEMAND("lower power demand"), GENERATION("generation efficiency"),
    MEDICAL("medicine"), WATER("water capacity"),
}

enum class FrontierStatus { AVAILABLE, RESEARCHING, UNLOCKED }

/** Phase 6B: a discovered frontier node's progress (its definition comes from its id). */
data class FrontierRecord(
    val id: String,
    val status: FrontierStatus,
    val discoveredAtWorldMs: Long,
    val unlockedAtWorldMs: Long? = null,
    /** The instant local abstract, written when the breakthrough lands. */
    val abstract: String? = null,
    /** The full paper, cached forever once generated (Gemini or the honest offline draft). */
    val paper: String? = null,
    val paperSource: String? = null,
)

/**
 * Phase 6B: the frontier as the engine sees it: bounded by design. Only open nodes, the latest
 * few breakthroughs, per-line depths and per-pair counts are loaded; never the whole history.
 */
data class FrontierState(
    val open: List<FrontierRecord> = emptyList(),
    val recent: List<FrontierRecord> = emptyList(),
    /** "pairId|mechanismKey" -> highest depth discovered so far. */
    val depths: Map<String, Int> = emptyMap(),
    /** pairId -> breakthroughs. */
    val pairCounts: Map<String, Int> = emptyMap(),
    /** Breakthroughs per effect, the persisted aggregate behind every frontier bonus. */
    val effectPoints: Map<FrontierEffect, Int> = emptyMap(),
    /** Rows the last advance created or changed (the repository writes these; the engine ignores them). */
    val changed: List<FrontierRecord> = emptyList(),
) {
    val total: Int get() = pairCounts.values.sum()
}

enum class ProjectKind {
    RESEARCH, ARCHIVE, PROTOTYPE,
    /** Phase 3: a structure decreed by the user ("Build a sanctuary"). */
    CONSTRUCTION,
    /** Phase 3: a work of art decreed by the user ("Write a poem"). */
    CREATIVE,
    /** Phase 4: a program decreed by the user ("Write code that…"). */
    SOFTWARE,
}
enum class ProjectOrigin { AUTONOMOUS, USER_COMMAND }
enum class ProjectStatus { ACTIVE, COMPLETED, CANCELLED }

data class Project(
    val id: Long,
    val title: String,
    val kind: ProjectKind,
    val origin: ProjectOrigin,
    val techId: String?,
    val requiredRoleId: String?,
    val status: ProjectStatus,
    val priority: Int,
    /** Work points; [Long.MAX_VALUE] for the perpetual archive. */
    val workRequired: Long,
    val workDone: Long,
    val maxAssignees: Int,
    val createdAtWorldMs: Long,
    val completedAtWorldMs: Long? = null,
    /** Prototype attempt number, starting at 1. */
    val attempt: Int = 1,
    /** Extra success chance earned by earlier failures, in basis points. */
    val retryBonusBp: Int = 0,
    val lastRootCause: RootCause? = null,
    /** Team's majority styles at completion, e.g. "Experimental, Monumental". */
    val styleFlavor: String? = null,
)

/** One unit of a citizen's Attention Bandwidth spent on a project. */
data class Assignment(
    val citizenId: Long,
    val projectId: Long,
    val assignedAtWorldMs: Long,
)

enum class SimEventType {
    WORLD_CREATED, TECH_UNLOCKED, PROJECT_STARTED, PROJECT_COMPLETED,
    CITIZEN_LEVEL_UP, ERA_ADVANCED, CATCH_UP,
    NEED_RAISED, SPECIALIST_SEEDED, CITIZEN_UPSKILLED, PROTOTYPE_SUCCEEDED, PROTOTYPE_FAILED,
    COMMAND_ISSUED, COMMAND_COMPLETED,
    ARTIFACT_READY, PREFERENCE_LEARNED,
    // Phase 6A
    CIVIC_PROPOSED, CIVIC_ESTABLISHED, GOVERNMENT_FORMED, GOVERNMENT_REFORMED, LEADER_CHOSEN, POLICY_PASSED, CITIZEN_RETIRED,
    // Phase 6B
    CITIZEN_RETRAINED, GRID_STRAINED, FRONTIER_OPENED, FRONTIER_BREAKTHROUGH,
    // Phase 7
    FESTIVAL, EXPEDITION_DEPARTED, EXPEDITION_RETURNED,
    // Phase 8A
    CREATION_PROPOSED, CREATION_COMPLETED, CREATION_SETBACK, TERRAIN_SHAPED, CULTURE_FOUNDED, PROFESSION_PASSED,
}

enum class NeedReason { SPECIALIST_ABSENT, PROTOTYPE_FAILURE, PARENT_OF, DEBUG }
enum class NeedStatus { PENDING, SEEDED, UPSKILLED }

/** A discipline the civilization has decided it needs. One row per role. */
data class RoleNeed(
    val roleId: String,
    val reason: NeedReason,
    val sourceProjectId: Long?,
    val requestedAtWorldMs: Long,
    val status: NeedStatus,
)

enum class RootCause { MISSING_SPECIALIST, SKILL_GAP, TECH_IMMATURITY, DESIGN_OVERREACH, CHANCE }

/** Append-only log of prototype rolls. */
data class PrototypeTrial(
    val id: Long = 0,
    val projectId: Long,
    val techId: String,
    val attempt: Int,
    val worldTimeMs: Long,
    val chanceBp: Int,
    val roll: Int,
    val succeeded: Boolean,
    val rootCause: RootCause?,
    val missingRoleId: String?,
)

/** Debug-only override for the next prototype roll. */
enum class TrialOverride { FORCE_SUCCESS, FORCE_FAIL }

data class SimEvent(
    val id: Long = 0,
    val worldTimeMs: Long,
    val type: SimEventType,
    val refId: String?,
    val message: String,
)

/** Everything the engine needs, loaded in one go. */
data class WorldSnapshot(
    val world: WorldState,
    val roles: List<Role>,
    val citizens: List<Citizen>,
    val techStates: List<TechState>,
    val projects: List<Project>,
    val assignments: List<Assignment>,
    val needs: List<RoleNeed> = emptyList(),
    /** Techs the user has decreed research on; derived from active commands, not stored with the world. */
    val focusTechIds: Set<String> = emptySet(),
    /** Phase 6A: government, districts, the library, policies and institutional memory. */
    val civic: CivicState = CivicState(),
    /** Phase 6B: the bounded view of the research frontier. */
    val frontier: FrontierState = FrontierState(),
    /** Phase 7: expeditions, newest last (bounded: the repository keeps the last [Expedition.KEEP]). */
    val expeditions: List<Expedition> = emptyList(),
    /** Phase 8A: citizen-conceived creations, terrain projects and culture. */
    val creations: CreationState = CreationState(),
)

// ---- Phase 7: expeditions ----

/** Phase 7: the full article behind one bulletin (written once, by Gemini or the offline template). */
data class BulletinArticle(val periodKey: String, val title: String, val content: String, val source: String)

enum class ExpeditionKind(val label: String) { SEA("Sea"), AIR("Air") }
enum class ExpeditionStatus { UNDERWAY, RETURNED }
enum class ExpeditionPayoff(val label: String) { FLORA("New flora"), MINERALS("Rare minerals"), MOTIF("A new architectural style") }

/** A peaceful voyage beyond the map's edge, sent by the government (DESIGN.md §12.F). */
data class Expedition(
    val id: Long,
    val kind: ExpeditionKind,
    val name: String,
    val leader: String,
    val departedAtWorldMs: Long,
    val returnsAtWorldMs: Long,
    val status: ExpeditionStatus = ExpeditionStatus.UNDERWAY,
    val destination: String,
    val finding: String? = null,
    val payoff: ExpeditionPayoff? = null,
    /** Motif name, flora palette index, or boost length in days, depending on [payoff]. */
    val payoffKey: String? = null,
) {
    companion object { const val KEEP = 40 }
}

// ---- Phase 6A: civic life ----

enum class GovernmentForm(val label: String, val seat: String, val leaderTitle: String, val motif: Motif) {
    MONARCHY("Monarchy", "Royal Court", "Monarch", Motif.PALACE),
    TECHNOCRACY("Technocratic Council", "Council Chamber", "First Councillor", Motif.MODERN_GLASS),
    REPUBLIC("Constitutional Republic", "Capitol Hall", "President", Motif.GRAND_HALL),
}

data class Government(
    val form: GovernmentForm,
    val leaderId: Long?,
    val leaderName: String,
    val formedAtWorldMs: Long,
    /** When the current form began (reforms reset it). */
    val formSinceWorldMs: Long,
    val leaderSinceWorldMs: Long,
    /** Republic only. */
    val nextElectionWorldMs: Long? = null,
    val lastPolicyWorldMs: Long = formedAtWorldMs,
)

/** Districts and civic buildings that emerge when the people are ready (DESIGN.md §10). */
enum class CivicKey(val label: String, val isDistrict: Boolean, val isFacility: Boolean = false, val isTransport: Boolean = false) {
    GRAND_LIBRARY("Grand Library", false),
    PORT_TOWN("Port Town", true),
    TECH_DISTRICT("Tech & University District", true),
    RESIDENTIAL_PARKS("Residential & Parks District", true),
    CAPITOL("Capitol District", true),
    HERITAGE_ZONE("Protected Heritage Zone", false),
    // Phase 6B: utilities and institutions, proposed by UtilityPlanner (same storage, own stream)
    WATER_PLANT("Water Treatment & Recycling Plant", false, true),
    HYDRO_DAM("Hydroelectric Dam", false, true),
    NUCLEAR_PLANT("Nuclear Power Plant", false, true),
    DATA_CENTER("Data Center", false, true),
    TEACHING_HOSPITAL("Teaching Hospital", false, true),
    ISLAND_AI("The Island's Own AI", false, true),
    CLOUD_ARCHIVE("Digitized Cloud Archive", false, true),
    // Phase 7: transport, harbor and airport, proposed by TransportPlanner (same storage, own stream)
    CART_TRACKS("Cart Tracks between the Towns", false, isTransport = true),
    STONE_ROADS("Stone Roads between the Towns", false, isTransport = true),
    HIGHWAYS("Paved Highways", false, isTransport = true),
    TRAMWAY("Electric Tram Line", false, isTransport = true),
    WOODEN_DOCK("Wooden Dock", false, isTransport = true),
    SEAPORT("Concrete Pier & Seaport", false, isTransport = true),
    AIRPORT("Airport", false, isTransport = true),
}

enum class CivicStatus { BUILDING, ESTABLISHED }

data class CivicWork(
    val key: CivicKey,
    val name: String,
    val status: CivicStatus,
    val projectId: Long?,
    val proposedAtWorldMs: Long,
    val establishedAtWorldMs: Long? = null,
)

data class Policy(val key: String, val name: String, val summary: String, val form: GovernmentForm, val passedAtWorldMs: Long)

/** Institutional memory: what went wrong before, per tech and root cause. */
data class Lesson(val techId: String, val cause: RootCause, val failures: Int, val firstWorldMs: Long, val lastWorldMs: Long)

/** How the people keep knowledge. DIGITAL_CLOUD is reserved for Phase 6B's Digitized Cloud Archive. */
enum class LibraryAccess(val label: String) {
    ORAL_TRADITION("Oral tradition"), ARCHIVE("Knowledge Archive"), GRAND_LIBRARY("Grand Library"), DIGITAL_CLOUD("Digitized Cloud Archive")
}

data class CivicState(
    val government: Government? = null,
    val works: List<CivicWork> = emptyList(),
    val policies: List<Policy> = emptyList(),
    val lessons: List<Lesson> = emptyList(),
) {
    fun work(key: CivicKey) = works.firstOrNull { it.key == key }
    fun established(key: CivicKey) = work(key)?.status == CivicStatus.ESTABLISHED
    fun hasPolicy(key: String) = policies.any { it.key == key }
}

/** A citizen who retired: kept in the Hall of Elders (Room only, never loaded into the simulation). */
data class Elder(
    val id: Long,
    val name: String,
    val surname: String,
    val roleId: String,
    val level: Int,
    val birthWorldMs: Long,
    val retiredAtWorldMs: Long,
    val mentorId: Long?,
    val mentorName: String?,
    val apprenticeId: Long?,
    val apprenticeName: String?,
    /** e.g. "President", "Monarch"; null if they never led. */
    val ledAs: String? = null,
) {
    val fullName: String get() = if (surname.isEmpty()) name else "$name $surname"
}

enum class CommandIntent {
    RESEARCH, BUILD, CREATE, UNKNOWN,
    /** Phase 4: the user's critique of a finished work; reworks it as a new version. */
    REVISE,
    /** Phase 5.1: an island-wide civic improvement that mobilizes every role. */
    BEAUTIFY,
    /** Phase 5.2: rebuild an existing structure in a new motif, one tier grander. */
    REMODEL,
    /** Phase 5.3: real-world research or a practical deliverable, made by the people as a project. */
    COMMISSION,
}

/** Phase 4: where a decree's finished work stands. */
enum class ArtifactStatus { NONE, PENDING, READY }
/** MARKDOWN (Phase 5.3): a real-world deliverable: headings, lists, steps, code blocks. */
enum class ArtifactFormat { PROSE, VERSE, CODE, MARKDOWN }
enum class CommandStatus { ACTIVE, COMPLETED, REJECTED }

/** A decree the user gave the Prophet, and what came of it. */
data class ProphetCommand(
    val id: Long = 0,
    val text: String,
    val intent: CommandIntent,
    /** What the decree is about: a tech name, a structure, or a work's title. */
    val subject: String,
    val targetTechId: String?,
    val projectId: Long?,
    val status: CommandStatus,
    val prophetReply: String,
    /** The finished work (a poem, a dedication), written when the project completes. */
    val artifact: String? = null,
    val createdAtWorldMs: Long,
    val completedAtWorldMs: Long? = null,
    /** Phase 4: for a REVISE decree, the decree whose work is being revised. */
    val parentCommandId: Long? = null,
    val artifactStatus: ArtifactStatus = ArtifactStatus.NONE,
)

/** Phase 4: one version of a decree's finished work. */
data class Artifact(
    val id: Long = 0,
    val commandId: Long,
    val version: Int,
    val title: String,
    val format: ArtifactFormat,
    val content: String,
    /** "GEMINI" or "LOCAL". */
    val source: String,
    /** The critique that produced this version (null for v1). */
    val critique: String? = null,
    val createdAtWorldMs: Long,
    /** Phase 5.3: the Prophet's short in-character presentation, kept apart from the clean [content]. */
    val intro: String? = null,
)

/** Phase 4: a concise taste rule the civilization learned from the Creator's feedback. */
data class DivinePreference(
    val id: Long = 0,
    val rule: String,
    val sourceCommandId: Long?,
    val createdAtWorldMs: Long,
    val active: Boolean = true,
)

/** Phase 5.2: the look a remodeled building takes on the island. */
enum class Motif(val label: String, val fromExpedition: Boolean = false) {
    PALACE("Palace"), GRAND_HALL("Grand Hall"), SPIRE("Spire"), ZEN_PAVILION("Zen Pavilion"),
    CITADEL("Citadel"), MODERN_GLASS("Modern Glass"),
    // Phase 7: styles the people only learn by seeing them abroad, on an expedition.
    CORAL_STONE("Coral Stone", true), SKY_TERRACE("Sky Terrace", true), TIDE_DOME("Tide Dome", true);

    companion object {
        val base = entries.filter { !it.fromExpedition }
        /** The motifs a world can build: the six it always knew, plus those its expeditions brought home. */
        fun available(unlocked: Set<String>) = entries.filter { !it.fromExpedition || it.name in unlocked }
    }
}

enum class RemodelStatus { ACTIVE, DONE }

/** Phase 5.2: one remodel of one building. A building's tier is how many of its remodels are DONE. */
data class BuildingRemodel(
    val id: Long = 0,
    /** SANCTUARY, RESEARCH_HUB, ARCHIVE, MAKER_YARDS, or LANDMARK:<projectId>. */
    val targetKey: String,
    val targetName: String,
    val motif: Motif,
    /** The tier this remodel brings the building to (1 = first remodel). */
    val tier: Int,
    val projectId: Long,
    val commandId: Long?,
    val status: RemodelStatus,
    val createdAtWorldMs: Long,
    val completedAtWorldMs: Long? = null,
)

enum class ChatRole { CREATOR, PROPHET }

/** Phase 5.2: one line of the conversation with the Prophet. */
data class ProphetMessage(
    val id: Long = 0,
    val role: ChatRole,
    val text: String,
    /** For the Prophet's lines: "GEMINI" or "LOCAL". */
    val source: String? = null,
    /** CONVERSE, REMODEL, BEAUTIFY, BUILD, RESEARCH, CREATE or REVISE. */
    val actionType: String? = null,
    /** The decree this line launched, if any. */
    val commandId: Long? = null,
    val createdAtWorldMs: Long,
    val createdAtRealMs: Long,
    /** Phase 5.3: a direct research answer: its title and clean Markdown body ([text] is the Prophet's intro). */
    val title: String? = null,
    val body: String? = null,
)
