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
 * Phase 7 (DESIGN.md §12.A–C): roads between the towns, the harbor and the airport. Like the civic
 * works and facilities, each is level-triggered at a review once its technology is known and the
 * place it serves exists; nothing is spawned on migration. They are AUTONOMOUS CONSTRUCTION projects
 * with the civic prefix, so they never take a research slot. Vehicles are the island's business:
 * the engine only records which networks stand.
 */
internal class TransportPlanner(private val config: EngineConfig) {

    fun review(s: SimState) {
        val active = s.works.values.count { it.key.isTransport && it.status == CivicStatus.BUILDING }
        if (active >= MAX_ACTIVE) return
        ORDER.firstOrNull { it !in s.works && ready(s, it) }?.let { queue(s, it) }
    }

    fun ready(s: SimState, key: CivicKey): Boolean = when (key) {
        CivicKey.CART_TRACKS -> s.unlocked("CARTWRIGHTS") && towns(s) >= 2
        CivicKey.STONE_ROADS -> s.unlocked("STONE_ROADS") && s.established(CivicKey.CART_TRACKS)
        CivicKey.HIGHWAYS -> s.unlocked("MOTOR_VEHICLES") && roads(s)
        CivicKey.TRAMWAY -> s.unlocked("ELECTRIC_TRAMS") && s.unlocked("ELECTRIC_GRID") && roads(s)
        CivicKey.WOODEN_DOCK -> s.unlocked("BOATBUILDING") && s.established(CivicKey.PORT_TOWN)
        CivicKey.SEAPORT -> s.unlocked("MARITIME_ENGINEERING") && s.established(CivicKey.WOODEN_DOCK)
        CivicKey.AIRPORT -> s.unlocked("AVIATION") && s.population >= AIRPORT_POPULATION && towns(s) >= 1
        else -> false
    }

    private fun queue(s: SimState, key: CivicKey) {
        val (title, role) = when (key) {
            CivicKey.CART_TRACKS -> "Lay cart tracks between the towns" to RoleCatalog.BUILDER
            CivicKey.STONE_ROADS -> "Pave the town tracks into stone roads" to prefer(s, SynthesisCatalog.ARCHITECT, RoleCatalog.BUILDER)
            CivicKey.HIGHWAYS -> "Pave asphalt highways between the towns" to RoleCatalog.BUILDER
            CivicKey.TRAMWAY -> "Build the electric tram line" to prefer(s, SynthesisCatalog.ELECTRICAL_ENGINEER, RoleCatalog.BUILDER)
            CivicKey.WOODEN_DOCK -> "Build a wooden dock at Port Town" to RoleCatalog.BUILDER
            CivicKey.SEAPORT -> "Rebuild the dock as a concrete pier and seaport" to prefer(s, SynthesisCatalog.ARCHITECT, RoleCatalog.BUILDER)
            CivicKey.AIRPORT -> "Builders and Engineers build the Airport" to RoleCatalog.BUILDER
            else -> return
        }
        val factor = if (key == CivicKey.AIRPORT || key == CivicKey.SEAPORT) 2L else 1L
        val cost = (s.currentEra + 1L) * DecreePlanner.CONSTRUCTION_COST * CivicPlanner.COST_FACTOR * factor *
            (if (s.hasPolicy(CivicPlanner.PUBLIC_WORKS)) 85 else 100) / 100
        val p = MProject(
            Project(
                id = s.nextProjectId++, title = "${CivicPlanner.CIVIC_PREFIX}$title", kind = ProjectKind.CONSTRUCTION,
                origin = ProjectOrigin.AUTONOMOUS, techId = null, requiredRoleId = role,
                status = ProjectStatus.ACTIVE, priority = CivicPlanner.CIVIC_PRIORITY, workRequired = cost, workDone = 0,
                maxAssignees = config.maxAssigneesPerProject, createdAtWorldMs = s.worldTimeMs,
            ),
        )
        s.projects.add(p)
        s.works[key] = CivicWork(key, key.label, CivicStatus.BUILDING, p.id, s.worldTimeMs)
        s.log(SimEventType.CIVIC_PROPOSED, key.name, "The people propose: $title")
    }

    private fun prefer(s: SimState, specialist: String, fallback: String) = if (s.roleHasCitizens(specialist)) specialist else fallback

    companion object {
        const val MAX_ACTIVE = 2
        const val AIRPORT_POPULATION = 150
        /** Proposal order when several are ready at one review (each still needs its own technology). */
        val ORDER = listOf(
            CivicKey.CART_TRACKS, CivicKey.WOODEN_DOCK, CivicKey.STONE_ROADS, CivicKey.TRAMWAY,
            CivicKey.HIGHWAYS, CivicKey.SEAPORT, CivicKey.AIRPORT,
        )
        /** The six civic towns and quarters a road network links. */
        val TOWNS = listOf(
            CivicKey.PORT_TOWN, CivicKey.TECH_DISTRICT, CivicKey.RESIDENTIAL_PARKS, CivicKey.CAPITOL,
            CivicKey.GRAND_LIBRARY, CivicKey.HERITAGE_ZONE,
        )

        fun towns(w: WorldView) = TOWNS.count { w.established(it) }
        fun roads(w: WorldView) = w.established(CivicKey.CART_TRACKS) || w.established(CivicKey.STONE_ROADS)
    }
}
