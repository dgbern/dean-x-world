package com.deanxworld.ui.world

import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotateRad
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import com.deanxworld.domain.engine.WeatherKind
import com.deanxworld.ui.world.island.Flora
import com.deanxworld.ui.world.island.Kind
import com.deanxworld.ui.world.island.LiveFx
import com.deanxworld.ui.world.island.SkyFx
import com.deanxworld.ui.world.island.TILE_PX
import com.deanxworld.ui.world.island.Traffic
import kotlin.math.atan2
import kotlin.math.sin

/*
 * Phase 7 (DESIGN.md §12.G): drawing for roads between towns, the pier, the airport, vehicles,
 * ships, aircraft, weather and fireworks. Nothing here allocates per frame beyond Compose's own
 * value types; particle pools draw with one native call each.
 */

private val DIRT = Color(0xFF9A7B4F)
private val STONE = Color(0xFFB8B2A6)
private val ASPHALT = Color(0xFF3A3D44)
private val LANE = Color(0xFFFFE066)
private val PLANK = Color(0xFF8A5A2E)
private val CONCRETE = Color(0xFFC9C6BE)
private val RUNWAY = Color(0xFF34373D)
private val FILL = Color(0xFFB6A77A)

/** Ground-level transport: town links (by tier), the pier deck and the airport. */
private val roadBatch = ThreadLocal.withInitial { PixelBatch() }
private val laneBatch = ThreadLocal.withInitial { PixelBatch() }

internal fun DrawScope.transportGround(scene: IslandScene, t: Float, progressOf: (Long) -> Float, vx0: Float, vy0: Float, vx1: Float, vy1: Float) {
    val batch = roadBatch.get()!!
    val lanes = laneBatch.get()!!
    val tr = scene.town.transport ?: return
    val w = scene.town.map.w
    val (color, width) = when (tr.tier) { 1 -> DIRT to 2f; 2 -> STONE to 3f; 3 -> ASPHALT to 3f; else -> DIRT to 1f }
    for (r in tr.links) {
        for ((i, tile) in r.tiles.withIndex()) {
            val x = (tile % w) * TILE_PX + 2f
            val y = (tile / w) * TILE_PX + 2f
            if (x < vx0 || x > vx1 || y < vy0 || y > vy1) continue
            if (tr.tier == 0) {
                // Survey stakes while the first tracks are laid.
                if (i % 3 == 0) drawRect(DIRT, Offset(x - 0.5f, y - 1f), Size(1f, 2f))
                continue
            }
            batch.square(color, x - width / 2f, y - width / 2f, width)
            if (tr.tier == 3 && i % 2 == 0) lanes.square(LANE, x - 0.25f, y - 0.25f, 0.5f)
            if (tr.tram && i % 4 == 0) drawRect(Color(0xFF5E6773), Offset(x + 1.6f, y - 3f), Size(0.4f, 3f))
        }
    }
    batch.flush(this)
    lanes.flush(this)
    tr.pier?.let { p ->
        val n = p.tiles.size
        val shown = if (p.rising) ((p.projectId?.let(progressOf) ?: 0f) * n).toInt().coerceIn(1, n) else n
        for (i in 0 until shown) {
            val tile = p.tiles[i]
            val x = (tile % w) * TILE_PX.toFloat()
            val y = (tile / w) * TILE_PX.toFloat()
            if (p.concrete) {
                drawRect(CONCRETE, Offset(x - 0.5f, y - 0.5f), Size(5f, 5f))
                drawRect(Color(0xFF8F8B82), Offset(x - 0.5f, y + 4f), Size(5f, 0.6f))
            } else {
                drawRect(PLANK, Offset(x + 0.5f, y + 0.5f), Size(3f, 3f))
                drawRect(Color(0xFF6B4524), Offset(x + 0.5f, y + 1.5f), Size(3f, 0.4f))
            }
        }
        if (p.concrete && !p.rising) {
            // A harbor crane at the pier head, slowly swinging.
            val end = p.tiles.last()
            val cx = (end % w) * TILE_PX + 2f
            val cy = (end / w) * TILE_PX + 2f
            drawRect(Color(0xFFE6B341), Offset(cx - 0.5f, cy - 12f), Size(1f, 12f))
            val swing = sin(t * 0.4f) * 5f
            drawLine(Color(0xFFE6B341), Offset(cx, cy - 12f), Offset(cx + 6f + swing, cy - 11f), 0.8f)
            drawLine(Color(0xFF3B3F46), Offset(cx + 5f + swing, cy - 11f), Offset(cx + 5f + swing, cy - 6f), 0.3f)
        }
    }
    tr.airport?.let { a ->
        for (tile in a.leveled) drawRect(FILL, Offset((tile % w) * TILE_PX.toFloat(), (tile / w) * TILE_PX.toFloat()), Size(4f, 4f))
        val x0 = a.x0 * TILE_PX.toFloat()
        val x1 = (a.x1 + 1) * TILE_PX.toFloat()
        val ry0 = a.runwayY0 * TILE_PX.toFloat()
        val rh = (a.runwayY1 - a.runwayY0 + 1) * TILE_PX.toFloat()
        val p = if (a.rising) (a.projectId?.let(progressOf) ?: 0f).coerceIn(0f, 1f) else 1f
        // Earthworks first, then asphalt rolling down the strip as it is built.
        drawRect(FILL, Offset(x0, ry0), Size(x1 - x0, rh))
        drawRect(RUNWAY, Offset(x0, ry0), Size((x1 - x0) * p, rh))
        if (!a.rising) {
            var x = x0 + 4f
            while (x < x1 - 6f) { drawRect(Color.White.copy(alpha = 0.85f), Offset(x, ry0 + rh / 2f - 0.3f), Size(3f, 0.6f)); x += 7f }
            drawRect(Color(0xFF8F8B82), Offset(a.apronX - 26f, a.apronY - 3f), Size(32f, 7f))
        }
    }
}

/** Cars, carts, trams and boats (aircraft on the ground too). */
internal fun DrawScope.traffic(traffic: Traffic, vx0: Float, vy0: Float, vx1: Float, vy1: Float) {
    for (m in traffic.road) {
        if (m.x < vx0 || m.x > vx1 || m.y < vy0 || m.y > vy1) continue
        vehicle(m)
    }
    for (m in traffic.ships) {
        if (!m.visible || m.x < vx0 || m.x > vx1 || m.y < vy0 || m.y > vy1) continue
        ship(m)
    }
    for (m in traffic.planes) if (m.alt < 2f) plane(m)
}

/** Aircraft in the air, drawn above the clouds with a shadow on the ground. */
internal fun DrawScope.aircraft(traffic: Traffic) {
    for (m in traffic.planes) if (m.alt >= 2f) {
        drawRect(Color.Black.copy(alpha = 0.14f), Offset(m.x - 3f + m.alt * 0.3f, m.y - 0.5f), Size(6f, 1.5f))
        plane(m)
    }
}

private fun DrawScope.vehicle(m: Traffic.Mover) {
    val ang = atan2(m.hy, m.hx)
    val c = Offset(m.x, m.y)
    rotateRad(ang, c) {
        when (m.type) {
            Traffic.Type.CART -> {
                drawRect(Color(0xFF9A6A3A), Offset(m.x - 1.5f, m.y - 0.8f), Size(3f, 1.6f))
                drawRect(Color(0xFF3B3F46), Offset(m.x - 1f, m.y + 0.8f), Size(0.6f, 0.4f))
            }
            Traffic.Type.CARRIAGE -> {
                drawRect(Color(0xFF6B4524), Offset(m.x + 1.2f, m.y - 0.5f), Size(1.6f, 1f)) // horse
                drawRect(Color(0xFFC8613F), Offset(m.x - 1.8f, m.y - 1f), Size(3f, 2f))
            }
            Traffic.Type.CAR -> {
                val body = CAR_COLORS[(m.phase * 7).toInt().mod(CAR_COLORS.size)]
                drawRect(body, Offset(m.x - 1.5f, m.y - 0.9f), Size(3f, 1.8f))
                drawRect(Color(0xFF6BC0F0), Offset(m.x + 0.3f, m.y - 0.7f), Size(0.7f, 1.4f))
            }
            Traffic.Type.BUS -> {
                drawRect(Color(0xFFE6B341), Offset(m.x - 2.5f, m.y - 1f), Size(5f, 2f))
                drawRect(Color(0xFF6BC0F0), Offset(m.x - 2f, m.y - 0.8f), Size(4f, 0.5f))
            }
            Traffic.Type.TRAM -> {
                drawRect(Color(0xFFF4F1E8), Offset(m.x - 3.5f, m.y - 1f), Size(7f, 2f))
                drawRect(Color(0xFF1C8C9C), Offset(m.x - 3.5f, m.y - 0.2f), Size(7f, 0.6f))
            }
            else -> {}
        }
    }
}

private fun DrawScope.ship(m: Traffic.Mover) {
    val ang = atan2(m.hy, m.hx)
    val c = Offset(m.x, m.y)
    drawLine(Color.White.copy(alpha = 0.35f), c, c - Offset(m.hx * 5f, m.hy * 5f), 0.6f) // wake
    rotateRad(ang, c) {
        when (m.type) {
            Traffic.Type.SAILBOAT -> drawRect(Color(0xFF9A6A3A), Offset(m.x - 1.5f, m.y - 0.6f), Size(3f, 1.2f))
            Traffic.Type.FISHING -> {
                drawRect(Color(0xFFC8613F), Offset(m.x - 2f, m.y - 0.8f), Size(4f, 1.6f))
                drawRect(Color(0xFFF4F1E8), Offset(m.x - 0.5f, m.y - 0.5f), Size(1f, 1f))
            }
            Traffic.Type.FERRY -> {
                drawRect(Color(0xFFF4F1E8), Offset(m.x - 3f, m.y - 1.2f), Size(6f, 2.4f))
                drawRect(Color(0xFF3A7FC0), Offset(m.x - 3f, m.y + 0.4f), Size(6f, 0.6f))
            }
            Traffic.Type.BARGE -> {
                drawRect(Color(0xFF8C3B27), Offset(m.x - 4f, m.y - 1.3f), Size(8f, 2.6f))
                drawRect(Color(0xFF3A7FC0), Offset(m.x - 3f, m.y - 1f), Size(2f, 2f))
                drawRect(Color(0xFFE6B341), Offset(m.x - 0.8f, m.y - 1f), Size(2f, 2f))
            }
            else -> {}
        }
    }
    if (m.type == Traffic.Type.SAILBOAT) {
        // The sail stays upright, whichever way the boat points.
        drawRect(Color(0xFFF4F1E8), Offset(m.x - 0.2f, m.y - 4f), Size(1.6f, 3.4f))
        drawRect(Color(0xFF6B4524), Offset(m.x - 0.4f, m.y - 4.2f), Size(0.3f, 3.8f))
    }
}

private fun DrawScope.plane(m: Traffic.Mover) {
    val y = m.y - m.alt
    val ang = atan2(m.hy, m.hx)
    val c = Offset(m.x, y)
    rotateRad(ang, c) {
        val body = if (m.type == Traffic.Type.PROP) Color(0xFFC8613F) else Color(0xFFF4F1E8)
        drawRect(body, Offset(m.x - 3f, y - 0.5f), Size(6f, 1f))
        drawRect(body, Offset(m.x - 0.5f, y - 3f), Size(1.4f, 6f))
        drawRect(body, Offset(m.x - 3f, y - 1.5f), Size(0.8f, 3f))
        drawRect(Color(0xFF3A7FC0), Offset(m.x + 1.5f, y - 0.3f), Size(1f, 0.6f))
    }
}

private val CAR_COLORS = listOf(Color(0xFFC8613F), Color(0xFF3A7FC0), Color(0xFFF4F1E8), Color(0xFF4DAA52), Color(0xFF2A2630))

/** After dark: headlights and tail lights on the roads, cabin lights on the water, beacons on aircraft and the runway. */
internal fun DrawScope.trafficLights(scene: IslandScene, traffic: Traffic, t: Float, night: Float) {
    if (night < 0.15f) return
    val head = Color(0xFFFFF1B0)
    for (m in traffic.road) {
        if (m.type == Traffic.Type.CART) continue
        val f = Offset(m.x + m.hx * 2.2f, m.y + m.hy * 2.2f)
        drawCircle(head.copy(alpha = 0.9f * night), 0.6f, f)
        drawCircle(head.copy(alpha = 0.16f * night), 3f, f + Offset(m.hx * 2f, m.hy * 2f))
        drawCircle(Color(0xFFFF4040).copy(alpha = 0.8f * night), 0.4f, Offset(m.x - m.hx * 2f, m.y - m.hy * 2f))
    }
    for (m in traffic.ships) if (m.visible) drawCircle(Color(0xFFFFE28A).copy(alpha = 0.8f * night), 0.5f, Offset(m.x, m.y - 1f))
    val blink = ((t * 2f).toInt() % 2 == 0)
    for (m in traffic.planes) {
        val y = m.y - m.alt
        if (blink) drawCircle(Color(0xFFFF4040).copy(alpha = night), 0.6f, Offset(m.x - m.hy * 3f, y + m.hx * 3f))
        else drawCircle(Color(0xFF40FF70).copy(alpha = night), 0.6f, Offset(m.x + m.hy * 3f, y - m.hx * 3f))
    }
    scene.town.transport?.airport?.takeIf { !it.rising }?.let { a ->
        val y0 = a.runwayY0 * TILE_PX - 0.5f
        val y1 = (a.runwayY1 + 1) * TILE_PX + 0.5f
        var x = a.x0 * TILE_PX + 2f
        val x1 = (a.x1 + 1) * TILE_PX - 2f
        while (x < x1) {
            drawCircle(Color(0xFFFFE066).copy(alpha = 0.85f * night), 0.45f, Offset(x, y0))
            drawCircle(Color(0xFFFFE066).copy(alpha = 0.85f * night), 0.45f, Offset(x, y1))
            x += 6f
        }
    }
}

private val rainPaint = Paint().apply { color = 0x99B9D7F0.toInt(); strokeWidth = 0.5f; isAntiAlias = false }
private val windPaint = Paint().apply { color = 0x55FFFFFF; strokeWidth = 0.6f; isAntiAlias = false }
private val sparkPaint = Paint().apply { strokeWidth = 1.2f; strokeCap = Paint.Cap.SQUARE; isAntiAlias = false }

/** Rain or wind over what is on screen (world coordinates, inside the island transform). */
internal fun DrawScope.weather(fx: LiveFx, sky: SkyFx, t: Float, vx0: Float, vy0: Float, vx1: Float, vy1: Float) {
    when (fx.weather) {
        WeatherKind.RAIN -> {
            drawRect(Color(0xFF34465E).copy(alpha = 0.16f), Offset(vx0, vy0), Size(vx1 - vx0, vy1 - vy0))
            sky.stepRain(t, vx0, vy0, vx1, vy1, windy = false)
            drawIntoCanvas { it.nativeCanvas.drawLines(sky.rain, rainPaint) }
        }
        WeatherKind.WINDY -> {
            sky.stepWind(t, vx0, vy0, vx1, vy1)
            drawIntoCanvas { it.nativeCanvas.drawLines(sky.wind, windPaint) }
        }
        WeatherKind.CLEAR -> {}
    }
}

/** Festival fireworks over the plazas at night (lanterns instead, before the people know chemistry). */
internal fun DrawScope.festival(fx: LiveFx, sky: SkyFx, sites: FloatArray, dt: Float, t: Float, night: Float) {
    if (fx.festival == null || sites.isEmpty()) return
    if (!fx.fireworks || night < 0.35f) {
        // Lanterns strung over the plazas.
        var i = 0
        while (i + 1 < sites.size) {
            for (k in 0 until 6) {
                val x = sites[i] - 10f + k * 4f
                val y = sites[i + 1] - 9f + sin(k * 1.3f) * 1.5f
                drawCircle(Color(0xFFFF9A2E).copy(alpha = 0.6f + 0.3f * night * (0.5f + 0.5f * sin(t * 3f + k))), 0.8f, Offset(x, y))
            }
            i += 2
        }
        return
    }
    sky.stepFireworks(dt, sites)
    drawIntoCanvas { c ->
        for (b in 0 until SkyFx.BURSTS) {
            val a = sky.burstAlpha[b]
            if (a <= 0f) continue
            sparkPaint.color = (sky.burstColor[b] and 0x00FFFFFF) or ((a * 255).toInt() shl 24)
            c.nativeCanvas.drawPoints(sky.sparks, b * SkyFx.SPARKS * 2, SkyFx.SPARKS * 2, sparkPaint)
        }
    }
}

/** Expedition flora: new flower colours in every park and flower bed. */
internal fun DrawScope.flora(scene: IslandScene, fx: LiveFx, vx0: Float, vy0: Float, vx1: Float, vy1: Float) {
    if (fx.flora.isEmpty()) return
    val colors = fx.flora.sorted().map { Color(Flora.COLORS[it % Flora.COLORS.size]) }
    val b = roadBatch.get()!!
    for (s in scene.town.structures) {
        if (s.kind != Kind.PARK && s.kind != Kind.FLOWERS && s.kind != Kind.FOUNTAIN) continue
        if (s.x < vx0 || s.x > vx1 || s.y < vy0 || s.y > vy1) continue
        for (k in 0 until 5) {
            val c = colors[(k + s.x) % colors.size]
            b.square(c, s.x - 5f + k * 2.3f, s.y - 1.5f - (k % 2))
        }
    }
    b.flush(this)
}

@Suppress("unused")
private val keepStroke = Stroke(1f)
