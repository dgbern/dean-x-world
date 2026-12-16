package com.deanxworld.domain.engine

import com.deanxworld.domain.catalog.RoleCatalog
import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.model.CivicKey
import com.deanxworld.domain.model.CivicStatus
import com.deanxworld.domain.model.CivicWork
import com.deanxworld.domain.model.Project
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectOrigin
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.SimEventType

/**
 * Phase 6B (DESIGN.md §11.A–C): utilities, the Data Center, the island's own AI, the Cloud Archive,
 * the Teaching Hospital, and retraining into medicine. Like Phase 6A's civic works, everything is
 * level-triggered at review boundaries: nothing exists until the knowledge (and, for the AI, the
 * power) is there. Facilities are AUTONOMOUS CONSTRUCTION projects with the civic prefix, so they
 * never take a research slot.
 */
internal class UtilityPlanner(private val config: EngineConfig) {

    fun review(s: SimState) {
        strain(s)
        propose(s)
        retrain(s)
    }

    /** Grid short: say so once, and put power plants ahead of everything else the builders do. */
    private fun strain(s: SimState) {
        val g = Grid.status(s)
        // Phase 7: the alert follows the calm-weather grid, so a wet or windy month never raises or clears it.
        val was = s.strainAtLastReview ?: g.calmStrained.also { s.strainAtLastReview = it }
        s.strainAtLastReview = g.calmStrained
        if (g.calmStrained && !was) {
            val what = if (g.calmPowerShort) "power demand (${g.demandKw / 1_000} MW) outruns supply (${(g.supplyKw - g.weatherKw) / 1_000} MW in calm weather)"
            else "cooling and process water (${g.waterLoad} m³/day) outruns capacity (${g.waterCapacity} m³/day)"
            val pace = if (g.throttleBp < 10_000) "Research slows to ${g.throttleBp / 100}%" else "For now the weather keeps research at full speed"
            s.log(SimEventType.GRID_STRAINED, null, "The grid is strained: $what. $pace while Electrical and Systems Engineers expand capacity")
        }
        if (!g.strained && !g.calmStrained) return
        for (key in GENERATION + CivicKey.WATER_PLANT) {
            val w = s.works[key] ?: continue
            if (w.status != CivicStatus.BUILDING) continue
            val p = s.projects.firstOrNull { it.id == w.projectId } ?: continue
            if (p.priority < GRID_PRIORITY) p.priority = GRID_PRIORITY
        }
    }

    private fun propose(s: SimState) {
        val active = s.works.values.count { it.key.isFacility && it.status == CivicStatus.BUILDING }
        if (active >= MAX_ACTIVE) return
        val g = Grid.status(s)
        val order = if (g.powerShort) GENERATION + FACILITIES else if (g.waterShort) listOf(CivicKey.WATER_PLANT) + FACILITIES else FACILITIES
        order.firstOrNull { it !in s.works && ready(s, it, g) }?.let { queue(s, it, g) }
    }

    fun ready(s: SimState, key: CivicKey, g: GridStatus): Boolean = when (key) {
        CivicKey.WATER_PLANT -> s.unlocked("WATER_TREATMENT")
        CivicKey.HYDRO_DAM -> s.unlocked("HYDROELECTRIC_DAM")
        CivicKey.NUCLEAR_PLANT -> s.unlocked("NUCLEAR_POWER") &&
            (g.powerShort || CivicKey.DATA_CENTER in s.works || s.population >= 600)
        CivicKey.DATA_CENTER -> s.unlocked("DATA_CENTERS")
        CivicKey.TEACHING_HOSPITAL -> s.unlocked("TEACHING_HOSPITALS") && s.population >= 100
        // Adequately powered: the AI's own load must fit in today's headroom.
        CivicKey.ISLAND_AI -> s.established(CivicKey.DATA_CENTER) && s.unlocked("ARTIFICIAL_INTELLIGENCE") &&
            Grid.status(s, extraLoadKw = Grid.loadKw.getValue(CivicKey.ISLAND_AI)).powerShort.not()
        CivicKey.CLOUD_ARCHIVE -> s.established(CivicKey.DATA_CENTER) && s.unlocked("COMPUTER_NETWORKS") &&
            (s.established(CivicKey.GRAND_LIBRARY) || s.unlocked("ARCHIVES"))
        else -> false
    }

    private fun queue(s: SimState, key: CivicKey, g: GridStatus) {
        val (title, role) = when (key) {
            CivicKey.WATER_PLANT -> "Build the Water Treatment & Recycling Plant" to RoleCatalog.BUILDER
            CivicKey.HYDRO_DAM -> "Dam the river for hydroelectric power" to prefer(s, SynthesisCatalog.ELECTRICAL_ENGINEER, RoleCatalog.BUILDER)
            CivicKey.NUCLEAR_PLANT -> "Build the Nuclear Power Plant" to prefer(s, SynthesisCatalog.ELECTRICAL_ENGINEER, RoleCatalog.BUILDER)
            CivicKey.DATA_CENTER -> "Expand the Computing Hub into a Data Center" to prefer(s, SynthesisCatalog.SYSTEMS_ENGINEER, RoleCatalog.ORGANIZER)
            CivicKey.TEACHING_HOSPITAL -> "Build the Teaching Hospital" to prefer(s, SynthesisCatalog.PHYSICIAN, RoleCatalog.BUILDER)
            CivicKey.ISLAND_AI -> "Train the island's own AI" to prefer(s, SynthesisCatalog.AI_ARCHITECT, RoleCatalog.THINKER)
            CivicKey.CLOUD_ARCHIVE -> "Digitize the Grand Library into the Cloud Archive" to prefer(s, SynthesisCatalog.LINGUIST, RoleCatalog.STORYTELLER)
            else -> return
        }
        val factor = if (key == CivicKey.ISLAND_AI || key == CivicKey.NUCLEAR_PLANT) 2L else 1L
        val cost = (s.currentEra + 1L) * DecreePlanner.CONSTRUCTION_COST * CivicPlanner.COST_FACTOR * factor *
            (if (s.hasPolicy(CivicPlanner.PUBLIC_WORKS)) 85 else 100) / 100
        val priority = if (g.strained && (key in GENERATION || key == CivicKey.WATER_PLANT)) GRID_PRIORITY else CivicPlanner.CIVIC_PRIORITY
        val p = MProject(
            Project(
                id = s.nextProjectId++, title = "${CivicPlanner.CIVIC_PREFIX}$title", kind = ProjectKind.CONSTRUCTION,
                origin = ProjectOrigin.AUTONOMOUS, techId = null, requiredRoleId = role,
                status = ProjectStatus.ACTIVE, priority = priority, workRequired = cost, workDone = 0,
                maxAssignees = config.maxAssigneesPerProject, createdAtWorldMs = s.worldTimeMs,
            ),
        )
        s.projects.add(p)
        s.works[key] = CivicWork(key, key.label, CivicStatus.BUILDING, p.id, s.worldTimeMs)
        s.log(SimEventType.CIVIC_PROPOSED, key.name, "The people propose: $title")
    }

    private fun prefer(s: SimState, specialist: String, fallback: String) = if (s.roleHasCitizens(specialist)) specialist else fallback

    /**
     * Mature-world retraining: once medicine is known, a few Thinkers and Civic Planners each review
     * retrain as Physicians and Life Scientists, until a small share of the people practise medicine.
     * They restart lower but catch up on what they knew (Phase 6A's bounded catch-up).
     */
    private fun retrain(s: SimState) {
        if (!s.unlocked("ANATOMY")) return
        val pop = s.population
        val targets = buildList {
            add(SynthesisCatalog.PHYSICIAN to maxOf(3, pop * 3 / 100))
            if (s.unlocked("MICROBIOLOGY")) add(SynthesisCatalog.LIFE_SCIENTIST to maxOf(3, pop * 2 / 100))
        }
        val leader = s.government?.leaderId
        for ((role, target) in targets) {
            var gap = target - s.roleCount(role)
            if (gap <= 0) continue
            for (pool in POOLS) {
                if (gap <= 0) break
                // Balanced: never thin a pool below most of itself; at most RETRAIN_PER_REVIEW at a time.
                val room = s.roleCount(pool) - MIN_POOL
                if (room <= 0) continue
                val picks = s.citizens.filter { it.roleId == pool && it.id != leader && it.research.isEmpty() }
                    .sortedWith(compareByDescending<MCitizen> { it.level }.thenBy { it.id })
                    .take(minOf(gap, RETRAIN_PER_REVIEW, room))
                if (picks.isEmpty()) continue
                if (s.roles.none { it.id == role }) s.roles.add(SynthesisCatalog.role(role, s.worldTimeMs))
                for (c in picks) {
                    val was = c.level
                    s.changeRole(c, role)
                    c.level = maxOf(1, was * 60 / 100)
                    c.xp = 0
                    c.catchUpLevel = maxOf(c.catchUpLevel, was * 85 / 100)
                }
                gap -= picks.size
                s.log(
                    SimEventType.CITIZEN_RETRAINED, role,
                    "${picks.size} ${SynthesisCatalog.name(pool)}${if (picks.size == 1) "" else "s"} retrain as ${SynthesisCatalog.name(role)}${if (picks.size == 1) "" else "s"}, " +
                        "catching up with the Library's help",
                )
            }
        }
    }

    companion object {
        const val MAX_ACTIVE = 2
        /** Above civic works, below decrees: the grid comes first when it is short. */
        const val GRID_PRIORITY = 60
        const val RETRAIN_PER_REVIEW = 2
        const val MIN_POOL = 8
        val GENERATION = listOf(CivicKey.HYDRO_DAM, CivicKey.NUCLEAR_PLANT)
        val FACILITIES = listOf(
            CivicKey.WATER_PLANT, CivicKey.HYDRO_DAM, CivicKey.TEACHING_HOSPITAL, CivicKey.DATA_CENTER,
            CivicKey.NUCLEAR_PLANT, CivicKey.CLOUD_ARCHIVE, CivicKey.ISLAND_AI,
        )
        private val POOLS = listOf(RoleCatalog.THINKER, SynthesisCatalog.CIVIC_PLANNER)
    }
}
