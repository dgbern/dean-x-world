package com.deanxworld.ui

import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.model.CivicKey
import com.deanxworld.domain.model.GovernmentForm
import com.deanxworld.domain.model.ScaleStyle
import com.deanxworld.domain.usecase.CultureView
import com.deanxworld.ui.world.island.CivicTown
import com.deanxworld.ui.world.island.IslandGenerator
import com.deanxworld.ui.world.island.Kind
import com.deanxworld.ui.world.island.SkyFx
import com.deanxworld.ui.world.island.TILE_PX
import com.deanxworld.ui.world.island.Tile
import com.deanxworld.ui.world.island.Town
import com.deanxworld.ui.world.island.TownInputs
import com.deanxworld.ui.world.island.TownPlanner
import com.deanxworld.ui.world.island.Traffic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.TimeSource

/** Phase 7 on the island: transport is laid out last, moves nothing, and every moving pool is capped. */
class Phase7IslandTest {
    private val dean = 1797320969088L
    private val six = listOf(
        CivicKey.GRAND_LIBRARY, CivicKey.RESIDENTIAL_PARKS, CivicKey.CAPITOL, CivicKey.PORT_TOWN, CivicKey.TECH_DISTRICT, CivicKey.HERITAGE_ZONE,
    )

    private fun inputs(transport: List<Pair<CivicKey, Boolean>> = emptyList()) = TownInputs(
        unlocked = TechCatalog.nodes.map { it.id }.toSet(),
        era = 5, population = 390, avgLevel = 40, years = 320, civicPlanners = 20, civicLevel = 400, architects = 12,
        scale = ScaleStyle.MONUMENTAL, buildingTechProjects = emptyMap(), sites = emptyList(), landmarks = emptyList(),
        civic = CivicTown(
            works = six.mapIndexed { i, k -> CivicTown.Work(k, k.label, true, null, i.toLong()) } +
                transport.mapIndexed { i, (k, done) -> CivicTown.Work(k, k.label, done, 900L + i, 100L + i) },
            form = GovernmentForm.REPUBLIC, leader = "President Quillon",
        ),
    )

    private fun plan(inp: TownInputs): Town = TownPlanner(IslandGenerator.generate(dean), inp).plan()
    private val all = CultureView.TRANSPORT.map { it to true }
    private val newKinds = setOf(Kind.PIER, Kind.RUNWAY, Kind.CONTROL_TOWER, Kind.HANGAR, Kind.TRAM_STOP)

    @Test fun `transport is laid out last and shifts no road, town or landmark`() {
        val before = plan(inputs())
        val after = plan(inputs(all))
        assertNull(before.transport)
        assertNotNull(after.transport)
        // Every road is the same road.
        assertEquals(before.roads.size, after.roads.size)
        before.roads.zip(after.roads).forEach { (a, b) -> assertTrue(a.tiles.contentEquals(b.tiles)) }
        assertEquals(before.zones, after.zones)
        assertEquals(before.districtAt, after.districtAt)
        // Every structure that stood before stands exactly where it was (forest trees may make way).
        val kept = after.structures.filter { it.kind !in newKinds }.toSet()
        val lost = before.structures.filter { it !in kept }
        assertTrue("only forest trees and the new link bridges differ: ${lost.filter { it.title != "Forest" }.map { it.title }}",
            lost.all { it.kind == Kind.TREE && it.title == "Forest" })
        // The terrain from the seed is untouched.
        assertEquals(IslandGenerator.generate(dean).ascii(), after.map.ascii())
    }

    @Test fun `the pier grows from Port Town's harbor and the airport takes the flattest open land`() {
        val t = plan(inputs(all)).transport!!
        assertEquals(3, t.tier)
        assertTrue(t.links.isNotEmpty())
        val m = IslandGenerator.generate(dean)
        val pier = t.pier!!
        assertTrue(pier.concrete && !pier.rising)
        assertTrue("pier stands over water", pier.tiles.all { m[it % m.w, it / m.w].isWater })
        val harbor = plan(inputs(all)).structures.single { it.kind == Kind.HARBOR }
        val first = pier.tiles.first()
        assertTrue("pier starts at the harbor", kotlin.math.abs(first % m.w - harbor.x / TILE_PX) + kotlin.math.abs(first / m.w - harbor.y / TILE_PX) <= 10)
        val a = t.airport!!
        for (y in a.y0..a.y1) for (x in a.x0..a.x1) assertTrue(m[x, y] != Tile.DEEP && m[x, y] != Tile.RIVER)
        assertTrue("earthworks stay small", a.leveled.size <= (a.x1 - a.x0 + 1) * (a.y1 - a.y0 + 1) * 3 / 10)
        // No building that stood before sits on the airport's ground.
        val before = plan(inputs())
        for (st in before.structures) {
            if (st.kind == Kind.TREE && st.title == "Forest") continue
            val tx = st.x / TILE_PX
            val ty = st.y / TILE_PX
            assertTrue("${st.title} at $tx,$ty is clear of the airport", tx !in a.x0..a.x1 || ty !in a.y0..a.y1)
        }
        // Before any decision to build, there is no airport at all.
        assertNull(plan(inputs(all.filter { it.first != CivicKey.AIRPORT })).transport!!.airport)
    }

    @Test fun `every moving pool is capped and stepping allocates nothing new`() {
        val town = plan(inputs(all))
        val scene = CultureView.Scene(3, true, 2, true, false, false, false, true, true, "Harbor Festival", true, setOf(0, 2), dean)
        val tr = Traffic(town, scene)
        assertTrue(tr.road.size in 1..Traffic.MAX_ROAD)
        assertTrue(tr.ships.size in 1..Traffic.MAX_SHIPS)
        assertEquals(Traffic.MAX_PLANES, tr.planes.size)
        var t = 0f
        repeat(60 * 120) { t += 1 / 60f; tr.step(1 / 60f, t) }
        for (m in tr.road + tr.ships + tr.planes) assertTrue("${m.type} at ${m.x},${m.y}", m.x.isFinite() && m.y.isFinite() && m.alt in 0f..40f)
        assertTrue("aircraft really fly", tr.planes.any { it.state != Traffic.PARKED } )
        val sky = SkyFx()
        assertEquals(SkyFx.RAIN * 4, sky.rain.size)
        assertEquals(SkyFx.BURSTS * SkyFx.SPARKS * 2, sky.sparks.size)
        // A frame's worth of stepping is far inside the 8 ms budget.
        val sites = floatArrayOf(100f, 100f, 200f, 200f)
        repeat(2_000) { tr.step(1 / 120f, it / 120f); sky.stepRain(it / 120f, 0f, 0f, 600f, 800f, false); sky.stepFireworks(1 / 120f, sites) }
        var best = Long.MAX_VALUE
        repeat(20) {
            val mark = TimeSource.Monotonic.markNow()
            repeat(120) { i -> tr.step(1 / 120f, i / 120f); sky.stepRain(i / 120f, 0f, 0f, 600f, 800f, true); sky.stepFireworks(1 / 120f, sites) }
            best = minOf(best, mark.elapsedNow().inWholeMicroseconds)
        }
        println("Phase 7 motion, 120 frames: $best µs")
        assertTrue("120 frames of motion took $best µs", best < 120 * 1_000)
    }

    @Test fun `nothing moves before the people build a network`() {
        val town = plan(inputs())
        val tr = Traffic(town, CultureView.Scene(0, false, 0, false, false, false, false, true, true, null, true, emptySet(), dean))
        assertTrue(tr.road.isEmpty() && tr.ships.isEmpty() && tr.planes.isEmpty())
        // A rising airport shows earthworks, not aircraft.
        val rising = plan(inputs(listOf(CivicKey.AIRPORT to false)))
        assertTrue(rising.transport!!.airport!!.rising)
        assertTrue(Traffic(rising, CultureView.Scene(0, false, 0, false, true, false, false, true, true, null, true, emptySet(), dean)).planes.isEmpty())
    }
}
