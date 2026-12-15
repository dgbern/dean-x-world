package com.deanxworld.ui.world.island

import kotlin.math.abs

/** Terrain, roads and ground features baked once into one ARGB image (one int per world pixel). */
class Baked(val w: Int, val h: Int, val px: IntArray, val shimmer: FloatArray)

object Bake {
    private fun shade(c: Int, f: Float): Int {
        val r = (((c shr 16) and 0xFF) * f).toInt().coerceIn(0, 255)
        val g = (((c shr 8) and 0xFF) * f).toInt().coerceIn(0, 255)
        val b = ((c and 0xFF) * f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private val DEEP = intArrayOf(0xFF1F4E8C.toInt(), 0xFF22548F.toInt(), 0xFF1C4884.toInt())
    private val SHALLOW = intArrayOf(0xFF3C83C8.toInt(), 0xFF418AD0.toInt(), 0xFF367BC0.toInt())
    private val SAND = intArrayOf(0xFFEAD7A0.toInt(), 0xFFE2CC90.toInt(), 0xFFF0DFAE.toInt())
    private val GRASS = intArrayOf(0xFF6DB54A.toInt(), 0xFF64AB43.toInt(), 0xFF77BE53.toInt())
    private val FOREST = intArrayOf(0xFF4E9A3E.toInt(), 0xFF468F38.toInt(), 0xFF55A244.toInt())
    private val HILL = intArrayOf(0xFF97A267.toInt(), 0xFF8C975C.toInt(), 0xFFA3AD72.toInt())
    private val RIVER = intArrayOf(0xFF4A93DA.toInt(), 0xFF4F9AE0.toInt(), 0xFF4589D0.toInt())

    fun of(town: Town): Baked {
        val map = town.map
        val w = map.widthPx
        val h = map.heightPx
        val px = IntArray(w * h)
        val seed = map.seed
        val shimmer = ArrayList<Float>()

        for (ty in 0 until map.h) for (tx in 0 until map.w) {
            val t = map[tx, ty]
            val pal = when (t) {
                Tile.DEEP -> DEEP; Tile.SHALLOW -> SHALLOW; Tile.SAND -> SAND; Tile.GRASS -> GRASS
                Tile.FOREST -> FOREST; Tile.HILL -> HILL; Tile.RIVER -> RIVER
            }
            // Light from the upper left: slopes facing it are brighter.
            val slope = if (t.isLand && t != Tile.RIVER) (map.elev(tx, ty) - map.elev(tx - 1, ty - 1)) * 6f else 0f
            val light = (1f + slope.coerceIn(-0.12f, 0.12f))
            for (py in 0 until TILE_PX) for (pxi in 0 until TILE_PX) {
                val x = tx * TILE_PX + pxi
                val y = ty * TILE_PX + py
                val n = Hash.of(seed, x, y)
                var c = pal[((n ushr 33) % 3).toInt()]
                // Sparse detail pixels.
                val r = ((n ushr 20) and 0xFF).toInt()
                when (t) {
                    Tile.GRASS -> if (r < 3) c = 0xFFF2E58C.toInt() else if (r < 5) c = 0xFFE8A0C0.toInt() else if (r < 30) c = shade(c, 0.92f)
                    Tile.HILL -> if (r < 22) c = 0xFF8A8478.toInt() else if (r < 30) c = 0xFFB8B3A6.toInt()
                    Tile.SAND -> if (r < 14) c = 0xFFD6C185.toInt()
                    Tile.DEEP -> if (r < 4) c = shade(c, 1.15f)
                    else -> {}
                }
                px[y * w + x] = shade(c, light)
            }
            // Foam where the sea meets the shore.
            if (t == Tile.SHALLOW && (map[tx + 1, ty].isLand && map[tx + 1, ty] != Tile.RIVER || map[tx - 1, ty].isLand && map[tx - 1, ty] != Tile.RIVER || map[tx, ty + 1].isLand && map[tx, ty + 1] != Tile.RIVER || map[tx, ty - 1].isLand && map[tx, ty - 1] != Tile.RIVER)) {
                for (i in 0 until TILE_PX) if (Hash.unit(seed, tx * 7 + i, ty) < 0.5f) px[(ty * TILE_PX + (Hash.of(seed, tx, ty + i) and 3).toInt()) * w + tx * TILE_PX + i] = 0xFFB9DDF2.toInt()
            }
            // Water sparkle points, animated by the canvas.
            if (t.isWater && Hash.unit(seed, tx, ty * 3 + 1) < if (t == Tile.DEEP) 0.06f else 0.12f) {
                shimmer += (tx * TILE_PX + (Hash.of(seed, tx, ty) and 3).toFloat())
                shimmer += (ty * TILE_PX + ((Hash.of(seed, ty, tx) ushr 4) and 3).toFloat())
            }
        }

        // Ground features.
        for (g in town.grounds) {
            for (y in g.y0 * TILE_PX until (g.y1 + 1) * TILE_PX) for (x in g.x0 * TILE_PX until (g.x1 + 1) * TILE_PX) {
                if (x !in 0 until w || y !in 0 until h) continue
                val n = Hash.of(seed, x, y + 5000)
                val edge = x == g.x0 * TILE_PX || y == g.y0 * TILE_PX || x == (g.x1 + 1) * TILE_PX - 1 || y == (g.y1 + 1) * TILE_PX - 1
                px[y * w + x] = when (g.kind) {
                    GroundKind.PLAZA -> if (edge) 0xFF9C978C.toInt() else if ((x / 3 + y / 3) % 2 == 0) 0xFFCFC9BB.toInt() else 0xFFC4BEB0.toInt()
                    GroundKind.ZEN_GARDEN -> if (edge) 0xFF8F8B82.toInt() else if (y % 3 == 0) 0xFFD8CCA8.toInt() else 0xFFEDE3C6.toInt()
                    GroundKind.FIELD -> if (x % 3 == 0) 0xFFB89A4A.toInt() else if ((n and 7) == 0L) 0xFFE0C066.toInt() else 0xFFD2B45C.toInt()
                    GroundKind.PARK_LAWN -> if (edge) 0xFF5AA44A.toInt() else if ((n and 31) == 0L) 0xFFF5D7E3.toInt() else 0xFF84CC62.toInt()
                }
            }
        }

        // Roads, two pixels wide for dirt paths and the full tile for stone, with bridges over rivers.
        val stone = town.roadType == RoadType.STONE
        val roadSet = HashSet<Int>()
        town.roads.forEach { r -> r.tiles.forEach { roadSet += it } }
        for (t in roadSet) {
            val tx = t % map.w
            val ty = t / map.w
            val river = map[tx, ty] == Tile.RIVER
            fun road(nx: Int, ny: Int) = map.inside(nx, ny) && (ny * map.w + nx) in roadSet
            for (py in 0 until TILE_PX) for (pxi in 0 until TILE_PX) {
                val inCore = pxi in 1..2 && py in 1..2
                val reach = inCore ||
                    (pxi in 1..2 && py < 1 && road(tx, ty - 1)) || (pxi in 1..2 && py > 2 && road(tx, ty + 1)) ||
                    (py in 1..2 && pxi < 1 && road(tx - 1, ty)) || (py in 1..2 && pxi > 2 && road(tx + 1, ty))
                if (!stone && !river && !reach) continue
                if (stone && !river && !reach && !(pxi in 0..3 && py in 0..3)) continue
                val x = tx * TILE_PX + pxi
                val y = ty * TILE_PX + py
                val n = Hash.of(seed, x, y + 9000)
                px[y * w + x] = when {
                    river && town.woodenBridges -> if (py == 0 || py == 3) 0xFF6B4524.toInt() else if (pxi % 2 == 0) 0xFF9A6A3A.toInt() else 0xFF8A5C30.toInt()
                    river -> if (py == 0 || py == 3) 0xFF8F8B82.toInt() else 0xFFC9C3B6.toInt()
                    stone -> if ((x % 4 == 0) || (y % 4 == 0)) 0xFFA7A193.toInt() else if ((n and 7) == 0L) 0xFFCFCABE.toInt() else 0xFFBDB7AA.toInt()
                    else -> if ((n and 7) == 0L) 0xFFA88356.toInt() else 0xFFC09A68.toInt()
                }
            }
        }
        return Baked(w, h, px, shimmer.toFloatArray())
    }

    @Suppress("unused")
    private fun dist(a: Int, b: Int) = abs(a - b)
}
