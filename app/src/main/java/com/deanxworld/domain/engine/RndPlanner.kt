package com.deanxworld.domain.engine

import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.model.Project
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectOrigin
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TechNode
import com.deanxworld.domain.model.TechStatus

/**
 * Autonomous R&D: when research slots are free, open a project for an AVAILABLE tech.
 * Phase 3: decreed techs and their prerequisites are opened first, at command priority.
 * Lowest era first; ties broken by the seeded RNG. Idempotent when nothing changed.
 */
internal class RndPlanner(private val config: EngineConfig) {
    fun plan(s: SimState) {
        s.archive()
        planDecrees(s)
        // Decreed projects don't use up the autonomous research slots.
        // Phase 6A: autonomous civic building doesn't use up research slots either.
        var running = s.activeResearch().count { it.base.origin == ProjectOrigin.AUTONOMOUS && it.base.techId != null }
        // Phase 6B: a frontier line the Creator asked for may run beside unfinished core work.
        if (running < config.maxConcurrentResearch && s.focusTags.isNotEmpty() &&
            s.frontierOpen.values.none { it.status == com.deanxworld.domain.model.FrontierStatus.RESEARCHING }
        ) {
            nextFrontier(s)?.let { open(s, it, ProjectOrigin.AUTONOMOUS, priority = 0); running++ }
        }
        while (running < config.maxConcurrentResearch) {
            val available = TechCatalog.nodes.filter { s.tech.getValue(it.id).status == TechStatus.AVAILABLE }
            if (available.isEmpty()) {
                // Core first, always: the frontier only fills slots the core tree leaves empty.
                val f = nextFrontier(s) ?: break
                open(s, f, ProjectOrigin.AUTONOMOUS, priority = 0)
                running++
                continue
            }
            // Phase 6B: a strained grid sends researchers to generation first.
            val power = if (s.gridStrained) available.filter { it.id in POWER_TECHS } else emptyList()
            val pool = power.ifEmpty {
                val minEra = available.minOf { it.era }
                available.filter { it.era == minEra }
            }
            val node = pool[s.rng.nextInt(pool.size)]
            open(s, node, ProjectOrigin.AUTONOMOUS, priority = 0)
            running++
        }
    }

    /** The oldest available frontier node, the Creator's focus first. */
    private fun nextFrontier(s: SimState): TechNode.Frontier? {
        val avail = s.frontierOpen.values.filter { it.status == com.deanxworld.domain.model.FrontierStatus.AVAILABLE }
            .mapNotNull { com.deanxworld.domain.catalog.FrontierCatalog.node(it.id) }
        return avail.firstOrNull { it.disciplineA.name in s.focusTags || it.disciplineB.name in s.focusTags } ?: avail.firstOrNull()
    }

    /**
     * Phase 3: for every decreed tech, its open prerequisites (and itself, once available) are
     * researched at command priority. No randomness: era, then catalog order.
     */
    private fun planDecrees(s: SimState) {
        if (s.focusTechIds.isEmpty()) return
        val wanted = LinkedHashSet<String>()
        for (id in s.focusTechIds.sorted()) collectOpen(s, id, wanted)
        for (node in TechCatalog.nodes) {
            if (node.id !in wanted) continue
            when (s.tech.getValue(node.id).status) {
                TechStatus.AVAILABLE -> open(s, node, ProjectOrigin.USER_COMMAND, DECREE_PRIORITY)
                TechStatus.RESEARCHING -> s.activeResearch()
                    .firstOrNull { it.base.techId == node.id }
                    ?.let { if (it.priority < DECREE_PRIORITY) it.priority = DECREE_PRIORITY }
                else -> Unit
            }
        }
    }

    /** The tech and every prerequisite of it that is not yet unlocked. */
    private fun collectOpen(s: SimState, techId: String, out: MutableSet<String>) {
        val node = TechCatalog.byId[techId] ?: return
        if (s.tech.getValue(techId).status == TechStatus.UNLOCKED || !out.add(techId)) return
        for (p in node.prerequisites) collectOpen(s, p, out)
    }

    private fun open(s: SimState, node: TechNode, origin: ProjectOrigin, priority: Int) {
        s.tech.getValue(node.id).status = TechStatus.RESEARCHING
        val frontier = node as? TechNode.Frontier
        if (frontier != null) {
            s.frontierOpen[node.id]?.let { s.putFrontier(it.copy(status = com.deanxworld.domain.model.FrontierStatus.RESEARCHING)) }
        }
        s.projects.add(
            MProject(
                Project(
                    id = s.nextProjectId++,
                    title = (if (frontier != null) "Frontier " else "") +
                        if (node.isPrototype) "${if (frontier != null) "prototype" else "Prototype"}: ${node.name}" else "${if (frontier != null) "research" else "Research"}: ${node.name}",
                    kind = if (node.isPrototype) ProjectKind.PROTOTYPE else ProjectKind.RESEARCH,
                    origin = origin, techId = node.id, requiredRoleId = node.disciplineRoleId,
                    status = ProjectStatus.ACTIVE, priority = priority,
                    workRequired = frontier?.let { FrontierPlanner.workFor(s, it) } ?: node.cost, workDone = 0,
                    maxAssignees = if (origin == ProjectOrigin.USER_COMMAND) config.decreeMaxAssignees else config.maxAssigneesPerProject,
                    createdAtWorldMs = s.worldTimeMs,
                ),
            ),
        )
        val why = if (origin == ProjectOrigin.USER_COMMAND) " by decree" else ""
        s.log(SimEventType.PROJECT_STARTED, node.id, "Began researching ${node.name}$why")
    }

    companion object {
        const val DECREE_PRIORITY = 100
        val POWER_TECHS = setOf("HYDROELECTRIC_DAM", "NUCLEAR_POWER", "WATER_TREATMENT", "WATER_RECYCLING")
    }
}
