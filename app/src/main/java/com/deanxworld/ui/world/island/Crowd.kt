package com.deanxworld.ui.world.island

import com.deanxworld.domain.catalog.RoleCatalog
import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.model.Project
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.ui.world.WorldLayout
import com.deanxworld.ui.world.Zone
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/** What a citizen is seen doing at work (drawn up close). */
enum class Activity { IDLE, BUILD, CARRY, THINK, STORY, CODE, GEAR, TEND, READ }

/**
 * One citizen's day as plain numbers: walk from home along the roads to the real project they are
 * assigned to, work there, walk home. Built only when the snapshot changes; posed every frame.
 */
class Walker(
    val citizenId: Long,
    val roleId: String,
    val projectId: Long?,
    val activity: Activity,
    /** Route home -> work as x, y pairs in world pixels. */
    val path: FloatArray,
    private val cum: FloatArray,
    val workX: Float,
    val workY: Float,
    private val commute: Float,
    private val work: Float,
    private val phase: Float,
) {
    val period = 2 * commute + work
    private val total = cum.last()

    private fun along(d: Float, out: Pose) {
        if (path.size < 4 || total <= 0f) { out.x = workX; out.y = workY; return }
        var i = 1
        while (i < cum.size - 1 && cum[i] < d) i++
        val seg = (cum[i] - cum[i - 1]).coerceAtLeast(1e-3f)
        val f = ((d - cum[i - 1]) / seg).coerceIn(0f, 1f)
        val x0 = path[(i - 1) * 2]
        val y0 = path[(i - 1) * 2 + 1]
        val x1 = path[i * 2]
        val y1 = path[i * 2 + 1]
        out.x = x0 + (x1 - x0) * f
        out.y = y0 + (y1 - y0) * f
        out.facingLeft = x1 < x0
    }

    fun pose(t: Float, out: Pose) {
        val c = ((t + phase * period) % period + period) % period
        out.working = false
        out.carrying = false
        when {
            c < commute -> { along(c / commute * total, out); out.moving = true }
            c > commute + work -> { along((1f - (c - commute - work) / commute) * total, out); out.moving = true; out.facingLeft = !out.facingLeft }
            else -> {
                val wt = c - commute
                out.working = true
                when (activity) {
                    Activity.CARRY -> {
                        // Shuttle materials between the pile and the test stand.
                        val s = (wt / 4f) % 2f
                        val k = if (s < 1f) s else 2f - s
                        out.x = workX + 16f * k
                        out.y = workY + 3f * k
                        out.moving = true
                        out.facingLeft = s >= 1f
                        out.carrying = s < 1f
                    }
                    Activity.IDLE -> {
                        val a = wt * 0.35f + phase * 6.28f
                        out.x = workX + 9f * sin(a)
                        out.y = workY + 5f * sin(a * 0.7f)
                        out.moving = true
                        out.facingLeft = sin(a + 1.57f) < 0f
                    }
                    else -> {
                        // Mostly at their post, now and then a step aside.
                        val sway = sin(wt * 0.25f + phase * 6.28f)
                        out.x = workX + if (sway > 0.85f) 3f else 0f
                        out.y = workY
                        out.moving = false
                        out.facingLeft = phase > 0.5f
                    }
                }
            }
        }
        out.frame = if (out.moving) (floor(t * 5f + phase * 10f).toInt() and 1) else 0
    }
}

class Pose {
    var x = 0f
    var y = 0f
    var moving = false
    var working = false
    var carrying = false
    var facingLeft = false
    var frame = 0
}

object Crowd {
    private val TENDERS = setOf(RoleCatalog.ORGANIZER, SynthesisCatalog.CIVIC_PLANNER, SynthesisCatalog.ARCHITECT, SynthesisCatalog.EDUCATOR)
    private val HAULERS = setOf(RoleCatalog.MAKER, RoleCatalog.BUILDER, SynthesisCatalog.MATERIALS_SCIENTIST)
    private val CODERS = setOf(SynthesisCatalog.SOFTWARE_ENGINEER, SynthesisCatalog.SYSTEMS_ENGINEER, SynthesisCatalog.AI_ARCHITECT)

    private fun districtOf(z: Zone) = when (z) {
        Zone.SANCTUARY -> District.SANCTUARY
        Zone.RESEARCH_HUB -> District.RESEARCH_HUB
        Zone.MAKER_YARDS -> District.MAKER_YARDS
        Zone.PROTOTYPE_AREA -> District.PROTOTYPE_AREA
        Zone.ARCHIVE -> District.ARCHIVE
    }

    fun activityFor(roleId: String, p: Project?): Activity = when {
        p == null -> if (roleId in TENDERS) Activity.TEND else Activity.IDLE
        p.kind == ProjectKind.CONSTRUCTION -> Activity.BUILD
        p.kind == ProjectKind.PROTOTYPE -> if (roleId in HAULERS) Activity.CARRY else Activity.GEAR
        p.kind == ProjectKind.SOFTWARE -> Activity.CODE
        p.kind == ProjectKind.CREATIVE -> Activity.STORY
        p.kind == ProjectKind.ARCHIVE -> if (roleId == RoleCatalog.STORYTELLER || roleId == SynthesisCatalog.LINGUIST) Activity.STORY else Activity.READ
        roleId in CODERS -> Activity.CODE
        roleId in HAULERS -> Activity.BUILD
        "ENGINEER" in roleId || roleId == SynthesisCatalog.ROCKET_SCIENTIST || roleId == SynthesisCatalog.MEGASTRUCTURE_BUILDER -> Activity.GEAR
        else -> Activity.THINK
    }

    fun of(s: WorldSnapshot, town: Town): List<Walker> {
        val projects = s.projects.filter { it.status == ProjectStatus.ACTIVE }.associateBy { it.id }
        val projectOf = HashMap<Long, Long>()
        for (a in s.assignments) {
            val p = projects[a.projectId] ?: continue
            if (p.kind != ProjectKind.ARCHIVE || a.citizenId !in projectOf) projectOf[a.citizenId] = a.projectId
        }
        val byProject = town.structures.filter { it.projectId != null }.groupBy { it.projectId!! }
        // Teams of one district stand around their own gathering point.
        val teamSlot = HashMap<Long, Int>()
        projects.values.sortedBy { it.id }.forEach { teamSlot[it.id] = teamSlot.size }
        // Each team spreads out in a sunflower pattern sized to its headcount, so nobody stacks up.
        val members = HashMap<Long, MutableList<Long>>()
        for (c in s.citizens) members.getOrPut(projectOf[c.id] ?: -1L) { ArrayList() } += c.id
        val rank = HashMap<Long, Pair<Int, Int>>()
        for ((_, ids) in members) { ids.sort(); ids.forEachIndexed { i, id -> rank[id] = i to ids.size } }
        fun spread(id: Long, base: Float): Pair<Float, Float> {
            val (i, n) = rank[id] ?: (0 to 1)
            val r = (base + 3.2f * sqrt(n.toFloat())) * sqrt((i + 0.5f) / n)
            val a = i * 2.39996f
            return r * kotlin.math.cos(a) to r * 0.7f * sin(a)
        }
        val homes = town.houses
        val tendSpots = town.parks.ifEmpty { town.structures.filter { it.district == District.SANCTUARY } }

        return s.citizens.map { c ->
            val h = Hash.mix(c.id)
            val u1 = ((h ushr 8) and 0xFFFF) / 65535f
            val u2 = ((h ushr 24) and 0xFFFF) / 65535f
            val u3 = ((h ushr 40) and 0xFFFF) / 65535f
            val p = projectOf[c.id]?.let { projects[it] }
            val activity = activityFor(c.roleId, p)

            // Where they work, and which road leads there.
            var road: Int
            var roadPos: Int
            var wx: Float
            var wy: Float
            val site = p?.let { byProject[it.id]?.firstOrNull() }
            if (site != null) {
                road = site.road; roadPos = site.roadPos
                val (ox, oy) = spread(c.id, 10f)
                wx = site.x + ox
                wy = site.y + 3f + kotlin.math.abs(oy)
            } else if (p == null && activity == Activity.TEND && tendSpots.isNotEmpty()) {
                val spot = tendSpots[(abs(h) % tendSpots.size).toInt()]
                road = spot.road; roadPos = spot.roadPos
                wx = spot.x + (u1 - 0.5f) * 14f
                wy = spot.y + 2f + u2 * 4f
            } else {
                val d = if (p == null) District.SANCTUARY else districtOf(WorldLayout.zoneFor(p.kind, p.requiredRoleId))
                val (tx, ty) = town.districtAt.getValue(d)
                road = town.districtRoad[d] ?: 0
                roadPos = town.roads.getOrNull(road)?.tiles?.lastIndex ?: 0
                if (d == District.SANCTUARY) { road = 0; roadPos = 0 }
                // Different teams in one district gather around different points.
                val slot = p?.let { teamSlot[it.id] } ?: 0
                val a = slot * 2.4f
                val (ox, oy) = spread(c.id, 4f)
                val ring = if (p == null || p.kind == ProjectKind.ARCHIVE) 0f else 14f
                wx = tx * TILE_PX + 2f + kotlin.math.cos(a) * ring + ox
                wy = ty * TILE_PX + 12f + sin(a) * ring * 0.6f + oy
            }

            // Home and the route between.
            val home = homes.getOrNull((abs(h ushr 3) % maxOf(1, homes.size)).toInt())
            val pts = ArrayList<Float>()
            fun add(x: Float, y: Float) { pts += x; pts += y }
            if (home != null) add(home.x.toFloat(), home.y + 1f) else add(wx, wy)
            val hr = home?.road ?: 0
            val hp = home?.roadPos ?: 0
            if (town.roads.isNotEmpty() && hr >= 0 && road >= 0) {
                val a = town.roads[hr].tiles
                val b = town.roads[road].tiles
                if (hr == road) {
                    val step = if (roadPos >= hp) 1 else -1
                    var i = hp
                    while (true) { town.tileCenter(a[i.coerceIn(0, a.lastIndex)]).let { add(it.first, it.second) }; if (i == roadPos) break; i += step; if (i !in a.indices) break }
                } else {
                    for (i in hp.coerceAtMost(a.lastIndex) downTo 0) town.tileCenter(a[i]).let { add(it.first, it.second) }
                    for (i in 0..roadPos.coerceAtMost(b.lastIndex)) town.tileCenter(b[i]).let { add(it.first, it.second) }
                }
            }
            add(wx, wy)
            val path = pts.toFloatArray()
            val cum = FloatArray(path.size / 2)
            for (i in 1 until cum.size) {
                val dx = path[i * 2] - path[i * 2 - 2]
                val dy = path[i * 2 + 1] - path[i * 2 - 1]
                cum[i] = cum[i - 1] + sqrt(dx * dx + dy * dy)
            }
            val speed = 9f + u3 * 5f // world pixels per second
            Walker(
                citizenId = c.id, roleId = c.roleId, projectId = p?.id, activity = activity,
                path = path, cum = cum, workX = wx, workY = wy,
                commute = (cum.last() / speed).coerceAtLeast(2f), work = 25f + u1 * 35f, phase = u2,
            )
        }
    }
}
