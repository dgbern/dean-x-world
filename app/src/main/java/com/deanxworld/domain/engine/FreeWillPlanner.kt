package com.deanxworld.domain.engine

import com.deanxworld.domain.catalog.FrontierCatalog
import com.deanxworld.domain.catalog.RoleCatalog
import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.creation.CreationProposal
import com.deanxworld.domain.creation.LocalImagination
import com.deanxworld.domain.creation.ProposalKind
import com.deanxworld.domain.creation.Rule
import com.deanxworld.domain.creation.RuleType
import com.deanxworld.domain.creation.WorldSafetyValidator
import com.deanxworld.domain.model.CreationKind
import com.deanxworld.domain.model.CreationStatus
import com.deanxworld.domain.model.CultureEntityType
import com.deanxworld.domain.model.CustomCreation
import com.deanxworld.domain.model.CustomCultureEntity
import com.deanxworld.domain.model.FrontierStatus
import com.deanxworld.domain.model.Project
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectOrigin
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TerrainMod

/**
 * Phase 8A (DESIGN.md §13.D): the people's free will. At each review it
 *  1. settles finished free-will projects: a build can fall short (trial and error, never better
 *     than the novel 93%), in which case the builders learn and try again; a success is committed,
 *     its rules applied once, and the map's visual revision bumped so the island re-bakes;
 *  2. keeps culture alive: professions pass to apprentices, traditions are held once a year;
 *  3. now and then turns an aspiration into a project (1..[MAX_ACTIVE] at a time), after the
 *     [WorldSafetyValidator] has passed it.
 * Hash-based choices only (seed, day, salt): split advances stay identical, and a world with no
 * free will has exactly the research it had.
 */
internal class FreeWillPlanner(private val config: EngineConfig) {

    fun review(s: SimState) {
        settle(s)
        culture(s)
        propose(s)
    }

    // ---- 1. settle ----

    private fun settle(s: SimState) {
        if (s.creations.none { it.status == CreationStatus.BUILDING } &&
            s.terrainMods.none { it.status == CreationStatus.BUILDING && it.creationId == null } &&
            s.cultureEntities.none { it.status == CreationStatus.BUILDING }
        ) return
        val byId = s.projects.associateBy { it.id }
        fun done(pid: Long?) = pid?.let { byId[it] }?.status == ProjectStatus.COMPLETED

        for ((i, c) in s.creations.withIndex()) {
            if (c.status != CreationStatus.BUILDING || !done(c.projectId)) continue
            if (!succeeds(s, c.id, c.attempt)) {
                val cause = SETBACKS[roll(s, c.id.toInt(), 40 + c.attempt) % SETBACKS.size]
                val p = project(s, "${PREFIX}${c.title} (attempt ${c.attempt + 1})", ProjectKind.CONSTRUCTION, roleFor(s, c.rules), cost(s, c.blueprint.footprintW * c.blueprint.footprintH) * 6 / 10)
                s.creations[i] = c.copy(attempt = c.attempt + 1, projectId = p.id)
                s.terrainMods.replaceAll { if (it.creationId == c.id) it.copy(projectId = p.id) else it }
                s.log(SimEventType.CREATION_SETBACK, "C:${c.id}", "The first try at ${c.title} falls short ($cause); the builders note the lesson and begin again")
                continue
            }
            val built = c.copy(status = CreationStatus.STANDING, completedAtWorldMs = s.worldTimeMs)
            s.creations[i] = built
            commit(s, built.rules, built.title, built.designers, built.id, built.originSource, built.inspirationSummary)
            for ((j, t) in s.terrainMods.withIndex()) if (t.creationId == c.id && t.status == CreationStatus.BUILDING) {
                s.terrainMods[j] = t.copy(status = CreationStatus.STANDING, completedAtWorldMs = s.worldTimeMs)
            }
            val what = when (c.kind) {
                CreationKind.RENEWAL -> if (c.version > 1) "is renewed again (version ${c.version})" else "rises where an ordinary house stood: taller, greener"
                CreationKind.SIGNATURE -> "opens as the signature work of a Frontier discovery"
                CreationKind.STRUCTURE -> "opens"
            }
            s.log(SimEventType.CREATION_COMPLETED, "C:${c.id}", "${c.title} $what, conceived by ${c.designers}")
            if (c.rules.any { it.type == RuleType.GATHERING_HUB }) CulturePlanner.consider(s, CulturePlanner.KIND_CREATION, 4, "Opening of ${c.title}")
        }

        for ((i, t) in s.terrainMods.withIndex()) {
            if (t.status != CreationStatus.BUILDING || t.creationId != null || !done(t.projectId)) continue
            if (!succeeds(s, 100_000 + t.id, t.attempt)) {
                val p = project(s, "$PREFIX${t.name} (season ${t.attempt + 1})", ProjectKind.CONSTRUCTION, RoleCatalog.BUILDER, cost(s, 4) * 6 / 10)
                s.terrainMods[i] = t.copy(projectId = p.id, attempt = t.attempt + 1)
                s.log(SimEventType.CREATION_SETBACK, "T:${t.id}", "Storms undo part of the ${t.name}; the crews wait for calmer water and continue")
                continue
            }
            val built = t.copy(status = CreationStatus.STANDING, completedAtWorldMs = s.worldTimeMs)
            s.terrainMods[i] = built
            commit(s, t.rules, t.name, t.designers, null, t.originSource, t.inspirationSummary)
            s.log(SimEventType.TERRAIN_SHAPED, "T:${t.id}", "${t.name} is finished: ${t.kind.label.lowercase()} of about ${t.tiles} tiles, shaped by ${t.designers}")
        }

        for ((i, e) in s.cultureEntities.withIndex()) {
            if (e.status != CreationStatus.BUILDING || !done(e.projectId)) continue
            val founded = e.copy(status = CreationStatus.STANDING, foundedAtWorldMs = s.worldTimeMs).let { holder(s, it) }
            s.cultureEntities[i] = founded
            s.systemMods = s.systemMods.plus(founded.rules)
            s.log(SimEventType.CULTURE_FOUNDED, "U:${e.id}", "${founded.type.label} founded: ${founded.name}, by ${founded.founder}" +
                (founded.holderName?.let { " (first holder: $it)" } ?: ""))
        }
    }

    /** Rules take effect once, on commit: aggregates, traditions, professions; the island re-bakes. */
    private fun commit(
        s: SimState, rules: List<Rule>, title: String, designers: String, creationId: Long?,
        origin: com.deanxworld.domain.model.OriginSource, spark: String?,
    ) {
        s.systemMods = s.systemMods.plus(rules)
        s.mapVisualRevision++
        for (r in rules) {
            if (s.cultureEntities.size >= LocalImagination.MAX_CULTURE) break
            val type = when (r.type) {
                RuleType.CULTURAL_TRADITION -> CultureEntityType.TRADITION
                RuleType.EMERGENT_PROFESSION -> CultureEntityType.PROFESSION
                else -> continue
            }
            val name = r.name ?: title
            if (s.cultureEntities.any { it.name == name && it.type == type }) continue
            val e = holder(s, CustomCultureEntity(
                id = s.nextCultureId++, type = type, name = name,
                description = if (type == CultureEntityType.TRADITION) "Held once a year at $title" else "A specialty title first held at $title, passed down through mentorship",
                rules = listOf(r), founder = designers, roleId = r.roleId, foundedAtWorldMs = s.worldTimeMs, creationId = creationId,
                originSource = origin, inspirationSummary = spark,
            ))
            s.cultureEntities += e
            s.log(SimEventType.CULTURE_FOUNDED, "U:${e.id}", "${type.label} born at $title: $name" + (e.holderName?.let { ", first held by $it" } ?: ""))
        }
    }

    // ---- 2. culture ----

    private fun culture(s: SimState) {
        val day = TimeScale.worldDay(s.worldTimeMs)
        for ((i, e) in s.cultureEntities.withIndex()) {
            if (e.status != CreationStatus.STANDING) continue
            when (e.type) {
                CultureEntityType.PROFESSION -> {
                    val h = e.holderId
                    if (h != null && s.citizenOrNull(h) != null) continue
                    val next = holder(s, e.copy(holderId = null, holderName = null), apprenticeOf = h)
                    s.cultureEntities[i] = next
                    if (h != null && next.holderName != null && next.holderName != e.holderName) {
                        s.log(SimEventType.PROFESSION_PASSED, "U:${e.id}", "${e.holderName} passes the title of ${e.name} to ${next.holderName}")
                    }
                }
                CultureEntityType.TRADITION -> {
                    // Once a year, in the month the tradition chose (a fixed hash of its id).
                    val month = (BlueprintMix.of(e.id) % 12).toInt()
                    val thisYear = day / 365
                    if (((day % 365) / 30).toInt() != month || e.lastHeldWorldMs / TimeScale.DAY_MS / 365 >= thisYear && e.lastHeldWorldMs > 0) continue
                    s.cultureEntities[i] = e.copy(lastHeldWorldMs = s.worldTimeMs)
                    CulturePlanner.consider(s, CulturePlanner.KIND_TRADITION, 2, e.name)
                }
                else -> {}
            }
        }
    }

    /** A profession's holder: the old holder's apprentice if there is one, else the best of its discipline. */
    private fun holder(s: SimState, e: CustomCultureEntity, apprenticeOf: Long? = null): CustomCultureEntity {
        if (e.type != CultureEntityType.PROFESSION) return e
        val role = e.roleId
        val heir = apprenticeOf?.let { old -> s.citizens.filter { it.base.mentorId == old }.maxWithOrNull(compareBy<MCitizen> { it.level }.thenByDescending { it.id }) }
            ?: s.citizens.filter { role == null || it.roleId == role }.maxWithOrNull(compareBy<MCitizen> { it.level }.thenByDescending { it.id })
        return if (heir == null) e else e.copy(holderId = heir.id, holderName = "${heir.base.name} ${heir.base.surname}".trim())
    }

    // ---- 3. propose ----

    fun active(s: SimState) = s.creations.count { it.status == CreationStatus.BUILDING } +
        s.terrainMods.count { it.status == CreationStatus.BUILDING && it.creationId == null } +
        s.cultureEntities.count { it.status == CreationStatus.BUILDING }

    /**
     * Phase 8B: adopts an idea that came from outside the simulation (the AI imagination mind).
     * It passes the same gate and becomes the same kind of project as any local idea; designers are
     * the named citizens it credits when they exist, else chosen as for local ideas. No cooldown is
     * set off by it beyond the usual stamp, and nothing here calls out.
     */
    fun adopt(s: SimState, p0: CreationProposal): String? {
        if (!s.unlocked("GATHERINGS") || s.population < MIN_POPULATION) return "the people are not yet gathering"
        if (active(s) >= MAX_ACTIVE) return "two projects of free will are already under way"
        val day = TimeScale.worldDay(s.worldTimeMs)
        val known = p0.designerIds.filter { s.citizenOrNull(it) != null }
        val designers = known.ifEmpty {
            val pool = inputs(s, day).designers
            if (pool.isEmpty()) emptyList() else listOf(pool[roll(s, day.toInt(), 91) % pool.size].id)
        }
        val v = WorldSafetyValidator.validate(p0.copy(designerIds = designers), context(s), s.seed xor day xor 0x8B)
        val ok = v.proposal ?: return v.reason ?: "rejected"
        enqueue(s, ok)
        return null
    }

    private fun propose(s: SimState) {
        if (!s.unlocked("GATHERINGS") || s.population < MIN_POPULATION) return
        if (active(s) >= MAX_ACTIVE) return
        if (s.lastFreeWillWorldMs > 0 && s.worldTimeMs - s.lastFreeWillWorldMs < COOLDOWN_DAYS * TimeScale.DAY_MS) return
        val day = TimeScale.worldDay(s.worldTimeMs)
        if (roll(s, day.toInt(), 1) % 3 == 0) return
        val p = LocalImagination.propose(inputs(s, day)) ?: return
        val v = WorldSafetyValidator.validate(p, context(s), s.seed xor day)
        // A rejected idea is simply dropped: the people think again at a later review.
        val ok = v.proposal ?: return
        enqueue(s, ok)
    }

    fun context(s: SimState) = WorldSafetyValidator.Context(
        canopyPermille = s.canopyPermille,
        existingTitles = titles(s),
    )

    private fun titles(s: SimState) = buildSet {
        s.creations.forEach { add(it.title) }; s.terrainMods.forEach { add(it.name) }; s.cultureEntities.forEach { add(it.name) }
    }

    fun inputs(s: SimState, day: Long): LocalImagination.Inputs {
        val honored = s.creations.mapNotNullTo(HashSet()) { it.linkedDiscoveryId }
        val discovery = s.frontierRecent.firstOrNull { r ->
            r.status == FrontierStatus.UNLOCKED && r.id !in honored &&
                (r.unlockedAtWorldMs ?: 0) >= s.worldTimeMs - DISCOVERY_WINDOW_DAYS * TimeScale.DAY_MS
        }?.let { r -> FrontierCatalog.node(r.id)?.let { n -> LocalImagination.Discovery(n.id, n.name, n.effect, "${n.disciplineA.label} × ${n.disciplineB.label}") } }
        val designers = s.citizens.asSequence().filter { it.roleId in DESIGNER_ROLES }
            .sortedWith(compareByDescending<MCitizen> { it.level }.thenBy { it.id }).take(24)
            .map {
                LocalImagination.Designer(
                    it.id, "${it.base.name} ${it.base.surname}".trim(), it.roleId, it.level, it.base.mentorName,
                    it.base.scaleStyle == com.deanxworld.domain.model.ScaleStyle.MONUMENTAL,
                    it.base.methodStyle == com.deanxworld.domain.model.MethodStyle.THEORETICAL,
                )
            }.toList()
        val physical = s.creations.count { it.kind != CreationKind.RENEWAL }
        val renewals = s.creations.count { it.kind == CreationKind.RENEWAL }
        val tight = physical >= MAX_CREATIONS || (physical >= RENEW_AFTER && roll(s, day.toInt(), 3) % 4 == 0)
        val lot = if (renewals < MAX_LOTS) renewals else roll(s, day.toInt(), 4) % MAX_LOTS
        val mono = s.citizens.count { it.base.scaleStyle == com.deanxworld.domain.model.ScaleStyle.MONUMENTAL } * 2 > s.citizens.size
        return LocalImagination.Inputs(
            seed = s.seed, day = day, era = s.currentEra, designers = designers, discovery = discovery,
            canopyPermille = s.canopyPermille, standing = physical, terrain = s.terrainMods.size, culture = s.cultureEntities.size,
            existingTitles = titles(s),
            hasHarbor = s.established(com.deanxworld.domain.model.CivicKey.WOODEN_DOCK) || s.established(com.deanxworld.domain.model.CivicKey.SEAPORT),
            hasAir = s.established(com.deanxworld.domain.model.CivicKey.AIRPORT), electric = s.unlocked("ELECTRICITY"),
            monumental = mono, renew = tight, renewLot = lot,
        )
    }

    /** Turns a validated proposal into a real project the people staff, with its staged rows. */
    fun enqueue(s: SimState, p: CreationProposal) {
        val names = p.designerIds.mapNotNull { s.citizenOrNull(it) }.map { "${it.base.name} ${it.base.surname}".trim() }
            .ifEmpty { listOf("the people") }.joinToString(" and ")
        val lineage = p.designerIds.firstOrNull()?.let { s.citizenOrNull(it) }?.base?.mentorName?.let { "Apprenticed under $it" }
        val origin = p.origin
        val tag = if (origin == com.deanxworld.domain.model.OriginSource.AI_MIND) AI_TAG else ""
        when (p.kind) {
            ProposalKind.CREATION -> {
                val bp = p.blueprint ?: return
                val proj = project(s, "$PREFIX${p.title}", ProjectKind.CONSTRUCTION, roleFor(s, p.rules), cost(s, bp.footprintW * bp.footprintH))
                val existing = if (p.creationKind == CreationKind.RENEWAL) s.creations.indexOfFirst { it.kind == CreationKind.RENEWAL && it.siteKey == p.siteKey } else -1
                val id: Long
                if (existing >= 0) {
                    // Urban renewal updates the same row in place: a new version of the same lot.
                    val old = s.creations[existing]
                    id = old.id
                    s.creations[existing] = old.copy(
                        title = p.title, summary = p.summary, blueprint = bp, rules = p.rules, status = CreationStatus.BUILDING,
                        projectId = proj.id, designers = names, lineage = lineage, inspiration = p.inspiration,
                        proposedAtWorldMs = s.worldTimeMs, completedAtWorldMs = null, attempt = 1, version = old.version + 1,
                        originSource = origin, inspirationSummary = p.inspirationSummary, cachedNoteMarkdown = null,
                    )
                } else {
                    id = s.nextCreationId++
                    s.creations += CustomCreation(
                        id = id, kind = p.creationKind, title = p.title, summary = p.summary, blueprint = bp, rules = p.rules,
                        status = CreationStatus.BUILDING, projectId = proj.id, designers = names, lineage = lineage,
                        inspiration = p.inspiration, linkedDiscoveryId = p.linkedDiscoveryId, proposedAtWorldMs = s.worldTimeMs,
                        siteKey = p.siteKey, originSource = origin, inspirationSummary = p.inspirationSummary,
                    )
                }
                p.rules.firstOrNull { it.type == RuleType.TERRAIN_SHAPING && it.terrain != null }?.let { r ->
                    if (s.terrainMods.size < LocalImagination.MAX_TERRAIN && s.terrainMods.none { it.creationId == id }) {
                        s.terrainMods += TerrainMod(
                            id = s.nextTerrainId++, kind = r.terrain!!, name = "${p.title} grounds", status = CreationStatus.BUILDING,
                            projectId = proj.id, tiles = r.amount, rules = emptyList(), siteKey = p.siteKey, creationId = id, designers = names,
                            proposedAtWorldMs = s.worldTimeMs, originSource = origin, inspirationSummary = p.inspirationSummary,
                        )
                    }
                }
                s.log(SimEventType.CREATION_PROPOSED, "C:$id", "$names propose ${p.title}$tag: ${p.summary.substringAfter(": ").removeSuffix(".")}")
            }
            ProposalKind.TERRAFORM -> {
                val kind = p.terrain ?: return
                val proj = project(s, "$PREFIX${p.title}", ProjectKind.CONSTRUCTION, RoleCatalog.BUILDER, cost(s, 2 + p.terrainTiles / 6))
                val id = s.nextTerrainId++
                s.terrainMods += TerrainMod(
                    id = id, kind = kind, name = p.title, status = CreationStatus.BUILDING, projectId = proj.id, tiles = p.terrainTiles,
                    rules = p.rules.filter { it.type != RuleType.TERRAIN_SHAPING }, siteKey = p.siteKey, designers = names,
                    proposedAtWorldMs = s.worldTimeMs, originSource = origin, inspirationSummary = p.inspirationSummary,
                )
                s.log(SimEventType.CREATION_PROPOSED, "T:$id", "$names propose ${p.title}$tag: ${kind.label.lowercase()}, staged before it is committed")
            }
            ProposalKind.CULTURE -> {
                val type = p.cultureType ?: CultureEntityType.TRADITION
                val role = p.rules.firstOrNull { it.roleId != null }?.roleId ?: p.designerIds.firstOrNull()?.let { s.citizenOrNull(it)?.roleId }
                val proj = project(s, "$PREFIX${p.title}", ProjectKind.CREATIVE, RoleCatalog.STORYTELLER, (s.currentEra + 1L) * DecreePlanner.CREATIVE_COST)
                val id = s.nextCultureId++
                s.cultureEntities += CustomCultureEntity(
                    id = id, type = type, name = p.title, description = p.summary.substringAfter(": "), rules = p.rules,
                    status = CreationStatus.BUILDING, projectId = proj.id, founder = names, roleId = role,
                    foundedAtWorldMs = 0, originSource = origin, inspirationSummary = p.inspirationSummary,
                )
                s.log(SimEventType.CREATION_PROPOSED, "U:$id", "$names propose a ${type.label.lowercase()}$tag: ${p.title}")
            }
        }
        s.lastFreeWillWorldMs = s.worldTimeMs
    }

    private fun project(s: SimState, title: String, kind: ProjectKind, role: String, cost: Long): MProject {
        val p = MProject(
            Project(
                id = s.nextProjectId++, title = title, kind = kind, origin = ProjectOrigin.AUTONOMOUS, techId = null,
                requiredRoleId = if (s.roleHasCitizens(role)) role else RoleCatalog.BUILDER, status = ProjectStatus.ACTIVE,
                priority = PRIORITY, workRequired = cost, workDone = 0, maxAssignees = config.maxAssigneesPerProject,
                createdAtWorldMs = s.worldTimeMs,
            ),
        )
        s.projects.add(p)
        return p
    }

    private fun cost(s: SimState, tiles: Int) = (s.currentEra + 1L) * DecreePlanner.CONSTRUCTION_COST * (1 + tiles.coerceIn(1, 9)) / 4

    private fun roleFor(s: SimState, rules: List<Rule>): String =
        if (rules.any { it.type == RuleType.BOUNDED_SYSTEM_MOD } && s.roleHasCitizens(SynthesisCatalog.ENGINEER)) SynthesisCatalog.ENGINEER
        else if (s.roleHasCitizens(SynthesisCatalog.ARCHITECT)) SynthesisCatalog.ARCHITECT else RoleCatalog.BUILDER

    /** Trial and error: the odds grow with each attempt and with architects, but never pass the novel 93%. */
    private fun succeeds(s: SimState, id: Long, attempt: Int): Boolean {
        val chance = (BASE_BP + (attempt - 1).coerceIn(0, 5) * 250 + (if (s.roleHasCitizens(SynthesisCatalog.ARCHITECT)) 300 else 0))
            .coerceAtMost(CivicPlanner.NOVEL_MAX_BP)
        return roll(s, (id * 31 + attempt).toInt(), 41) < chance
    }

    private fun roll(s: SimState, a: Int, salt: Int): Int {
        var z = s.seed xor (a.toLong() * -0x61c8864680b583ebL) xor (salt.toLong() * 0x5DEECE66DL) xor 0x8A_F00DL
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        z = z xor (z ushr 31)
        return ((z ushr 33) % 10_000).toInt()
    }

    private object BlueprintMix { fun of(id: Long) = (com.deanxworld.domain.creation.BlueprintSanitizer.mix(id) ushr 1) }

    companion object {
        /** Phase 8B: ends the Chronicle line of an idea from the AI imagination (the UI shows a badge). */
        const val AI_TAG = " (a new idea from the island's imagination)"
        const val PREFIX = "Free will: "
        const val PRIORITY = 30
        const val MAX_ACTIVE = 2
        const val COOLDOWN_DAYS = 120L
        const val MIN_POPULATION = 20
        const val MAX_CREATIONS = 120
        const val RENEW_AFTER = 12
        const val MAX_LOTS = 24
        const val BASE_BP = 8_200
        const val DISCOVERY_WINDOW_DAYS = 1_825L
        val DESIGNER_ROLES = setOf(
            RoleCatalog.BUILDER, RoleCatalog.MAKER, RoleCatalog.THINKER, RoleCatalog.OBSERVER, RoleCatalog.STORYTELLER, RoleCatalog.ORGANIZER,
            SynthesisCatalog.ARCHITECT, SynthesisCatalog.CIVIC_PLANNER, SynthesisCatalog.ENGINEER, SynthesisCatalog.ELECTRICAL_ENGINEER,
            SynthesisCatalog.MECHANICAL_ENGINEER, SynthesisCatalog.MATERIALS_SCIENTIST, SynthesisCatalog.PHYSICIAN, SynthesisCatalog.LIFE_SCIENTIST,
            SynthesisCatalog.CHEMIST, SynthesisCatalog.PHYSICIST, SynthesisCatalog.EDUCATOR, SynthesisCatalog.AEROSPACE_ENGINEER,
            SynthesisCatalog.MATHEMATICIAN, SynthesisCatalog.LINGUIST, SynthesisCatalog.NATURAL_PHILOSOPHER, SynthesisCatalog.SYSTEMS_ENGINEER,
        )
        val SETBACKS = listOf(
            "the foundations settled unevenly", "the first roof leaked in the rains", "a beam was cut a hand too short",
            "the garden soil was too salty", "the arch cracked as it cured", "the pumps were sized too small",
        )
    }
}
