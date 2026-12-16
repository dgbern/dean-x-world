package com.deanxworld.ui.world

import android.graphics.Paint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb

/**
 * Phase 7 frame budget: many same-coloured pixel squares (citizens, lit windows, road tiles) or soft
 * dots (window glow) go out as one native drawPoints per colour and size instead of one call each.
 * Reused every frame, so it allocates nothing once warm. Squares cover exactly the pixel they used to.
 */
class PixelBatch {
    private class Run(val paint: Paint) {
        var pts = FloatArray(128)
        var n = 0
    }

    private val runs = HashMap<Long, Run>()
    private val used = ArrayList<Run>()

    /** A size x size square whose top-left corner is (x, y). */
    fun square(color: Color, x: Float, y: Float, size: Float = 1f) = add(color.toArgb(), size, false, x + size / 2f, y + size / 2f)

    /** A soft round dot of [radius] centred on (cx, cy). */
    fun dot(color: Color, cx: Float, cy: Float, radius: Float) = add(color.toArgb(), radius * 2f, true, cx, cy)

    private fun add(argb: Int, size: Float, round: Boolean, cx: Float, cy: Float) {
        val key = (argb.toLong() shl 32) or ((java.lang.Float.floatToIntBits(size).toLong() and 0x7FFF_FFFEL) or if (round) 1L else 0L)
        val r = runs.getOrPut(key) {
            Run(Paint().apply {
                style = Paint.Style.STROKE
                strokeWidth = size
                strokeCap = if (round) Paint.Cap.ROUND else Paint.Cap.SQUARE
                isAntiAlias = round
                color = argb
            })
        }
        if (r.n == 0) used += r
        if (r.n + 2 > r.pts.size) r.pts = r.pts.copyOf(r.pts.size * 2)
        r.pts[r.n++] = cx
        r.pts[r.n++] = cy
    }

    /** Draws everything queued, in the order colours were first used, and empties the batch. */
    fun flush(scope: DrawScope) {
        if (used.isEmpty()) return
        scope.drawIntoCanvas { c ->
            val nc = c.nativeCanvas
            for (r in used) { nc.drawPoints(r.pts, 0, r.n, r.paint); r.n = 0 }
        }
        used.clear()
        // Night alphas change every frame; keep the cache from growing without bound.
        if (runs.size > 512) runs.clear()
    }
}
