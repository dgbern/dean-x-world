package com.deanxworld.domain.engine

import com.deanxworld.domain.catalog.RoleCatalog
import com.deanxworld.domain.model.Project
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectOrigin
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.WorldSnapshot

/**
 * Phase 3: turns a BUILD or CREATE decree into a USER_COMMAND project. Pure: snapshot in,
 * snapshot out. Research decrees need no project here; the R&D planner follows focusTechIds.
 */
object DecreePlanner {
    /** Work points per era step (100 = one focus-day of a level-1 specialist). */
    const val CONSTRUCTION_COST = 1_500L * 100
    const val CREATIVE_COST = 300L * 100

    fun addProject(snapshot: WorldSnapshot, kind: ProjectKind, title: String, config: EngineConfig = EngineConfig()): Pair<WorldSnapshot, Project> {
        require(kind == ProjectKind.CONSTRUCTION || kind == ProjectKind.CREATIVE)
        val eraFactor = snapshot.world.currentEra + 1L
        val project = Project(
            id = (snapshot.projects.maxOfOrNull { it.id } ?: 0L) + 1,
            title = title,
            kind = kind,
            origin = ProjectOrigin.USER_COMMAND,
            techId = null,
            requiredRoleId = if (kind == ProjectKind.CONSTRUCTION) RoleCatalog.BUILDER else RoleCatalog.STORYTELLER,
            status = ProjectStatus.ACTIVE,
            priority = RndPlanner.DECREE_PRIORITY,
            workRequired = eraFactor * if (kind == ProjectKind.CONSTRUCTION) CONSTRUCTION_COST else CREATIVE_COST,
            workDone = 0,
            maxAssignees = config.decreeMaxAssignees,
            createdAtWorldMs = snapshot.world.worldTimeMs,
        )
        return snapshot.copy(projects = snapshot.projects + project) to project
    }
}
