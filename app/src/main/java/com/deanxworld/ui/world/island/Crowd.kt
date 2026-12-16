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
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** What a citizen is seen doing (drawn up close). */
enum class Activity { IDLE, BUILD, CARRY, THINK, STORY, CODE, GEAR, TEND, READ, LOOK }

/** The kinds of place a role likes to roam between. */
enum class Beat { NATURE, CIVIC, BUILD, CULTURE, TECH, STUDY, LIBRARY }

/** A place worth walking to, with a phrase for the inspector ("Exploring the coast"). */
class Spot(val x: Float, val y: Float, val beat: Beat, val label: String, val activity: Activity? = null)

/** Where one citizen works and lives, from the snapshot. Pure; computed off the main thread. */
class CitizenPlan(
    val citizenId: Long,
    val roleId: String,
    val projectId: Long?,
    val workActivity: Activity,
    val workX: Float,
    val workY: Float,
    val workLabel: String,
    val homeX: Float,
    val homeY: Float,
    val beats: List<Beat>,
    /** Phase 5.1: a Beautify decree is under way; everyone helps on their beat. */
    val beautify: Boolean = false,
    /** This citizen is on the Beautify project's team: their shift is beautifying too. */
    val beautifyWork: Boolean = false,
)

/**
 * The island as a walker sees it: every land tile knows its next step toward the nearest road,
 * so any place can be reached as off-road path -> road tree (all roads start at the Sanctuary) -> off-road path.
 */
class WalkMap(val town: Town) {
    private val map = town.map
    val w = map.w
    val h = map.h
    /** Next tile toward the nearest road; a road tile points at itself; -1 = cut off. */
    val next = IntArray(w * h) { -1 }
    /** For road tiles: road index shl 16 or position along it. */
    private val roadAt = IntArray(w * h) { -1 }

    init {
        val queue = IntArray(w * h)
        var head = 0
        var tail = 0
        for ((ri, r) in town.roads.withIndex()) for ((pi, t) in r.tiles.withIndex()) {
            if (roadAt[t] < 0) roadAt[t] = (ri shl 16) or pi
            if (next[t] < 0) { next[t] = t; queue[tail++] = t }
        }
        while (head < tail) {
            val cur = queue[head++]
            val x = cur % w
            val y = cur / w
            for (dy in -1..1) for (dx in -1..1) {
                if (dx == 0 && dy == 0) continue
                val nx = x + dx
                val ny = y + dy
                if (!map.inside(nx, ny)) continue
                val n = ny * w + nx
                if (next[n] >= 0 || !map[nx, ny].isLand) continue
                // No cutting corners past water.
                if (dx != 0 && dy != 0 && (!map[x + dx, y].isLand || !map[x, y + dy].isLand)) continue
                next[n] = cur
                queue[tail++] = n
            }
        }
    }

    fun tileOf(x: Float, y: Float): Int = (y / TILE_PX).toInt().coerceIn(0, h - 1) * w + (x / TILE_PX).toInt().coerceIn(0, w - 1)
    fun reachable(x: Float, y: Float) = next[tileOf(x, y)] >= 0

    private fun walkable(x: Float, y: Float): Boolean {
        val t = tileOf(x, y)
        return map[t % w, t / w].isLand || roadAt[t] >= 0
    }

    /** True if a straight walk between two points stays on land (or bridges). */
    fun clear(x0: Float, y0: Float, x1: Float, y1: Float): Boolean {
        val d = sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0))
        val n = (d / 2f).toInt() + 1
        for (i in 0..n) { val f = i.toFloat() / n; if (!walkable(x0 + (x1 - x0) * f, y0 + (y1 - y0) * f)) return false }
        return true
    }

    /** A walking route as x, y pairs. [lane] shifts the walker off the centre line so crowds don't move single file. */
    fun route(x0: Float, y0: Float, x1: Float, y1: Float, lane: Float): FloatArray {
        val dx = x1 - x0
        val dy = y1 - y0
        if (dx * dx + dy * dy < 48f * 48f && clear(x0, y0, x1, y1)) return floatArrayOf(x0, y0, x1, y1)
        val a = tileOf(x0, y0)
        val b = tileOf(x1, y1)
        if (next[a] < 0 || next[b] < 0) return floatArrayOf(x0, y0, x1, y1)
        val pts = FloatArrayBuilder()
        pts.add(x0, y0)
        fun center(t: Int, f: Float = lane) { pts.add((t % w) * TILE_PX + 2f + f, (t / w) * TILE_PX + 2f + f * 0.6f) }
        // Off-road to the nearest road.
        var t = a
        var guard = 0
        while (next[t] != t && guard++ < 600) { t = next[t]; center(t) }
        val ra = t
        // ...and from the destination back to its road, kept to add in reverse.
        val tail = ArrayList<Int>()
        t = b
        guard = 0
        tail += t
        while (next[t] != t && guard++ < 600) { t = next[t]; tail += t }
        val rb = t
        // Along the road tree.
        val ea = roadAt[ra]
        val eb = roadAt[rb]
        if (ea >= 0 && eb >= 0) {
            val (riA, pA) = (ea ushr 16) to (ea and 0xFFFF)
            val (riB, pB) = (eb ushr 16) to (eb and 0xFFFF)
            val roadA = town.roads[riA].tiles
            val roadB = town.roads[riB].tiles
            if (riA == riB) {
                val step = if (pB >= pA) 1 else -1
                var i = pA
                while (i != pB) { i += step; center(roadA[i]) }
            } else {
                for (i in pA - 1 downTo 0) center(roadA[i])
                for (i in 1..pB) center(roadB[i])
            }
        }
        for (i in tail.indices.reversed()) center(tail[i])
        pts.add(x1, y1)
        return pts.toArray()
    }
}

/** A growable FloatArray without boxing. */
class FloatArrayBuilder {
    private var a = FloatArray(64)
    var size = 0
        private set
    fun add(x: Float, y: Float) {
        if (size + 2 > a.size) a = a.copyOf(a.size * 2)
        a[size++] = x
        a[size++] = y
    }
    fun toArray(): FloatArray = a.copyOf(size)
}

/** Everything roamers need to choose where to go next. Built off the main thread with the town. */
class RoamContext(val town: Town) {
    val walk = WalkMap(town)
    val spots: Map<Beat, List<Spot>>
    /** Phase 6B: with the Cloud Archive, the Library comes to everyone: no more treks just to read. */
    private val cloud = town.inputs.civic.established(com.deanxworld.domain.model.CivicKey.CLOUD_ARCHIVE)

    init {
        val out = HashMap<Beat, MutableList<Spot>>()
        fun add(b: Beat, x: Float, y: Float, label: String) { if (walk.reachable(x, y)) out.getOrPut(b) { ArrayList() } += Spot(x, y, b, label) }
        val m = town.map
        // Nature: hills, coastline and riverbanks, sampled sparsely across the island.
        for (y in 2 until m.h - 2 step 3) for (x in 2 until m.w - 2 step 3) {
            val t = m[x, y]
            if (!t.isLand) continue
            if (Hash.unit(m.seed xor 77L, x, y) > 0.35f) continue
            var sea = false
            var river = false
            for (dy in -1..1) for (dx in -1..1) {
                val n = m[x + dx, y + dy]
                if (n == Tile.SHALLOW || n == Tile.DEEP) sea = true
                if (n == Tile.RIVER) river = true
            }
            val px = x * TILE_PX + 2f
            val py = y * TILE_PX + 2f
            when {
                t == Tile.HILL -> add(Beat.NATURE, px, py, "Exploring the hills")
                sea && t == Tile.SAND -> add(Beat.NATURE, px, py, "Walking the coastline")
                river -> add(Beat.NATURE, px, py, "Studying the river")
                t == Tile.FOREST && Hash.unit(m.seed xor 5L, y, x) < 0.2f -> add(Beat.NATURE, px, py, "Wandering the forest")
            }
        }
        for (s in town.structures) {
            val x = s.x.toFloat()
            val y = s.y + 3f
            when (s.kind) {
                Kind.PARK, Kind.FOUNTAIN, Kind.FLOWERS, Kind.BENCH -> add(Beat.CIVIC, x, y, "Tending the ${if (s.kind == Kind.FLOWERS) "gardens" else "park"}")
                Kind.BRIDGE -> { add(Beat.CIVIC, x, y, "Inspecting the ${s.title.lowercase()}"); add(Beat.NATURE, x, y, "Watching the river from the bridge") }
                Kind.LANDMARK -> { add(Beat.CULTURE, x, y, "Visiting ${s.title}"); add(Beat.CIVIC, x, y, "Caring for ${s.title}") }
                Kind.SITE -> { add(Beat.BUILD, x, y, "Building ${s.title}"); add(Beat.CULTURE, x, y, "Watching ${s.title} rise") }
                Kind.STATUE, Kind.OBELISK, Kind.ARCH, Kind.ZEN_STONE -> add(Beat.CULTURE, x, y, "Reflecting at the ${s.title.lowercase()}")
                Kind.TEMPLE, Kind.STANDING_STONES -> { add(Beat.CULTURE, x, y + 4f, "Gathering at the Sanctuary plaza"); add(Beat.CIVIC, x, y + 4f, "Keeping the Sanctuary plaza") }
                Kind.CAMPFIRE -> add(Beat.CULTURE, x, y, "Telling stories by the fire")
                Kind.LIBRARY, Kind.CAIRN, Kind.SCROLL_HALL -> {
                    add(Beat.STUDY, x, y, "Reading in the ${s.title}"); add(Beat.CULTURE, x, y, "Recording stories in the ${s.title}")
                    // Phase 6A: Builders, Engineers and Thinkers drop in to consult the people's memory.
                    if (s.civicKey == "LIBRARY" && !cloud) add(Beat.LIBRARY, x, y, if (s.title == "Grand Library") "Studying past failures in the Grand Library" else "Consulting the Knowledge Archive")
                }
                Kind.HARBOR -> { add(Beat.NATURE, x, y, "Watching the boats at the harbor"); add(Beat.BUILD, x, y, "Mending nets at the harbor") }
                Kind.MUSEUM -> add(Beat.CULTURE, x, y, "Touring the National Museum")
                Kind.SEAT -> add(Beat.CIVIC, x, y + 4f, "Attending the assembly at the ${s.title}")
                Kind.UNIVERSITY, Kind.LAB, Kind.THINKERS_TENT -> add(Beat.STUDY, x, y, "Studying at the ${s.title}")
                Kind.OBSERVATORY -> { add(Beat.STUDY, x, y, "Watching the sky"); add(Beat.NATURE, x, y, "Watching the sky") }
                Kind.WORKBENCH, Kind.KILN, Kind.FORGE -> add(Beat.BUILD, x, y, "Working at the ${s.title.lowercase()}")
                Kind.STEAM_WORKS, Kind.WORKSHOP -> { add(Beat.BUILD, x, y, "Fetching parts from the ${s.title}"); add(Beat.TECH, x, y, "Tuning machines at the ${s.title}") }
                Kind.TEST_FRAME, Kind.TEST_STAND -> add(Beat.TECH, x, y, "Checking the ${s.title.lowercase()}")
                Kind.SERVER_TOWER -> add(Beat.TECH, x, y, if (s.title == "Computing Hub server") "Maintaining the Computing Hub" else "Tending the ${s.title}")
                Kind.COOLING_UNIT -> add(Beat.TECH, x, y, "Checking the Data Center's cooling loops")
                Kind.DAM -> { add(Beat.TECH, x, y, "Inspecting the dam's turbines"); add(Beat.NATURE, x, y, "Watching the spillway") }
                Kind.NUCLEAR_PLANT -> add(Beat.TECH, x, y, "Monitoring the reactor")
                Kind.WATER_PLANT -> { add(Beat.TECH, x, y, "Testing water quality"); add(Beat.CIVIC, x, y, "Testing water quality") }
                Kind.HOSPITAL -> { add(Beat.STUDY, x, y, "Training at the Teaching Hospital"); add(Beat.CIVIC, x, y, "Visiting the Teaching Hospital") }
                Kind.LAUNCHPAD -> add(Beat.TECH, x, y + 6f, "Inspecting the launch pad")
                Kind.FUSION_PLANT -> add(Beat.TECH, x, y, "Monitoring the fusion plant")
                Kind.WINDMILL, Kind.WATERWHEEL -> { add(Beat.TECH, x, y, "Servicing the ${s.title.lowercase()}"); add(Beat.BUILD, x, y, "Repairing the ${s.title.lowercase()}") }
                Kind.MEGASTRUCTURE -> { add(Beat.BUILD, x, y, "Working on the megastructure"); add(Beat.TECH, x, y, "Surveying the megastructure") }
                Kind.COTTAGE, Kind.STONE_HOUSE, Kind.TOWNHOUSE, Kind.SOLAR_HOUSE, Kind.ECO_TOWER, Kind.HUT ->
                    if (s.variant % 5 == 0) add(Beat.CIVIC, x, y + 2f, "Checking on the cottages")
                else -> {}
            }
            if (s.scaffold) add(Beat.BUILD, x, y, "Raising the ${s.title.removeSuffix(" (rising)")}")
        }
        // Districts themselves are always worth a visit.
        for ((d, at) in town.districtAt) {
            val x = at.first * TILE_PX + 2f
            val y = at.second * TILE_PX + 12f
            when (d) {
                District.MAKER_YARDS -> add(Beat.BUILD, x, y, "Gathering tools in the Maker Yards")
                District.PROTOTYPE_AREA -> add(Beat.TECH, x, y, "Visiting the Prototype Range")
                District.RESEARCH_HUB -> add(Beat.STUDY, x, y, "Debating in the Research Hub")
                District.ARCHIVE -> add(Beat.STUDY, x, y, "Browsing the Knowledge Archive")
                District.SANCTUARY -> add(Beat.CULTURE, x, y, "Gathering at the Sanctuary")
            }
        }
        spots = out
    }

    /** Phase 5.1: Beautify-decree jobs by beat (planting, paving, lanterns, dedications), in a fixed order. */
    val jobs: Map<Beat, List<Spot>>
    /** All jobs interleaved; the first progress share of them show work markers on the island. */
    val markers: List<Spot>

    init {
        val out = HashMap<Beat, MutableList<Spot>>()
        fun job(b: Beat, x: Float, y: Float, label: String, a: Activity) {
            if (walk.reachable(x, y)) out.getOrPut(b) { ArrayList() } += Spot(x, y, b, "$label for the Beautify decree", a)
        }
        val m = town.map
        for ((ri, r) in town.roads.withIndex()) for (i in 3 until r.tiles.size step 4) {
            val t = r.tiles[i]
            val x = (t % m.w) * TILE_PX + 2f
            val y = (t / m.w) * TILE_PX + 2f
            when ((i / 4 + ri) % 3) {
                0 -> job(Beat.CIVIC, x + 5f, y + 3f, "Planting trees by the road", Activity.TEND)
                1 -> job(Beat.BUILD, x, y + 1f, "Paving the road", Activity.BUILD)
                else -> job(Beat.TECH, x - 4f, y + 3f, "Raising a lantern", Activity.GEAR)
            }
        }
        for (st in town.structures) {
            val x = st.x.toFloat()
            val y = st.y + 3f
            when (st.kind) {
                Kind.PARK, Kind.FOUNTAIN -> { job(Beat.CIVIC, x - 4f, y, "Planting flowers in the park", Activity.TEND); job(Beat.TECH, x + 3f, y, "Building a fountain", Activity.GEAR) }
                Kind.BRIDGE -> job(Beat.BUILD, x, y, "Shoring up the ${st.title.lowercase()}", Activity.BUILD)
                Kind.TEMPLE, Kind.STANDING_STONES -> { job(Beat.BUILD, x - 10f, y + 6f, "Laying new plaza stones", Activity.BUILD); job(Beat.CULTURE, x, y + 6f, "Reciting the dedication on the plaza", Activity.STORY) }
                Kind.LANDMARK -> job(Beat.CULTURE, x, y, "Dedicating ${st.title}", Activity.STORY)
                Kind.STATUE, Kind.OBELISK, Kind.ARCH, Kind.ZEN_STONE -> job(Beat.CULTURE, x, y, "Garlanding the ${st.title.lowercase()}", Activity.STORY)
                else -> {}
            }
        }
        jobs = out
        val lists = Beat.entries.mapNotNull { out[it] }.filter { it.isNotEmpty() }
        val inter = ArrayList<Spot>()
        var i = 0
        while (lists.any { i < it.size }) { for (l in lists) if (i < l.size) inter += l[i]; i++ }
        markers = inter
    }

    fun job(beat: Beat, u: Float): Spot? {
        val b = when (beat) { Beat.NATURE, Beat.STUDY, Beat.LIBRARY -> Beat.CIVIC; else -> beat }
        val l = jobs[b] ?: jobs[Beat.CIVIC] ?: return null
        return l[(u * l.size).toInt().coerceIn(0, l.lastIndex)]
    }

    // ---- Phase 7: festivals and rain ----

    /** The festival under way (set from the snapshot by the World tab), or null. */
    @Volatile var festival: String? = null
    /** It rained in the last few days: Builders and Engineers walk out to check bridges and drains. */
    @Volatile var afterRain: Boolean = false

    private val plazas: List<Spot> = town.grounds.filter { it.kind == GroundKind.PLAZA }.map {
        Spot((it.x0 + it.x1 + 1) * TILE_PX / 2f, (it.y0 + it.y1 + 1) * TILE_PX / 2f, Beat.CIVIC, "the plaza")
    }.filter { walk.reachable(it.x, it.y) }
    private val checks: List<Spot> = town.structures.filter { it.kind == Kind.BRIDGE || it.kind == Kind.DAM || it.kind == Kind.WATER_PLANT || it.kind == Kind.PIER }
        .map { Spot(it.x.toFloat(), it.y + 2f, Beat.BUILD, it.title, Activity.LOOK) }
        .filter { walk.reachable(it.x, it.y) }

    fun festivalSpot(u: Float): Spot? = plazas.takeIf { it.isNotEmpty() }?.let { it[(u * it.size).toInt().coerceIn(0, it.lastIndex)] }
    fun inspectSpot(u: Float): Spot? = checks.takeIf { it.isNotEmpty() }?.let { it[(u * it.size).toInt().coerceIn(0, it.lastIndex)] }

    fun pick(beat: Beat, u: Float): Spot? {
        if (beat == Beat.LIBRARY && cloud) return null // they read from the cloud where they work
        val l = spots[beat] ?: (if (beat == Beat.LIBRARY) spots[Beat.STUDY] else null) ?: spots.values.firstOrNull { it.isNotEmpty() } ?: return null
        return l[(u * l.size).toInt().coerceIn(0, l.lastIndex)]
    }
}

object Crowd {
    private val TENDERS = setOf(RoleCatalog.ORGANIZER, SynthesisCatalog.CIVIC_PLANNER, SynthesisCatalog.ARCHITECT, SynthesisCatalog.EDUCATOR)
    private val HAULERS = setOf(RoleCatalog.MAKER, RoleCatalog.BUILDER, SynthesisCatalog.MATERIALS_SCIENTIST)
    private val CODERS = setOf(SynthesisCatalog.SOFTWARE_ENGINEER, SynthesisCatalog.SYSTEMS_ENGINEER, SynthesisCatalog.AI_ARCHITECT)
    private val OBSERVERS = setOf(RoleCatalog.OBSERVER, SynthesisCatalog.NATURAL_PHILOSOPHER, SynthesisCatalog.PHYSICIST)
    private val STORYTELLERS = setOf(RoleCatalog.STORYTELLER, SynthesisCatalog.LINGUIST)

    /** Where each role likes to roam, most-liked first. */
    fun beatsFor(roleId: String): List<Beat> = when {
        roleId in OBSERVERS -> listOf(Beat.NATURE, Beat.NATURE, Beat.STUDY)
        roleId in TENDERS -> listOf(Beat.CIVIC, Beat.CIVIC, Beat.CULTURE)
        roleId in HAULERS || roleId == SynthesisCatalog.MEGASTRUCTURE_BUILDER -> now(listOf(Beat.BUILD, Beat.BUILD, Beat.TECH))
        roleId in STORYTELLERS -> listOf(Beat.CULTURE, Beat.CULTURE, Beat.STUDY)
        roleId in CODERS || "ENGINEER" in roleId || roleId == SynthesisCatalog.ROCKET_SCIENTIST || roleId == SynthesisCatalog.CHEMIST -> now(listOf(Beat.TECH, Beat.TECH, Beat.BUILD))
        else -> now(listOf(Beat.STUDY, Beat.STUDY, Beat.CULTURE))
    }

    /** Phase 6A: now and then (one errand in seven), a visit to the Library. Their favourite beat stays first. */
    private fun now(base: List<Beat>) = base + base + Beat.LIBRARY

    /** What they do when they arrive somewhere on their beat. */
    fun beatActivity(beat: Beat, roleId: String): Activity = when (beat) {
        Beat.NATURE -> Activity.LOOK
        Beat.CIVIC -> Activity.TEND
        Beat.BUILD -> if (roleId in HAULERS) Activity.CARRY else Activity.BUILD
        Beat.CULTURE -> if (roleId in STORYTELLERS) Activity.STORY else Activity.THINK
        Beat.TECH -> if (roleId in CODERS) Activity.CODE else Activity.GEAR
        Beat.STUDY -> if (roleId in STORYTELLERS) Activity.STORY else Activity.READ
        Beat.LIBRARY -> Activity.READ
    }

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
        p.kind == ProjectKind.ARCHIVE -> if (roleId in STORYTELLERS) Activity.STORY else Activity.READ
        roleId in CODERS -> Activity.CODE
        roleId in HAULERS -> Activity.BUILD
        "ENGINEER" in roleId || roleId == SynthesisCatalog.ROCKET_SCIENTIST || roleId == SynthesisCatalog.MEGASTRUCTURE_BUILDER -> Activity.GEAR
        roleId in OBSERVERS -> Activity.LOOK
        else -> Activity.THINK
    }

    private fun verb(a: Activity) = when (a) {
        Activity.BUILD -> "Building"
        Activity.CARRY -> "Hauling materials for"
        Activity.THINK -> "Thinking through"
        Activity.STORY -> "Writing for"
        Activity.CODE -> "Writing code for"
        Activity.GEAR -> "Engineering"
        Activity.READ -> "Studying for"
        Activity.LOOK -> "Observing for"
        Activity.TEND -> "Tending"
        Activity.IDLE -> "Resting at"
    }

    /** Each citizen's workplace (their real assigned project) and home. */
    fun plans(s: WorldSnapshot, town: Town): List<CitizenPlan> {
        val projects = s.projects.filter { it.status == ProjectStatus.ACTIVE }.associateBy { it.id }
        val projectOf = HashMap<Long, Long>()
        for (a in s.assignments) {
            val p = projects[a.projectId] ?: continue
            if (p.kind != ProjectKind.ARCHIVE || a.citizenId !in projectOf) projectOf[a.citizenId] = a.projectId
        }
        val byProject = town.structures.filter { it.projectId != null }.groupBy { it.projectId!! } +
            town.structures.filter { it.remodelProjectId != null }.associate { it.remodelProjectId!! to listOf(it) }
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
            return r * cos(a) to r * 0.7f * sin(a)
        }
        val homes = town.houses
        val center = town.districtAt.getValue(District.SANCTUARY)
        val beautifyId = town.inputs.beautifyProjectId

        return s.citizens.map { c ->
            val h = Hash.mix(c.id)
            val p = projectOf[c.id]?.let { projects[it] }
            val activity = activityFor(c.roleId, p)
            var wx: Float
            var wy: Float
            val site = p?.let { byProject[it.id]?.firstOrNull() }
            if (site != null) {
                val (ox, oy) = spread(c.id, 10f)
                wx = site.x + ox
                wy = site.y + 3f + abs(oy)
            } else {
                val d = if (p == null) District.SANCTUARY else districtOf(WorldLayout.zoneFor(p.kind, p.requiredRoleId))
                val (tx, ty) = town.districtAt.getValue(d)
                val slot = p?.let { teamSlot[it.id] } ?: 0
                val a = slot * 2.4f
                val (ox, oy) = spread(c.id, 4f)
                val ring = if (p == null || p.kind == ProjectKind.ARCHIVE) 0f else 14f
                wx = tx * TILE_PX + 2f + cos(a) * ring + ox
                wy = ty * TILE_PX + 12f + sin(a) * ring * 0.6f + oy
            }
            val home = homes.getOrNull((abs(h ushr 3) % maxOf(1, homes.size)).toInt())
            CitizenPlan(
                citizenId = c.id, roleId = c.roleId, projectId = p?.id, workActivity = activity,
                workX = wx, workY = wy,
                workLabel = if (p == null) "Resting at the Sanctuary" else "${verb(activity)} ${p.title}",
                homeX = home?.x?.toFloat() ?: (center.first * TILE_PX + 2f),
                homeY = (home?.y?.toFloat() ?: (center.second * TILE_PX + 2f)) + 1f,
                beats = beatsFor(c.roleId),
                beautify = beautifyId != null,
                beautifyWork = beautifyId != null && p?.id == beautifyId,
            )
        }
    }
}
