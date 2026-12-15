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

/** Static definition of a tech node (lives in code, not in Room). */
data class TechNode(
    val id: String,
    val name: String,
    val era: Int,
    /** Work points: 100 = one focus-day of a level-1 specialist. */
    val cost: Long,
    val disciplineRoleId: String,
    val prerequisites: List<String>,
    /** Synthesized specialist that helps this tech (Phase 2). Not a hard requirement. */
    val specialistRoleId: String? = null,
    /** A second specialist whose absence can be the root cause of a failed prototype. */
    val retrySpecialistRoleId: String? = null,
    /** Hands-on techs roll for success when their work is done. */
    val isPrototype: Boolean = false,
)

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
)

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
enum class CivicKey(val label: String, val isDistrict: Boolean) {
    GRAND_LIBRARY("Grand Library", false),
    PORT_TOWN("Port Town", true),
    TECH_DISTRICT("Tech & University District", true),
    RESIDENTIAL_PARKS("Residential & Parks District", true),
    CAPITOL("Capitol District", true),
    HERITAGE_ZONE("Protected Heritage Zone", false),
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
enum class Motif(val label: String) {
    PALACE("Palace"), GRAND_HALL("Grand Hall"), SPIRE("Spire"), ZEN_PAVILION("Zen Pavilion"),
    CITADEL("Citadel"), MODERN_GLASS("Modern Glass"),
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
