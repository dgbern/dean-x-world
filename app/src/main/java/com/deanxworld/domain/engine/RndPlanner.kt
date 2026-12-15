package com.deanxworld.domain.engine

import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.model.Project
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectOrigin
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TechStatus

/**
 * Autonomous R&D: when research slots are free, open a project for an AVAILABLE tech.
 * Lowest era first; ties broken by the seeded RNG. Idempotent when nothing changed.
 */
internal class RndPlanner(private val config: EngineConfig) {
    fun plan(s: SimState) {
        s.archive()
        var running = s.activeResearch().size
        while (running < config.maxConcurrentResearch) {
            val available = TechCatalog.nodes.filter { s.tech.getValue(it.id).status == TechStatus.AVAILABLE }
            if (available.isEmpty()) break
            val minEra = available.minOf { it.era }
            val pool = available.filter { it.era == minEra }
            val node = pool[s.rng.nextInt(pool.size)]
            s.tech.getValue(node.id).status = TechStatus.RESEARCHING
            s.projects.add(
                MProject(
                    Project(
                        id = s.nextProjectId++,
                        title = if (node.isPrototype) "Prototype: ${node.name}" else "Research: ${node.name}",
                        kind = if (node.isPrototype) ProjectKind.PROTOTYPE else ProjectKind.RESEARCH,
                        origin = ProjectOrigin.AUTONOMOUS, techId = node.id, requiredRoleId = node.disciplineRoleId,
                        status = ProjectStatus.ACTIVE, priority = 0, workRequired = node.cost, workDone = 0,
                        maxAssignees = config.maxAssigneesPerProject, createdAtWorldMs = s.worldTimeMs,
                    ),
                ),
            )
            s.log(SimEventType.PROJECT_STARTED, node.id, "Began researching ${node.name}")
            running++
        }
    }
}
