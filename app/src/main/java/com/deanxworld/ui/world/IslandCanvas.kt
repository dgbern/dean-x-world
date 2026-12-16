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
import com.deanxworld.ui.world.island.CitizenPlan
import com.deanxworld.ui.world.island.Beat
import com.deanxworld.ui.world.island.Motifs
import com.deanxworld.ui.world.island.Roamer
import com.deanxworld.ui.world.island.RoamContext
import com.deanxworld.ui.world.island.Roaming
import com.deanxworld.domain.engine.TimeScale
import androidx.compose.runtime.rememberUpdatedState
import kotlin.math.exp
import com.deanxworld.ui.world.island.Baked
import com.deanxworld.ui.world.island.District
import com.deanxworld.ui.world.island.Hash
import com.deanxworld.ui.world.island.Kind
import com.deanxworld.ui.world.island.Sprite
import com.deanxworld.ui.world.island.SpriteFor
import com.deanxworld.ui.world.island.Sprites
import com.deanxworld.ui.world.island.Structure
import com.deanxworld.ui.world.island.TILE_PX
import com.deanxworld.ui.world.island.Town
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
    private val windowCache = IdentityHashMap<Sprite, IntArray>()
    /** Phase 7: batched pixels for crowds, windows and roads. */
    val batch = PixelBatch()
    fun of(s: Sprite): ImageBitmap = cache.getOrPut(s) { Bitmap.createBitmap(s.px, s.w, s.h, Bitmap.Config.ARGB_8888).asImageBitmap() }
    /** Window pixels (pale yellow) as x, y pairs: they light up at night. */
    fun windows(s: Sprite): IntArray = windowCache.getOrPut(s) {
        val lit = com.deanxworld.ui.world.island.Palette.of('g')
        val out = ArrayList<Int>()
        for (i in s.px.indices) if (s.px[i] == lit) { out += i % s.w; out += i / s.w }
        out.toIntArray()
    }
}

/** What the user tapped. */
sealed interface Picked {
    data class Citizen(val citizenId: Long) : Picked
    data class Thing(val structure: Structure) : Picked
    /** Phase 7: a vehicle, ship or aircraft (UI only). */
    data class Vehicle(val mover: com.deanxworld.ui.world.island.Traffic.Mover) : Picked
}

/** Everything drawn per frame, prepared off the main thread whenever the world changes. */
class IslandScene(
    val town: Town,
    val baked: Baked,
    val terrain: ImageBitmap,
    val ctx: RoamContext,
    val plans: List<CitizenPlan>,
    val monumental: Boolean,
    /** Phase 7: the town's unchanging buildings, pre-composited (null draws every building live). */
    val layer: StaticLayer? = null,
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
    /** Things that glow after dark. */
    val lights: List<Structure> = town.structures.filter {
        it.kind == Kind.CAMPFIRE || it.kind == Kind.STREETLIGHT || it.kind == Kind.SERVER_TOWER || it.kind == Kind.FUSION_PLANT ||
            it.kind == Kind.TEMPLE || it.kind == Kind.LANDMARK || it.kind == Kind.LAUNCHPAD || it.kind == Kind.FORGE || it.kind == Kind.KILN
    }
    val homes: List<Structure> = town.houses
    /** Phase 5.2: remodeled buildings, whose arches and windows glow at night. */
    val remodeled: List<Structure> = town.structures.filter { it.motif != null || (it.kind == Kind.CREATION && !it.scaffold) }
    /** Phase 7: plazas where festivals gather and fireworks go up (world px, x y pairs). */
    val festivalSites: FloatArray = (town.grounds.filter { it.kind == com.deanxworld.ui.world.island.GroundKind.PLAZA }.take(4)
        .flatMap { listOf((it.x0 + it.x1 + 1) * TILE_PX / 2f, (it.y0 + it.y1 + 1) * TILE_PX / 2f) } +
        // Phase 8A: the people's own gathering hubs host festivals too.
        (town.freeWill?.hubs?.take(8)?.toList() ?: emptyList())).toFloatArray()
}

private val WATER = Color(0xFF1F4E8C)
private val SKIN = Color(0xFFF1C9A0)
private val LEGS = Color(0xFF3B3F46)
private val NIGHT = Color(0xFF0A1033)

/** How dark it is (0 day .. 1 deep night) and how warm the dusk glow is, from the time of day. */
fun nightOf(dayFraction: Float): Pair<Float, Float> {
    val sun = cos(2f * PI.toFloat() * (dayFraction - 0.5f)) // 1 at noon, -1 at midnight
    val night = ((0.15f - sun) / 0.55f).coerceIn(0f, 1f)
    val dusk = (1f - abs(sun - 0.05f) / 0.25f).coerceIn(0f, 1f)
    return night to dusk
}

@Composable
fun IslandCanvas(
    scene: IslandScene,
    roaming: Roaming,
    worldTimeMs: Long,
    timeScale: Int,
    progressOf: (Long) -> Float,
    recentFailure: Boolean,
    selected: Picked?,
    followId: Long?,
    onPick: (Picked?) -> Unit,
    onUserMove: () -> Unit,
    modifier: Modifier = Modifier,
    traffic: com.deanxworld.ui.world.island.Traffic? = null,
    fx: com.deanxworld.ui.world.island.LiveFx? = null,
) {
    val atlas = remember { SpriteAtlas() }
    val sky = remember { com.deanxworld.ui.world.island.SkyFx() }
    val frameDt = remember { floatArrayOf(0f) }
    val latestTraffic by rememberUpdatedState(traffic)
    val text = rememberTextMeasurer()
    val clock = remember { mutableFloatStateOf(0f) }
    var scale by remember { mutableFloatStateOf(0f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var canvasSize by remember { mutableStateOf(Size.Zero) }
    // Until the user pans or zooms, keep the town framed even if the canvas is resized.
    var userMoved by remember { mutableStateOf(false) }
    var framedFor by remember { mutableStateOf(Size.Zero) }
    // The time of day, run on smoothly between world ticks.
    val shownWorld = remember { longArrayOf(worldTimeMs) }
    val latestWorld by rememberUpdatedState(worldTimeMs)
    val latestScale by rememberUpdatedState(timeScale)
    val following by rememberUpdatedState(followId)

    LaunchedEffect(roaming) {
        val start = withFrameNanos { it }
        var last = start
        while (true) withFrameNanos { now ->
            val dt = (now - last) / 1_000_000_000f
            last = now
            val t = (now - start) / 1_000_000_000f
            roaming.step(dt, t)
            latestTraffic?.step(dt, t)
            frameDt[0] = dt.coerceAtMost(0.1f)
            // Day/night: advance at the sim's pace and ease toward each new snapshot.
            val est = shownWorld[0] + (dt.coerceAtMost(0.1f) * 1000f * latestScale).toLong()
            val gap = latestWorld - est
            shownWorld[0] = if (abs(gap) > TimeScale.DAY_MS / 2) latestWorld else est + (gap * (dt * 0.8f).coerceAtMost(1f)).toLong()
            // Follow-cam: glide toward the chosen citizen and zoom in a little.
            following?.let { id -> roaming.roamers[id] }?.let { r ->
                if (scale > 0f && canvasSize.width > 0f) {
                    val a = (1f - exp(-dt * 3.5f))
                    val wantK = max(scale, canvasSize.width / 640f * 6f).coerceAtMost(canvasSize.width / 64f)
                    val k = scale + (wantK - scale) * a
                    val target = Offset(canvasSize.width / 2f - r.x * k, canvasSize.height * 0.4f - (r.y - 3f) * k)
                    offset = Offset(offset.x + (target.x - offset.x) * a, offset.y + (target.y - offset.y) * a)
                    scale = k
                }
            }
            clock.floatValue = t
        }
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
                    if (pan.getDistance() > 2f || zoom != 1f) onUserMove()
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
                        onUserMove()
                    },
                ) { tap ->
                    val wx = (tap.x - offset.x) / scale
                    val wy = (tap.y - offset.y) / scale
                    val v = latestTraffic?.nearest(wx, wy, max(2.5f, 10f / scale))
                    onPick(if (v != null && roaming.nearest(wx, wy, max(3f, 12f / scale)) == null) Picked.Vehicle(v) else pick(scene, roaming, wx, wy, scale))
                }
            },
    ) {
        canvasSize = size
        if (scale == 0f || (!userMoved && size != framedFor && following == null)) {
            framedFor = size
            // Start framed on the town, a little zoomed in.
            scale = size.width / worldW * 2.4f
            val (cx, cy) = scene.town.districtAt.getValue(District.SANCTUARY)
            offset = Offset(size.width / 2f - (cx * TILE_PX) * scale, size.height / 2f - (cy * TILE_PX) * scale)
        }
        val t = clock.floatValue
        val k = scale
        val (night, dusk) = nightOf(((shownWorld[0] % TimeScale.DAY_MS).toFloat() / TimeScale.DAY_MS))
        drawRect(WATER)
        // Visible world rectangle, for culling.
        val vx0 = -offset.x / k - 24
        val vy0 = -offset.y / k - 40
        val vx1 = (size.width - offset.x) / k + 24
        val vy1 = (size.height - offset.y) / k + 24
        val close = k >= 5f
        val selectedId = (selected as? Picked.Citizen)?.citizenId

        drawWorld(scene, roaming, atlas, sky, traffic, fx, progressOf, recentFailure, selectedId, t, k, offset, night, dusk, frameDt[0], vx0, vy0, vx1, vy1)
        labels(scene, text, k, offset)
        (selected as? Picked.Thing)?.structure?.let { s ->
            val c = offset + Offset(s.x * k, (s.y + 2) * k)
            drawCircle(Color.White.copy(alpha = 0.8f), 3f + 2f * sin(t * 4f), c)
        }
    }
}

/**
 * One frame of the island in world space: terrain, works, people, traffic, sky, night and festivals.
 * Split out of [IslandCanvas] so an on-device test can time it into an off-screen bitmap.
 */
/** Test-only section timing for [drawWorld]; off in the app. */
internal object FrameProbe {
    @Volatile var on = false
    val ns = LongArray(16)
    val names = listOf("terrain+water", "transportGround", "conduits+wires", "structures", "flora", "traffic", "beautify+smoke", "sky", "citizens", "sparks", "clouds", "aircraft", "weather", "night", "festival")
}

internal fun DrawScope.drawWorld(
    scene: IslandScene, roaming: Roaming, atlas: SpriteAtlas, sky: com.deanxworld.ui.world.island.SkyFx,
    traffic: com.deanxworld.ui.world.island.Traffic?, fx: com.deanxworld.ui.world.island.LiveFx?,
    progressOf: (Long) -> Float, recentFailure: Boolean, selectedId: Long?,
    t: Float, k: Float, offset: Offset, night: Float, dusk: Float, dt: Float,
    vx0: Float, vy0: Float, vx1: Float, vy1: Float,
) {
    val worldW = scene.baked.w.toFloat()
    val worldH = scene.baked.h.toFloat()
    val close = k >= 5f
    withTransform({ translate(offset.x, offset.y); scale(k, k, Offset.Zero) }) {
        var probeT = if (FrameProbe.on) System.nanoTime() else 0L
        drawImage(scene.terrain, IntOffset.Zero, IntSize(scene.baked.w, scene.baked.h), IntOffset.Zero, IntSize(scene.baked.w, scene.baked.h), filterQuality = FilterQuality.None)
        water(scene, t)
        if (FrameProbe.on) { val n = System.nanoTime(); FrameProbe.ns[0] += n - probeT; probeT = n }
        transportGround(scene, t, progressOf, vx0, vy0, vx1, vy1)
        if (FrameProbe.on) { val n = System.nanoTime(); FrameProbe.ns[1] += n - probeT; probeT = n }
        conduits(scene, t)
        wires(scene)
        if (FrameProbe.on) { val n = System.nanoTime(); FrameProbe.ns[2] += n - probeT; probeT = n }
        val layer = scene.layer
        if (layer != null) {
            val sz = IntSize(layer.image.width, layer.image.height)
            drawImage(layer.image, IntOffset.Zero, sz, IntOffset(layer.x0, layer.y0), sz, filterQuality = FilterQuality.None)
        }
        for (s in scene.town.structures) {
            if (s.x < vx0 || s.x > vx1 || s.y < vy0 || s.y - 40 > vy1) continue
            if (layer != null && s in layer) {
                if (s.kind in StaticLayer.EXTRAS) structure(s, scene, atlas, t, progressOf, baked = true)
                continue
            }
            structure(s, scene, atlas, t, progressOf)
        }
        if (FrameProbe.on) { val n = System.nanoTime(); FrameProbe.ns[3] += n - probeT; probeT = n }
        fx?.let { flora(scene, it, vx0, vy0, vx1, vy1) }
        if (FrameProbe.on) { val n = System.nanoTime(); FrameProbe.ns[4] += n - probeT; probeT = n }
        traffic?.let { traffic(it, vx0, vy0, vx1, vy1) }
        scene.town.freeWill?.let { freeWillLive(it, t, vx0, vy0, vx1, vy1) }
        if (FrameProbe.on) { val n = System.nanoTime(); FrameProbe.ns[5] += n - probeT; probeT = n }
        scene.town.inputs.beautifyProjectId?.let { beautifyMarkers(scene, progressOf(it)) }
        smoke(scene, t)
        if (FrameProbe.on) { val n = System.nanoTime(); FrameProbe.ns[6] += n - probeT; probeT = n }
        if (recentFailure) scene.testStand?.let { failurePuff(it, t) }
        sky(scene, atlas, t)
        if (FrameProbe.on) { val n = System.nanoTime(); FrameProbe.ns[7] += n - probeT; probeT = n }
        for (r in roaming.roamers.values) {
            if (r.x < vx0 || r.x > vx1 || r.y < vy0 || r.y > vy1) continue
            citizenBody(r, k, atlas.batch)
        }
        atlas.batch.flush(this)
        for (r in roaming.roamers.values) {
            if (r.x < vx0 || r.x > vx1 || r.y < vy0 || r.y > vy1) continue
            val sel = r.citizenId == selectedId
            if (sel || r.carrying || (close && r.working)) citizen(r, k, close, atlas, t, sel)
        }
        if (FrameProbe.on) { val n = System.nanoTime(); FrameProbe.ns[8] += n - probeT; probeT = n }
        sparks(roaming, t, close, atlas)
        if (FrameProbe.on) { val n = System.nanoTime(); FrameProbe.ns[9] += n - probeT; probeT = n }
        clouds(t, worldW, worldH, k)
        if (FrameProbe.on) { val n = System.nanoTime(); FrameProbe.ns[10] += n - probeT; probeT = n }
        traffic?.let { aircraft(it) }
        if (FrameProbe.on) { val n = System.nanoTime(); FrameProbe.ns[11] += n - probeT; probeT = n }
        fx?.let { weather(it, sky, t, vx0, vy0, vx1, vy1) }
        if (FrameProbe.on) { val n = System.nanoTime(); FrameProbe.ns[12] += n - probeT; probeT = n }
        if (dusk > 0.01f) drawRect(Color(0xFFFF8A3D).copy(alpha = 0.10f * dusk), Offset.Zero, Size(worldW, worldH))
        if (night > 0.01f) {
            drawRect(NIGHT.copy(alpha = 0.48f * night), Offset(-2000f, -2000f), Size(worldW + 4000f, worldH + 4000f))
            nightLights(scene, atlas, t, night, vx0, vy0, vx1, vy1)
            traffic?.let { trafficLights(scene, it, t, night) }
        }
        if (FrameProbe.on) { val n = System.nanoTime(); FrameProbe.ns[13] += n - probeT; probeT = n }
        fx?.let { festival(it, sky, scene.festivalSites, dt, t, night) }
        if (FrameProbe.on) { val n = System.nanoTime(); FrameProbe.ns[14] += n - probeT; probeT = n }
    }
}

/** After dark: windows, streetlights, fires and the cyan server towers glow. */
private fun DrawScope.nightLights(scene: IslandScene, atlas: SpriteAtlas, t: Float, night: Float, vx0: Float, vy0: Float, vx1: Float, vy1: Float) {
    val warm = Color(0xFFFFD27A)
    val cyan = Color(0xFF4DF2FF)
    // Quantised so the batch reuses its paints as night deepens.
    val n = (night * 32f).toInt() / 32f
    val lit = warm.copy(alpha = n)
    val glow = warm.copy(alpha = 0.18f * n)
    val b = atlas.batch
    for (h in scene.homes + scene.remodeled) {
        if (h.x < vx0 || h.x > vx1 || h.y < vy0 || h.y - 20 > vy1) continue
        // Most homes have a lamp on; a few have turned in.
        if (h.motif == null && Hash.unit(h.x.toLong(), h.y, (t / 20f).toInt()) < 0.2f) continue
        val sp = SpriteFor.of(h, scene.monumental, 0) ?: continue
        val win = atlas.windows(sp)
        var i = 0
        while (i + 1 < win.size) {
            val wx = h.x - sp.w / 2 + win[i] + 0.5f
            val wy = h.y - sp.h + win[i + 1] + 0.5f
            b.dot(glow, wx, wy, 2f)
            b.square(lit, wx - 0.5f, wy - 0.5f)
            i += 2
        }
    }
    b.flush(this)
    for (s in scene.lights) {
        if (s.x < vx0 || s.x > vx1 || s.y < vy0 || s.y - 30 > vy1) continue
        val flick = 0.85f + 0.15f * sin(t * 9f + s.x)
        when (s.kind) {
            Kind.CAMPFIRE, Kind.FORGE, Kind.KILN -> {
                val c = Offset(s.x.toFloat(), s.y - 2f)
                drawCircle(Color(0xFFFF9A2E).copy(alpha = 0.22f * night * flick), 9f, c)
                drawCircle(Color(0xFFFFC14D).copy(alpha = 0.30f * night * flick), 4f, c)
            }
            Kind.STREETLIGHT -> {
                val c = Offset(s.x.toFloat(), s.y - 6.5f)
                drawCircle(warm.copy(alpha = 0.9f * night), 0.8f, c)
                drawCircle(warm.copy(alpha = 0.22f * night), 5f, c + Offset(0f, 3f))
            }
            Kind.SERVER_TOWER, Kind.FUSION_PLANT -> {
                val c = Offset(s.x.toFloat(), s.y - 6f)
                drawCircle(cyan.copy(alpha = (0.22f + 0.08f * sin(t * 3f + s.x)) * night), 8f, c)
                for (row in 0 until 5) if (Hash.unit(s.x.toLong(), row, (t * 3f).toInt()) < 0.6f) {
                    drawRect(cyan.copy(alpha = night), Offset(s.x - 1f, s.y - 11f + row * 2f), Size(2f, 1f))
                }
            }
            Kind.TEMPLE, Kind.LANDMARK -> drawCircle(Color(0xFFFFE6A8).copy(alpha = 0.16f * night), 10f, Offset(s.x.toFloat(), s.y - 6f))
            Kind.LAUNCHPAD -> for (i in 0 until 4) if (((t * 2).toInt() + i) % 2 == 0) {
                drawRect(Color(0xFFFF5A5A).copy(alpha = night), Offset(s.x - 7f + i * 4.5f, s.y - 1f), Size(1f, 1f))
            }
            else -> {}
        }
    }
}

/** While a Beautify decree runs, its finished jobs show around the island: saplings, stone piles, new lanterns, garlands. */
private fun DrawScope.beautifyMarkers(scene: IslandScene, progress: Float) {
    val all = scene.ctx.markers
    val n = (all.size * progress).toInt().coerceIn(minOf(3, all.size), all.size)
    for (i in 0 until n) {
        val m = all[i]
        val x = floor(m.x)
        val y = floor(m.y) - 2f
        when (m.beat) {
            Beat.CIVIC -> {
                drawRect(Color(0xFF6B4524), Offset(x, y - 2f), Size(1f, 2f))
                drawRect(Color(0xFF4DAA52), Offset(x - 1f, y - 4f), Size(3f, 2f))
            }
            Beat.BUILD -> {
                drawRect(Color(0xFF8F8B82), Offset(x - 1f, y - 1f), Size(3f, 1f))
                drawRect(Color(0xFFD2CEC2), Offset(x, y - 2f), Size(2f, 1f))
            }
            Beat.TECH -> {
                drawRect(Color(0xFF3B3F46), Offset(x, y - 5f), Size(1f, 5f))
                drawRect(Color(0xFFFFE066), Offset(x, y - 6f), Size(1f, 1f))
            }
            else -> {
                drawRect(Color(0xFF6B4524), Offset(x, y - 5f), Size(0.6f, 5f))
                drawRect(Color(0xFFE86A8A), Offset(x + 0.6f, y - 5f), Size(2f, 1f))
            }
        }
    }
}

/** Tiny sparks over two citizens swapping an idea. */
private fun DrawScope.sparks(roaming: Roaming, t: Float, close: Boolean, atlas: SpriteAtlas) {
    for (s in roaming.sparks) {
        val f = s.age / s.life
        for (i in 0 until 4) {
            val a = i * 1.57f + t * 6f
            val r = 1f + f * 2.5f
            drawRect(Color(0xFFFFE066).copy(alpha = 1f - f), Offset(s.x + cos(a) * r, s.y + sin(a) * r * 0.7f), Size(0.7f, 0.7f))
        }
        if (close && f < 0.7f) sprite(atlas, Sprites.ICON_BULB, s.x.toInt() + 2, (s.y - 1f - f * 2f).toInt(), alpha = 1f - f)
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

private fun DrawScope.structure(s: Structure, scene: IslandScene, atlas: SpriteAtlas, t: Float, progressOf: (Long) -> Float, baked: Boolean = false) {
    val frame = (t * 2f + (s.x % 7)).toInt()
    when (s.kind) {
        Kind.PARK -> return
        Kind.MEGASTRUCTURE -> { megastructure(s, t, if (s.scaffold) s.projectId?.let(progressOf) ?: 0f else 1f); return }
        Kind.TERRAIN -> { if (s.scaffold) dredging(s, t, s.projectId?.let(progressOf) ?: 0f); return }
        else -> {}
    }
    val sp = SpriteFor.of(s, scene.monumental, frame) ?: return
    if (s.scaffold) {
        val p = (s.projectId?.let(progressOf) ?: 0f).coerceIn(0f, 1f)
        scaffold(atlas, sp, s.x, s.y, p, t, s.kind != Kind.SITE)
        return
    }
    if (!baked) sprite(atlas, sp, s.x, s.y)
    s.remodelProjectId?.let { remodelWork(sp, s, progressOf(it).coerceIn(0f, 1f), t) }
    if (s.motif != null) {
        if (s.kind == Kind.TEMPLE || s.kind == Kind.STANDING_STONES) {
            drawCircle(Color(0xFFFFC53D).copy(alpha = 0.10f + 0.06f * sin(t * 1.6f)), 9f, Offset(s.x.toFloat(), s.y - 8f))
        }
        return
    }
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

/**
 * Phase 5.2: a remodel under way. Scaffolding wraps the building, the new motif's outline rises in
 * gold from the ground as the work progresses, and a small bar shows how far along it is.
 */
private fun DrawScope.remodelWork(sp: Sprite, s: Structure, p: Float, t: Float) {
    val target = s.remodelMotif?.let { Motifs.sprite(it, s.tier + 1, s.variant) }
    val w = maxOf(sp.w, target?.w ?: 0)
    val h = maxOf(sp.h, target?.h ?: 0)
    val x0 = s.x - w / 2f - 1f
    val x1 = s.x + w / 2f
    val top = s.y - h - 1f
    // The new outline, rising.
    if (target != null) {
        val shown = (target.h * p).toInt()
        val gold = Color(0xFFE6B341).copy(alpha = 0.55f)
        for (row in target.h - shown until target.h) for (col in 0 until target.w) {
            if (target.px[row * target.w + col] ushr 24 == 0) continue
            val edge = col == 0 || row == 0 || target.px[row * target.w + col - 1] ushr 24 == 0 ||
                (col + 1 < target.w && target.px[row * target.w + col + 1] ushr 24 == 0) || target.px[(row - 1) * target.w + col] ushr 24 == 0
            if (edge) drawRect(gold, Offset(s.x - target.w / 2f + col, s.y - target.h + row.toFloat()), Size(1f, 1f))
        }
    }
    val pole = Color(0xFF9A6A3A)
    for (px in listOf(x0, (x0 + x1) / 2f, x1)) drawRect(pole, Offset(px, top + 4f), Size(0.6f, s.y - top - 4f))
    var yy = s.y - 3f
    while (yy > top + 4f) { drawRect(pole, Offset(x0, yy), Size(x1 - x0 + 0.6f, 0.4f)); yy -= 5f }
    // Progress bar above.
    val bw = 16f
    drawRect(Color(0xFF2A2630).copy(alpha = 0.7f), Offset(s.x - bw / 2 - 0.5f, top - 3.5f), Size(bw + 1f, 2f))
    drawRect(Color(0xFFE6B341), Offset(s.x - bw / 2, top - 3f), Size(bw * p, 1f))
    // A hammer glint now and then.
    if (((t * 2f).toInt() + s.x) % 3 == 0) drawRect(Color(0xFFFFF3C4), Offset(x0 + (t * 7f % (x1 - x0)), top + 6f), Size(1f, 1f))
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
    if (!scene.has("AERONAUTICS") && !scene.has("GLIDERS")) return
    // Phase 7: once the airport opens, real aircraft take over the sky.
    if (scene.town.transport?.airport?.rising == false) return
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

/** A 3x5 person (head, shoulders, body, legs that alternate as they walk), queued as batched pixels. */
private fun citizenBody(p: Roamer, k: Float, b: PixelBatch) {
    val color = RoleColors.of(p.roleId)
    val x = floor(p.x)
    val y = floor(p.y)
    if (k < 2.5f) {
        b.square(color, x, y - 2f); b.square(color, x, y - 1f)
        return
    }
    b.square(SKIN, x, y - 5f)
    b.square(color, x - 1f, y - 4f); b.square(color, x, y - 4f); b.square(color, x + 1f, y - 4f)
    b.square(color, x, y - 3f)
    if (p.frame == 0) {
        b.square(LEGS, x - 1f, y - 2f); b.square(LEGS, x - 1f, y - 1f); b.square(LEGS, x + 1f, y - 2f); b.square(LEGS, x + 1f, y - 1f)
    } else {
        b.square(LEGS, x, y - 2f); b.square(LEGS, x + if (p.facingLeft) -1f else 1f, y - 1f)
    }
}

/** What a citizen holds or shows above their head; the body itself is drawn by [citizenBody]. */
private fun DrawScope.citizen(w: Roamer, k: Float, close: Boolean, atlas: SpriteAtlas, t: Float, selected: Boolean) {
    val p = w
    val x = floor(p.x)
    val y = floor(p.y)
    if (k < 2.5f) return
    if (selected) drawRect(Color.White, Offset(x - 2.5f, y - 6.5f), Size(6f, 8f), style = Stroke(0.5f))
    if (p.carrying) sprite(atlas, Sprites.CRATE, x.toInt() + 1, y.toInt() - 5)
    if (!close || !p.working) return
    if (w.activity == Activity.LOOK) {
        val showEye = ((t + w.citizenId % 5) % 6f) < 3f
        if (showEye) sprite(atlas, Sprites.ICON_EYE, x.toInt() + 1, (y - 6f).toInt())
        return
    }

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

/** What's under a tap: a citizen right under the finger, else the smallest thing there, else a nearby citizen. */
fun pick(scene: IslandScene, roaming: Roaming, wx: Float, wy: Float, k: Float): Picked? {
    val near = roaming.nearest(wx, wy, max(3f, 12f / k))
    if (near != null) return Picked.Citizen(near.citizenId)
    var hit: Structure? = null
    var hitArea = Float.MAX_VALUE
    val pad = max(0f, 8f / k)
    for (s in scene.town.structures) {
        val (w, h, lift) = when (s.kind) {
            Kind.PARK -> Triple(16, 16, -4)
            Kind.BRIDGE -> Triple(8, 8, -4)
            Kind.PIER -> Triple(14, 14, -6)
            Kind.RUNWAY -> Triple(96, 14, 0)
            Kind.MEGASTRUCTURE -> Triple(40, 46, 0)
            Kind.TERRAIN -> Triple(16, 16, -4)
            else -> SpriteFor.of(s, scene.monumental, 0)?.let { Triple(it.w, it.h, 0) } ?: Triple(10, 10, 0)
        }
        val bottom = s.y - lift
        if (abs(wx - s.x) <= w / 2f + pad && wy <= bottom + pad && wy >= bottom - h - pad) {
            // Forest trees only win when nothing else is there.
            val area = (w * h).toFloat() * (if (s.kind == Kind.TREE && s.title == "Forest") 50f else 1f)
            if (area < hitArea) { hitArea = area; hit = s }
        }
    }
    if (hit != null) return Picked.Thing(hit)
    return roaming.nearest(wx, wy, max(5f, 30f / k))?.let { Picked.Citizen(it.citizenId) }
}

/**
 * Phase 8A: what free will adds per frame, bounded: at most 24 accents (rings turn, lanterns sway,
 * wind vanes spin, ripples spread) and 8 citizen-designed craft gliding along their paths.
 */
private fun DrawScope.freeWillLive(fw: com.deanxworld.ui.world.island.FreeWillLayout, t: Float, vx0: Float, vy0: Float, vx1: Float, vy1: Float) {
    for (a in fw.accents) {
        if (a.x < vx0 || a.x > vx1 || a.y < vy0 - 20 || a.y > vy1 + 20) continue
        val c = Color(a.color)
        val ph = t * 2f + a.phase
        when (a.kind) {
            com.deanxworld.domain.creation.AccentKind.RING -> {
                drawCircle(c.copy(alpha = 0.55f), 2.2f + 0.6f * sin(ph), Offset(a.x, a.y - 2f), style = Stroke(0.6f))
            }
            com.deanxworld.domain.creation.AccentKind.LANTERN -> {
                val sway = sin(ph) * 0.6f
                drawRect(Color(0xFFFFD27A), Offset(a.x - 0.5f + sway, a.y - 1.5f), Size(1f, 1.2f))
                drawCircle(Color(0xFFFFD27A).copy(alpha = 0.18f), 2f, Offset(a.x + sway, a.y - 1f))
            }
            com.deanxworld.domain.creation.AccentKind.WIND_VANE -> {
                val hub = Offset(a.x, a.y - 2f)
                for (b in 0 until 3) {
                    val ang = ph * 1.6f + b * 2.094f
                    drawLine(c, hub, hub + Offset(cos(ang) * 2.5f, sin(ang) * 2.5f), 0.5f)
                }
            }
            com.deanxworld.domain.creation.AccentKind.RIPPLE -> {
                val r = (ph % 3f) * 1.3f
                drawCircle(Color(0xFFB9DDF2).copy(alpha = (0.5f - r / 8f).coerceIn(0f, 1f)), r + 0.5f, Offset(a.x, a.y), style = Stroke(0.4f))
            }
        }
    }
    for (c in fw.crafts) {
        val p = c.path
        if (p.size < 4) continue
        val segs = p.size / 2
        val u = ((t * 0.05f + c.phase * 0.137f) % 1f) * if (c.kind.air) segs.toFloat() else 2f
        val x: Float
        val y: Float
        if (c.kind.air) {
            val i = u.toInt() % segs
            val j = (i + 1) % segs
            val f = u - u.toInt()
            x = p[i * 2] + (p[j * 2] - p[i * 2]) * f
            y = p[i * 2 + 1] + (p[j * 2 + 1] - p[i * 2 + 1]) * f
        } else {
            val f = if (u < 1f) u else 2f - u
            x = p[0] + (p[2] - p[0]) * f
            y = p[1] + (p[3] - p[1]) * f
        }
        if (x < vx0 || x > vx1 || y < vy0 - 30 || y > vy1) continue
        when (c.kind) {
            com.deanxworld.domain.creation.CraftKind.AIRSHIP -> {
                drawOval(Color(0xFFE6B341), Offset(x - 3f, y - 1.5f), Size(6f, 3f))
                drawRect(Color(0xFF6B4524), Offset(x - 1f, y + 1.5f), Size(2f, 1f))
            }
            com.deanxworld.domain.creation.CraftKind.BALLOON -> {
                drawCircle(Color(0xFFE86A8A), 1.8f, Offset(x, y - 1f))
                drawRect(Color(0xFF9A6A3A), Offset(x - 0.5f, y + 1f), Size(1f, 1f))
            }
            com.deanxworld.domain.creation.CraftKind.CABLE_CAR -> drawRect(Color(0xFFC8613F), Offset(x - 1f, y - 1f), Size(2f, 1.6f))
            else -> {
                drawRect(Color(0xFF9A6A3A), Offset(x - 1.5f, y - 0.5f), Size(3f, 1f))
                drawRect(Color(0xFFF4F1E8), Offset(x - 0.2f, y - 2.2f), Size(0.6f, 1.7f))
            }
        }
    }
}

/** Phase 8A: a terrain project being staged: a small dredger or crane bobs over it with its progress. */
private fun DrawScope.dredging(s: Structure, t: Float, p: Float) {
    val bob = sin(t * 2f + s.x) * 0.4f
    val x = s.x.toFloat(); val y = s.y - 4f + bob
    drawRect(Color(0xFFE6B341), Offset(x - 2f, y), Size(4f, 1.5f))
    drawLine(Color(0xFF3B3F46), Offset(x, y), Offset(x + 2.5f, y - 3f), 0.5f)
    drawRect(Color(0xFF2A2630).copy(alpha = 0.5f), Offset(x - 3f, y - 5f), Size(6f, 0.8f))
    drawRect(Color(0xFF4DAA52), Offset(x - 3f, y - 5f), Size(6f * p.coerceIn(0f, 1f), 0.8f))
}
