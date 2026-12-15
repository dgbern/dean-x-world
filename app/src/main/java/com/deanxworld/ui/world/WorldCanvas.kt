package com.deanxworld.ui.world

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.ui.common.RoleColors
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private const val WORLD_SPAN = 1400f

/**
 * Top-down live world. Layout is rebuilt only when the snapshot changes; each frame just moves
 * citizens along their orbits, so drawing stays at the display's frame rate.
 */
@Composable
fun WorldCanvas(snapshot: WorldSnapshot, dark: Boolean, modifier: Modifier = Modifier) {
    val layout = remember(snapshot) { WorldLayout.of(snapshot) }
    val text = rememberTextMeasurer()
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val clock = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { clock.floatValue = (it - start) / 1_000_000_000f }
    }

    val ink = if (dark) Color(0xFFE8E8E8) else Color(0xFF1C1C1C)
    val muted = ink.copy(alpha = 0.45f)
    val zoneFill = ink.copy(alpha = 0.05f)

    Canvas(
        modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTransformGestures { centroid, dragged, gestureZoom, _ ->
                    val base = min(size.width, size.height) / WORLD_SPAN
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val old = base * zoom
                    val newZoom = (zoom * gestureZoom).coerceIn(0.4f, 6f)
                    val worldAt = (centroid - center - pan) / old
                    pan = centroid - center - worldAt * (base * newZoom) + dragged
                    zoom = newZoom
                }
            },
    ) {
        val k = min(size.width, size.height) / WORLD_SPAN * zoom
        val origin = Offset(size.width / 2f, size.height / 2f) + pan
        fun at(x: Float, y: Float) = Offset(origin.x + x * k, origin.y + y * k)
        val t = clock.floatValue

        // Faint grid for a sense of place.
        val step = 100f * k
        if (step > 12f) {
            var gx = origin.x % step
            while (gx < size.width) { drawLine(zoneFill, Offset(gx, 0f), Offset(gx, size.height)); gx += step }
            var gy = origin.y % step
            while (gy < size.height) { drawLine(zoneFill, Offset(0f, gy), Offset(size.width, gy)); gy += step }
        }

        // Roads from the Sanctuary to every district and site.
        val hub = at(0f, 0f)
        for (z in Zone.entries) if (z != Zone.SANCTUARY) drawLine(muted.copy(alpha = 0.18f), hub, at(z.x, z.y), strokeWidth = 3f)
        for (site in layout.sites) drawLine(muted.copy(alpha = 0.18f), hub, at(site.x, site.y), strokeWidth = 2f)

        for (z in Zone.entries) {
            val c = at(z.x, z.y)
            drawCircle(zoneFill, z.radius * k, c)
            drawCircle(muted.copy(alpha = 0.35f), z.radius * k, c, style = Stroke(1.5f))
            label(text, z.label, Offset(c.x, c.y - z.radius * k - 4f), muted, below = false)
        }

        for (site in layout.sites) {
            val c = at(site.x, site.y)
            val half = 46f * k
            drawRoundRect(zoneFill, Offset(c.x - half, c.y - half), Size(half * 2, half * 2), CornerRadius(6f))
            drawRoundRect(
                muted.copy(alpha = 0.6f), Offset(c.x - half, c.y - half), Size(half * 2, half * 2), CornerRadius(6f),
                style = Stroke(1.5f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 6f))),
            )
            val h = half * 2 * site.progress
            drawRect(ink.copy(alpha = 0.16f), Offset(c.x - half, c.y + half - h), Size(half * 2, h))
            label(text, "${site.title} · ${(site.progress * 100).toInt()}%", Offset(c.x, c.y + half + 4f), muted, below = true)
        }

        // The Prophet: a slow pulse at the heart of the Sanctuary.
        val pulse = 1f + 0.15f * sin(t * 1.6f)
        drawCircle(Color(0xFFFFC53D).copy(alpha = 0.18f), 26f * k * pulse, hub)
        drawCircle(Color(0xFFFFC53D), 7f * k.coerceAtLeast(0.6f), hub)

        val dot = (5f * k).coerceIn(2.5f, 9f)
        val groups = HashMap<String, ArrayList<Offset>>()
        for (w in layout.walkers) {
            val a = w.phase + t * w.speed
            groups.getOrPut(w.roleId) { ArrayList() }.add(at(w.cx + w.orbit * cos(a), w.cy + w.orbit * sin(a)))
        }
        for ((role, points) in groups) {
            drawPoints(points, PointMode.Points, RoleColors.of(role), strokeWidth = dot, cap = StrokeCap.Round)
        }
    }
}

private fun DrawScope.label(text: TextMeasurer, s: String, anchor: Offset, color: Color, below: Boolean) {
    val m = text.measure(s, TextStyle(fontSize = 11.sp, color = color))
    val y = if (below) anchor.y else anchor.y - m.size.height
    if (anchor.x + m.size.width / 2f < 0 || anchor.x - m.size.width / 2f > size.width) return
    drawText(m, topLeft = Offset(anchor.x - m.size.width / 2f, y))
}
