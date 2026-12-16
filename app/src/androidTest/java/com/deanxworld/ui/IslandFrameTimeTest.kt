package com.deanxworld.ui

import android.graphics.Bitmap
import android.graphics.RenderNode
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.engine.TransportPlanner
import com.deanxworld.domain.engine.WeatherKind
import com.deanxworld.domain.model.CivicKey
import com.deanxworld.domain.model.CivicStatus
import com.deanxworld.domain.model.CivicWork
import com.deanxworld.domain.model.Government
import com.deanxworld.domain.model.GovernmentForm
import com.deanxworld.domain.model.ScaleStyle
import com.deanxworld.domain.model.TechState
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.seed.SeedGenerator
import com.deanxworld.domain.usecase.CultureView
import com.deanxworld.ui.world.IslandScene
import com.deanxworld.ui.world.SpriteAtlas
import com.deanxworld.ui.world.drawWorld
import com.deanxworld.ui.world.island.Bake
import com.deanxworld.ui.world.island.Crowd
import com.deanxworld.ui.world.island.IslandGenerator
import com.deanxworld.ui.world.island.LiveFx
import com.deanxworld.ui.world.island.RoamContext
import com.deanxworld.ui.world.island.Roaming
import com.deanxworld.ui.world.island.SkyFx
import com.deanxworld.ui.world.island.TILE_PX
import com.deanxworld.ui.world.island.TownInputs
import com.deanxworld.ui.world.island.TownPlanner
import com.deanxworld.ui.world.island.Traffic
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 7 frame budget: a busier island than Dean's (390 people, every work and transport mode, a
 * festival with fireworks at night in the rain) is stepped and drawn frame after frame. The UI-thread
 * cost per frame (motion step + display-list recording, as on screen) must stay under 8 ms.
 * It runs on the phone without the screen, so it needs no unlock and never touches the real world.
 */
@RunWith(AndroidJUnit4::class)
class IslandFrameTimeTest {
    /** Phase 8A: 60 creations (accents, craft, two rising), 24 terrain projects, as a long-lived island has. */
    private fun freeWill(): com.deanxworld.domain.model.CreationState {
        val kinds = com.deanxworld.domain.creation.AccentKind.entries
        val crafts = com.deanxworld.domain.creation.CraftKind.entries
        val creations = (1L..60L).map { i ->
            val json = "{\"w\":${1 + i % 3},\"h\":${1 + (i / 3) % 3},\"palette\":\"${com.deanxworld.domain.creation.BlueprintPalette.entries[(i % 8).toInt()].name}\",\"primitives\":[" +
                "{\"t\":\"RECT\",\"x\":1,\"y\":0,\"w\":6,\"h\":${8 + i % 10}},{\"t\":\"LIGHT_GRID\",\"x\":2,\"y\":1,\"w\":4,\"h\":${6 + i % 8},\"c\":4}," +
                "{\"t\":\"DOME\",\"x\":1,\"y\":${8 + i % 10},\"w\":6,\"h\":3,\"c\":2},{\"t\":\"GREENERY\",\"x\":0,\"y\":0,\"w\":2,\"h\":2}," +
                "{\"t\":\"ANIMATED_ACCENT\",\"x\":4,\"y\":${11 + i % 10},\"k\":\"${kinds[(i % kinds.size).toInt()].name}\"}]}"
            val rules = buildList {
                add(com.deanxworld.domain.creation.Rule(com.deanxworld.domain.creation.RuleType.GATHERING_HUB, name = "Hub $i", amount = 12))
                if (i % 6 == 0L) add(com.deanxworld.domain.creation.Rule(com.deanxworld.domain.creation.RuleType.CUSTOM_TRANSIT_CRAFT, amount = 1, craft = crafts[(i / 6 % crafts.size).toInt()]))
            }
            com.deanxworld.domain.model.CustomCreation(
                id = i, kind = com.deanxworld.domain.model.CreationKind.STRUCTURE, title = "Creation $i", summary = "",
                blueprint = com.deanxworld.domain.creation.BlueprintSanitizer.sanitize(json, i), rules = rules,
                status = if (i > 58) com.deanxworld.domain.model.CreationStatus.BUILDING else com.deanxworld.domain.model.CreationStatus.STANDING,
                projectId = if (i > 58) 9000 + i else null, designers = "A, B", lineage = null, inspiration = null, linkedDiscoveryId = null,
                proposedAtWorldMs = i * 1000, completedAtWorldMs = if (i > 58) null else i * 1000 + 500, attempt = 1, version = 1, siteKey = null,
                originSource = com.deanxworld.domain.model.OriginSource.LOCAL, inspirationSummary = null, cachedNoteMarkdown = null,
            )
        }
        val tk = com.deanxworld.domain.creation.TerrainKind.entries
        val terrain = (1L..24L).map { i ->
            com.deanxworld.domain.model.TerrainMod(id = i, kind = tk[(i % tk.size).toInt()], name = "Terrain $i",
                status = if (i == 24L) com.deanxworld.domain.model.CreationStatus.BUILDING else com.deanxworld.domain.model.CreationStatus.STANDING,
                projectId = if (i == 24L) 9500L else null, tiles = 20, designers = "A", proposedAtWorldMs = i * 1000 + 100)
        }
        return com.deanxworld.domain.model.CreationState(creations, terrain, emptyList())
    }

    @Test fun aFullPhase8AFrameStaysUnder4ms() {
        val seed = 1797320969088L
        val g = SeedGenerator.genesis(seed = seed, nowRealMs = 0, population = 390).snapshot
        val works = (TransportPlanner.TOWNS + CultureView.TRANSPORT + listOf(CivicKey.HYDRO_DAM, CivicKey.DATA_CENTER))
            .mapIndexed { i, k -> CivicWork(k, k.label, CivicStatus.ESTABLISHED, null, i.toLong(), i.toLong()) }
        val world = g.copy(
            world = g.world.copy(worldTimeMs = 320 * TimeScale.YEAR_MS, currentEra = 5, festivalName = "First Flight Festival", festivalKind = "FLIGHT",
                festivalUntilWorldMs = 321 * TimeScale.YEAR_MS, floraPalettes = setOf(0, 2, 4)),
            techStates = TechCatalog.nodes.map { TechState(it.id, TechStatus.UNLOCKED, 0) },
            civic = g.civic.copy(works = works, government = Government(GovernmentForm.REPUBLIC, null, "Quillon", 0, 0, 0)),
            creations = freeWill(),
        )
        val town = TownPlanner(IslandGenerator.generate(seed), TownInputs.of(world).copy(scale = ScaleStyle.MONUMENTAL)).plan()
        val baked = Bake.of(town)
        val terrain = Bitmap.createBitmap(baked.px, baked.w, baked.h, Bitmap.Config.ARGB_8888).asImageBitmap()
        val ctx = RoamContext(town)
        val plans = Crowd.plans(world, town)
        val roaming = Roaming().also { it.update(ctx, plans) }
        val scene = IslandScene(town, baked, terrain, ctx, plans, true, com.deanxworld.ui.world.StaticLayer.of(town, baked.w, baked.h, true))
        val culture = CultureView.scene(world)
        val traffic = Traffic(town, culture)
        val fx = LiveFx(WeatherKind.RAIN, true, culture.festival, true, culture.flora)
        ctx.festival = fx.festival
        val sky = SkyFx()
        val atlas = SpriteAtlas()

        // A phone screen, framed like the app: centred on the Sanctuary, a little zoomed in.
        val w = 1080f
        val h = 2100f
        val k = w / baked.w * 2.4f
        val (cx, cy) = town.districtAt.getValue(com.deanxworld.ui.world.island.District.SANCTUARY)
        val offset = Offset(w / 2f - cx * TILE_PX * k, h / 2f - cy * TILE_PX * k)
        val vx0 = -offset.x / k - 24
        val vy0 = -offset.y / k - 40
        val vx1 = (w - offset.x) / k + 24
        val vy1 = (h - offset.y) / k + 24
        val node = RenderNode("island").apply { setPosition(0, 0, w.toInt(), h.toInt()) }
        val scope = CanvasDrawScope()
        val density = Density(3f)

        fun frame(i: Int, tr: Traffic? = traffic, f: LiveFx? = fx, draw: Boolean = true, night: Float = 0.9f): Long {
            val dt = 1f / 120f
            val t = i * dt
            val t0 = System.nanoTime()
            roaming.step(dt, t)
            tr?.step(dt, t)
            if (draw) {
                val rec = node.beginRecording()
                scope.draw(density, LayoutDirection.Ltr, Canvas(rec), Size(w, h)) {
                    drawWorld(scene, roaming, atlas, sky, tr, f, { 0.5f }, false, null, t, k, offset, night, 0f, dt, vx0, vy0, vx1, vy1)
                }
                node.endRecording()
            }
            return System.nanoTime() - t0
        }
        fun p50(n: Int = 200, fn: (Int) -> Long): Double { repeat(60) { fn(it) }; return LongArray(n) { fn(it) }.sorted()[n / 2] / 1e6 }
        android.util.Log.i("Phase7", "breakdown p50: step only %.2f | 6B scene day %.2f | 6B night %.2f | +traffic night %.2f | +weather/festival night %.2f".format(
            p50 { frame(it, draw = false) }, p50 { frame(it, null, null, night = 0f) }, p50 { frame(it, null, null) }, p50 { frame(it, traffic, null) }, p50 { frame(it) }))
        repeat(240) { frame(it) } // warm-up
        com.deanxworld.ui.world.FrameProbe.ns.fill(0); com.deanxworld.ui.world.FrameProbe.on = true
        repeat(200) { frame(it) }
        com.deanxworld.ui.world.FrameProbe.on = false
        android.util.Log.i("Phase7", "sections (ms/frame): " + com.deanxworld.ui.world.FrameProbe.names.mapIndexed { i, n -> "%s %.2f".format(n, com.deanxworld.ui.world.FrameProbe.ns[i] / 200 / 1e6) }.joinToString(", "))
        val times = LongArray(600) { frame(240 + it) }.sorted()
        val p50 = times[300] / 1e6
        val p95 = times[570] / 1e6
        val p99 = times[594] / 1e6
        android.util.Log.i("Phase7", "island frame (step + record), full Phase 7 at night in rain with fireworks: p50 %.2f ms, p95 %.2f ms, p99 %.2f ms; ${traffic.road.size} road, ${traffic.ships.size} ships, ${traffic.planes.size} planes".format(p50, p95, p99))

        // A full software raster of the same frame, for reference (on screen the GPU does this off the UI thread).
        val bmp = ImageBitmap(w.toInt(), h.toInt())
        var raster = Long.MAX_VALUE
        repeat(20) { i ->
            val t0 = System.nanoTime()
            scope.draw(density, LayoutDirection.Ltr, Canvas(bmp), Size(w, h)) {
                drawWorld(scene, roaming, atlas, sky, traffic, fx, { 0.5f }, false, null, i / 60f, k, offset, 0.9f, 0f, 1 / 60f, vx0, vy0, vx1, vy1)
            }
            raster = minOf(raster, System.nanoTime() - t0)
        }
        android.util.Log.i("Phase7", "software raster of the same frame: %.2f ms".format(raster / 1e6))
        // Visual checks, rendered off-screen: the whole island by day, and the festival at night.
        val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        fun png(name: String, kk: Float, off: Offset, nightV: Float, steps: Int) {
            repeat(steps) { i -> roaming.step(1 / 30f, i / 30f); traffic.step(1 / 30f, i / 30f) }
            val img = ImageBitmap(w.toInt(), h.toInt())
            val tt = steps / 30f
            scope.draw(density, LayoutDirection.Ltr, Canvas(img), Size(w, h)) {
                drawRect(androidx.compose.ui.graphics.Color(0xFF2F6FA3))
                drawWorld(scene, roaming, atlas, sky, traffic, fx, { 0.6f }, false, null, tt, kk, off, nightV, 0f, 1 / 30f,
                    -off.x / kk - 24, -off.y / kk - 40, (w - off.x) / kk + 24, (h - off.y) / kk + 24)
            }
            java.io.File(dir, name).outputStream().use { img.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val kAll = w / baked.w
        png("p8a-island-day.png", kAll, Offset(0f, (h - baked.h * kAll) / 2f), 0f, 400)
        png("p7-town-night.png", k, offset, 0.85f, 90)
        val pier = town.transport?.pier
        if (pier != null) {
            val kp = k * 1.6f
            val tx = (pier.tiles.last() % town.map.w) * TILE_PX.toFloat()
            val ty = (pier.tiles.last() / town.map.w) * TILE_PX.toFloat()
            png("p7-harbor.png", kp, Offset(w / 2f - tx * kp, h / 2f - ty * kp), 0f, 300)
        }
        town.transport?.airport?.let { a ->
            val ka = k * 1.3f
            val ax = (a.x0 + a.x1) / 2f * TILE_PX
            val ay = (a.y0 + a.y1) / 2f * TILE_PX
            png("p7-airport.png", ka, Offset(w / 2f - ax * ka, h / 2f - ay * ka), 0f, 600)
        }
        // Phase 8A: a close-up of the people's own creations.
        town.structures.firstOrNull { it.kind == com.deanxworld.ui.world.island.Kind.CREATION && !it.scaffold }?.let { c ->
            val kc = k * 2f
            png("p8a-creations.png", kc, Offset(w / 2f - c.x * kc, h / 2f - c.y * kc), 0f, 200)
            png("p8a-creations-night.png", kc, Offset(w / 2f - c.x * kc, h / 2f - c.y * kc), 0.85f, 60)
        }
        android.util.Log.i("Phase8A", "creations placed ${town.structures.count { it.kind == com.deanxworld.ui.world.island.Kind.CREATION }}, patches ${town.freeWill?.patches?.size}, accents ${town.freeWill?.accents?.size}, craft ${town.freeWill?.crafts?.size}, canopy ${town.freeWill?.canopyPermille}")
        assertTrue("p95 frame $p95 ms", p95 < 4.0)
    }
}
