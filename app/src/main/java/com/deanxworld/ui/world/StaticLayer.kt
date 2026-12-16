package com.deanxworld.ui.world

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.deanxworld.ui.world.island.Kind
import com.deanxworld.ui.world.island.SpriteFor
import com.deanxworld.ui.world.island.Structure
import com.deanxworld.ui.world.island.Town
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Phase 7 frame budget: every building that never changes between town updates (houses, trees,
 * workshops, finished landmarks) is composited once, off the main thread, into one bitmap drawn in a
 * single call. Animated, rising and remodeling buildings stay live and draw on top, as do glows and
 * blades. Rebuilt only when the town itself changes.
 */
class StaticLayer(val image: ImageBitmap, val x0: Int, val y0: Int, private val baked: Set<Structure>) {
    operator fun contains(s: Structure) = s in baked

    companion object {
        /** Room above the map for tall sprites near the top edge. */
        private const val PAD = 64

        /** Kinds whose sprite changes frame to frame, or that draw themselves. */
        private val LIVE = setOf(Kind.PARK, Kind.MEGASTRUCTURE, Kind.CAMPFIRE, Kind.WATERWHEEL, Kind.FOUNTAIN, Kind.LAUNCHPAD)

        /** Baked kinds that still add something per frame on top (blades, glows, a pennant). */
        val EXTRAS = setOf(Kind.WINDMILL, Kind.SERVER_TOWER, Kind.STREETLIGHT, Kind.FUSION_PLANT, Kind.TEMPLE, Kind.STANDING_STONES, Kind.LANDMARK)

        fun isStatic(s: Structure) = !s.scaffold && s.remodelProjectId == null && s.kind !in LIVE

        fun of(town: Town, worldW: Int, worldH: Int, monumental: Boolean): StaticLayer {
            val w = worldW
            val h = worldH + PAD
            val px = IntArray(w * h)
            val baked = Collections.newSetFromMap(IdentityHashMap<Structure, Boolean>())
            for (s in town.structures) {
                if (!isStatic(s)) continue
                val sp = SpriteFor.of(s, monumental, 0) ?: continue
                val left = s.x - sp.w / 2
                val top = s.y - sp.h + PAD
                for (row in 0 until sp.h) {
                    val y = top + row
                    if (y < 0 || y >= h) continue
                    for (col in 0 until sp.w) {
                        val x = left + col
                        if (x < 0 || x >= w) continue
                        val src = sp.px[row * sp.w + col]
                        val a = src ushr 24
                        if (a == 0) continue
                        val i = y * w + x
                        px[i] = if (a == 255) src else over(src, px[i])
                    }
                }
                baked += s
            }
            val bmp = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
            return StaticLayer(bmp, 0, -PAD, baked)
        }

        private fun over(src: Int, dst: Int): Int {
            val sa = src ushr 24
            val da = dst ushr 24
            val oa = sa + da * (255 - sa) / 255
            if (oa == 0) return 0
            fun ch(shift: Int): Int {
                val s = (src shr shift) and 0xFF
                val d = (dst shr shift) and 0xFF
                return ((s * sa + d * da * (255 - sa) / 255) / oa).coerceIn(0, 255)
            }
            return (oa shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
    }
}
