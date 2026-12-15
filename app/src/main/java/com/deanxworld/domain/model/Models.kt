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
    /** Read by Phase 2 need-based seeding. Not enforced in Phase 1. */
    val populationCap: Int,
    val lastCatchUpRealMs: Long = 0,
    val lastCatchUpWorldMs: Long = 0,
    val lastCatchUpDurationMs: Long = 0,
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

data class Citizen(
    val id: Long,
    val name: String,
    val roleId: String,
    val skillLevel: Int,
    val skillXp: Long,
    val focusBandwidth: Int,
    val bornAtWorldMs: Long,
    val isSeed: Boolean,
)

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
)

enum class ProjectKind { RESEARCH, ARCHIVE }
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
}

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
)
