package com.deanxworld.ui.world.island

import com.deanxworld.domain.creation.PrimitiveType
import com.deanxworld.domain.creation.VisualBlueprint
import kotlin.math.sqrt

/**
 * Phase 8A: turns a sanitized [VisualBlueprint] into a pixel-art [Sprite] (bottom-centre anchor,
 * like every other building). Windows use the island's lamp colour, so they glow at night with the
 * rest of the town. Animated accents are not rasterized: the canvas draws them live. Sprites are
 * cached by blueprint, so a creation is rasterized once per visual revision.
 */
object BlueprintRaster {
    private val cache = object : LinkedHashMap<VisualBlueprint, Sprite>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<VisualBlueprint, Sprite>?) = size > 256
    }

    private val WINDOW = Palette.of('g')
    private val DARK = 0xFF2A2630.toInt()
    private val WATER = intArrayOf(0xFF4A93DA.toInt(), 0xFF8FD3E8.toInt())
    private val LEAVES = intArrayOf(0xFF4DAA52.toInt(), 0xFF2E7537.toInt(), 0xFF77BE53.toInt())

    fun sprite(bp: VisualBlueprint): Sprite = synchronized(cache) { cache.getOrPut(bp) { raster(bp) } }

    private fun shade(c: Int, f: Float): Int {
        val r = (((c shr 16) and 0xFF) * f).toInt().coerceIn(0, 255)
        val g = (((c shr 8) and 0xFF) * f).toInt().coerceIn(0, 255)
        val b = ((c and 0xFF) * f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun raster(bp: VisualBlueprint): Sprite {
        val w = bp.canvasW
        val h = bp.canvasH
        val px = IntArray(w * h)
        val pal = bp.palette.colors
        fun set(x: Int, y: Int, c: Int) { if (x in 0 until w && y in 0 until h) px[(h - 1 - y) * w + x] = c }
        fun get(x: Int, y: Int) = if (x in 0 until w && y in 0 until h) px[(h - 1 - y) * w + x] else 0
        for (p in bp.primitives) {
            val c = pal[p.c.coerceIn(0, 5)]
            when (p.type) {
                PrimitiveType.RECT -> for (y in p.y until p.y + p.h) for (x in p.x until p.x + p.w) {
                    set(x, y, if (x == p.x + p.w - 1 || y == p.y) shade(c, 0.82f) else if (x == p.x) shade(c, 1.08f) else c)
                }
                PrimitiveType.ARCH -> {
                    for (y in p.y until p.y + p.h) for (x in p.x until p.x + p.w) set(x, y, c)
                    // The opening, rounded at the top.
                    val ix0 = p.x + 1; val ix1 = p.x + p.w - 2
                    val top = p.y + p.h - 2
                    for (y in p.y until top) for (x in ix0..ix1) {
                        val corner = y == top - 1 && (x == ix0 || x == ix1) && ix1 - ix0 >= 2
                        if (!corner) set(x, y, DARK)
                    }
                }
                PrimitiveType.DOME -> {
                    val r = p.w / 2f
                    val cx = p.x + r - 0.5f
                    for (x in p.x until p.x + p.w) {
                        val d = (x - cx) / r
                        val hh = (p.h * sqrt((1f - d * d).coerceAtLeast(0f))).toInt().coerceAtLeast(1)
                        for (y in p.y until p.y + hh) set(x, y, if (x < cx && y == p.y + hh - 1) shade(c, 1.15f) else c)
                    }
                }
                PrimitiveType.SPIRE -> for (k in 0 until p.h) {
                    val half = ((p.w - 1) * (p.h - k) / p.h) / 2
                    val mid = p.x + p.w / 2
                    for (x in mid - half..mid + half) set(x, p.y + k, if (x > mid) shade(c, 0.85f) else c)
                }
                PrimitiveType.CANOPY -> for (y in p.y until p.y + p.h) for (x in p.x until p.x + p.w) {
                    set(x, y, if (y == p.y && (x - p.x) % 2 == 1) shade(c, 0.75f) else c)
                }
                PrimitiveType.WATER_CHANNEL -> for (y in p.y until p.y + p.h) for (x in p.x until p.x + p.w) {
                    set(x, y, WATER[if ((x + y) % 4 == 0) 1 else 0])
                }
                PrimitiveType.GREENERY -> for (y in p.y until p.y + p.h) for (x in p.x until p.x + p.w) {
                    val corner = p.w > 2 && p.h > 1 && y == p.y + p.h - 1 && (x == p.x || x == p.x + p.w - 1)
                    if (!corner) set(x, y, LEAVES[((x * 7 + y * 3) and 0x7FFFFFFF) % 3])
                }
                PrimitiveType.LIGHT_GRID -> for (y in p.y until p.y + p.h) for (x in p.x until p.x + p.w) {
                    if (get(x, y) == 0) continue // windows only on a wall
                    if ((x - p.x) % 2 == 0 && (y - p.y) % 2 == 0) set(x, y, WINDOW)
                }
                PrimitiveType.ANIMATED_ACCENT -> {}
            }
        }
        // Trim empty rows above the building so taps and labels fit it.
        var top = 0
        while (top < h - 1 && (0 until w).all { px[top * w + it] ushr 24 == 0 }) top++
        val th = h - top
        return Sprite(w, th, px.copyOfRange(top * w, h * w))
    }
}
