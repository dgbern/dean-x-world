package com.deanxworld.domain.engine

import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.model.Assignment
import com.deanxworld.domain.model.Citizen
import com.deanxworld.domain.model.Project
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectOrigin
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.TechState
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.model.WorldSnapshot

internal class MCitizen(val base: Citizen) {
    val id get() = base.id
    val roleId get() = base.roleId
    val bandwidth get() = base.focusBandwidth
    var level = base.skillLevel
    var xp = base.skillXp
    /** Ids of research projects this citizen is spending bandwidth on. */
    val research = ArrayList<Long>(1)
    var onArchive = false

    fun freeBandwidth() = bandwidth - research.size
    fun toModel() = base.copy(skillLevel = level, skillXp = xp)
}

internal class MProject(val base: Project) {
    val id get() = base.id
    var status = base.status
    var workDone = base.workDone
    var completedAt = base.completedAtWorldMs
    /** citizenId -> assignedAtWorldMs, insertion-ordered. */
    val assignees = LinkedHashMap<Long, Long>()

    fun toModel() = base.copy(status = status, workDone = workDone, completedAtWorldMs = completedAt)
}

internal class MTech(var status: TechStatus, var unlockedAt: Long?)

/** Mutable, in-memory working copy of a [WorldSnapshot]. Never touches Room. */
internal class SimState(snapshot: WorldSnapshot) {
    private val baseWorld = snapshot.world
    var worldTimeMs = baseWorld.worldTimeMs
    val rng = DeterministicRandom(baseWorld.rngState)
    var currentEra = baseWorld.currentEra
    val roles = snapshot.roles

    val citizens: List<MCitizen> = snapshot.citizens.sortedBy { it.id }.map(::MCitizen)
    private val citizenById = citizens.associateBy { it.id }

    val tech: LinkedHashMap<String, MTech> = LinkedHashMap<String, MTech>().also { map ->
        val saved = snapshot.techStates.associateBy { it.techId }
        for (node in TechCatalog.nodes) {
            val s = saved[node.id]
            map[node.id] = MTech(s?.status ?: TechStatus.LOCKED, s?.unlockedAtWorldMs)
        }
    }

    val projects: MutableList<MProject> = snapshot.projects.sortedBy { it.id }.map(::MProject).toMutableList()
    var nextProjectId: Long = (snapshot.projects.maxOfOrNull { it.id } ?: 0L) + 1

    val events = ArrayList<SimEvent>()
    var levelUps = 0

    init {
        val projectById = projects.associateBy { it.id }
        for (a in snapshot.assignments.sortedWith(compareBy({ it.projectId }, { it.citizenId }))) {
            val p = projectById[a.projectId] ?: continue
            val c = citizenById[a.citizenId] ?: continue
            if (p.status != ProjectStatus.ACTIVE) continue
            p.assignees[c.id] = a.assignedAtWorldMs
            if (p.base.kind == ProjectKind.ARCHIVE) c.onArchive = true else c.research.add(p.id)
        }
        TechRules.refreshAvailability(tech)
    }

    fun citizen(id: Long) = citizenById.getValue(id)

    fun archive(): MProject =
        projects.firstOrNull { it.base.kind == ProjectKind.ARCHIVE && it.status == ProjectStatus.ACTIVE }
            ?: MProject(
                Project(
                    id = nextProjectId++, title = "Knowledge Archive", kind = ProjectKind.ARCHIVE,
                    origin = ProjectOrigin.AUTONOMOUS, techId = null, requiredRoleId = null,
                    status = ProjectStatus.ACTIVE, priority = Int.MIN_VALUE, workRequired = Long.MAX_VALUE,
                    workDone = 0, maxAssignees = Int.MAX_VALUE, createdAtWorldMs = worldTimeMs,
                ),
            ).also { projects.add(it) }

    fun activeResearch(): List<MProject> =
        projects.filter { it.status == ProjectStatus.ACTIVE && it.base.kind == ProjectKind.RESEARCH }

    fun log(type: com.deanxworld.domain.model.SimEventType, refId: String?, message: String) {
        events.add(SimEvent(worldTimeMs = worldTimeMs, type = type, refId = refId, message = message))
    }

    fun toSnapshot(finalWorldTimeMs: Long): WorldSnapshot = WorldSnapshot(
        world = baseWorld.copy(worldTimeMs = finalWorldTimeMs, rngState = rng.state, currentEra = currentEra),
        roles = roles,
        citizens = citizens.map { it.toModel() },
        techStates = tech.map { (id, t) -> TechState(id, t.status, t.unlockedAt) },
        projects = projects.map { it.toModel() },
        assignments = projects.flatMap { p -> p.assignees.map { (cid, at) -> Assignment(cid, p.id, at) } }
            .sortedWith(compareBy({ it.projectId }, { it.citizenId })),
    )
}

internal object TechRules {
    /** LOCKED nodes whose prerequisites are all UNLOCKED become AVAILABLE. */
    fun refreshAvailability(tech: Map<String, MTech>) {
        for (node in TechCatalog.nodes) {
            val t = tech.getValue(node.id)
            if (t.status == TechStatus.LOCKED &&
                node.prerequisites.all { tech[it]?.status == TechStatus.UNLOCKED }
            ) {
                t.status = TechStatus.AVAILABLE
            }
        }
    }
}
