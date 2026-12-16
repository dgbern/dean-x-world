package com.deanxworld.ui.world

import com.deanxworld.domain.catalog.RoleCatalog
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.WorldSnapshot
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The fixed districts of the top-down map, in world units (origin = Prophet's Sanctuary). */
enum class Zone(val label: String, val x: Float, val y: Float, val radius: Float) {
    SANCTUARY("Prophet's Sanctuary", 0f, 0f, 110f),
    RESEARCH_HUB("Research Hub", -330f, -230f, 170f),
    MAKER_YARDS("Maker Yards", 330f, -230f, 170f),
    PROTOTYPE_AREA("Prototype Test Area", 330f, 260f, 150f),
    ARCHIVE("Knowledge Archive", -330f, 260f, 150f),
}

/** A decreed construction project gets its own site on the outer ring. */
data class Site(val projectId: Long, val title: String, val x: Float, val y: Float, val progress: Float)

/** Where one citizen moves: an orbit around a team's gathering point. All plain numbers for fast drawing. */
data class Walker(
    val citizenId: Long,
    val roleId: String,
    val cx: Float,
    val cy: Float,
    val orbit: Float,
    val phase: Float,
    /** Radians per second; sign gives direction. */
    val speed: Float,
)

data class WorldLayout(val walkers: List<Walker>, val sites: List<Site>, val teamCount: Map<Zone, Int>) {
    companion object {
        const val SITE_RING = 560f

        /** Pure function of the snapshot, so it is unit-tested and only rebuilt when the world changes. */
        fun of(s: WorldSnapshot): WorldLayout {
            val projects = s.projects.filter { it.status == ProjectStatus.ACTIVE }.associateBy { it.id }
            // Phase 8A: the people's own free-will builds stand on the island map, not as decree sites.
            val construction = projects.values.filter { it.kind == ProjectKind.CONSTRUCTION && !it.title.startsWith(com.deanxworld.domain.engine.FreeWillPlanner.PREFIX) }.sortedBy { it.id }
            val sites = construction.mapIndexed { i, p ->
                val a = (-PI / 2 + i * (2 * PI / maxOf(6, construction.size))).toFloat()
                Site(
                    p.id, p.title.removePrefix("Build: "), SITE_RING * cos(a), SITE_RING * sin(a),
                    if (p.workRequired > 0) (p.workDone.toFloat() / p.workRequired).coerceIn(0f, 1f) else 0f,
                )
            }
            val siteById = sites.associateBy { it.projectId }

            // Each project's team gathers at its own point inside its zone.
            val byZone = HashMap<Zone, MutableList<Long>>()
            for (p in projects.values.sortedBy { it.id }) {
                if (p.kind == ProjectKind.CONSTRUCTION) continue
                byZone.getOrPut(zoneFor(p.kind, p.requiredRoleId)) { ArrayList() }.add(p.id)
            }
            val gather = HashMap<Long, Pair<Float, Float>>()
            for ((zone, ids) in byZone) {
                ids.forEachIndexed { i, id ->
                    if (ids.size == 1 || zone == Zone.ARCHIVE) {
                        gather[id] = zone.x to zone.y
                    } else {
                        val a = (2 * PI * i / ids.size).toFloat()
                        gather[id] = (zone.x + zone.radius * 0.45f * cos(a)) to (zone.y + zone.radius * 0.45f * sin(a))
                    }
                }
            }

            val projectOf = HashMap<Long, Long>()
            for (a in s.assignments) {
                val p = projects[a.projectId] ?: continue
                // Research beats archive when a citizen is on both.
                if (p.kind != ProjectKind.ARCHIVE || a.citizenId !in projectOf) projectOf[a.citizenId] = a.projectId
            }

            val walkers = s.citizens.map { c ->
                val pid = projectOf[c.id]
                val p = pid?.let { projects[it] }
                val h = hash(c.id)
                val (cx, cy, spread) = when {
                    p == null -> Triple(Zone.SANCTUARY.x, Zone.SANCTUARY.y, Zone.SANCTUARY.radius * 0.8f)
                    p.kind == ProjectKind.CONSTRUCTION && p.id in siteById -> siteById.getValue(p.id).let { Triple(it.x, it.y, 46f) }
                    p.kind == ProjectKind.CONSTRUCTION -> Triple(Zone.SANCTUARY.x, Zone.SANCTUARY.y, Zone.SANCTUARY.radius * 0.8f)
                    p.kind == ProjectKind.ARCHIVE -> Triple(Zone.ARCHIVE.x, Zone.ARCHIVE.y, Zone.ARCHIVE.radius * 0.85f)
                    else -> gather.getValue(p.id).let { Triple(it.first, it.second, 52f) }
                }
                Walker(
                    citizenId = c.id,
                    roleId = c.roleId,
                    cx = cx,
                    cy = cy,
                    orbit = 8f + spread * ((h and 0xFFFF) / 65535f),
                    phase = ((h ushr 16) and 0xFFFF) / 65535f * (2 * PI).toFloat(),
                    speed = (0.15f + ((h ushr 32) and 0xFF) / 255f * 0.6f) * if ((h ushr 40) and 1L == 1L) 1f else -1f,
                )
            }
            val teamCount = HashMap<Zone, Int>()
            for (w in walkers) {
                val z = Zone.entries.firstOrNull { (w.cx - it.x) * (w.cx - it.x) + (w.cy - it.y) * (w.cy - it.y) <= it.radius * it.radius }
                if (z != null) teamCount.merge(z, 1, Int::plus)
            }
            return WorldLayout(walkers, sites, teamCount)
        }

        /** Research by makers and builders happens in the yards; prototypes on the test range. */
        fun zoneFor(kind: ProjectKind, requiredRoleId: String?): Zone = when (kind) {
            ProjectKind.ARCHIVE -> Zone.ARCHIVE
            ProjectKind.PROTOTYPE -> Zone.PROTOTYPE_AREA
            ProjectKind.CREATIVE -> Zone.SANCTUARY
            ProjectKind.SOFTWARE -> Zone.RESEARCH_HUB
            ProjectKind.CONSTRUCTION -> Zone.MAKER_YARDS
            ProjectKind.RESEARCH ->
                if (requiredRoleId == RoleCatalog.MAKER || requiredRoleId == RoleCatalog.BUILDER) Zone.MAKER_YARDS
                else Zone.RESEARCH_HUB
        }

        private fun hash(id: Long): Long {
            var z = id * -0x61c8864680b583ebL
            z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
            z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
            return z xor (z ushr 31)
        }
    }
}
