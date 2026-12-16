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
    /** Phase 6A: an apprentice's catch-up target (0 = none). */
    var catchUpLevel = base.catchUpLevel
    /** Ids of research or prototype projects this citizen is spending bandwidth on. */
    val research = ArrayList<Long>(1)
    var onArchive = false
    /** Scratch for the allocator only: position in this step's pool, and whether it is full. */
    var poolIdx = 0
    var allocGone = false

    fun freeBandwidth() = bandwidth - research.size
    fun member() = Member(roleId, level, base.methodStyle, base.scaleStyle)
    fun toModel() = base.copy(roleId = roleId, skillLevel = level, skillXp = xp, catchUpLevel = catchUpLevel)
}

internal class MProject(val base: Project) {
    val id get() = base.id
    /** Phase 6B: looked up once (kind and tech never change), not once per citizen in every allocation. */
    val specialist: String? by lazy(LazyThreadSafetyMode.NONE) { specialistOf(this) }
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
internal class SimState(snapshot: WorldSnapshot) : WorldView {
    private val baseWorld = snapshot.world
    var worldTimeMs = baseWorld.worldTimeMs
    val rng = DeterministicRandom(baseWorld.rngState)
    var currentEra = baseWorld.currentEra
    val populationCap = baseWorld.populationCap
    /** Phase 3: techs the user decreed; their open prerequisites get command priority. */
    val focusTechIds: Set<String> = snapshot.focusTechIds
    val roles: MutableList<Role> = snapshot.roles.toMutableList()

    /** Phase 6A: any citizen without a family name or an age gets them here, relative to now (never year 0). */
    val citizens: MutableList<MCitizen> = snapshot.citizens.sortedBy { it.id }.map { c ->
        if (c.surname.isNotEmpty() && c.birthWorldMs != com.deanxworld.domain.model.Citizen.UNKNOWN_BIRTH) MCitizen(c)
        else MCitizen(
            c.copy(
                surname = c.surname.ifEmpty { com.deanxworld.domain.seed.Families.forExisting(c.id) },
                birthWorldMs = if (c.birthWorldMs != com.deanxworld.domain.model.Citizen.UNKNOWN_BIRTH) c.birthWorldMs
                else baseWorld.worldTimeMs - com.deanxworld.domain.seed.Families.staggeredAge(c.id) * CivicPlanner.YEAR_MS,
            ),
        )
    }.toMutableList()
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

    // ---- Phase 6A: civic life ----
    var government: com.deanxworld.domain.model.Government? = snapshot.civic.government
    val works = LinkedHashMap<com.deanxworld.domain.model.CivicKey, com.deanxworld.domain.model.CivicWork>().also { m -> snapshot.civic.works.forEach { m[it.key] = it } }
    val policies = snapshot.civic.policies.toMutableList()
    val lessons = LinkedHashMap<Pair<String, com.deanxworld.domain.model.RootCause>, com.deanxworld.domain.model.Lesson>()
        .also { m -> snapshot.civic.lessons.forEach { m[it.techId to it.cause] = it } }
    /** Citizens who retired during this advance, for the Hall of Elders. */
    val retired = ArrayList<com.deanxworld.domain.model.Elder>()
    var citizenIdHigh: Long = maxOf(baseWorld.citizenIdHigh, snapshot.citizens.maxOfOrNull { it.id } ?: 0L)

    override fun established(key: com.deanxworld.domain.model.CivicKey) = works[key]?.status == com.deanxworld.domain.model.CivicStatus.ESTABLISHED
    override fun hasPolicy(key: String) = policies.any { it.key == key }
    override fun unlocked(techId: String) = tech[techId]?.status == TechStatus.UNLOCKED
    override val population: Int get() = citizens.size
    override fun effectPoints(effect: com.deanxworld.domain.model.FrontierEffect) = effectPointsMap[effect] ?: 0

    // ---- Phase 6B: the frontier (bounded) and the modifiers the grid and institutions set ----
    val focusTags: Set<String> = snapshot.world.frontierFocusTags
    /** Open (AVAILABLE or RESEARCHING) frontier nodes, also present in [tech] while open. */
    val frontierOpen = LinkedHashMap<String, com.deanxworld.domain.model.FrontierRecord>().also { m -> snapshot.frontier.open.forEach { m[it.id] = it } }
    /** Frontier rows created or changed during this advance, for the repository. */
    val frontierTouched = LinkedHashMap<String, com.deanxworld.domain.model.FrontierRecord>()
    val frontierRecent = snapshot.frontier.recent.toMutableList()
    val frontierDepths = HashMap(snapshot.frontier.depths)
    val frontierPairCounts = HashMap(snapshot.frontier.pairCounts)
    val effectPointsMap = java.util.EnumMap<com.deanxworld.domain.model.FrontierEffect, Int>(com.deanxworld.domain.model.FrontierEffect::class.java)
        .also { it.putAll(snapshot.frontier.effectPoints) }
    /** Research speed from institutions (10_000 = 1.0×) and the grid's throttle (5_000..10_000). */
    var speedBp = 10_000
    var throttleBp = 10_000
    var gridStrained = false
    /** Phase 6B: the strain seen at the last review, so GRID_STRAINED is said once per new shortage. */
    var strainAtLastReview: Boolean? = null

    // ---- Phase 7: culture, expeditions, weather ----
    var festivalName = baseWorld.festivalName
    var festivalKind = baseWorld.festivalKind
    var festivalUntilWorldMs = baseWorld.festivalUntilWorldMs
    val unlockedMotifs = baseWorld.unlockedMotifs.toMutableSet()
    val floraPalettes = baseWorld.floraPalettes.toMutableSet()
    var mineralBoostUntilWorldMs = baseWorld.mineralBoostUntilWorldMs
    var lastExpeditionWorldMs = baseWorld.lastExpeditionWorldMs
    val expeditions: MutableList<com.deanxworld.domain.model.Expedition> = snapshot.expeditions.sortedBy { it.id }.toMutableList()
    var nextExpeditionId: Long = (snapshot.expeditions.maxOfOrNull { it.id } ?: 0L) + 1
    private var weatherDay = Long.MIN_VALUE
    private var weatherAvg = WeatherAvg.CALM
    override fun weather(): WeatherAvg {
        val day = Weather.gridDay(TimeScale.worldDay(worldTimeMs))
        if (day != weatherDay) { weatherDay = day; weatherAvg = Weather.rolling(baseWorld.rngSeed, day) }
        return weatherAvg
    }
    override fun mineralBoost() = mineralBoostUntilWorldMs > worldTimeMs
    val seed get() = baseWorld.rngSeed

    // ---- Phase 8A: free will (bounded lists; only BUILDING rows are worked on) ----
    val creations: MutableList<com.deanxworld.domain.model.CustomCreation> = snapshot.creations.creations.sortedBy { it.id }.toMutableList()
    val terrainMods: MutableList<com.deanxworld.domain.model.TerrainMod> = snapshot.creations.terrain.sortedBy { it.id }.toMutableList()
    val cultureEntities: MutableList<com.deanxworld.domain.model.CustomCultureEntity> = snapshot.creations.culture.sortedBy { it.id }.toMutableList()
    var nextCreationId: Long = (creations.maxOfOrNull { it.id } ?: 0L) + 1
    var nextTerrainId: Long = (terrainMods.maxOfOrNull { it.id } ?: 0L) + 1
    var nextCultureId: Long = (cultureEntities.maxOfOrNull { it.id } ?: 0L) + 1
    var mapVisualRevision = baseWorld.mapVisualRevision
    var systemMods = baseWorld.systemMods
    val canopyPermille = baseWorld.canopyPermille
    var lastFreeWillWorldMs = baseWorld.lastFreeWillWorldMs
    override fun mods() = systemMods

    /** Constant between events: recomputed once per engine step, so split advances stay identical. */
    fun refreshModifiers() {
        speedBp = Institutions.speedBp(this)
        val g = Grid.status(this)
        throttleBp = g.throttleBp
        gridStrained = g.strained
    }

    fun putFrontier(r: com.deanxworld.domain.model.FrontierRecord) {
        frontierTouched[r.id] = r
        if (r.status == com.deanxworld.domain.model.FrontierStatus.UNLOCKED) frontierOpen.remove(r.id) else frontierOpen[r.id] = r
    }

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
        // Phase 6B: open frontier nodes take part in research like any other node while they are open.
        for (r in frontierOpen.values) {
            tech[r.id] = MTech(if (r.status == com.deanxworld.domain.model.FrontierStatus.RESEARCHING) TechStatus.RESEARCHING else TechStatus.AVAILABLE, null)
        }
        refreshModifiers()
    }

    fun citizen(id: Long) = citizenById.getValue(id)
    fun citizenOrNull(id: Long): MCitizen? = citizenById[id]

    fun roleHasCitizens(roleId: String) = (roleCounts[roleId] ?: 0) > 0
    override fun roleCount(roleId: String) = roleCounts[roleId] ?: 0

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

    /** Never reuses an id, even one a retired citizen took into the Hall of Elders. */
    fun nextCitizenId(): Long = maxOf(citizenIdHigh, citizens.maxOfOrNull { it.id } ?: 0L) + 1

    /** Phase 6A: a citizen leaves the working population (retirement). */
    fun removeCitizen(c: MCitizen) {
        citizens.remove(c)
        citizenById.remove(c.id)
        roleCounts.merge(c.roleId, -1, Int::plus)
        for (p in projects) p.assignees.remove(c.id)
        c.research.clear()
        c.onArchive = false
    }

    fun team(p: MProject): List<Member> = p.assignees.keys.map { citizen(it).member() }

    private var archiveCache: MProject? = null
    private var arCache: List<MProject> = emptyList()
    private var arSeen = 0

    fun archive(): MProject = archiveCache?.takeIf { it.status == ProjectStatus.ACTIVE } ?: findArchive().also { archiveCache = it }

    private fun findArchive(): MProject =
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
    fun activeResearch(): List<MProject> {
        // Projects are only appended and only ever leave ACTIVE, so the list is kept incrementally
        // (same members, same order as a full scan) instead of scanning every project ever made.
        if (projects.size < arSeen) { arSeen = 0; arCache = emptyList() }
        if (projects.size == arSeen && arCache.all { it.status == ProjectStatus.ACTIVE }) return arCache
        val next = ArrayList<MProject>(arCache.size + projects.size - arSeen)
        for (p in arCache) if (p.status == ProjectStatus.ACTIVE) next.add(p)
        for (i in arSeen until projects.size) {
            val p = projects[i]
            if (p.status == ProjectStatus.ACTIVE && p.base.kind != ProjectKind.ARCHIVE) next.add(p)
        }
        arSeen = projects.size
        arCache = next
        return next
    }

    fun log(type: com.deanxworld.domain.model.SimEventType, refId: String?, message: String) {
        val e = SimEvent(worldTimeMs = worldTimeMs, type = type, refId = refId, message = message)
        events.add(e)
        if (type in FESTIVE) CulturePlanner.onEvent(this, e)
    }

    fun toSnapshot(finalWorldTimeMs: Long): WorldSnapshot = WorldSnapshot(
        world = baseWorld.copy(
            worldTimeMs = finalWorldTimeMs, rngState = rng.state, currentEra = currentEra,
            citizenIdHigh = maxOf(citizenIdHigh, citizens.maxOfOrNull { it.id } ?: 0L),
            festivalName = festivalName, festivalKind = festivalKind, festivalUntilWorldMs = festivalUntilWorldMs,
            unlockedMotifs = unlockedMotifs.toSet(), floraPalettes = floraPalettes.toSet(),
            mineralBoostUntilWorldMs = mineralBoostUntilWorldMs, lastExpeditionWorldMs = lastExpeditionWorldMs,
            mapVisualRevision = mapVisualRevision, systemMods = systemMods, lastFreeWillWorldMs = lastFreeWillWorldMs,
        ),
        roles = roles.toList(),
        citizens = citizens.map { it.toModel() },
        techStates = tech.filterKeys { TechCatalog.byId.containsKey(it) }.map { (id, t) -> TechState(id, t.status, t.unlockedAt) },
        projects = projects.map { it.toModel() },
        assignments = projects.flatMap { p -> p.assignees.map { (cid, at) -> Assignment(cid, p.id, at) } }
            .sortedWith(compareBy({ it.projectId }, { it.citizenId })),
        needs = needsInOrder(),
        focusTechIds = focusTechIds,
        civic = com.deanxworld.domain.model.CivicState(government, works.values.toList(), policies.toList(), lessons.values.toList()),
        frontier = com.deanxworld.domain.model.FrontierState(
            // Open nodes plus every row touched this advance, so the repository can persist them.
            open = frontierOpen.values.toList(),
            changed = frontierTouched.values.toList(),
            recent = frontierRecent.sortedByDescending { it.unlockedAtWorldMs ?: 0 }.take(RECENT_FRONTIER),
            depths = HashMap(frontierDepths), pairCounts = HashMap(frontierPairCounts), effectPoints = HashMap(effectPointsMap),
        ),
        expeditions = expeditions.takeLast(com.deanxworld.domain.model.Expedition.KEEP),
        creations = com.deanxworld.domain.model.CreationState(creations.toList(), terrainMods.toList(), cultureEntities.toList()),
    )

    companion object {
        const val RECENT_FRONTIER = 5
        private val FESTIVE = java.util.EnumSet.of(
            com.deanxworld.domain.model.SimEventType.GOVERNMENT_FORMED, com.deanxworld.domain.model.SimEventType.GOVERNMENT_REFORMED,
            com.deanxworld.domain.model.SimEventType.LEADER_CHOSEN, com.deanxworld.domain.model.SimEventType.TECH_UNLOCKED,
            com.deanxworld.domain.model.SimEventType.ERA_ADVANCED, com.deanxworld.domain.model.SimEventType.CIVIC_ESTABLISHED,
            com.deanxworld.domain.model.SimEventType.EXPEDITION_RETURNED,
        )
    }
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
