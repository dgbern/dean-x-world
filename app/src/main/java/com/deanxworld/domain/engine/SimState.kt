package com.deanxworld.domain.engine

import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.model.Assignment
import com.deanxworld.domain.model.Citizen
import com.deanxworld.domain.model.Project
import com.deanxworld.domain.model.PrototypeTrial
import com.deanxworld.domain.model.Role
import com.deanxworld.domain.model.RoleNeed
import com.deanxworld.domain.model.TrialOverride
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectOrigin
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.TechState
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.model.WorldSnapshot

internal class MCitizen(val base: Citizen) {
    val id get() = base.id
    /** Mutable only for Phase 2 cross-training near the population cap. */
    var roleId = base.roleId
    val bandwidth get() = base.focusBandwidth
    var level = base.skillLevel
    var xp = base.skillXp
    /** Ids of research or prototype projects this citizen is spending bandwidth on. */
    val research = ArrayList<Long>(1)
    var onArchive = false

    fun freeBandwidth() = bandwidth - research.size
    fun member() = Member(roleId, level, base.methodStyle, base.scaleStyle)
    fun toModel() = base.copy(roleId = roleId, skillLevel = level, skillXp = xp)
}

internal class MProject(val base: Project) {
    val id get() = base.id
    var status = base.status
    var workDone = base.workDone
    var completedAt = base.completedAtWorldMs
    var attempt = base.attempt
    var retryBonusBp = base.retryBonusBp
    var lastRootCause = base.lastRootCause
    var styleFlavor = base.styleFlavor
    /** Mutable so a user decree can promote an autonomous project. */
    var priority = base.priority
    /** citizenId -> assignedAtWorldMs, insertion-ordered. */
    val assignees = LinkedHashMap<Long, Long>()

    fun toModel() = base.copy(
        status = status, workDone = workDone, completedAtWorldMs = completedAt,
        attempt = attempt, retryBonusBp = retryBonusBp, lastRootCause = lastRootCause, styleFlavor = styleFlavor,
        priority = priority,
    )
}

internal class MTech(var status: TechStatus, var unlockedAt: Long?)

/** Mutable, in-memory working copy of a [WorldSnapshot]. Never touches Room. */
internal class SimState(snapshot: WorldSnapshot) {
    private val baseWorld = snapshot.world
    var worldTimeMs = baseWorld.worldTimeMs
    val rng = DeterministicRandom(baseWorld.rngState)
    var currentEra = baseWorld.currentEra
    val populationCap = baseWorld.populationCap
    /** Phase 3: techs the user decreed; their open prerequisites get command priority. */
    val focusTechIds: Set<String> = snapshot.focusTechIds
    val roles: MutableList<Role> = snapshot.roles.toMutableList()

    val citizens: MutableList<MCitizen> = snapshot.citizens.sortedBy { it.id }.map(::MCitizen).toMutableList()
    private val citizenById = HashMap<Long, MCitizen>().also { m -> citizens.forEach { m[it.id] = it } }
    private val roleCounts = HashMap<String, Int>().also { m -> citizens.forEach { m.merge(it.roleId, 1, Int::plus) } }

    /** Phase 2: role needs keyed by role id. */
    val needs = HashMap<String, RoleNeed>().also { m -> snapshot.needs.forEach { m[it.roleId] = it } }

    /** Needs in processing order. Sorting (not map order) keeps split advances identical. */
    fun needsInOrder(): List<RoleNeed> = needs.values.sortedWith(NEED_ORDER)
    val trials = ArrayList<PrototypeTrial>()
    var trialOverride: TrialOverride? = null
    var overrideUsed = false

    val tech: LinkedHashMap<String, MTech> = LinkedHashMap<String, MTech>().also { map ->
        val saved = snapshot.techStates.associateBy { it.techId }
        for (node in TechCatalog.nodes) {
            val s = saved[node.id]
            // Phase 4: a node added to the catalog after this world was saved opens up
            // if everything it needs is already known.
            val fresh = if (node.prerequisites.all { map[it]?.status == TechStatus.UNLOCKED }) TechStatus.AVAILABLE else TechStatus.LOCKED
            map[node.id] = MTech(s?.status ?: fresh, s?.unlockedAtWorldMs)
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

    fun roleHasCitizens(roleId: String) = (roleCounts[roleId] ?: 0) > 0
    fun roleCount(roleId: String) = roleCounts[roleId] ?: 0

    fun addCitizen(c: MCitizen) {
        citizens.add(c)
        citizenById[c.id] = c
        roleCounts.merge(c.roleId, 1, Int::plus)
    }

    fun changeRole(c: MCitizen, roleId: String) {
        roleCounts.merge(c.roleId, -1, Int::plus)
        c.roleId = roleId
        roleCounts.merge(roleId, 1, Int::plus)
    }

    fun nextCitizenId(): Long = (citizens.maxOfOrNull { it.id } ?: 0L) + 1

    fun team(p: MProject): List<Member> = p.assignees.keys.map { citizen(it).member() }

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

    /** Research and prototype projects: everything that competes for focus, minus the archive. */
    fun activeResearch(): List<MProject> =
        projects.filter { it.status == ProjectStatus.ACTIVE && it.base.kind != ProjectKind.ARCHIVE }

    fun log(type: com.deanxworld.domain.model.SimEventType, refId: String?, message: String) {
        events.add(SimEvent(worldTimeMs = worldTimeMs, type = type, refId = refId, message = message))
    }

    fun toSnapshot(finalWorldTimeMs: Long): WorldSnapshot = WorldSnapshot(
        world = baseWorld.copy(worldTimeMs = finalWorldTimeMs, rngState = rng.state, currentEra = currentEra),
        roles = roles.toList(),
        citizens = citizens.map { it.toModel() },
        techStates = tech.map { (id, t) -> TechState(id, t.status, t.unlockedAt) },
        projects = projects.map { it.toModel() },
        assignments = projects.flatMap { p -> p.assignees.map { (cid, at) -> Assignment(cid, p.id, at) } }
            .sortedWith(compareBy({ it.projectId }, { it.citizenId })),
        needs = needsInOrder(),
        focusTechIds = focusTechIds,
    )
}

internal val NEED_ORDER: Comparator<RoleNeed> = compareBy({ it.requestedAtWorldMs }, { it.roleId })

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
