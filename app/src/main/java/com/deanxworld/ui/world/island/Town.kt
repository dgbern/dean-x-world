package com.deanxworld.ui.world.island

import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectOrigin
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.ScaleStyle
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.model.WorldSnapshot
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The town's districts, at fixed offsets (in tiles) from the island's heart. */
enum class District(val label: String, val dx: Int, val dy: Int) {
    SANCTUARY("Prophet's Sanctuary", 0, 0),
    RESEARCH_HUB("Research Hub", -24, -24),
    MAKER_YARDS("Maker Yards", 24, -24),
    ARCHIVE("Knowledge Archive", -24, 24),
    PROTOTYPE_AREA("Prototype Range", 24, 24),
}

enum class Kind {
    // Homes, by growth tier.
    HUT, COTTAGE, STONE_HOUSE, TOWNHOUSE, SOLAR_HOUSE, ECO_TOWER,
    // District buildings.
    STANDING_STONES, TEMPLE, THINKERS_TENT, SCROLL_HALL, UNIVERSITY, LAB, CAIRN, LIBRARY,
    WORKBENCH, KILN, FORGE, STEAM_WORKS, WORKSHOP, TEST_FRAME, TEST_STAND,
    // Technology.
    CAMPFIRE, WINDMILL, WATERWHEEL, OBSERVATORY, STREETLIGHT, POWER_POLE, SERVER_TOWER,
    FUSION_PLANT, LAUNCHPAD, MEGASTRUCTURE,
    // Beautification and style.
    TREE, PARK, FOUNTAIN, FLOWERS, BENCH, STATUE, OBELISK, ARCH, ZEN_STONE,
    // The Creator's decrees.
    LANDMARK, SITE,
    // Phase 6A: civic life.
    HARBOR, MUSEUM, SEAT,
    // Phase 6B: utilities and medicine.
    DAM, NUCLEAR_PLANT, WATER_PLANT, HOSPITAL, COOLING_UNIT,
    // Phase 7: transport (pier and runway are drawn in code, like parks).
    PIER, RUNWAY, CONTROL_TOWER, HANGAR, TRAM_STOP,
    // Infrastructure you can tap.
    BRIDGE,
    // Phase 8A: citizen-conceived creations (drawn from their blueprint) and terrain projects (a tap target).
    CREATION, TERRAIN,
}

/**
 * One thing standing on the island. [x], [y] are its bottom-centre in world pixels.
 * [projectId] links live progress (scaffolds and decree sites) and inspection.
 */
data class Structure(
    val kind: Kind,
    val x: Int,
    val y: Int,
    val title: String,
    val detail: String = "",
    val projectId: Long? = null,
    val variant: Int = 0,
    /** Under construction: drawn rising behind scaffolding as its project progresses. */
    val scaffold: Boolean = false,
    /** Road this structure sits on and how far along it, for walkers' routes. */
    val road: Int = -1,
    val roadPos: Int = 0,
    val district: District? = null,
    /** Phase 5.2: SANCTUARY, RESEARCH_HUB, ARCHIVE, MAKER_YARDS or LANDMARK:<id> for buildings that can be remodeled. */
    val remodelKey: String? = null,
    /** The finished remodel's look and tier (null/0 = original). */
    val motif: com.deanxworld.domain.model.Motif? = null,
    val tier: Int = 0,
    /** A remodel in progress: its project and target motif. */
    val remodelProjectId: Long? = null,
    val remodelMotif: com.deanxworld.domain.model.Motif? = null,
    /** Phase 6A: the civic work this belongs to (a CivicKey name), or LIBRARY for the Knowledge Archive. */
    val civicKey: String? = null,
    /** Phase 6A: protected by the Heritage Zone. */
    val heritage: Boolean = false,
    /** Phase 8A: the creation or terrain project this is, and the creation's blueprint. */
    val creationId: Long? = null,
    val terrainId: Long? = null,
    val blueprint: com.deanxworld.domain.creation.VisualBlueprint? = null,
)

/** Phase 6A: civic life as the island needs it (coarse: changes only when a work starts or opens). */
data class CivicTown(
    val works: List<Work> = emptyList(),
    val form: com.deanxworld.domain.model.GovernmentForm? = null,
    val leader: String? = null,
    val lessons: Int = 0,
) {
    data class Work(val key: com.deanxworld.domain.model.CivicKey, val name: String, val established: Boolean, val projectId: Long?, val proposedAtWorldMs: Long)

    fun work(k: com.deanxworld.domain.model.CivicKey) = works.firstOrNull { it.key == k }
    fun established(k: com.deanxworld.domain.model.CivicKey) = work(k)?.established == true
}

/** Phase 5.2: how one building has been remodeled, for [TownInputs]. */
data class RemodelLook(
    val motif: com.deanxworld.domain.model.Motif?,
    val tier: Int,
    val activeProjectId: Long?,
    val activeMotif: com.deanxworld.domain.model.Motif?,
    val name: String,
)

enum class RoadType { DIRT, STONE }

/**
 * Phase 7: the island's transport, laid out last so nothing older moves. [links] join the towns
 * (and the airport) as tile paths; [tier] is 0 while the first tracks are still being laid.
 */
class TransportLayout(
    val links: List<Road>,
    val tier: Int,
    val linksRising: Boolean,
    val tram: Boolean,
    val pier: PierSite?,
    val airport: AirportSite?,
)

/** Phase 7: the harbor's pier, pushed out from Port Town's own shoreline over the shallows. */
class PierSite(
    /** Pier deck tiles, shore first. */
    val tiles: IntArray,
    val concrete: Boolean,
    val rising: Boolean,
    val projectId: Long?,
    /** Where boats tie up (world px). */
    val berthX: Float, val berthY: Float,
    /** A shipping lane out to the open sea and off the map (world px, x0 y0 x1 y1 ...). */
    val lane: FloatArray,
    /** A loop around the island over deep water, for sailboats (world px). */
    val ring: FloatArray,
)

/** Phase 7: the airport, on the best flat land (with any earthworks it needed). Tiles are inclusive. */
class AirportSite(
    val x0: Int, val y0: Int, val x1: Int, val y1: Int,
    /** Runway rows inside the site. */
    val runwayY0: Int, val runwayY1: Int,
    /** Tiles the Builders levelled (or filled at the coast) for the runway; none if the land was flat. */
    val leveled: IntArray,
    val rising: Boolean,
    val projectId: Long?,
    /** The apron, where aircraft park (world px). */
    val apronX: Float, val apronY: Float,
)

/** A road from the Sanctuary (index 0) outward, as tile indices (y * w + x). */
class Road(val tiles: IntArray, val to: String)

enum class GroundKind { PLAZA, ZEN_GARDEN, FIELD, PARK_LAWN }
data class Ground(val kind: GroundKind, val x0: Int, val y0: Int, val x1: Int, val y1: Int)

/** Everything the planner needs, kept coarse so the plan is only rebuilt when the town would change. */
data class TownInputs(
    val unlocked: Set<String>,
    val era: Int,
    val population: Int,
    val avgLevel: Int,
    val years: Int,
    val civicPlanners: Int,
    val civicLevel: Int,
    val architects: Int,
    val scale: ScaleStyle,
    /** Active projects researching a tech that has a building: techId -> projectId. */
    val buildingTechProjects: Map<String, Long>,
    val sites: List<Decreed>,
    val landmarks: List<Decreed>,
    /** Phase 5.1: completed Beautify decrees (capped at [MAX_BEAUTY]); each makes the island lovelier for good. */
    val beautyTier: Int = 0,
    /** The Beautify decree in progress, if any: every role turns to it on the island. */
    val beautifyProjectId: Long? = null,
    /** Phase 5.2: remodels by building key. */
    val remodels: Map<String, RemodelLook> = emptyMap(),
    /** Phase 6A: towns, the seat of government, the library and the heritage zone. */
    val civic: CivicTown = CivicTown(),
    /** Phase 8A: creations and terrain projects (change only when one is proposed, set back or committed). */
    val creations: List<CreationLook> = emptyList(),
    val terrain: List<TerrainLook> = emptyList(),
    val mapRevision: Int = 0,
) {
    data class Decreed(val projectId: Long, val title: String, val builtAtWorldMs: Long?, val styleFlavor: String?)

    fun has(tech: String) = tech in unlocked

    companion object {
        /** Techs with their own building on the island (shown as a scaffold while researched). */
        val BUILDING_TECHS = setOf(
            "POTTERY_KILNS", "METALLURGY", "MECHANICS", "STEAM_POWER", "ASTRONOMY", "UNIVERSITIES",
            "ELECTRIC_MOTORS", "COMPUTING", "FUSION_POWER", "ROCKETRY", "MEGASTRUCTURES", "SPACE_ELEVATOR",
        )

        const val MAX_BEAUTY = 5
        const val BEAUTIFY_PREFIX = "Beautify: "

        const val REMODEL_PREFIX = "Remodel: "

        fun of(
            s: WorldSnapshot,
            names: Map<Long, String> = emptyMap(),
            remodelRows: List<com.deanxworld.domain.model.BuildingRemodel> = emptyList(),
        ): TownInputs {
            val unlocked = s.techStates.filter { it.status == TechStatus.UNLOCKED }.map { it.techId }.toSet()
            val pop = s.citizens.size
            val civic = s.citizens.filter { it.roleId == SynthesisCatalog.CIVIC_PLANNER }
            val mono = s.citizens.count { it.scaleStyle == ScaleStyle.MONUMENTAL }
            val userBuilt = s.projects.filter { it.kind == ProjectKind.CONSTRUCTION && it.origin == ProjectOrigin.USER_COMMAND }
            val (beautify, built) = userBuilt.partition { it.title.startsWith(BEAUTIFY_PREFIX) }
            val construction = built.filter { !it.title.startsWith(REMODEL_PREFIX) }
            val status = s.projects.associate { it.id to it.status }
            val looks = remodelRows.groupBy { it.targetKey }.mapValues { (_, rows) ->
                val done = rows.filter { it.status == com.deanxworld.domain.model.RemodelStatus.DONE || status[it.projectId] == ProjectStatus.COMPLETED }
                val busy = rows.firstOrNull { it !in done && status[it.projectId] == ProjectStatus.ACTIVE }
                RemodelLook(done.lastOrNull()?.motif, done.size, busy?.projectId, busy?.motif, rows.last().targetName)
            }
            fun decreed(p: com.deanxworld.domain.model.Project) =
                Decreed(p.id, names[p.id] ?: p.title.removePrefix("Build: "), p.completedAtWorldMs, p.styleFlavor)
            return TownInputs(
                unlocked = unlocked,
                era = s.world.currentEra,
                population = pop,
                // Bucketed so small level-ups don't replan the town every tick.
                avgLevel = if (pop == 0) 0 else (s.citizens.sumOf { it.skillLevel } / pop) / 5 * 5,
                years = (s.world.worldTimeMs / (365 * TimeScale.DAY_MS)).toInt() / 5 * 5,
                civicPlanners = civic.size,
                civicLevel = civic.sumOf { it.skillLevel } / 25 * 25,
                architects = s.citizens.count { it.roleId == SynthesisCatalog.ARCHITECT },
                scale = if (mono * 2 > pop) ScaleStyle.MONUMENTAL else ScaleStyle.MINIMALIST,
                buildingTechProjects = s.projects
                    .filter { it.status == ProjectStatus.ACTIVE && it.techId in BUILDING_TECHS && it.techId !in unlocked }
                    .associate { it.techId!! to it.id },
                sites = construction.filter { it.status == ProjectStatus.ACTIVE }.map(::decreed),
                landmarks = construction.filter { it.status == ProjectStatus.COMPLETED }.map(::decreed),
                beautyTier = beautify.count { it.status == ProjectStatus.COMPLETED }.coerceAtMost(MAX_BEAUTY),
                beautifyProjectId = beautify.firstOrNull { it.status == ProjectStatus.ACTIVE }?.id,
                remodels = looks,
                civic = CivicTown(
                    works = s.civic.works.map {
                        CivicTown.Work(it.key, it.name, it.status == com.deanxworld.domain.model.CivicStatus.ESTABLISHED, it.projectId, it.proposedAtWorldMs)
                    },
                    form = s.civic.government?.form,
                    leader = s.civic.government?.let { com.deanxworld.domain.engine.Governance.leaderLine(it) },
                    lessons = s.civic.lessons.sumOf { it.failures } / 5 * 5,
                ),
                creations = s.creations.creations.map { c ->
                    CreationLook(
                        c.id, c.kind, c.title, c.siteKey, c.blueprint, c.status == com.deanxworld.domain.model.CreationStatus.BUILDING,
                        c.projectId, c.version, c.proposedAtWorldMs,
                        c.rules.filter { it.type == com.deanxworld.domain.creation.RuleType.CUSTOM_TRANSIT_CRAFT && it.craft != null }.map { it.craft!! to it.amount },
                        c.rules.firstOrNull { it.type == com.deanxworld.domain.creation.RuleType.GATHERING_HUB }?.amount ?: 0,
                    )
                },
                terrain = s.creations.terrain.map { t ->
                    TerrainLook(
                        t.id, t.kind, t.name, t.tiles, t.siteKey, t.status == com.deanxworld.domain.model.CreationStatus.BUILDING, t.projectId,
                        t.creationId, t.proposedAtWorldMs,
                        t.rules.filter { it.type == com.deanxworld.domain.creation.RuleType.CUSTOM_TRANSIT_CRAFT && it.craft != null }.map { it.craft!! to it.amount },
                    )
                },
                mapRevision = s.world.mapVisualRevision,
            )
        }
    }
}

class Town(
    val map: IslandMap,
    val inputs: TownInputs,
    val roads: List<Road>,
    val roadType: RoadType,
    val woodenBridges: Boolean,
    val structures: List<Structure>,
    val grounds: List<Ground>,
    /** Pairs of pole tops (x0, y0, x1, y1 in world px) for power lines. */
    val wires: FloatArray,
    /** Roads that carry glowing data conduits. */
    val conduitRoads: List<Int>,
    val districtAt: Map<District, Pair<Int, Int>>,
    val districtRoad: Map<District, Int>,
    /** Phase 6A: where each civic town stands (tile), by CivicKey. */
    val zones: Map<com.deanxworld.domain.model.CivicKey, Pair<Int, Int>> = emptyMap(),
    /** Phase 7: roads between the towns, the pier and the airport; null until the people build any. */
    val transport: TransportLayout? = null,
    /** Phase 8A: terrain projects, accents, craft and hubs; and the green canopy share. */
    val freeWill: FreeWillLayout? = null,
) {
    val houses = structures.filter { it.kind.ordinal <= Kind.ECO_TOWER.ordinal }
    val parks = structures.filter { it.kind == Kind.PARK || it.kind == Kind.FOUNTAIN || it.kind == Kind.LANDMARK || it.kind == Kind.STATUE }
    fun tileCenter(t: Int): Pair<Float, Float> = ((t % map.w) * TILE_PX + TILE_PX / 2f) to ((t / map.w) * TILE_PX + TILE_PX / 2f)
}

/** Lays out the town from the island and the civilization's state. Pure and deterministic. */
class TownPlanner(private val map: IslandMap, private val inp: TownInputs) {
    private val w = map.w
    private val h = map.h
    private val used = BooleanArray(w * h)
    private val roadTile = BooleanArray(w * h)
    private val structures = ArrayList<Structure>()
    private val grounds = ArrayList<Ground>()
    private val roads = ArrayList<Road>()
    private val wires = ArrayList<Float>()
    private val cx = IslandGenerator.CX
    private val cy = IslandGenerator.CY

    private fun buildable(x: Int, y: Int) = map.inside(x, y) && map[x, y].let { it == Tile.GRASS || it == Tile.FOREST || it == Tile.SAND }

    private fun free(x: Int, y: Int, fw: Int, fh: Int, hills: Boolean = false): Boolean {
        for (yy in y until y + fh) for (xx in x until x + fw) {
            if (!map.inside(xx, yy)) return false
            val t = map[xx, yy]
            val ok = buildable(xx, yy) || (hills && t == Tile.HILL)
            if (!ok || used[yy * w + xx] || roadTile[yy * w + xx]) return false
        }
        return true
    }

    private fun occupy(x: Int, y: Int, fw: Int, fh: Int, pad: Int = 0) {
        for (yy in y - pad until y + fh + pad) for (xx in x - pad until x + fw + pad) if (map.inside(xx, yy)) used[yy * w + xx] = true
    }

    /** Nearest free spot for a [fw]x[fh]-tile footprint around a tile, searched in growing rings. */
    private fun spot(tx: Int, ty: Int, fw: Int, fh: Int, maxR: Int = 14, hills: Boolean = false): Pair<Int, Int>? {
        for (r in 0..maxR) for (dy in -r..r) for (dx in -r..r) {
            if (max(abs(dx), abs(dy)) != r) continue
            val x = tx + dx - fw / 2
            val y = ty + dy - fh / 2
            if (free(x, y, fw, fh, hills)) return x to y
        }
        return null
    }

    /** Phase 5.2: mark the buildings that can be remodeled, and dress the remodeled ones in their motif. */
    private fun tagRemodels() {
        val hubKinds = setOf(Kind.THINKERS_TENT, Kind.SCROLL_HALL, Kind.UNIVERSITY, Kind.LAB)
        val yardKinds = setOf(Kind.WORKSHOP, Kind.STEAM_WORKS, Kind.FORGE, Kind.KILN, Kind.WORKBENCH)
        fun firstIndex(pred: (Structure) -> Boolean) = structures.indexOfFirst(pred)
        val targets = HashMap<String, Int>()
        firstIndex { (it.kind == Kind.TEMPLE || it.kind == Kind.STANDING_STONES) && it.district == District.SANCTUARY }.takeIf { it >= 0 }?.let { targets["SANCTUARY"] = it }
        firstIndex { it.kind in hubKinds && it.district == District.RESEARCH_HUB }.takeIf { it >= 0 }?.let { targets["RESEARCH_HUB"] = it }
        firstIndex { (it.kind == Kind.LIBRARY || it.kind == Kind.CAIRN) && it.district == District.ARCHIVE }.takeIf { it >= 0 }?.let { targets["ARCHIVE"] = it }
        for (k in yardKinds) {
            val i = firstIndex { it.kind == k && it.district == District.MAKER_YARDS && !it.scaffold }
            if (i >= 0) { targets["MAKER_YARDS"] = i; break }
        }
        structures.forEachIndexed { i, st -> if (st.kind == Kind.LANDMARK && st.projectId != null) targets["LANDMARK:${st.projectId}"] = i }
        for ((key, i) in targets) {
            val look = inp.remodels[key]
            val st = structures[i]
            structures[i] = st.copy(
                remodelKey = key, motif = look?.motif, tier = look?.tier ?: 0,
                remodelProjectId = look?.activeProjectId, remodelMotif = look?.activeMotif,
            )
        }
    }

    private fun put(
        kind: Kind, tx: Int, ty: Int, fw: Int, fh: Int, title: String, detail: String = "",
        projectId: Long? = null, variant: Int = 0, scaffold: Boolean = false, district: District? = null,
        maxR: Int = 14, pad: Int = 0, hills: Boolean = false,
    ): Structure? {
        val (x, y) = spot(tx, ty, fw, fh, maxR, hills) ?: return null
        occupy(x, y, fw, fh, pad)
        val (road, pos) = nearestRoad(x + fw / 2, y + fh)
        val s = Structure(kind, (x * TILE_PX + fw * TILE_PX / 2), (y + fh) * TILE_PX, title, detail, projectId, variant, scaffold, road, pos, district)
        structures += s
        return s
    }

    private fun nearestRoad(tx: Int, ty: Int): Pair<Int, Int> {
        var best = -1
        var bestPos = 0
        var bestD = Int.MAX_VALUE
        roads.forEachIndexed { ri, r ->
            r.tiles.forEachIndexed { i, t ->
                val d = abs(t % w - tx) + abs(t / w - ty)
                if (d < bestD) { bestD = d; best = ri; bestPos = i }
            }
        }
        return best to bestPos
    }

    /** Land tile nearest to a point, for anchors that fall in the sea. */
    private fun anchor(tx: Int, ty: Int, room: Int = 3): Pair<Int, Int> {
        for (r in 0..40) for (dy in -r..r) for (dx in -r..r) {
            if (max(abs(dx), abs(dy)) != r) continue
            val x = tx + dx
            val y = ty + dy
            var ok = true
            for (yy in y - room..y + room) for (xx in x - room..x + room) if (!buildable(xx, yy)) ok = false
            if (ok) return x to y
        }
        return cx to cy
    }

    /** Cheapest walkable route (A*); rivers are crossed by bridges, the sea never. */
    private fun route(from: Int, to: Int, riverCost: Float = 6f): IntArray? {
        val g = FloatArray(w * h) { Float.MAX_VALUE }
        val prev = IntArray(w * h) { -1 }
        val open = PriorityQueue<Long>(compareBy { (it ushr 32).toInt().let { f -> Float.fromBits(f) } })
        fun hcost(t: Int) = (abs(t % w - to % w) + abs(t / w - to / w)).toFloat()
        g[from] = 0f
        open += (hcost(from).toRawBits().toLong() shl 32) or from.toLong()
        val dx = intArrayOf(1, -1, 0, 0)
        val dy = intArrayOf(0, 0, 1, -1)
        while (open.isNotEmpty()) {
            val cur = (open.poll()!! and 0xFFFFFFFFL).toInt()
            if (cur == to) break
            val x = cur % w
            val y = cur / w
            for (d in 0 until 4) {
                val nx = x + dx[d]
                val ny = y + dy[d]
                if (!map.inside(nx, ny)) continue
                val t = map[nx, ny]
                if (t == Tile.DEEP || t == Tile.SHALLOW) continue
                val n = ny * w + nx
                val step = when {
                    roadTile[n] -> 0.4f // share existing roads
                    t == Tile.RIVER -> riverCost
                    t == Tile.HILL -> 4f
                    t == Tile.FOREST -> 2f
                    else -> 1f
                }
                val ng = g[cur] + step
                if (ng < g[n]) {
                    g[n] = ng
                    prev[n] = cur
                    open += ((ng + hcost(n)).toRawBits().toLong() shl 32) or n.toLong()
                }
            }
        }
        if (prev[to] < 0 && to != from) return null
        val path = ArrayList<Int>()
        var c = to
        while (c != -1) { path += c; c = prev[c] }
        return path.reversed().toIntArray()
    }

    private fun addRoad(tx: Int, ty: Int, to: String, riverCost: Float = 6f): Int {
        val path = route(cy * w + cx, ty * w + tx, riverCost) ?: return -1
        for (t in path) roadTile[t] = true
        roads += Road(path, to)
        return roads.lastIndex
    }

    fun plan(): Town {
        val has = inp::has
        val era = inp.era

        // 1. Anchors and roads.
        val center = anchor(cx, cy, 4)
        val districtAt = LinkedHashMap<District, Pair<Int, Int>>()
        for (d in District.entries) districtAt[d] = if (d == District.SANCTUARY) center else anchor(cx + d.dx, cy + d.dy, 3)
        val districtRoad = HashMap<District, Int>()
        for ((d, p) in districtAt) if (d != District.SANCTUARY) districtRoad[d] = addRoad(p.first, p.second, d.label)

        // Decree buildings take the ring between the districts, in the order they were decreed.
        val decreed = (inp.landmarks + inp.sites).sortedBy { it.projectId }
        val ringAt = ArrayList<Pair<Int, Int>>()
        decreed.forEachIndexed { i, _ ->
            val a = Math.toRadians(-90.0 + (i % 8) * 90.0 + (i / 4 % 2) * 45.0 + (i / 8) * 22.5)
            val r = 34 + (i / 8) * 8
            val p = anchor(cx + (r * cos(a)).toInt(), cy + (r * 1.2 * sin(a)).toInt(), 3)
            ringAt += p
            addRoad(p.first, p.second, decreed[i].title)
        }

        // Era 5 sites: a launch pad on the coast and the megastructure in the north.
        val coast = if (has("ROCKETRY") || "ROCKETRY" in inp.buildingTechProjects) coastSpot(0.6) else null
        if (coast != null) addRoad(coast.first, coast.second, "Launch Pad")
        val north = if (has("MEGASTRUCTURES") || "MEGASTRUCTURES" in inp.buildingTechProjects) anchor(cx, cy - 46, 4) else null
        if (north != null) addRoad(north.first, north.second, "Megastructure")

        val beauty = inp.beautyTier
        val roadType = if ((has("MASONRY") && has("WHEEL")) || has("CIVIL_ENGINEERING") || beauty >= 2) RoadType.STONE else RoadType.DIRT
        val woodenBridges = !has("MASONRY") && beauty < 2

        // 2. Grounds: the central plaza (and a Zen garden for a Minimalist people).
        val (scx, scy) = center
        if (has("MASONRY") || beauty >= 2) {
            // Beautify decrees widen the plaza.
            val e = if (beauty >= 2) 2 else 0
            grounds += Ground(GroundKind.PLAZA, scx - 5 - e, scy - 4 - e / 2, scx + 5 + e, scy + 4 + e / 2)
        }
        occupy(scx - 4, scy - 3, 9, 7)
        val minimalist = inp.scale == ScaleStyle.MINIMALIST
        if (minimalist && has("ARCHITECTURE")) {
            // The first quiet corner near the Sanctuary that roads and buildings leave free.
            val spot = listOf(8 to 6, -15 to 6, 8 to -11, -15 to -11, 10 to -3, -17 to -3, -4 to 8, -4 to -13, 14 to 10, -19 to 10)
                .map { (dx, dy) -> scx + dx to scy + dy }
                .firstOrNull { (x, y) -> free(x, y, 8, 6) }
            if (spot != null) {
                val (zx, zy) = spot
                grounds += Ground(GroundKind.ZEN_GARDEN, zx, zy, zx + 7, zy + 5)
                occupy(zx, zy, 8, 6)
                structures += Structure(Kind.ZEN_STONE, (zx + 2) * TILE_PX, (zy + 3) * TILE_PX, "Zen Garden", "Raked gravel and still stones, for a Minimalist people")
                structures += Structure(Kind.ZEN_STONE, (zx + 5) * TILE_PX, (zy + 4) * TILE_PX, "Zen Garden", "Raked gravel and still stones, for a Minimalist people", variant = 1)
            }
        }

        // 3. The Sanctuary itself.
        structures += if (has("MASONRY")) {
            Structure(Kind.TEMPLE, scx * TILE_PX + 2, (scy + 2) * TILE_PX, "Prophet's Sanctuary", "Where the Creator's decrees are heard", district = District.SANCTUARY)
        } else {
            Structure(Kind.STANDING_STONES, scx * TILE_PX + 2, (scy + 2) * TILE_PX, "Prophet's Sanctuary", "A ring of standing stones where the people gather", district = District.SANCTUARY)
        }
        if (has("FIRE_MASTERY") && !has("ELECTRICITY")) put(Kind.CAMPFIRE, scx - 6, scy + 1, 1, 1, "Sanctuary fire", "Kept burning since Fire Mastery")
        if (!minimalist && has("MASONRY")) {
            put(Kind.OBELISK, scx - 6, scy - 3, 1, 1, "Obelisk", "Monumental taste: tall stone for the people's pride")
            put(Kind.OBELISK, scx + 7, scy - 3, 1, 1, "Obelisk", "Monumental taste: tall stone for the people's pride")
        }

        // 4. District buildings by era.
        fun at(d: District) = districtAt.getValue(d)
        fun scaffoldFor(tech: String) = inp.buildingTechProjects[tech]
        fun techBuilding(tech: String, kind: Kind, d: District?, tx: Int, ty: Int, fw: Int, fh: Int, title: String, maxR: Int = 14, hills: Boolean = false): Structure? {
            val name = TechCatalog.byId[tech]?.name ?: tech
            return when {
                has(tech) -> put(kind, tx, ty, fw, fh, title, "From $name (Era ${TechCatalog.byId[tech]?.era})", district = d, maxR = maxR, hills = hills)
                scaffoldFor(tech) != null -> put(kind, tx, ty, fw, fh, "$title (rising)", "The people are building it as they research $name", projectId = scaffoldFor(tech), scaffold = true, district = d, maxR = maxR, hills = hills)
                else -> null
            }
        }
        run {
            val (x, y) = at(District.RESEARCH_HUB)
            val (kind, title) = when {
                has("MODERN_PHYSICS") -> Kind.LAB to "Research Laboratory"
                has("UNIVERSITIES") -> Kind.UNIVERSITY to "University"
                has("WRITING") -> Kind.SCROLL_HALL to "Hall of Scrolls"
                else -> Kind.THINKERS_TENT to "Thinkers' Tent"
            }
            put(kind, x, y, 4, 3, title, "Where research and theory happen", district = District.RESEARCH_HUB)
            if (has("COMPUTING") || scaffoldFor("COMPUTING") != null) {
                val towers = 2 + listOf("ELECTRONICS", "INFORMATION_THEORY", "SOFTWARE_ENGINEERING", "COMPUTER_NETWORKS", "ROBOTICS", "MACHINE_LEARNING", "ARTIFICIAL_INTELLIGENCE").count(has)
                for (i in 0 until if (has("COMPUTING")) towers else 1) {
                    techBuilding("COMPUTING", Kind.SERVER_TOWER, District.RESEARCH_HUB, x - 6 + (i % 4) * 2, y + 5 + (i / 4) * 4, 1, 1, "Computing Hub server")
                }
            }
            techBuilding("ASTRONOMY", Kind.OBSERVATORY, District.RESEARCH_HUB, x - 8, y - 8, 3, 2, "Observatory", maxR = 18, hills = true)
        }
        run {
            val (x, y) = at(District.ARCHIVE)
            // Phase 6A: the Knowledge Archive evolves in place into the Grand Library; it is never duplicated.
            val grand = inp.civic.work(com.deanxworld.domain.model.CivicKey.GRAND_LIBRARY)
            val (title, detail) = when {
                grand?.established == true -> "Grand Library" to "Institutional Memory: the people's breakthroughs, works and lessons from failure"
                grand != null -> "Great Library" to "Expanding into the Grand Library"
                else -> "Great Library" to "The Knowledge Archive"
            }
            if (has("ARCHIVES") || grand?.established == true) put(Kind.LIBRARY, x, y, 4, 3, title, detail, variant = if (has("PRINTING") || grand?.established == true) 1 else 0, district = District.ARCHIVE)
                ?.let { lib -> structures[structures.lastIndex] = lib.copy(civicKey = "LIBRARY", projectId = grand?.takeIf { !it.established }?.projectId) }
            else put(Kind.CAIRN, x, y, 2, 2, "Memory Cairn", "Stories kept by the Observers", district = District.ARCHIVE)
                ?.let { c -> structures[structures.lastIndex] = c.copy(civicKey = "LIBRARY") }
        }
        run {
            val (x, y) = at(District.MAKER_YARDS)
            if (has("STONE_TOOLS")) put(Kind.WORKBENCH, x, y + 2, 2, 1, "Workbench", "Where Makers shape tools", district = District.MAKER_YARDS)
            techBuilding("POTTERY_KILNS", Kind.KILN, District.MAKER_YARDS, x - 4, y - 2, 2, 2, "Kiln")
            techBuilding("METALLURGY", Kind.FORGE, District.MAKER_YARDS, x + 4, y - 2, 2, 2, "Forge")
            techBuilding("STEAM_POWER", Kind.STEAM_WORKS, District.MAKER_YARDS, x, y - 5, 3, 3, "Steam Works")
            techBuilding("ELECTRIC_MOTORS", Kind.WORKSHOP, District.MAKER_YARDS, x + 6, y + 3, 4, 3, "Modern Workshop")
            techBuilding("FUSION_POWER", Kind.FUSION_PLANT, District.MAKER_YARDS, x + 12, y - 6, 4, 4, "Fusion Plant", maxR = 18)
        }
        run {
            val (x, y) = at(District.PROTOTYPE_AREA)
            if (has("STEEL_CONSTRUCTION")) put(Kind.TEST_STAND, x, y, 3, 2, "Steel Test Stand", "Prototypes are tried here", district = District.PROTOTYPE_AREA)
            else put(Kind.TEST_FRAME, x, y, 3, 2, "Test Frame", "Prototypes are tried here", district = District.PROTOTYPE_AREA)
        }
        // Mills and waterwheels arrive with Mechanics.
        if (has("MECHANICS") || scaffoldFor("MECHANICS") != null) {
            for (i in 0 until if (has("MECHANICS")) 3 else 1) {
                val a = Math.toRadians(200.0 + i * 50.0)
                val s = techBuilding("MECHANICS", Kind.WINDMILL, null, cx + (40 * cos(a)).toInt(), cy + (40 * sin(a)).toInt(), 2, 2, "Windmill", maxR = 16)
                if (s != null && has("MECHANICS")) {
                    val fx = s.x / TILE_PX + 2
                    val fy = s.y / TILE_PX - 2
                    if (free(fx, fy, 6, 4)) { grounds += Ground(GroundKind.FIELD, fx, fy, fx + 5, fy + 3); occupy(fx, fy, 6, 4) }
                }
            }
            if (has("MECHANICS")) waterwheel(at(District.MAKER_YARDS))
        }

        // 5. Era 5: rockets and the megastructure.
        if (coast != null) {
            techBuilding("ROCKETRY", Kind.LAUNCHPAD, null, coast.first, coast.second, 4, 3, "Launch Pad")
        }
        if (north != null) {
            val tech = if (has("MEGASTRUCTURES")) "SPACE_ELEVATOR" else "MEGASTRUCTURES"
            val built = has("MEGASTRUCTURES")
            val pid = inp.buildingTechProjects[tech]
            put(
                Kind.MEGASTRUCTURE, north.first, north.second, 6, 4,
                if (built) "Megastructure" else "Megastructure (rising)",
                if (built) "From Megastructures (Era 5)" + if (has("SPACE_ELEVATOR")) " · the Space Elevator climbs from it" else "" else "Scaffolding rises as the people research Megastructures",
                projectId = if (built) pid else inp.buildingTechProjects["MEGASTRUCTURES"],
                variant = if (has("SPACE_ELEVATOR")) 1 else 0, scaffold = !built, maxR = 18,
            )
        }

        // 6. The Creator's decrees: sites under scaffolding, then permanent landmarks.
        decreed.forEachIndexed { i, d ->
            val (x, y) = ringAt[i]
            val done = d.builtAtWorldMs != null
            put(
                if (done) Kind.LANDMARK else Kind.SITE, x, y, 5, 4, d.title,
                if (done) "Raised by decree · completed ${TimeScale.formatWorld(d.builtAtWorldMs!!)}" + (d.styleFlavor?.let { " · built in a $it style" } ?: "")
                else "Being built by decree",
                projectId = d.projectId, variant = (Hash.ofString(d.title) and 0x7FFFFFFF).toInt(), scaffold = !done, maxR = 10, pad = 1,
            )
        }

        val heritage = inp.civic.established(com.deanxworld.domain.model.CivicKey.HERITAGE_ZONE)
        // 7. Homes along the roads, upgraded as the people grow.
        val tiers = listOf(
            true, inp.era >= 1 || has("SHELTER") && has("MASONRY"), has("MASONRY") && has("ARCHITECTURE"),
            has("STEEL_CONSTRUCTION") || has("ELECTRICITY"), has("ELECTRONICS"), has("SPACE_HABITATS") || has("FUSION_POWER"),
        )
        val topTier = tiers.lastIndexOf(true)
        val upgradeShare = (0.3f + inp.avgLevel / 50f + inp.architects * 0.03f + inp.years / 400f).coerceIn(0.3f, 1f)
        val homeKinds = arrayOf(Kind.HUT, Kind.COTTAGE, Kind.STONE_HOUSE, Kind.TOWNHOUSE, Kind.SOLAR_HOUSE, Kind.ECO_TOWER)
        val homeNames = arrayOf("Hut", "Timber Cottage", "Stone House", "Townhouse", "Solar House", "Garden Tower")
        val homes = (inp.population / 5).coerceIn(4, 80)
        var placed = 0
        var step = 3
        val mainRoads = (0 until roads.size).toList()
        outer@ while (placed < homes && step < 60) {
            for (ri in mainRoads) {
                val r = roads[ri]
                if (step >= r.tiles.size) continue
                val t = r.tiles[step]
                val side = if ((step / 2) % 2 == 0) 1 else -1
                // Perpendicular offset from the road direction.
                val nxt = r.tiles[min(step + 1, r.tiles.size - 1)]
                val horiz = abs(nxt % w - t % w) > 0
                val hx = t % w + if (horiz) 0 else side * 2
                val hy = t / w + if (horiz) side * 2 else 0
                val hsh = Hash.unit(map.seed, placed, 77)
                val tier = if (hsh < upgradeShare || topTier == 0) topTier else topTier - 1
                val tierK = if (tier == 5 && hsh > 0.12f) 4 else tier // garden towers stay rare
                val fw = 2
                val fh = 2
                if (free(hx - 1, hy - 1, fw, fh)) {
                    occupy(hx - 1, hy - 1, fw, fh)
                    // Phase 6A: the Heritage Zone keeps the first home exactly as the first people built it.
                    val keep = placed == 0 && heritage
                    structures += Structure(
                        if (keep) Kind.HUT else homeKinds[tierK], (hx - 1) * TILE_PX + fw * TILE_PX / 2, (hy - 1 + fh) * TILE_PX,
                        if (keep) "Heritage Hut" else homeNames[tierK],
                        if (keep) "The oldest home on the island, protected in the Heritage Zone" else "Home of a household of the people",
                        road = ri, roadPos = step, variant = placed, heritage = keep,
                        civicKey = if (keep) "HERITAGE_ZONE" else null,
                    )
                    placed++
                    if (placed >= homes) break@outer
                }
            }
            step += 2
        }

        // Storytellers dedicate every landmark once the island has been beautified.
        if (beauty >= 1) for (lm in structures.filter { it.kind == Kind.LANDMARK }.toList()) {
            val lx = lm.x / TILE_PX
            val ly = lm.y / TILE_PX
            for (dx in listOf(-3, 3)) put(Kind.FLOWERS, lx + dx, ly, 1, 1, "Dedication garden", "Planted when the Storytellers dedicated ${lm.title}", maxR = 2)
        }

        // 8. Civic Planners and Architects beautify the town: parks, fountains, gardens, boulevards.
        val baseParks = if (has("CIVIC_PLANNING")) (inp.civicPlanners / 3 + inp.civicLevel / 150 + inp.years / 15).coerceIn(1, 14) else if (has("GATHERINGS")) 1 else 0
        val parks = baseParks + 2 * beauty
        for (i in 0 until parks) {
            val a = Math.toRadians(30.0 + i * 137.5)
            val r = 12 + (i * 7) % 22
            val px = cx + (r * cos(a)).toInt()
            val py = cy + (r * 1.15 * sin(a)).toInt()
            val p = spot(px, py, 4, 4, 8) ?: continue
            occupy(p.first, p.second, 4, 4)
            grounds += Ground(GroundKind.PARK_LAWN, p.first, p.second, p.first + 3, p.second + 3)
            val (road, pos) = nearestRoad(p.first + 2, p.second + 2)
            val center = (p.first * TILE_PX + 8) to ((p.second + 2) * TILE_PX + 4)
            val fountain = (has("MASONRY") || beauty >= 3) && (i % 2 == 0 || beauty >= 3)
            structures += Structure(
                if (fountain) Kind.FOUNTAIN else Kind.PARK, center.first, center.second,
                if (fountain) "Fountain Park" else "Park",
                if (i >= baseParks) "Planted by every role for the Creator's Beautify decree" else "Laid out by Civic Planners for the people's rest",
                road = road, roadPos = pos,
            )
            structures += Structure(Kind.TREE, p.first * TILE_PX + 2, p.second * TILE_PX + 6, "Park tree", variant = i)
            structures += Structure(Kind.TREE, p.first * TILE_PX + 14, (p.second + 3) * TILE_PX + 2, "Park tree", variant = i + 1)
            structures += Structure(Kind.BENCH, p.first * TILE_PX + 13, p.second * TILE_PX + 5, "Bench")
            if (!minimalist && has("ARCHITECTURE") && i % 3 == 1) {
                structures += Structure(Kind.STATUE, p.first * TILE_PX + 4, (p.second + 4) * TILE_PX - 1, "Statue", "Monumental taste: a hero of the people in stone")
            }
        }
        val gardens = (if (has("CIVIC_PLANNING")) inp.architects + parks else 0) + beauty * 8
        for (i in 0 until min(gardens, 24 + beauty * 12)) {
            val h0 = houses().getOrNull((i * 5) % max(1, houses().size)) ?: break
            put(Kind.FLOWERS, h0.x / TILE_PX + 2, h0.y / TILE_PX, 1, 1, "Garden", "Planted by Architects and Civic Planners", maxR = 3)
        }
        // Tree-lined boulevards once planners and architecture exist.
        val boulevards = (has("CIVIC_PLANNING") && has("ARCHITECTURE") && inp.civicPlanners > 0) || beauty >= 1
        val avenue = 34 + 16 * beauty
        // Streetlights and power lines with electricity; conduits with networks.
        // Engineers light the ways: oil lanterns before Electricity, after a third Beautify decree.
        val lights = has("ELECTRICITY") || beauty >= 3
        val poles = has("ELECTRIC_GRID") || has("ELECTRICITY")
        roads.forEachIndexed { ri, r ->
            var lastPole: Structure? = null
            for (i in 4 until r.tiles.size step 3) {
                val t = r.tiles[i]
                val nxt = r.tiles[min(i + 1, r.tiles.size - 1)]
                val horiz = abs(nxt % w - t % w) > 0
                val ox = if (horiz) 0 else 1
                val oy = if (horiz) 1 else 0
                val x = t % w
                val y = t / w
                if (boulevards && i % 3 == 1 && i < avenue && free(x - ox, y - oy, 1, 1)) {
                    occupy(x - ox, y - oy, 1, 1)
                    structures += Structure(Kind.TREE, (x - ox) * TILE_PX + 2, (y - oy) * TILE_PX + 4, "Boulevard tree", "Civic Planners line the roads with trees", variant = i)
                }
                if (lights && i % 6 == 4 && i < 40 + 12 * beauty && free(x + ox, y + oy, 1, 1)) {
                    occupy(x + ox, y + oy, 1, 1)
                    val electric = has("ELECTRICITY")
                    structures += Structure(
                        Kind.STREETLIGHT, (x + ox) * TILE_PX + 2, (y + oy) * TILE_PX + 4,
                        if (electric) "Streetlight" else "Lantern",
                        if (electric) "From Electricity (Era 3)" else "Oil lantern set by Engineers for the Beautify decree",
                    )
                }
                if (poles && i % 6 == 1 && free(x - ox * 2, y - oy * 2, 1, 1)) {
                    occupy(x - ox * 2, y - oy * 2, 1, 1)
                    val pole = Structure(Kind.POWER_POLE, (x - ox * 2) * TILE_PX + 2, (y - oy * 2) * TILE_PX + 4, "Power line", "From ${if (has("ELECTRIC_GRID")) "Electric Grid" else "Electricity"} (Era 3)")
                    structures += pole
                    lastPole?.let { wires += listOf(it.x.toFloat(), it.y - 7f, pole.x.toFloat(), pole.y - 7f) }
                    lastPole = pole
                }
            }
        }
        val conduits = if (has("COMPUTER_NETWORKS")) districtRoad.values.filter { it >= 0 } else emptyList()

        // Grand arch on the main road for a Monumental people.
        if (!minimalist && has("ARCHITECTURE")) {
            roads.firstOrNull()?.let { r -> if (r.tiles.size > 8) { val t = r.tiles[7]; structures += Structure(Kind.ARCH, (t % w) * TILE_PX + 2, (t / w) * TILE_PX + 6, "Grand Arch", "Monumental taste: a gateway for the Creator's people", road = 0, roadPos = 7) } }
        }

        // Wild trees scatter the forests (drawn as sprites so the canopy overlaps).
        for (y in 0 until h step 3) for (x in 0 until w step 3) {
            if (map[x, y] != Tile.FOREST || used[y * w + x] || roadTile[y * w + x]) continue
            if (Hash.unit(map.seed, x, y) < 0.55f) structures += Structure(Kind.TREE, x * TILE_PX + 2 + (Hash.unit(map.seed, y, x) * 4).toInt(), y * TILE_PX + 4, "Forest", variant = x * 31 + y)
        }

        // 9. Phase 6A: towns and civic buildings. They come after everything else, so nothing that
        // stood before ever moves; forest trees make way for them.
        anchors = districtAt
        val zones = civicTowns(districtAt.values.toList() + ringAt, topTier, homeKinds, homeNames, heritage)
        // 10. Phase 7: transport comes last of all, so no town, road or landmark shifts for it.
        val transport = transport(zones, center)

        // Bridges: each run of road over a river becomes one tappable bridge.
        val seenBridge = HashSet<Int>()
        for ((ri, r) in roads.withIndex()) {
            var i = 0
            while (i < r.tiles.size) {
                if (map[r.tiles[i] % w, r.tiles[i] / w] != Tile.RIVER) { i++; continue }
                var j = i
                while (j + 1 < r.tiles.size && map[r.tiles[j + 1] % w, r.tiles[j + 1] / w] == Tile.RIVER) j++
                val mid = r.tiles[(i + j) / 2]
                if (seenBridge.add(mid)) {
                    structures += Structure(
                        Kind.BRIDGE, (mid % w) * TILE_PX + 2, (mid / w) * TILE_PX + 4,
                        if (woodenBridges) "Wooden Bridge" else "Stone Bridge",
                        if (woodenBridges) "Logs lashed across the river" else "Masonry arches over the river",
                        road = ri, roadPos = (i + j) / 2,
                    )
                }
                i = j + 1
            }
        }
        // Phase 7: town links get bridges of their own wherever they leave the old roads over a river.
        transport?.links?.forEach { r ->
            var i = 0
            while (i < r.tiles.size) {
                if (map[r.tiles[i] % w, r.tiles[i] / w] != Tile.RIVER) { i++; continue }
                var j = i
                while (j + 1 < r.tiles.size && map[r.tiles[j + 1] % w, r.tiles[j + 1] / w] == Tile.RIVER) j++
                val mid = r.tiles[(i + j) / 2]
                if (seenBridge.none { abs(it % w - mid % w) + abs(it / w - mid / w) <= 2 } && seenBridge.add(mid)) {
                    structures += Structure(
                        Kind.BRIDGE, (mid % w) * TILE_PX + 2, (mid / w) * TILE_PX + 4,
                        if (transport.tier >= 2) "Stone Road Bridge" else "Cart Bridge",
                        "Carries the road from ${r.to} across the river",
                    )
                }
                i = j + 1
            }
        }
        // Phase 8A: free will goes last, over everything the town already is, inside the safety masks.
        val freeWill = CreationPlacer(map, used, roadTile, structures, districtAt, zones, transport, inp.creations, inp.terrain).place()
        tagRemodels()
        return Town(map, inp, roads, roadType, woodenBridges, structures.sortedBy { it.y }, grounds, wires.toFloatArray(), conduits, districtAt, districtRoad, zones, transport, freeWill)
    }

    private fun houses() = structures.filter { it.kind.ordinal <= Kind.ECO_TOWER.ordinal }

    /** Phase 6A: lays out each civic work in the order the people proposed it, so earlier towns never move. */
    private var anchors: Map<District, Pair<Int, Int>> = emptyMap()
    private fun at(d: District): Pair<Int, Int> = anchors[d] ?: (cx to cy)

    private fun civicTowns(
        avoid: List<Pair<Int, Int>>, topTier: Int, homeKinds: Array<Kind>, homeNames: Array<String>, heritage: Boolean,
    ): Map<com.deanxworld.domain.model.CivicKey, Pair<Int, Int>> {
        val civic = inp.civic
        val zones = LinkedHashMap<com.deanxworld.domain.model.CivicKey, Pair<Int, Int>>()
        if (civic.works.isEmpty()) return zones
        val firstCivic = structures.size
        val taken = ArrayList(avoid)
        for (wk in civic.works.sortedWith(compareBy({ it.proposedAtWorldMs }, { it.key.ordinal }))) {
            val rising = !wk.established
            fun homes(at: Pair<Int, Int>, n: Int, label: String) {
                if (rising) return
                var k = 0
                for (i in 0 until n * 3) {
                    if (k >= n) break
                    val a = Math.toRadians(20.0 + i * 47.0)
                    val r = 5 + (i % 3) * 2
                    val tier = (topTier - (i % 4 / 3)).coerceAtLeast(0)
                    val tk = if (tier == 5 && i % 5 != 0) 4 else tier
                    put(homeKinds[tk], at.first + (r * cos(a)).toInt(), at.second + (r * sin(a)).toInt(), 2, 2, homeNames[tk], "A home in $label", variant = 700 + i, maxR = 3)
                        ?.let { k++ }
                }
            }
            if (wk.key.isTransport) continue // Phase 7: laid out afterwards, in transport()
            if (wk.key.isFacility) { facility(wk, rising)?.let { zones[wk.key] = it }; continue }
            when (wk.key) {
                com.deanxworld.domain.model.CivicKey.GRAND_LIBRARY -> {} // evolves the Knowledge Archive in place
                com.deanxworld.domain.model.CivicKey.HERITAGE_ZONE -> {
                    // The museum stands by the oldest windmill; the first monument and stones are protected.
                    val mill = structures.indexOfFirst { it.kind == Kind.WINDMILL }
                    val near = if (mill >= 0) structures[mill].x / TILE_PX to structures[mill].y / TILE_PX else cx + 12 to cy + 10
                    put(Kind.MUSEUM, near.first + 5, near.second, 5, 4, "National Museum", "Keeps the tools, scrolls and stories of every era",
                        projectId = wk.projectId, scaffold = rising, maxR = 16, pad = 1)?.let { m ->
                        structures[structures.lastIndex] = m.copy(civicKey = wk.key.name)
                        zones[wk.key] = m.x / TILE_PX to m.y / TILE_PX
                        if (!rising) {
                            put(Kind.STANDING_STONES, m.x / TILE_PX - 5, m.y / TILE_PX + 2, 3, 2, "The First Stones", "Raised in the Primordial era, kept by the Heritage Zone", maxR = 6)
                                ?.let { st -> structures[structures.lastIndex] = st.copy(heritage = true, civicKey = wk.key.name) }
                        }
                    }
                    if (!rising) {
                        if (mill >= 0) structures[mill] = structures[mill].copy(title = "Heritage Windmill", detail = "The first windmill, protected in the Heritage Zone", heritage = true, civicKey = wk.key.name)
                        val first = structures.withIndex().filter { it.value.kind == Kind.LANDMARK }.minByOrNull { it.value.projectId ?: Long.MAX_VALUE }
                            ?: structures.withIndex().firstOrNull { it.value.kind == Kind.OBELISK }
                        first?.let { (i, lm) -> structures[i] = lm.copy(heritage = true) }
                    }
                }
                else -> {
                    val at = zoneFor(wk.key, taken) ?: continue
                    taken += at
                    zones[wk.key] = at
                    // Phase 6A: modern engineers bridge the river rather than walk around it.
                    addRoad(at.first, at.second, wk.name, riverCost = CIVIC_RIVER_COST)
                    val (x, y) = at
                    when (wk.key) {
                        com.deanxworld.domain.model.CivicKey.PORT_TOWN -> {
                            val pier = shoreNear(x, y)
                            if (pier != null) put(Kind.HARBOR, pier.first, pier.second, 5, 3, "Harbor", "Fishing boats and trade for Port Town", projectId = wk.projectId, scaffold = rising, maxR = 4)
                                ?.let { structures[structures.lastIndex] = it.copy(civicKey = wk.key.name) }
                            if (!rising) grounds += Ground(GroundKind.PLAZA, x - 3, y - 2, x + 3, y + 2)
                            homes(at, 7, "Port Town")
                        }
                        com.deanxworld.domain.model.CivicKey.TECH_DISTRICT -> {
                            put(Kind.UNIVERSITY, x, y, 4, 3, "Tech University", "Where the island's engineers and scholars train", projectId = wk.projectId, scaffold = rising, maxR = 6)
                                ?.let { structures[structures.lastIndex] = it.copy(civicKey = wk.key.name) }
                            if (!rising) {
                                put(Kind.LAB, x + 6, y + 1, 4, 3, "Innovation Lab", "Prototypes are designed here", maxR = 6)
                                for (i in 0 until 3) put(Kind.SERVER_TOWER, x - 5 + i * 2, y + 5, 1, 1, "Data center", "The district's computers", maxR = 3)
                            }
                            homes(at, 5, "the Tech & University District")
                        }
                        com.deanxworld.domain.model.CivicKey.RESIDENTIAL_PARKS -> {
                            if (!rising) {
                                val p = spot(x, y, 6, 5, 6)
                                if (p != null) {
                                    occupy(p.first, p.second, 6, 5)
                                    grounds += Ground(GroundKind.PARK_LAWN, p.first, p.second, p.first + 5, p.second + 4)
                                    val (road, pos) = nearestRoad(p.first + 3, p.second + 2)
                                    structures += Structure(Kind.FOUNTAIN, p.first * TILE_PX + 12, (p.second + 3) * TILE_PX, "Commons Fountain", "The heart of the Residential & Parks District", road = road, roadPos = pos, civicKey = wk.key.name)
                                    structures += Structure(Kind.TREE, p.first * TILE_PX + 3, p.second * TILE_PX + 6, "Park tree", variant = 900)
                                    structures += Structure(Kind.TREE, (p.first + 5) * TILE_PX, (p.second + 4) * TILE_PX, "Park tree", variant = 901)
                                    structures += Structure(Kind.BENCH, p.first * TILE_PX + 18, p.second * TILE_PX + 5, "Bench")
                                }
                            } else {
                                put(Kind.FOUNTAIN, x, y, 2, 2, "Commons Fountain", "Civic Planners are laying out homes and parks", projectId = wk.projectId, scaffold = true, maxR = 6)
                                    ?.let { structures[structures.lastIndex] = it.copy(civicKey = wk.key.name) }
                            }
                            homes(at, 10, "the Residential & Parks District")
                        }
                        com.deanxworld.domain.model.CivicKey.CAPITOL -> {
                            val form = civic.form
                            put(Kind.SEAT, x, y, 5, 4, form?.seat ?: wk.name, "The Seat of Government" + (civic.leader?.let { " · $it presides" } ?: ""),
                                projectId = wk.projectId, scaffold = rising, maxR = 6, pad = 1)?.let { st ->
                                structures[structures.lastIndex] = st.copy(motif = form?.motif, tier = 2, civicKey = wk.key.name)
                            }
                            if (!rising) {
                                grounds += Ground(GroundKind.PLAZA, x - 5, y + 2, x + 5, y + 5)
                                if (form == com.deanxworld.domain.model.GovernmentForm.MONARCHY) {
                                    put(Kind.STATUE, x - 5, y + 1, 1, 1, "Royal statue", "The Crown's founders in stone", maxR = 2)
                                    put(Kind.STATUE, x + 5, y + 1, 1, 1, "Royal statue", "The Crown's founders in stone", maxR = 2)
                                } else {
                                    put(Kind.FLOWERS, x - 4, y + 1, 1, 1, "Capitol garden", maxR = 2)
                                    put(Kind.FLOWERS, x + 4, y + 1, 1, 1, "Capitol garden", maxR = 2)
                                }
                            }
                            homes(at, 3, "the Capitol District")
                        }
                        else -> {}
                    }
                }
            }
        }
        // Forest trees make way for the new towns and their roads.
        val keep = structures.filterIndexed { i, st ->
            i >= firstCivic || st.kind != Kind.TREE || st.title != "Forest" ||
                (st.x / TILE_PX).let { tx -> (st.y / TILE_PX).let { ty -> !map.inside(tx, ty) || (!used[ty * w + tx] && !roadTile[ty * w + tx]) } }
        }
        structures.clear(); structures.addAll(keep)
        return zones
    }

    /** Open land for a new town: away from the old districts, ports by the sea, the tech district across a river. */
    private fun zoneFor(key: com.deanxworld.domain.model.CivicKey, taken: List<Pair<Int, Int>>): Pair<Int, Int>? {
        val cands = ArrayList<Pair<Int, Int>>()
        for (y in 6 until h - 6 step 3) for (x in 6 until w - 6 step 3) {
            val d = kotlin.math.hypot((x - cx).toDouble(), (y - cy) / 1.2)
            if (d < 22 || d > 72) continue
            if (taken.any { abs(it.first - x) + abs(it.second - y) < 18 }) continue
            if (!free(x - 4, y - 3, 9, 7)) continue
            cands += x to y
        }
        if (cands.isEmpty()) return null
        fun dist(p: Pair<Int, Int>) = abs(p.first - cx) + abs(p.second - cy)
        return when (key) {
            com.deanxworld.domain.model.CivicKey.PORT_TOWN ->
                cands.filter { (x, y) -> seaWithin(x, y, 8) }.minByOrNull(::dist) ?: cands.maxByOrNull(::dist)
            com.deanxworld.domain.model.CivicKey.TECH_DISTRICT ->
                // The nearest spot whose road really has to bridge the river.
                cands.filter { (x, y) -> crossesRiver(x, y) }.sortedBy(::dist).take(12).firstOrNull { (x, y) ->
                    route(cy * w + cx, y * w + x, CIVIC_RIVER_COST)?.any { t -> map[t % w, t / w] == Tile.RIVER } == true
                } ?: cands.minByOrNull(::dist)
            else -> cands.minByOrNull(::dist)
        }
    }

    private fun seaWithin(x: Int, y: Int, r: Int): Boolean {
        for (dy in -r..r) for (dx in -r..r) if (map[x + dx, y + dy] == Tile.SHALLOW) return true
        return false
    }

    /** Whether the way from the Sanctuary to (x, y) has to cross the river. */
    private fun crossesRiver(x: Int, y: Int): Boolean {
        val n = 2 * max(abs(x - cx), abs(y - cy))
        for (i in 1 until n) {
            val tx = cx + (x - cx) * i / n
            val ty = cy + (y - cy) * i / n
            // Rivers are one tile wide and may run diagonally: look at the 4-neighbourhood too.
            if (map[tx, ty] == Tile.RIVER || map[tx + 1, ty] == Tile.RIVER || map[tx, ty + 1] == Tile.RIVER) return true
        }
        return false
    }

    /** Sand by the water near (x, y), for a harbor. */
    private fun shoreNear(x: Int, y: Int): Pair<Int, Int>? {
        for (r in 0..10) for (dy in -r..r) for (dx in -r..r) {
            if (max(abs(dx), abs(dy)) != r) continue
            val tx = x + dx
            val ty = y + dy
            if (map[tx, ty] == Tile.SAND && (map[tx, ty + 1] == Tile.SHALLOW || map[tx + 1, ty] == Tile.SHALLOW || map[tx - 1, ty] == Tile.SHALLOW)) return tx to ty
        }
        return null
    }

    /** The last open land before the sea, heading out from the centre at [angle] turns. */
    private fun coastSpot(turns: Double): Pair<Int, Int> {
        val a = turns * 2 * Math.PI
        var last = cx to cy
        for (r in 0 until 120) {
            val x = cx + (r * cos(a)).toInt()
            val y = cy + (r * 1.2 * sin(a)).toInt()
            if (!map.inside(x, y)) break
            if (map[x, y] == Tile.SHALLOW || map[x, y] == Tile.DEEP) break
            if (free(x - 2, y - 2, 5, 4)) last = x to y
        }
        return last
    }

    /**
     * Phase 6B: facilities fit the land as it already is (the terrain from the seed never changes):
     * the dam sits on an existing river tile, the reactor by the coast, the water plant beside the
     * river, the hospital by the research hub; the Data Center grows out of the Computing Hub's own
     * server towers, never a second set of them. The AI and Cloud Archive live inside the Data Center.
     */
    private fun facility(wk: CivicTown.Work, rising: Boolean): Pair<Int, Int>? {
        val key = wk.key
        fun tag(s: Structure?) = s?.let { st -> structures[structures.lastIndex] = st.copy(civicKey = key.name); st.x / TILE_PX to st.y / TILE_PX }
        return when (key) {
            com.deanxworld.domain.model.CivicKey.DATA_CENTER -> {
                val racks = structures.withIndex().filter { it.value.kind == Kind.SERVER_TOWER && it.value.district == District.RESEARCH_HUB }
                for ((n, iv) in racks.withIndex()) {
                    structures[iv.index] = iv.value.copy(
                        title = if (rising) "Computing Hub server" else "Data Center rack",
                        detail = if (rising) "Expanding into the Data Center: cooling loops going in" else "The Computing Hub, grown into the island's Data Center",
                        projectId = if (rising && n == 0) wk.projectId else iv.value.projectId,
                        civicKey = if (n == 0) key.name else iv.value.civicKey,
                    )
                }
                val first = racks.firstOrNull()?.value ?: return null
                tag(put(Kind.COOLING_UNIT, first.x / TILE_PX + 2, first.y / TILE_PX - 2, 2, 2, "Data Center cooling plant",
                    "Chilled-water loops that keep the racks from overheating", projectId = wk.projectId, scaffold = rising, maxR = 6))
            }
            com.deanxworld.domain.model.CivicKey.ISLAND_AI, com.deanxworld.domain.model.CivicKey.CLOUD_ARCHIVE -> {
                if (rising) return null
                val i = structures.indexOfFirst { it.kind == Kind.SERVER_TOWER && it.district == District.RESEARCH_HUB && it.civicKey != com.deanxworld.domain.model.CivicKey.DATA_CENTER.name && it.civicKey == null }
                if (i < 0) return null
                val st = structures[i]
                structures[i] = st.copy(
                    title = if (key == com.deanxworld.domain.model.CivicKey.ISLAND_AI) "The Island's Own AI" else "Cloud Archive",
                    detail = if (key == com.deanxworld.domain.model.CivicKey.ISLAND_AI) "Trained by the island's engineers; it trims prototype waste"
                    else "The Library, digitized: every lesson and work, island-wide, instantly",
                    civicKey = key.name,
                )
                st.x / TILE_PX to st.y / TILE_PX
            }
            com.deanxworld.domain.model.CivicKey.HYDRO_DAM -> {
                val site = damSite() ?: return null
                structures += Structure(
                    Kind.DAM, site.first * TILE_PX + 2, (site.second + 1) * TILE_PX, "Hydroelectric Dam",
                    if (rising) "Engineers are damming the river" else "Turbines in the river's own channel feed the grid",
                    projectId = wk.projectId, scaffold = rising, civicKey = key.name,
                )
                site
            }
            com.deanxworld.domain.model.CivicKey.NUCLEAR_PLANT -> {
                val at = coastSite() ?: return null
                addRoad(at.first, at.second, wk.name, riverCost = CIVIC_RIVER_COST)
                tag(put(Kind.NUCLEAR_PLANT, at.first, at.second, 5, 4, "Nuclear Power Plant", "Cooled by the sea; the grid's backbone",
                    projectId = wk.projectId, scaffold = rising, maxR = 6, pad = 1))
            }
            com.deanxworld.domain.model.CivicKey.WATER_PLANT -> {
                val near = riverBank(at(District.MAKER_YARDS)) ?: at(District.MAKER_YARDS)
                tag(put(Kind.WATER_PLANT, near.first, near.second, 4, 3, "Water Treatment & Recycling Plant",
                    "Clean water for homes, and cooling water for the island's machines", projectId = wk.projectId, scaffold = rising, maxR = 10))
            }
            com.deanxworld.domain.model.CivicKey.TEACHING_HOSPITAL -> {
                val (x, y) = at(District.RESEARCH_HUB)
                tag(put(Kind.HOSPITAL, x + 9, y - 3, 5, 4, "Teaching Hospital", "Physicians heal and train here; Life Scientists study beside them",
                    projectId = wk.projectId, scaffold = rising, maxR = 16, pad = 1))
            }
            else -> null
        }
    }

    /** A straight stretch of existing river, away from roads and the town centre. */
    private fun damSite(): Pair<Int, Int>? {
        var best: Pair<Int, Int>? = null
        var bestScore = Int.MIN_VALUE
        for (y in 2 until h - 2) for (x in 2 until w - 2) {
            if (map[x, y] != Tile.RIVER || roadTile[y * w + x]) continue
            if (structures.any { it.kind == Kind.WATERWHEEL && abs(it.x / TILE_PX - x) + abs(it.y / TILE_PX - y) < 4 }) continue
            if (!(buildable(x - 1, y) && buildable(x + 1, y)) && !(buildable(x, y - 1) && buildable(x, y + 1))) continue
            val d = abs(x - cx) + abs(y - cy)
            if (d < 18 || d > 80) continue
            // Upstream: the farther from the sea the better, but within reach of the town.
            var sea = 99
            for (r in 1..12) if (seaWithin(x, y, r)) { sea = r; break }
            val score = sea * 4 - d
            if (score > bestScore) { bestScore = score; best = x to y }
        }
        return best
    }

    private fun coastSite(): Pair<Int, Int>? {
        var best: Pair<Int, Int>? = null
        var bestD = -1
        for (y in 6 until h - 6 step 2) for (x in 6 until w - 6 step 2) {
            val d = abs(x - cx) + abs(y - cy)
            if (d < 26 || d > 75) continue
            if (!seaWithin(x, y, 6) || !free(x - 3, y - 2, 7, 6)) continue
            if (d > bestD) { bestD = d; best = x to y }
        }
        return best
    }

    private fun riverBank(near: Pair<Int, Int>): Pair<Int, Int>? {
        var best: Pair<Int, Int>? = null
        var bestD = Int.MAX_VALUE
        for (y in 2 until h - 2) for (x in 2 until w - 2) {
            if (map[x, y] != Tile.RIVER) continue
            for ((dx, dy) in listOf(3 to 0, -4 to 0, 0 to 3, 0 to -3)) {
                if (!free(x + dx - 2, y + dy - 1, 4, 3)) continue
                val d = abs(x - near.first) + abs(y - near.second)
                if (d < bestD) { bestD = d; best = x + dx to y + dy }
            }
        }
        return best?.takeIf { bestD < 50 }
    }

    private fun waterwheel(near: Pair<Int, Int>) {
        var best: Pair<Int, Int>? = null
        var bestD = Int.MAX_VALUE
        for (y in 0 until h) for (x in 0 until w) {
            if (map[x, y] != Tile.RIVER || roadTile[y * w + x]) continue
            if (!buildable(x - 1, y) && !buildable(x + 1, y)) continue
            val d = abs(x - near.first) + abs(y - near.second)
            if (d < bestD) { bestD = d; best = x to y }
        }
        val (x, y) = best ?: return
        if (bestD > 60) return
        structures += Structure(Kind.WATERWHEEL, x * TILE_PX + 2, (y + 1) * TILE_PX, "Waterwheel", "From Mechanics (Era 2)")
    }

    // ---- Phase 7: transport ----

    private fun transport(zones: Map<com.deanxworld.domain.model.CivicKey, Pair<Int, Int>>, center: Pair<Int, Int>): TransportLayout? {
        val civic = inp.civic
        val keys = com.deanxworld.domain.usecase.CultureView.TRANSPORT
        if (keys.none { civic.work(it) != null }) return null
        fun est(k: com.deanxworld.domain.model.CivicKey) = civic.established(k)
        fun rising(k: com.deanxworld.domain.model.CivicKey) = civic.work(k)?.established == false
        val firstNew = structures.size
        val airport = civic.work(com.deanxworld.domain.model.CivicKey.AIRPORT)?.let { airportSite(it, zones) }
        val pier = pierSite()
        val tier = when {
            est(com.deanxworld.domain.model.CivicKey.HIGHWAYS) -> 3
            est(com.deanxworld.domain.model.CivicKey.STONE_ROADS) -> 2
            est(com.deanxworld.domain.model.CivicKey.CART_TRACKS) -> 1
            else -> 0
        }
        val linksRising = keys.take(4).any { rising(it) }
        val links = ArrayList<Road>()
        if (tier > 0 || linksRising) {
            // Nodes: the Sanctuary, every town, and the airport's terminal; joined by a minimum spanning tree.
            val nodes = ArrayList<Pair<String, Pair<Int, Int>>>()
            nodes += "the Sanctuary" to center
            for (k in com.deanxworld.domain.engine.TransportPlanner.TOWNS) zones[k]?.let { z -> if (civic.established(k)) nodes += (civic.work(k)?.name ?: k.label) to z }
            airport?.takeIf { !it.rising }?.let { a -> nodes += "the Airport" to ((a.apronX / TILE_PX).toInt() to (a.apronY / TILE_PX).toInt() + 1) }
            val inTree = BooleanArray(nodes.size).also { it[0] = true }
            repeat(nodes.size - 1) {
                var best: Pair<Int, Int>? = null
                var bestD = Int.MAX_VALUE
                for (i in nodes.indices) if (inTree[i]) for (j in nodes.indices) if (!inTree[j]) {
                    val d = abs(nodes[i].second.first - nodes[j].second.first) + abs(nodes[i].second.second - nodes[j].second.second)
                    if (d < bestD) { bestD = d; best = i to j }
                }
                val (i, j) = best ?: return@repeat
                inTree[j] = true
                val a = nodes[i].second
                val b = nodes[j].second
                val path = route(a.second * w + a.first, b.second * w + b.first, CIVIC_RIVER_COST) ?: return@repeat
                links += Road(path, "${nodes[i].first} ↔ ${nodes[j].first}")
            }
            for (l in links) for (t in l.tiles) roadTile[t] = true
            // Tram stops at the towns the line serves.
            if (est(com.deanxworld.domain.model.CivicKey.TRAMWAY)) {
                for ((name, at) in nodes.drop(1).take(6)) {
                    put(Kind.TRAM_STOP, at.first + 2, at.second + 2, 1, 1, "Tram stop", "Electric trams to $name and beyond", maxR = 4)
                }
            }
        }
        // Forest trees make way for the new roads, pier and airport.
        val keep = structures.filterIndexed { i, st ->
            i >= firstNew || st.kind != Kind.TREE || st.title != "Forest" ||
                (st.x / TILE_PX).let { tx -> (st.y / TILE_PX).let { ty -> !map.inside(tx, ty) || (!used[ty * w + tx] && !roadTile[ty * w + tx]) } }
        }
        structures.clear(); structures.addAll(keep)
        return TransportLayout(links, tier, linksRising, est(com.deanxworld.domain.model.CivicKey.TRAMWAY), pier, airport)
    }

    /** The pier grows out of Port Town's harbor over the shallows, toward the deepest nearby water. */
    private fun pierSite(): PierSite? {
        val civic = inp.civic
        val dock = civic.work(com.deanxworld.domain.model.CivicKey.WOODEN_DOCK)
        val port = civic.work(com.deanxworld.domain.model.CivicKey.SEAPORT)
        val work = port ?: dock ?: return null
        val concrete = port?.established == true
        val rising = !(dock?.established == true || concrete)
        val harbor = structures.firstOrNull { it.kind == Kind.HARBOR } ?: return null
        val hx = harbor.x / TILE_PX
        val hy = harbor.y / TILE_PX - 1
        // The first water tile and the direction that reaches deep water soonest.
        val dirs = listOf(0 to 1, 1 to 0, -1 to 0, 0 to -1)
        var best: Triple<Int, Int, Pair<Int, Int>>? = null
        var bestScore = Int.MAX_VALUE
        for (r in 0..6) for (dy in -r..r) for (dx in -r..r) {
            if (max(abs(dx), abs(dy)) != r) continue
            val sx = hx + dx
            val sy = hy + dy
            if (map[sx, sy] != Tile.SHALLOW) continue
            for (d in dirs) {
                if (!map[sx - d.first, sy - d.second].isLand) continue
                var n = 0
                while (n < 14 && map[sx + d.first * n, sy + d.second * n] == Tile.SHALLOW) n++
                if (map[sx + d.first * n, sy + d.second * n] != Tile.DEEP) continue
                val score = r * 3 + n
                if (score < bestScore) { bestScore = score; best = Triple(sx, sy, d) }
            }
        }
        val (sx, sy, d) = best ?: return null
        val len = if (concrete) 9 else 5
        val tiles = IntArray(len) { i -> (sy + d.second * i) * w + (sx + d.first * i) }
        val ex = sx + d.first * (len - 1)
        val ey = sy + d.second * (len - 1)
        val berthX = (ex + d.second) * TILE_PX + 2f
        val berthY = (ey + d.first) * TILE_PX + 2f
        // Lane: straight out to sea, bending away from any land, until off the map.
        val lane = ArrayList<Float>()
        lane += berthX; lane += berthY
        var lx = berthX / TILE_PX
        var ly = berthY / TILE_PX
        var ang = atan2(d.second.toDouble(), d.first.toDouble())
        for (step in 0 until 40) {
            var moved = false
            for (turn in listOf(0.0, 0.5, -0.5, 1.0, -1.0)) {
                val nx = lx + 4 * cos(ang + turn).toFloat()
                val ny = ly + 4 * sin(ang + turn).toFloat()
                if (map[nx.toInt(), ny.toInt()].isWater && map[nx.toInt(), ny.toInt()] != Tile.RIVER) {
                    lx = nx; ly = ny; ang += turn * 0.5; moved = true; break
                }
            }
            if (!moved) break
            lane += lx * TILE_PX; lane += ly * TILE_PX
            if (!map.inside(lx.toInt(), ly.toInt())) break
        }
        // Ring: deep water a few tiles beyond the coast, all the way round.
        val ring = ArrayList<Float>()
        for (deg in 0 until 360 step 12) {
            val a = Math.toRadians(deg.toDouble())
            var rr = 10
            var lastLand = 0
            while (rr < 140) {
                val x = cx + (rr * cos(a)).toInt()
                val y = cy + (rr * 1.2 * sin(a)).toInt()
                if (!map.inside(x, y)) break
                if (map[x, y].isLand) lastLand = rr
                rr++
            }
            val rd = (lastLand + 9).toDouble()
            val x = (cx + rd * cos(a)).toFloat().coerceIn(2f, w - 3f)
            val y = (cy + rd * 1.2 * sin(a)).toFloat().coerceIn(2f, h - 3f)
            ring += x * TILE_PX; ring += y * TILE_PX
        }
        val mid = tiles[len / 2]
        structures += Structure(
            Kind.PIER, (mid % w) * TILE_PX + 2, (mid / w) * TILE_PX + 4,
            if (concrete) "Concrete Pier & Seaport" else "Wooden Dock",
            if (concrete) "Cranes, ferries and cargo barges for Port Town" else "Fishing boats and sailboats tie up at Port Town",
            projectId = work.projectId, scaffold = rising, civicKey = work.key.name,
        )
        return PierSite(tiles, concrete, rising, work.projectId, berthX, berthY, lane.toFloatArray(), ring.toFloatArray())
    }

    /**
     * The airport takes the flattest open land big enough for a runway. If none is, the Builders
     * level a stretch (filling hills or shallows along the coast), but never a tile any town, road
     * or landmark stands on. Only laid out once the people decide to build it.
     */
    private fun airportSite(wk: CivicTown.Work, zones: Map<com.deanxworld.domain.model.CivicKey, Pair<Int, Int>>): AirportSite? {
        val rw = 26
        val rh = 8
        var best: Pair<Int, Int>? = null
        var bestScore = Float.MAX_VALUE
        var bestFill = 0
        val towns = zones.values.toList().ifEmpty { listOf(cx to cy) }
        // Every building already standing keeps its ground, including ones placed without reserving tiles
        // (homes, trees, towers): the runway never runs through them.
        val standing = BooleanArray(w * h)
        val monumental = inp.scale == com.deanxworld.domain.model.ScaleStyle.MONUMENTAL
        for (st in structures) {
            if (st.kind == Kind.TREE && st.title == "Forest") continue // wild forest is cleared for it
            val sp = SpriteFor.of(st, monumental, 0)
            val sw = sp?.w ?: TILE_PX
            val sh = sp?.h ?: TILE_PX
            val tx0 = (st.x - sw / 2) / TILE_PX - 1
            val tx1 = (st.x + sw / 2) / TILE_PX + 1
            val ty0 = (st.y - sh) / TILE_PX - 1
            val ty1 = st.y / TILE_PX + 1
            for (ty in ty0..ty1) for (tx in tx0..tx1) if (map.inside(tx, ty)) standing[ty * w + tx] = true
        }
        for (y in 4 until h - rh - 4 step 2) for (x in 4 until w - rw - 4 step 2) {
            var fill = 0
            var ok = true
            loop@ for (yy in y until y + rh) for (xx in x until x + rw) {
                val i = yy * w + xx
                if (used[i] || roadTile[i] || standing[i]) { ok = false; break@loop }
                when (map[xx, yy]) {
                    Tile.GRASS, Tile.SAND, Tile.FOREST -> {}
                    Tile.HILL, Tile.SHALLOW -> fill++
                    else -> { ok = false; break@loop }
                }
            }
            if (!ok || fill > rw * rh * 3 / 10) continue
            val near = towns.minOf { abs(it.first - (x + rw / 2)) + abs(it.second - (y + rh / 2)) }
            val fromHeart = abs(cx - (x + rw / 2)) + abs(cy - (y + rh / 2))
            if (fromHeart < 18) continue
            val score = fill * 6f + near
            if (score < bestScore) { bestScore = score; best = x to y; bestFill = fill }
        }
        val (x, y) = best ?: return null
        val leveled = ArrayList<Int>()
        for (yy in y until y + rh) for (xx in x until x + rw) {
            val t = map[xx, yy]
            if (t == Tile.HILL || t == Tile.SHALLOW) leveled += yy * w + xx
        }
        occupy(x, y, rw, rh)
        val rising = !wk.established
        val runwayY0 = y + 1
        val runwayY1 = y + 3
        structures += Structure(
            Kind.RUNWAY, (x + rw / 2) * TILE_PX, (runwayY1 + 1) * TILE_PX, "Runway",
            if (bestFill > 0) "Builders levelled $bestFill tiles of ground for it" else "Laid on the island's flattest open land",
            projectId = wk.projectId, scaffold = rising, civicKey = wk.key.name,
        )
        structures += Structure(
            Kind.CONTROL_TOWER, (x + 4) * TILE_PX, (y + rh) * TILE_PX, "Control Tower", "Air traffic control for the island",
            projectId = wk.projectId, scaffold = rising, civicKey = wk.key.name,
        )
        structures += Structure(
            Kind.HANGAR, (x + 12) * TILE_PX, (y + rh) * TILE_PX, "Hangar", "Engineers keep the aircraft flying here",
            projectId = wk.projectId, scaffold = rising, civicKey = wk.key.name,
        )
        return AirportSite(x, y, x + rw - 1, y + rh - 1, runwayY0, runwayY1, leveled.toIntArray(), rising, wk.projectId,
            (x + 20) * TILE_PX.toFloat(), (y + 6) * TILE_PX.toFloat())
    }

    companion object {
        /** Phase 6A: modern engineers would rather bridge a river than walk around it. */
        const val CIVIC_RIVER_COST = 1.5f
        fun angleOf(dx: Int, dy: Int) = atan2(dy.toDouble(), dx.toDouble())
    }
}
