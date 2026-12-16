package com.deanxworld.ui.world.island

import com.deanxworld.domain.creation.AccentKind
import com.deanxworld.domain.creation.CraftKind
import com.deanxworld.domain.creation.PrimitiveType
import com.deanxworld.domain.creation.RuleType
import com.deanxworld.domain.creation.TerrainKind
import com.deanxworld.domain.creation.VisualBlueprint
import com.deanxworld.domain.creation.WorldSafetyValidator
import com.deanxworld.domain.model.CreationKind
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Phase 8A: a creation as the island needs it (no notes or prose, so a cached note never replans the town). */
data class CreationLook(
    val id: Long,
    val kind: CreationKind,
    val title: String,
    val siteKey: String?,
    val blueprint: VisualBlueprint,
    val building: Boolean,
    val projectId: Long?,
    val version: Int,
    val proposedAtWorldMs: Long,
    val crafts: List<Pair<CraftKind, Int>> = emptyList(),
    val hub: Int = 0,
)

data class TerrainLook(
    val id: Long,
    val kind: TerrainKind,
    val name: String,
    val tiles: Int,
    val siteKey: String?,
    val building: Boolean,
    val projectId: Long?,
    val creationId: Long?,
    val proposedAtWorldMs: Long,
    val crafts: List<Pair<CraftKind, Int>> = emptyList(),
)

/** One shaped terrain area: tile indices (y * w + x) and what they became. */
class TerrainPatch(val id: Long, val kind: TerrainKind, val name: String, val tiles: IntArray, val building: Boolean, val projectId: Long?)

/** A live accent of a standing creation (world px). */
class Accent(val kind: AccentKind, val x: Float, val y: Float, val color: Int, val phase: Float)

/** A citizen-designed craft: it travels back and forth along [path] (world px pairs). */
class Craft(val kind: CraftKind, val path: FloatArray, val phase: Float, val creationId: Long?)

/** Phase 8A: what free will added to the island. */
class FreeWillLayout(
    val patches: List<TerrainPatch>,
    val accents: List<Accent>,
    val crafts: List<Craft>,
    /** Gathering hubs (world px) where idle citizens like to meet. */
    val hubs: FloatArray,
    /** Green canopy share of the land, per mille, after everything was placed. */
    val canopyPermille: Int,
    /** Tiles the Sacred Mask and the shipping lanes protect (for tests and the debug view). */
    val sacred: BooleanArray,
    val lanes: BooleanArray,
) {
    private val byTile: Map<Int, TerrainPatch> by lazy { HashMap<Int, TerrainPatch>().also { m -> patches.forEach { p -> p.tiles.forEach { m[it] = p } } } }
    fun patchAt(tile: Int) = byTile[tile]

    companion object {
        const val MAX_ACCENTS = 24
        const val MAX_CRAFT = 8
    }
}

/**
 * Phase 8A (DESIGN.md §13.E): places terrain projects and creations on the town the planner laid
 * out, in the order the people proposed them (so an older one never moves for a newer one). The
 * base island is never regenerated: terrain projects are an overlay. Three tile masks make the
 * Safety Validator's spatial rules hard guarantees:
 *  - the Sacred Mask (Sanctuary, decreed landmarks, Heritage Zone, the seat, the Library, the pier
 *    and seaport, the airport, bridges and the utility plants, each with a margin);
 *  - the shipping lanes (a [EDGE]-tile deep-water perimeter, the pier's approach and the sailing ring);
 *  - the green canopy floor: a land creation that would push the canopy under 22% must carry a
 *    rooftop garden, or waits for reclaimed land.
 */
class CreationPlacer(
    private val map: IslandMap,
    private val used: BooleanArray,
    private val roadTile: BooleanArray,
    private val structures: MutableList<Structure>,
    private val districtAt: Map<District, Pair<Int, Int>>,
    private val zones: Map<com.deanxworld.domain.model.CivicKey, Pair<Int, Int>>,
    private val transport: TransportLayout?,
    private val creations: List<CreationLook>,
    private val terrain: List<TerrainLook>,
) {
    private val w = map.w
    private val h = map.h
    private val sacred = BooleanArray(w * h)
    private val lanes = BooleanArray(w * h)
    /** Overlay: what a tile became (null = the generated island). */
    private val shaped = arrayOfNulls<TerrainKind>(w * h)
    private val patches = ArrayList<TerrainPatch>()
    private val accents = ArrayList<Accent>()
    private val crafts = ArrayList<Craft>()
    private val hubs = ArrayList<Float>()
    private var land = 0
    private var green = 0

    fun place(): FreeWillLayout {
        masks()
        for (i in 0 until w * h) {
            val t = map[i % w, i / w]
            if (t.isLand && t != Tile.RIVER) {
                land++
                if ((t == Tile.GRASS || t == Tile.FOREST) && !used[i] && !roadTile[i]) green++
            }
        }
        if (creations.isEmpty() && terrain.isEmpty()) return layout()
        // Chronological, so later ideas never displace earlier ones.
        val order = (creations.map { Triple(it.proposedAtWorldMs, 1, it.id) } + terrain.map { Triple(it.proposedAtWorldMs, 0, it.id) })
            .sortedWith(compareBy({ it.first }, { it.second }, { it.third }))
        val cById = creations.associateBy { it.id }
        val tById = terrain.associateBy { it.id }
        for ((_, type, id) in order) {
            if (type == 0) tById[id]?.let { shape(it, cById) } else cById[id]?.let { build(it) }
        }
        return layout()
    }

    private fun layout() = FreeWillLayout(patches, accents.take(FreeWillLayout.MAX_ACCENTS), crafts.take(FreeWillLayout.MAX_CRAFT), hubs.toFloatArray(), canopy(), sacred, lanes)

    fun canopy(): Int = if (land == 0) 0 else (green * 1000L / land).toInt()

    // ---- masks ----

    private fun mark(mask: BooleanArray, tx: Int, ty: Int, r: Int) {
        for (y in ty - r..ty + r) for (x in tx - r..tx + r) if (map.inside(x, y)) mask[y * w + x] = true
    }

    private fun masks() {
        for (y in 0 until h) for (x in 0 until w) if (x < EDGE || y < EDGE || x >= w - EDGE || y >= h - EDGE) lanes[y * w + x] = true
        for (s in structures) {
            val tx = s.x / TILE_PX
            val ty = s.y / TILE_PX - 1
            val sanctuary = (s.kind == Kind.TEMPLE || s.kind == Kind.STANDING_STONES) && s.district == District.SANCTUARY
            if (sanctuary || s.heritage || s.kind in SACRED_KINDS || s.civicKey in SACRED_CIVIC) mark(sacred, tx, ty, if (s.kind == Kind.LANDMARK || sanctuary) 4 else 3)
        }
        districtAt[District.SANCTUARY]?.let { (x, y) -> mark(sacred, x, y, 6) }
        for (k in WorldSafetyValidator.SACRED_KEYS) zones[runCatching { com.deanxworld.domain.model.CivicKey.valueOf(k) }.getOrNull()]?.let { (x, y) -> mark(sacred, x, y, 4) }
        transport?.airport?.let { a -> for (y in a.y0 - 2..a.y1 + 2) for (x in a.x0 - 2..a.x1 + 2) if (map.inside(x, y)) sacred[y * w + x] = true }
        transport?.pier?.let { p ->
            for (t in p.tiles) mark(sacred, t % w, t / w, 2)
            path(p.lane, 2)
            path(p.ring, 1)
        }
    }

    /** Shipping lanes: every tile within [r] of a polyline given in world px. */
    private fun path(pts: FloatArray, r: Int) {
        var i = 0
        while (i + 3 < pts.size) {
            val x0 = pts[i] / TILE_PX; val y0 = pts[i + 1] / TILE_PX; val x1 = pts[i + 2] / TILE_PX; val y1 = pts[i + 3] / TILE_PX
            val n = max(1, max(abs(x1 - x0), abs(y1 - y0)).toInt())
            for (k in 0..n) mark(lanes, (x0 + (x1 - x0) * k / n).toInt(), (y0 + (y1 - y0) * k / n).toInt(), r)
            i += 2
        }
    }

    private fun blocked(i: Int) = sacred[i] || lanes[i] || roadTile[i]

    // ---- terrain ----

    private fun anchor(siteKey: String?, salt: Long): Pair<Int, Int> {
        siteKey?.let { k ->
            if (k.startsWith("D:")) District.entries.firstOrNull { it.name == k.removePrefix("D:") }?.let { d -> districtAt[d]?.let { return it } }
            if (k.startsWith("Z:")) runCatching { com.deanxworld.domain.model.CivicKey.valueOf(k.removePrefix("Z:")) }.getOrNull()?.let { z -> zones[z]?.let { return it } }
        }
        val a = Hash.unit(map.seed, salt.toInt(), 77) * 6.2831855f
        return (IslandGenerator.CX + (cos(a) * w * 0.42f).toInt()) to (IslandGenerator.CY + (sin(a) * h * 0.42f).toInt())
    }

    private fun shape(t: TerrainLook, creationsById: Map<Long, CreationLook>) {
        val near = anchor(t.siteKey ?: t.creationId?.let { creationsById[it]?.siteKey }, t.id)
        val want = t.tiles.coerceIn(4, 40)
        val got = when {
            t.kind.onWater -> grow(nearest(near) { i -> water(i) && coastal(i) } ?: return, want) { i -> water(i) && map[i % w, i / w] == Tile.SHALLOW }
            t.kind == TerrainKind.CANAL -> canal(near, want)
            else -> grow(nearest(near) { i -> greenLand(i) } ?: return, want) { i -> greenLand(i) }
        }
        if (got.size < 3) return
        for (i in got) {
            val was = map[i % w, i / w]
            shaped[i] = t.kind
            when (t.kind) {
                TerrainKind.RECLAMATION, TerrainKind.ISLET -> if (!t.building) { land++; green++ }
                TerrainKind.CANAL -> { if (was == Tile.GRASS || was == Tile.FOREST) green--; used[i] = true }
                TerrainKind.ECO_PARK, TerrainKind.BIOME_GARDEN -> used[i] = true // stays green: no building on it
                else -> {}
            }
        }
        patches += TerrainPatch(t.id, t.kind, t.name, got, t.building, t.projectId)
        if (!t.building) {
            val c = got[got.size / 2]
            for ((k, n) in t.crafts) repeat(n) { craftAt(k, c, got, t.id.toFloat() + it, null) }
            structures += Structure(Kind.TERRAIN, (c % w) * TILE_PX + 2, (c / w) * TILE_PX + 4, t.name, t.kind.label, projectId = t.projectId, terrainId = t.id)
        } else {
            // Staged: crews and dredgers mark the area until the work is committed.
            val c = got[got.size / 2]
            structures += Structure(Kind.TERRAIN, (c % w) * TILE_PX + 2, (c / w) * TILE_PX + 4, t.name, "${t.kind.label}, being shaped", projectId = t.projectId, scaffold = true, terrainId = t.id)
        }
    }

    private fun water(i: Int) = shaped[i] == null && map[i % w, i / w].let { it == Tile.SHALLOW } && !blocked(i)
    private fun greenLand(i: Int) = shaped[i] == null && map[i % w, i / w].let { it == Tile.GRASS || it == Tile.FOREST } && !used[i] && !blocked(i)
    private fun coastal(i: Int): Boolean {
        val x = i % w; val y = i / w
        return listOf(x + 1 to y, x - 1 to y, x to y + 1, x to y - 1).any { (a, b) -> map.inside(a, b) && map[a, b].isLand && map[a, b] != Tile.RIVER }
    }

    private fun nearest(from: Pair<Int, Int>, ok: (Int) -> Boolean): Int? {
        val (fx, fy) = from
        for (r in 0..max(w, h)) {
            for (dy in -r..r) for (dx in -r..r) {
                if (max(abs(dx), abs(dy)) != r) continue
                val x = fx + dx; val y = fy + dy
                if (!map.inside(x, y)) continue
                val i = y * w + x
                if (ok(i)) return i
            }
            if (r > 60) return null
        }
        return null
    }

    /** Breadth-first growth from [start], deterministic neighbour order, up to [n] tiles. */
    private fun grow(start: Int, n: Int, ok: (Int) -> Boolean): IntArray {
        val out = ArrayList<Int>(n)
        val seen = HashSet<Int>()
        val q = ArrayDeque<Int>()
        q += start; seen += start
        while (q.isNotEmpty() && out.size < n) {
            val i = q.removeFirst()
            if (!ok(i)) continue
            out += i
            val x = i % w; val y = i / w
            for ((dx, dy) in NEIGHBOURS) {
                val a = x + dx; val b = y + dy
                if (!map.inside(a, b)) continue
                val j = b * w + a
                if (seen.add(j)) q += j
            }
        }
        return out.toIntArray()
    }

    /** A canal: a straight run from near the anchor toward the nearest coast, on free green land only. */
    private fun canal(near: Pair<Int, Int>, n: Int): IntArray {
        val start = nearest(near) { greenLand(it) } ?: return IntArray(0)
        val sx = start % w; val sy = start / w
        val ang = atan2((sy - IslandGenerator.CY).toFloat(), (sx - IslandGenerator.CX).toFloat())
        val dx = cos(ang); val dy = sin(ang)
        val out = ArrayList<Int>()
        for (k in 0 until n) {
            val x = (sx + dx * k).toInt(); val y = (sy + dy * k).toInt()
            if (!map.inside(x, y)) break
            val i = y * w + x
            if (!greenLand(i) || i in out) { if (out.size >= 3) break else continue }
            out += i
        }
        return out.toIntArray()
    }

    // ---- creations ----

    private fun build(c: CreationLook) {
        val bp = c.blueprint
        val fw = bp.footprintW
        val fh = bp.footprintH
        val spot: Pair<Int, Int>?
        var replaced: Structure? = null
        if (c.kind == CreationKind.RENEWAL && c.siteKey?.startsWith("LOT:") == true) {
            // Urban renewal: an ordinary house is renewed in place; never a heritage, sacred or district building.
            val lots = structures.filter { it.kind.ordinal <= Kind.ECO_TOWER.ordinal && !it.heritage && it.district == null && !it.scaffold }
                .filter { !sacred[((it.y / TILE_PX - 1).coerceIn(0, h - 1)) * w + (it.x / TILE_PX).coerceIn(0, w - 1)] }
                .sortedWith(compareBy({ it.y }, { it.x }))
            if (lots.isEmpty()) return
            val n = c.siteKey.removePrefix("LOT:").toIntOrNull() ?: 0
            replaced = lots[Math.floorMod(n * 7 + 3, lots.size)]
            spot = null
        } else {
            spot = find(anchor(c.siteKey, c.id), fw, fh, bp.greenery > 0)
            if (spot == null) return
        }
        val sx: Int; val sy: Int
        if (replaced != null) {
            structures.remove(replaced)
            sx = replaced.x; sy = replaced.y
        } else {
            val (x, y) = spot!!
            var lost = 0
            for (yy in y until y + fh) for (xx in x until x + fw) {
                val i = yy * w + xx
                if (map[xx, yy].let { it == Tile.GRASS || it == Tile.FOREST } && !used[i]) lost++
                used[i] = true
            }
            // A planted roof gives back the green it stands on (vertical renewal).
            if (bp.greenery == 0) green -= lost
            for (yy in y - 1 until y + fh + 1) for (xx in x - 1 until x + fw + 1) if (map.inside(xx, yy)) used[yy * w + xx] = true
            sx = x * TILE_PX + fw * TILE_PX / 2
            sy = (y + fh) * TILE_PX
        }
        structures += Structure(
            Kind.CREATION, sx, sy, c.title, c.kind.label, projectId = c.projectId, variant = c.version,
            scaffold = c.building, creationId = c.id, blueprint = bp,
        )
        if (c.building) return
        val left = sx - bp.canvasW / 2
        for (a in bp.accents) {
            val col = bp.palette.colors[a.c.coerceIn(0, 5)]
            accents += Accent(a.accent ?: AccentKind.LANTERN, left + a.x + 0.5f, sy - a.y - 0.5f, col, Hash.unit(map.seed, c.id.toInt(), a.x).times(6.28f))
        }
        if (c.hub > 0) { hubs += sx.toFloat(); hubs += sy + 2f }
        val tile = (sy / TILE_PX - 1).coerceIn(0, h - 1) * w + (sx / TILE_PX).coerceIn(0, w - 1)
        for ((k, n) in c.crafts) repeat(n) { craftAt(k, tile, intArrayOf(tile), c.id.toFloat() + it, c.id) }
    }

    /** Nearest free footprint: buildable or reclaimed land, off every mask; keeps the canopy floor. */
    private fun find(from: Pair<Int, Int>, fw: Int, fh: Int, planted: Boolean): Pair<Int, Int>? {
        val (fx, fy) = from
        for (r in 0..22) for (dy in -r..r) for (dx in -r..r) {
            if (max(abs(dx), abs(dy)) != r) continue
            val x = fx + dx - fw / 2; val y = fy + dy - fh / 2
            if (fits(x, y, fw, fh, planted)) return x to y
        }
        return null
    }

    private fun fits(x: Int, y: Int, fw: Int, fh: Int, planted: Boolean): Boolean {
        var lost = 0
        for (yy in y until y + fh) for (xx in x until x + fw) {
            if (!map.inside(xx, yy)) return false
            val i = yy * w + xx
            val reclaimed = shaped[i] == TerrainKind.RECLAMATION || shaped[i] == TerrainKind.ISLET || shaped[i] == TerrainKind.FLOATING_PLATFORM
            val t = map[xx, yy]
            if (!reclaimed && (shaped[i] != null || !(t == Tile.GRASS || t == Tile.FOREST || t == Tile.SAND))) return false
            if (used[i] || blocked(i)) return false
            if (!reclaimed && (t == Tile.GRASS || t == Tile.FOREST)) lost++
        }
        // Canopy floor: an unplanted building may not push the green share under the floor.
        if (!planted && lost > 0 && land > 0 && (green - lost) * 1000L / land < WorldSafetyValidator.CANOPY_FLOOR_PERMILLE) return false
        return true
    }

    private fun craftAt(k: CraftKind, tile: Int, area: IntArray, phase: Float, creationId: Long?) {
        if (crafts.size >= FreeWillLayout.MAX_CRAFT) return
        val cx = (tile % w) * TILE_PX + 2f
        val cy = (tile / w) * TILE_PX + 2f
        val path = if (k.air) {
            FloatArray(16) { i -> val a = (i / 2) * 0.785f; if (i % 2 == 0) cx + cos(a) * 26f else cy - 18f + sin(a) * 10f }
        } else {
            val far = area.maxByOrNull { abs(it % w - tile % w) + abs(it / w - tile / w) } ?: tile
            floatArrayOf(cx, cy, (far % w) * TILE_PX + 2f, (far / w) * TILE_PX + 2f)
        }
        crafts += Craft(k, path, phase, creationId)
    }

    companion object {
        /** The deep-water perimeter kept clear for shipping (tiles). */
        const val EDGE = 4
        private val NEIGHBOURS = listOf(1 to 0, 0 to 1, -1 to 0, 0 to -1)
        val SACRED_KINDS = setOf(
            Kind.LANDMARK, Kind.SITE, Kind.MUSEUM, Kind.SEAT, Kind.HARBOR, Kind.PIER, Kind.RUNWAY, Kind.CONTROL_TOWER, Kind.HANGAR,
            Kind.BRIDGE, Kind.DAM, Kind.NUCLEAR_PLANT, Kind.WATER_PLANT, Kind.COOLING_UNIT, Kind.LIBRARY,
        )
        val SACRED_CIVIC = setOf(
            "LIBRARY", "GRAND_LIBRARY", "CAPITOL", "HERITAGE_ZONE", "DATA_CENTER", "WATER_PLANT", "HYDRO_DAM", "NUCLEAR_PLANT",
            "SEAPORT", "WOODEN_DOCK", "AIRPORT",
        )
    }
}
