package com.deanxworld.ui.world.island

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt

/*
 * The pixel-art island: pure Kotlin (no Android types) so it is unit-tested and generated off the
 * main thread. One tile = [TILE_PX] world pixels; every sprite and the terrain bitmap use world
 * pixels, which the canvas scales with nearest-neighbour filtering.
 */

const val TILE_PX = 4

/** Deterministic hashing for terrain, placement and animation phases. */
object Hash {
    fun mix(v: Long): Long {
        var z = v + -0x61c8864680b583ebL
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }

    fun of(seed: Long, a: Int, b: Int = 0): Long = mix(seed xor (a.toLong() * 0x9E3779B97F4A7C15uL.toLong()) xor (b.toLong() * -0x3D4D51C2D82B14B1L))

    /** In [0, 1). */
    fun unit(seed: Long, a: Int, b: Int = 0): Float = (of(seed, a, b) ushr 40).toFloat() / (1 shl 24)

    fun ofString(s: String): Long = s.fold(1469598103934665603L) { h, c -> (h xor c.code.toLong()) * 1099511628211L }
}

/** Smooth value noise in [0, 1). */
class ValueNoise(private val seed: Long) {
    private fun lattice(x: Int, y: Int) = Hash.unit(seed, x, y)

    fun at(x: Float, y: Float): Float {
        val x0 = floor(x).toInt()
        val y0 = floor(y).toInt()
        val fx = x - x0
        val fy = y - y0
        val sx = fx * fx * (3 - 2 * fx)
        val sy = fy * fy * (3 - 2 * fy)
        val a = lattice(x0, y0) + (lattice(x0 + 1, y0) - lattice(x0, y0)) * sx
        val b = lattice(x0, y0 + 1) + (lattice(x0 + 1, y0 + 1) - lattice(x0, y0 + 1)) * sx
        return a + (b - a) * sy
    }

    fun fbm(x: Float, y: Float, octaves: Int): Float {
        var sum = 0f
        var amp = 0.5f
        var freq = 1f
        var norm = 0f
        repeat(octaves) {
            sum += at(x * freq, y * freq) * amp
            norm += amp
            amp *= 0.5f
            freq *= 2f
        }
        return sum / norm
    }
}

enum class Tile { DEEP, SHALLOW, SAND, GRASS, FOREST, HILL, RIVER;
    val isWater get() = this == DEEP || this == SHALLOW || this == RIVER
    val isLand get() = !isWater
}

class IslandMap(val seed: Long, val w: Int, val h: Int, private val tiles: ByteArray, val elevation: FloatArray) {
    val widthPx get() = w * TILE_PX
    val heightPx get() = h * TILE_PX
    fun inside(x: Int, y: Int) = x in 0 until w && y in 0 until h
    operator fun get(x: Int, y: Int): Tile = if (inside(x, y)) Tile.entries[tiles[y * w + x].toInt()] else Tile.DEEP
    fun elev(x: Int, y: Int): Float = if (inside(x, y)) elevation[y * w + x] else 0f
    fun count(t: Tile) = tiles.count { it.toInt() == t.ordinal }
    internal fun set(x: Int, y: Int, t: Tile) { tiles[y * w + x] = t.ordinal.toByte() }

    /** Rows of characters, for tests and debugging: ~ deep, - shallow, . sand, , grass, T forest, ^ hill, = river. */
    fun ascii(step: Int = 2): String = buildString {
        for (y in 0 until h step step) {
            for (x in 0 until w step step) append("~-.,T^="[this@IslandMap[x, y].ordinal])
            append('\n')
        }
    }
}

object IslandGenerator {
    const val W = 160
    const val H = 200
    const val CX = W / 2
    const val CY = H / 2

    /** Distance from the centre in island radii (an ellipse a little inside the map). */
    fun radial(x: Int, y: Int): Float {
        val nx = (x - CX) / (W * 0.47f)
        val ny = (y - CY) / (H * 0.46f)
        return sqrt(nx * nx + ny * ny)
    }

    fun generate(seed: Long): IslandMap {
        val shape = ValueNoise(seed)
        val detail = ValueNoise(seed xor 0x2545F4914F6CDD1DL)
        val moisture = ValueNoise(seed xor 0x5DEECE66DL)
        val elev = FloatArray(W * H)
        val tiles = ByteArray(W * H)
        for (y in 0 until H) for (x in 0 until W) {
            val d = radial(x, y)
            val wobble = (shape.fbm(x * 0.045f, y * 0.045f, 3) - 0.5f) * 0.55f
            val dd = d + wobble
            val base = 1f - dd * dd
            val e = base * 0.8f + (detail.fbm(x * 0.07f + 31f, y * 0.07f + 17f, 4) - 0.5f) * 0.5f +
                // The heart of the island is always solid land, so the town always has room.
                0.5f * maxOf(0f, 1f - d / 0.42f)
            elev[y * W + x] = e
            val ridge = detail.fbm(x * 0.11f + 211f, y * 0.11f + 97f, 3)
            val wet = moisture.fbm(x * 0.06f + 5f, y * 0.06f + 11f, 4)
            val t = when {
                e < 0.12f -> Tile.DEEP
                e < 0.26f -> Tile.SHALLOW
                e < 0.33f -> Tile.SAND
                ridge > 0.66f && d > 0.35f -> Tile.HILL
                (wet > 0.57f && d > 0.28f) || wet > 0.70f -> Tile.FOREST
                else -> Tile.GRASS
            }
            tiles[y * W + x] = t.ordinal.toByte()
        }
        val map = IslandMap(seed, W, H, tiles, elev)
        carveRivers(map, seed)
        return map
    }

    /** Rivers start in the uplands and run downhill to the sea (never through the town's heart). */
    private fun carveRivers(map: IslandMap, seed: Long) {
        val sources = ArrayList<Pair<Int, Int>>()
        for (i in 0 until 400) {
            if (sources.size >= 3) break
            val x = (Hash.unit(seed, 900 + i, 1) * W).toInt()
            val y = (Hash.unit(seed, 900 + i, 2) * H).toInt()
            val d = radial(x, y)
            if (d < 0.26f || d > 0.5f) continue
            if (!map[x, y].isLand || map[x, y] == Tile.SAND) continue
            if (sources.any { abs(it.first - x) + abs(it.second - y) < 50 }) continue
            sources += x to y
        }
        val meander = ValueNoise(seed xor 0x1234567L)
        val dirs = arrayOf(intArrayOf(1, 0), intArrayOf(-1, 0), intArrayOf(0, 1), intArrayOf(0, -1))
        for ((sx, sy) in sources) {
            var x = sx
            var y = sy
            val path = ArrayList<Int>()
            val seen = HashSet<Int>()
            var reachedSea = false
            var drift = 0f
            for (step in 0 until 400) {
                path += y * W + x
                seen += y * W + x
                var best = -1
                var bestE = Float.MAX_VALUE
                // Head away from the centre, swinging left and right with a slow noise field.
                val out = kotlin.math.atan2((y - CY).toFloat() / H, (x - CX).toFloat() / W)
                // A heading that wanders like a random walk, kept within ~70 degrees of "outward".
                drift = (drift + (Hash.unit(seed, step, sx * 7 + sy) - 0.5f) * 0.9f + (meander.at(x * 0.05f, y * 0.05f) - 0.5f) * 0.4f).coerceIn(-1.2f, 1.2f)
                val want = out + drift
                for (dir in dirs) {
                    val nx = x + dir[0]
                    val ny = y + dir[1]
                    if (!map.inside(nx, ny) || (ny * W + nx) in seen) continue
                    if (radial(nx, ny) < 0.2f) continue
                    val a = kotlin.math.atan2(dir[1].toFloat(), dir[0].toFloat())
                    val e = -kotlin.math.cos(a - want) + map.elev(nx, ny) * 0.15f + Hash.unit(seed, nx, ny) * 0.35f
                    if (e < bestE) { bestE = e; best = ny * W + nx }
                }
                if (best < 0) break
                x = best % W
                y = best / W
                if (map[x, y] == Tile.SHALLOW || map[x, y] == Tile.DEEP) { reachedSea = true; break }
            }
            if (reachedSea && path.size > 8) path.forEachIndexed { n, i ->
                map.set(i % W, i / W, Tile.RIVER)
                // Rivers widen as they near the sea.
                if (n > path.size / 2 && map.inside(i % W + 1, i / W) && map[i % W + 1, i / W].isLand) map.set(i % W + 1, i / W, Tile.RIVER)
            }
        }
    }
}
