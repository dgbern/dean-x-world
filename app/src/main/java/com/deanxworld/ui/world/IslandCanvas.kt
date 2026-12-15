package com.deanxworld.ui.world

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import com.deanxworld.ui.common.RoleColors
import com.deanxworld.ui.world.island.Activity
import com.deanxworld.ui.world.island.Baked
import com.deanxworld.ui.world.island.District
import com.deanxworld.ui.world.island.Hash
import com.deanxworld.ui.world.island.Kind
import com.deanxworld.ui.world.island.Pose
import com.deanxworld.ui.world.island.Sprite
import com.deanxworld.ui.world.island.SpriteFor
import com.deanxworld.ui.world.island.Sprites
import com.deanxworld.ui.world.island.Structure
import com.deanxworld.ui.world.island.TILE_PX
import com.deanxworld.ui.world.island.Town
import com.deanxworld.ui.world.island.Walker
import java.util.IdentityHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Sprites become ImageBitmaps once, then are drawn with nearest-neighbour filtering. */
class SpriteAtlas {
    private val cache = IdentityHashMap<Sprite, ImageBitmap>()
    fun of(s: Sprite): ImageBitmap = cache.getOrPut(s) { Bitmap.createBitmap(s.px, s.w, s.h, Bitmap.Config.ARGB_8888).asImageBitmap() }
}

/** What the user tapped. */
sealed interface Picked {
    data class Citizen(val walker: Walker) : Picked
    data class Thing(val structure: Structure) : Picked
}

/** Everything drawn per frame, prepared off the main thread whenever the world changes. */
class IslandScene(
    val town: Town,
    val baked: Baked,
    val terrain: ImageBitmap,
    val walkers: List<Walker>,
    val monumental: Boolean,
) {
    val shimmerBuckets: List<List<Offset>> = List(4) { b ->
        val out = ArrayList<Offset>()
        var i = b * 2
        while (i + 1 < baked.shimmer.size) { out += Offset(baked.shimmer[i] + 0.5f, baked.shimmer[i + 1] + 0.5f); i += 8 }
        out
    }
    val emitters: List<Structure> = town.structures.filter {
        it.kind == Kind.KILN || it.kind == Kind.FORGE || it.kind == Kind.STEAM_WORKS || it.kind == Kind.CAMPFIRE ||
            (it.kind == Kind.COTTAGE && it.variant % 3 == 0) || (it.kind == Kind.STONE_HOUSE && it.variant % 4 == 0)
    }
    val testStand: Structure? = town.structures.firstOrNull { it.kind == Kind.TEST_FRAME || it.kind == Kind.TEST_STAND }
    val has = town.inputs::has
}

private val WATER = Color(0xFF1F4E8C)
private val SKIN = Color(0xFFF1C9A0)
private val LEGS = Color(0xFF3B3F46)

@Composable
fun IslandCanvas(
    scene: IslandScene,
    progressOf: (Long) -> Float,
    recentFailure: Boolean,
    selected: Picked?,
    onPick: (Picked?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val atlas = remember { SpriteAtlas() }
    val text = rememberTextMeasurer()
    val clock = remember { mutableFloatStateOf(0f) }
    var scale by remember { mutableFloatStateOf(0f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    // Until the user pans or zooms, keep the town framed even if the canvas is resized.
    var userMoved by remember { mutableStateOf(false) }
    var framedFor by remember { mutableStateOf(Size.Zero) }
    val pose = remember { Pose() }

    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { clock.floatValue = (it - start) / 1_000_000_000f }
    }

    val worldW = scene.baked.w.toFloat()
    val worldH = scene.baked.h.toFloat()

    Canvas(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .pointerInput(scene.baked) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val minScale = min(size.width / worldW, size.height / worldH) * 0.9f
                    val maxScale = size.width / 64f // about 64 world pixels (16 tiles) across at most
                    val ns = (scale * zoom).coerceIn(minScale, maxScale)
                    var o = centroid - (centroid - offset) * (ns / scale) + pan
                    // Keep some island on screen.
                    o = Offset(
                        o.x.coerceIn(size.width * 0.5f - worldW * ns, size.width * 0.5f),
                        o.y.coerceIn(size.height * 0.5f - worldH * ns, size.height * 0.5f),
                    )
                    scale = ns
                    offset = o
                    userMoved = true
                }
            }
            .pointerInput(scene) {
                detectTapGestures(
                    onDoubleTap = { at ->
                        // Double-tap zooms in around the finger; from the closest zoom it goes back out.
                        val maxScale = size.width / 64f
                        val ns = if (scale * 2.2f > maxScale * 1.01f) size.width / worldW * 2.8f else min(scale * 2.2f, maxScale)
                        offset = at - (at - offset) * (ns / scale)
                        scale = ns
                        userMoved = true
                    },
                ) { tap ->
                    val wx = (tap.x - offset.x) / scale
                    val wy = (tap.y - offset.y) / scale
                    onPick(pick(scene, wx, wy, scale, clock.floatValue, pose, atlas))
                }
            },
    ) {
        if (scale == 0f || (!userMoved && size != framedFor)) {
            framedFor = size
            // Start framed on the town, a little zoomed in.
            scale = size.width / worldW * 2.4f
            val (cx, cy) = scene.town.districtAt.getValue(District.SANCTUARY)
            offset = Offset(size.width / 2f - (cx * TILE_PX) * scale, size.height / 2f - (cy * TILE_PX) * scale)
        }
        val t = clock.floatValue
        val k = scale
        drawRect(WATER)
        // Visible world rectangle, for culling.
        val vx0 = -offset.x / k - 24
        val vy0 = -offset.y / k - 40
        val vx1 = (size.width - offset.x) / k + 24
        val vy1 = (size.height - offset.y) / k + 24
        val close = k >= 5f

        withTransform({ translate(offset.x, offset.y); scale(k, k, Offset.Zero) }) {
            drawImage(scene.terrain, IntOffset.Zero, IntSize(scene.baked.w, scene.baked.h), IntOffset.Zero, IntSize(scene.baked.w, scene.baked.h), filterQuality = FilterQuality.None)
            water(scene, t)
            conduits(scene, t)
            wires(scene)
            for (s in scene.town.structures) {
                if (s.x < vx0 || s.x > vx1 || s.y < vy0 || s.y - 40 > vy1) continue
                structure(s, scene, atlas, t, progressOf)
            }
            smoke(scene, t)
            if (recentFailure) scene.testStand?.let { failurePuff(it, t) }
            sky(scene, atlas, t)
            for (w in scene.walkers) {
                w.pose(t, pose)
                if (pose.x < vx0 || pose.x > vx1 || pose.y < vy0 || pose.y > vy1) continue
                citizen(w, pose, k, close, atlas, t, (selected as? Picked.Citizen)?.walker?.citizenId == w.citizenId)
            }
            clouds(t, worldW, worldH, k)
        }
        labels(scene, text, k, offset)
        (selected as? Picked.Thing)?.structure?.let { s ->
            val c = offset + Offset(s.x * k, (s.y + 2) * k)
            drawCircle(Color.White.copy(alpha = 0.8f), 3f + 2f * sin(t * 4f), c)
        }
    }
}

private fun DrawScope.sprite(atlas: SpriteAtlas, sp: Sprite, x: Int, y: Int, alpha: Float = 1f) {
    drawImage(atlas.of(sp), IntOffset.Zero, IntSize(sp.w, sp.h), IntOffset(x - sp.w / 2, y - sp.h), IntSize(sp.w, sp.h), alpha = alpha, filterQuality = FilterQuality.None)
}

private fun DrawScope.water(scene: IslandScene, t: Float) {
    scene.shimmerBuckets.forEachIndexed { b, pts ->
        val a = (0.5f + 0.5f * sin(t * 1.7f + b * 1.57f)) * 0.55f
        if (a > 0.05f) drawPoints(pts, PointMode.Points, Color(0xFFDDF2FF).copy(alpha = a), strokeWidth = 1f, cap = StrokeCap.Square)
    }
}

private fun DrawScope.conduits(scene: IslandScene, t: Float) {
    val tick = (t * 8f).toInt()
    for (ri in scene.town.conduitRoads) {
        val tiles = scene.town.roads.getOrNull(ri)?.tiles ?: continue
        for (i in tiles.indices) {
            if ((i + tick) % 5 != 0) continue
            val (x, y) = scene.town.tileCenter(tiles[i])
            drawRect(Color(0xFF4DF2FF), Offset(x - 0.5f, y - 0.5f), Size(1f, 1f))
            drawRect(Color(0xFF4DF2FF).copy(alpha = 0.25f), Offset(x - 1.5f, y - 1.5f), Size(3f, 3f))
        }
    }
}

private fun DrawScope.wires(scene: IslandScene) {
    val w = scene.town.wires
    var i = 0
    while (i + 3 < w.size) {
        val a = Offset(w[i], w[i + 1])
        val b = Offset(w[i + 2], w[i + 3])
        val mid = Offset((a.x + b.x) / 2, (a.y + b.y) / 2 + 1.5f)
        drawLine(Color(0xFF2A2630), a, mid, 0.35f)
        drawLine(Color(0xFF2A2630), mid, b, 0.35f)
        i += 4
    }
}

private fun DrawScope.structure(s: Structure, scene: IslandScene, atlas: SpriteAtlas, t: Float, progressOf: (Long) -> Float) {
    val frame = (t * 2f + (s.x % 7)).toInt()
    when (s.kind) {
        Kind.PARK -> return
        Kind.MEGASTRUCTURE -> { megastructure(s, t, if (s.scaffold) s.projectId?.let(progressOf) ?: 0f else 1f); return }
        else -> {}
    }
    val sp = SpriteFor.of(s, scene.monumental, frame) ?: return
    if (s.scaffold) {
        val p = (s.projectId?.let(progressOf) ?: 0f).coerceIn(0f, 1f)
        scaffold(atlas, sp, s.x, s.y, p, t, s.kind != Kind.SITE)
        return
    }
    sprite(atlas, sp, s.x, s.y)
    when (s.kind) {
        Kind.WINDMILL -> {
            val hub = Offset(s.x.toFloat(), s.y - 8f)
            for (b in 0 until 4) {
                val a = t * 1.8f + b * (PI / 2).toFloat() + s.variant
                drawLine(Color(0xFFF4F1E8), hub, hub + Offset(cos(a) * 6f, sin(a) * 6f), 1f)
            }
            drawRect(Color(0xFF6B4524), hub - Offset(0.5f, 0.5f), Size(1f, 1f))
        }
        Kind.SERVER_TOWER -> {
            drawCircle(Color(0xFF4DF2FF).copy(alpha = 0.12f + 0.06f * sin(t * 3f + s.x)), 5f, Offset(s.x.toFloat(), s.y - 6f))
            for (row in 0 until 5) if (Hash.unit(s.x.toLong(), row, (t * 3f).toInt()) < 0.6f) {
                drawRect(Color(0xFF4DF2FF), Offset(s.x - 1f, s.y - 11f + row * 2f), Size(2f, 1f))
            }
        }
        Kind.STREETLIGHT -> drawCircle(Color(0xFFFFE066).copy(alpha = 0.16f + 0.04f * sin(t * 2f + s.x)), 4f, Offset(s.x.toFloat(), s.y - 6.5f))
        Kind.FUSION_PLANT -> drawCircle(Color(0xFF4DF2FF).copy(alpha = 0.18f + 0.12f * sin(t * 2.4f)), 5f, Offset(s.x.toFloat(), s.y - 7.5f), style = Stroke(1f))
        Kind.LAUNCHPAD -> rocket(scene, atlas, s, t)
        Kind.TEMPLE, Kind.STANDING_STONES -> {
            // The Prophet's light.
            val c = Offset(s.x.toFloat(), s.y - 4f)
            drawCircle(Color(0xFFFFC53D).copy(alpha = 0.12f + 0.08f * sin(t * 1.6f)), 6f + sin(t * 1.6f), c)
        }
        Kind.LANDMARK -> {
            // A pennant on the monument's tip: find the first opaque row of the sprite.
            var tip = 0
            outer@ for (row in 0 until sp.h) for (col in 0 until sp.w) if (sp.px[row * sp.w + col] ushr 24 != 0) { tip = row; break@outer }
            val top = s.y - sp.h + tip.toFloat()
            drawRect(Color(0xFF6B4524), Offset(s.x - 0.5f, top - 5f), Size(0.6f, 5f))
            val wave = if (frame % 2 == 0) 0f else 0.6f
            drawRect(Color(0xFFE6B341), Offset(s.x + 0.1f, top - 5f + wave), Size(2.4f, 1.4f))
        }
        else -> {}
    }
}

/** A building rising behind scaffolding: the finished part shows from the ground up. */
private fun DrawScope.scaffold(atlas: SpriteAtlas, sp: Sprite, x: Int, y: Int, p: Float, t: Float, steel: Boolean) {
    val shown = (sp.h * p).toInt().coerceIn(0, sp.h)
    if (shown > 0) {
        drawImage(atlas.of(sp), IntOffset(0, sp.h - shown), IntSize(sp.w, shown), IntOffset(x - sp.w / 2, y - shown), IntSize(sp.w, shown), filterQuality = FilterQuality.None)
    }
    val pole = if (steel) Color(0xFF8A939E) else Color(0xFF9A6A3A)
    val x0 = x - sp.w / 2f - 1f
    val x1 = x + sp.w / 2f
    val top = y - sp.h * min(1f, p + 0.2f) - 1f
    for (px in listOf(x0, (x0 + x1) / 2f, x1)) drawRect(pole, Offset(px, top), Size(0.7f, y - top))
    var yy = y - 3f
    while (yy > top) { drawRect(pole, Offset(x0, yy), Size(x1 - x0 + 0.7f, 0.5f)); yy -= 4f }
    // A little crane with a swinging load.
    drawRect(pole, Offset(x1, top - 4f), Size(0.7f, 4f))
    drawRect(pole, Offset(x1 - 8f, top - 4f), Size(9f, 0.6f))
    val sway = sin(t * 1.3f) * 1.5f
    drawLine(Color(0xFF2A2630), Offset(x1 - 6f, top - 3.4f), Offset(x1 - 6f + sway, top + 1f), 0.3f)
    drawRect(Color(0xFF9A6A3A), Offset(x1 - 7f + sway, top + 1f), Size(2f, 1.5f))
}

private fun DrawScope.megastructure(s: Structure, t: Float, p: Float) {
    val cx = s.x.toFloat()
    val base = s.y.toFloat()
    val r = 16f
    val metal = Color(0xFFB3BCC6)
    val dark = Color(0xFF5E6773)
    // Pillars, then the great ring arch; under construction only part of it stands, inside scaffolding.
    drawRect(dark, Offset(cx - r - 2f, base - 10f), Size(4f, 10f))
    drawRect(dark, Offset(cx + r - 2f, base - 10f), Size(4f, 10f))
    val sweep = 180f * p
    drawArc(metal, 180f, sweep, false, Offset(cx - r, base - 10f - r), Size(2 * r, 2 * r), style = Stroke(3f))
    if (p >= 1f) {
        for (i in 0 until 7) {
            val a = PI + i * PI / 6
            val on = ((t * 2f).toInt() + i) % 3 == 0
            drawRect(if (on) Color(0xFF4DF2FF) else Color(0xFF1C8C9C), Offset(cx + cos(a).toFloat() * r - 0.5f, base - 10f + sin(a).toFloat() * r - 0.5f), Size(1f, 1f))
        }
    } else {
        val top = base - 10f - 2 * r * p
        for (x in listOf(cx - r - 3f, cx, cx + r + 2f)) drawRect(Color(0xFF8A939E), Offset(x, top), Size(0.7f, base - top))
        var yy = base - 2f
        while (yy > top) { drawRect(Color(0xFF8A939E), Offset(cx - r - 3f, yy), Size(2 * r + 6f, 0.5f)); yy -= 4f }
    }
    if (s.variant == 1 && p >= 1f) {
        // The space elevator: a tether to the sky with a climber.
        val topY = base - 10f - r
        drawLine(Color(0xFFE8E8E8), Offset(cx, topY), Offset(cx, -400f), 0.6f)
        val climb = ((t * 0.05f) % 1f)
        drawRect(Color(0xFF4DF2FF), Offset(cx - 1f, topY - climb * (topY + 400f) - 1f), Size(2f, 2f))
    }
}

private fun DrawScope.rocket(scene: IslandScene, atlas: SpriteAtlas, pad: Structure, t: Float) {
    val r = Sprites.ROCKET
    // A launch about once a minute.
    val ph = (t / 70f + 0.3f) % 1f
    val lift = if (ph > 0.85f) ((ph - 0.85f) / 0.15f).let { it * it * 500f } else 0f
    val x = pad.x
    val y = pad.y - 3 - lift.toInt()
    sprite(atlas, r, x, y)
    if (lift > 0f) {
        for (i in 0 until 8) {
            val d = i * 3f + (t * 30f) % 3f
            drawRect(if (i < 2) Color(0xFFFFE066) else Color(0xFFDDDDDD).copy(alpha = (0.6f - i * 0.07f).coerceAtLeast(0f)), Offset(x - 1f + sin(i + t * 9f) * 0.8f, y + d.toFloat()), Size(2f, 2f))
        }
    }
    if (scene.has("ORBITAL_SATELLITES")) {
        for (i in 0 until 3) {
            val a = t * (0.05f + i * 0.02f) + i * 2f
            if (((t * 2).toInt() + i) % 2 == 0) drawRect(Color.White, Offset(scene.baked.w / 2f + cos(a) * (180f + i * 40f), scene.baked.h / 2f + sin(a) * (220f + i * 30f)), Size(1.5f, 1.5f))
        }
    }
}

private fun DrawScope.smoke(scene: IslandScene, t: Float) {
    for (e in scene.emitters) {
        val steam = e.kind == Kind.STEAM_WORKS
        val (ox, oy) = when (e.kind) {
            Kind.STEAM_WORKS -> 2f to -13f
            Kind.FORGE -> 2.5f to -8f
            Kind.KILN -> -0.5f to -8f
            Kind.CAMPFIRE -> 0f to -3f
            Kind.COTTAGE -> 2.5f to -8f
            else -> 2.5f to -9f
        }
        val seed = e.x * 0.37f
        val n = if (steam) 6 else 4
        for (i in 0 until n) {
            val ph = (t * 0.22f + i.toFloat() / n + seed) % 1f
            val x = e.x + ox + sin(ph * 4f + seed) * 1.2f + ph * 5f
            val y = e.y + oy - ph * 14f
            val sz = 1f + ph * 2.5f
            val c = if (steam) Color(0xFFF4F4F4) else Color(0xFF9A9A9A)
            drawRect(c.copy(alpha = (1f - ph) * 0.55f), Offset(x - sz / 2, y - sz / 2), Size(sz, sz))
        }
        if (e.kind == Kind.FORGE || e.kind == Kind.CAMPFIRE) {
            for (i in 0 until 2) {
                val ph = (t * 0.9f + i * 0.5f + seed) % 1f
                drawRect(Color(0xFFFFE066).copy(alpha = 1f - ph), Offset(e.x + sin(seed + i * 3f) * 2f, e.y - 3f - ph * 6f), Size(0.6f, 0.6f))
            }
        }
    }
}

/** A puff of smoke over the test stand after a failed prototype. */
private fun DrawScope.failurePuff(stand: Structure, t: Float) {
    val ph = (t / 5f) % 1f
    if (ph > 0.6f) return
    val f = ph / 0.6f
    for (i in 0 until 6) {
        val a = i * 1.05f + 0.4f
        val r = 2f + f * 7f
        drawCircle(Color(0xFF55555C).copy(alpha = (1f - f) * 0.6f), 1.5f + f * 2.5f, Offset(stand.x + cos(a) * r, stand.y - 6f + sin(a) * r * 0.6f - f * 4f))
    }
}

private fun DrawScope.sky(scene: IslandScene, atlas: SpriteAtlas, t: Float) {
    if (!scene.has("AERONAUTICS")) return
    // A little glider circling the island.
    val a = t * 0.12f
    val x = scene.baked.w / 2f + cos(a) * 140f
    val y = scene.baked.h / 2f + sin(a) * 120f - 30f
    val dir = if (sin(a) > 0) -1f else 1f
    drawRect(Color(0xFFF4F1E8), Offset(x - 3f, y), Size(6f, 1f))
    drawRect(Color(0xFFC8613F), Offset(x - 0.5f, y - 1.5f), Size(1f, 4f))
    drawRect(Color(0xFFF4F1E8), Offset(x - 3f * dir - 0.5f, y - 1f), Size(1f, 1f))
    drawRect(Color.Black.copy(alpha = 0.12f), Offset(x - 3f + 10f, y + 26f), Size(6f, 1.5f))
}

private fun DrawScope.clouds(t: Float, worldW: Float, worldH: Float, k: Float) {
    // Clouds thin out as you zoom in, so close-ups stay clear.
    val fade = (1f - (k - 2f) / 5f).coerceIn(0f, 1f)
    if (fade <= 0f) return
    for (i in 0 until 6) {
        val speed = 2.2f + i * 0.6f
        val span = worldW + 160f
        val x = ((i * 137f + t * speed) % span) - 80f
        val y = 60f + (i * 149f) % (worldH - 120f)
        val seed = i * 31
        for (j in 0 until 7) {
            val bx = x + (Hash.unit(seed.toLong(), j) - 0.5f) * 26f
            val by = y + (Hash.unit(seed.toLong(), j, 1) - 0.5f) * 8f
            val bw = 8f + Hash.unit(seed.toLong(), j, 2) * 10f
            val bh = 4f + Hash.unit(seed.toLong(), j, 3) * 4f
            drawRect(Color.Black.copy(alpha = 0.07f * fade), Offset(bx + 14f, by + 22f), Size(bw, bh))
            drawRect(Color.White.copy(alpha = 0.78f * fade), Offset(bx, by), Size(bw, bh))
            drawRect(Color(0xFFE3EAF2).copy(alpha = 0.78f * fade), Offset(bx, by + bh - 1f), Size(bw, 1f))
        }
    }
}

private fun DrawScope.citizen(w: Walker, p: Pose, k: Float, close: Boolean, atlas: SpriteAtlas, t: Float, selected: Boolean) {
    val color = RoleColors.of(w.roleId)
    val x = floor(p.x)
    val y = floor(p.y)
    if (k < 2.5f) {
        drawRect(color, Offset(x, y - 2f), Size(1f, 2f))
        return
    }
    // A 3x5 person: head, shoulders, body, and legs that alternate as they walk.
    drawRect(SKIN, Offset(x, y - 5f), Size(1f, 1f))
    drawRect(color, Offset(x - 1f, y - 4f), Size(3f, 1f))
    drawRect(color, Offset(x, y - 3f), Size(1f, 1f))
    if (p.frame == 0) {
        drawRect(LEGS, Offset(x - 1f, y - 2f), Size(1f, 2f)); drawRect(LEGS, Offset(x + 1f, y - 2f), Size(1f, 2f))
    } else {
        drawRect(LEGS, Offset(x, y - 2f), Size(1f, 1f)); drawRect(LEGS, Offset(x + if (p.facingLeft) -1f else 1f, y - 1f), Size(1f, 1f))
    }
    if (selected) drawRect(Color.White, Offset(x - 2.5f, y - 6.5f), Size(6f, 8f), style = Stroke(0.5f))
    if (p.carrying) sprite(atlas, Sprites.CRATE, x.toInt() + 1, y.toInt() - 5)
    if (!close || !p.working) return

    val bob = sin(t * 3f + w.citizenId) * 0.6f
    // Icons come and go so a crowd doesn't turn into a wall of symbols.
    val showIcon = ((t + w.citizenId % 7) % 7f) < 3.5f
    when (w.activity) {
        Activity.BUILD -> {
            val down = ((t * 3f + w.citizenId % 5).toInt() and 1) == 0
            val hx = x + if (p.facingLeft) -2f else 2f
            drawRect(Color(0xFF6B4524), Offset(hx, y - (if (down) 3f else 5f)), Size(1f, 2f))
            drawRect(Color(0xFF8A939E), Offset(hx - 0.5f, y - (if (down) 3f else 5f)), Size(2f, 1f))
            if (down) {
                drawRect(Color(0xFFC09A68).copy(alpha = 0.7f), Offset(hx - 1.5f, y - 0.5f), Size(1f, 1f))
                drawRect(Color(0xFFFFE066), Offset(hx + 1.5f, y - 2.5f), Size(0.6f, 0.6f))
            }
        }
        Activity.THINK -> if (showIcon) sprite(atlas, Sprites.ICON_BULB, x.toInt() + 1, (y - 6f + bob).toInt())
        Activity.STORY -> if (showIcon) sprite(atlas, Sprites.ICON_SCROLL, x.toInt() + 1, (y - 6f + bob).toInt())
        Activity.CODE -> if (showIcon) sprite(atlas, Sprites.ICON_CODE, x.toInt() + 1, (y - 6f + bob).toInt())
        Activity.GEAR -> if (showIcon) sprite(atlas, Sprites.ICON_GEAR, x.toInt() + 1, (y - 6f + bob).toInt())
        Activity.READ -> if (showIcon) sprite(atlas, Sprites.ICON_BOOK, x.toInt() + 1, (y - 6f + bob).toInt())
        Activity.TEND -> {
            val ph = (t * 1.5f + w.citizenId % 3) % 1f
            drawRect(Color(0xFF6BC0F0), Offset(x + 2f, y - 3f + ph * 3f), Size(0.6f, 0.8f))
            if (showIcon) sprite(atlas, Sprites.ICON_HEART, x.toInt() + 1, (y - 6f + bob).toInt())
        }
        else -> {}
    }
}

private fun DrawScope.labels(scene: IslandScene, text: TextMeasurer, k: Float, offset: Offset) {
    if (k < 1.4f) return
    val style = TextStyle(fontSize = 10.sp, color = Color.White, fontWeight = FontWeight.Medium)
    val shadow = TextStyle(fontSize = 10.sp, color = Color.Black.copy(alpha = 0.6f), fontWeight = FontWeight.Medium)
    fun label(s: String, wx: Float, wy: Float) {
        val m = text.measure(s, style)
        val p = offset + Offset(wx * k - m.size.width / 2f, wy * k - m.size.height)
        if (p.x > size.width || p.y > size.height || p.x + m.size.width < 0 || p.y < 0) return
        drawText(text.measure(s, shadow), topLeft = p + Offset(1f, 1f))
        drawText(m, topLeft = p)
    }
    if (k < 7f) for ((d, at) in scene.town.districtAt) {
        if (d == District.SANCTUARY && k < 2.5f) continue
        label(d.label, at.first * TILE_PX + 2f, at.second * TILE_PX - 12f)
    }
    if (k >= 2.5f) for (s in scene.town.structures) if (s.kind == Kind.LANDMARK || s.kind == Kind.SITE || s.kind == Kind.MEGASTRUCTURE || s.kind == Kind.LAUNCHPAD) {
        label(s.title, s.x.toFloat(), s.y - 30f)
    }
}

/** What's under a tap: a citizen first (generous radius), then a building. */
fun pick(scene: IslandScene, wx: Float, wy: Float, k: Float, t: Float, pose: Pose, atlas: SpriteAtlas? = null): Picked? {
    val r = max(4f, 22f / k)
    var best: Walker? = null
    var bestD = r * r
    for (w in scene.walkers) {
        w.pose(t, pose)
        val dx = pose.x - wx
        val dy = (pose.y - 2.5f) - wy
        val d = dx * dx + dy * dy
        if (d < bestD) { bestD = d; best = w }
    }
    if (best != null) return Picked.Citizen(best)
    var hit: Structure? = null
    var hitArea = Float.MAX_VALUE
    for (s in scene.town.structures) {
        if (s.kind == Kind.TREE && s.title == "Forest") continue
        val sp = SpriteFor.of(s, scene.monumental, 0)
        val w = sp?.w ?: 36
        val h = sp?.h ?: 40
        val pad = max(0f, 10f / k)
        if (abs(wx - s.x) <= w / 2f + pad && wy <= s.y + pad && wy >= s.y - h - pad) {
            val area = (w * h).toFloat()
            if (area < hitArea) { hitArea = area; hit = s }
        }
    }
    return hit?.let { Picked.Thing(it) }
}
