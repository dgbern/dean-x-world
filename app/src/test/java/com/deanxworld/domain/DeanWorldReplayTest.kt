package com.deanxworld.domain

import com.deanxworld.domain.engine.CivicPlanner
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.Assignment
import com.deanxworld.domain.model.Citizen
import com.deanxworld.domain.model.MethodStyle
import com.deanxworld.domain.model.NeedReason
import com.deanxworld.domain.model.NeedStatus
import com.deanxworld.domain.model.Project
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectOrigin
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.Role
import com.deanxworld.domain.model.RoleNeed
import com.deanxworld.domain.model.RootCause
import com.deanxworld.domain.model.ScaleStyle
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TechState
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.model.WorldState
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.time.TimeSource

/**
 * Replays a copy of a real Room v6 world (exported with sqlite3 -json into DXW_FIXTURE) through
 * the Phase 6A engine, as the v6 -> v7 migration leaves it. Skipped when no fixture is given.
 */
class DeanWorldReplayTest {
    private val dir = System.getenv("DXW_FIXTURE")?.let(::File)

    private fun rows(t: String): List<JSONObject> {
        val f = File(dir, "$t.json")
        if (!f.exists() || f.length() == 0L) return emptyList()
        val a = JSONArray(f.readText())
        return (0 until a.length()).map { a.getJSONObject(it) }
    }
    private fun JSONObject.longOrNull(k: String) = if (isNull(k)) null else getLong(k)
    private fun JSONObject.strOrNull(k: String) = if (isNull(k)) null else getString(k)

    private fun load(): WorldSnapshot {
        val w = rows("world_state").single()
        return WorldSnapshot(
            world = WorldState(
                w.getLong("worldTimeMs"), w.getLong("lastRealTimeMs"), w.getInt("timeScale"), w.getLong("rngSeed"),
                w.getLong("rngState"), w.getInt("currentEra"), w.getInt("populationCap"),
                w.getLong("lastCatchUpRealMs"), w.getLong("lastCatchUpWorldMs"), w.getLong("lastCatchUpDurationMs"), w.getLong("lastDigestWorldMs"),
            ),
            roles = rows("role").map { Role(it.getString("id"), it.getString("name"), it.getInt("tier"), it.strOrNull("parentRoleAId"), it.strOrNull("parentRoleBId"), it.getLong("createdAtWorldMs")) },
            citizens = rows("citizen").map {
                Citizen(
                    it.getLong("id"), it.getString("name"), it.getString("roleId"), it.getInt("skillLevel"), it.getLong("skillXp"),
                    it.getInt("focusBandwidth"), it.getLong("bornAtWorldMs"), it.getInt("isSeed") == 1,
                    MethodStyle.valueOf(it.getString("methodStyle")), ScaleStyle.valueOf(it.getString("scaleStyle")),
                    it.longOrNull("parentCitizenAId"), it.longOrNull("parentCitizenBId"),
                )
            },
            techStates = rows("tech_state").map { TechState(it.getString("techId"), TechStatus.valueOf(it.getString("status")), it.longOrNull("unlockedAtWorldMs")) },
            projects = rows("project").map {
                Project(
                    it.getLong("id"), it.getString("title"), ProjectKind.valueOf(it.getString("kind")), ProjectOrigin.valueOf(it.getString("origin")),
                    it.strOrNull("techId"), it.strOrNull("requiredRoleId"), ProjectStatus.valueOf(it.getString("status")), it.getInt("priority"),
                    it.getLong("workRequired"), it.getLong("workDone"), it.getInt("maxAssignees"), it.getLong("createdAtWorldMs"),
                    it.longOrNull("completedAtWorldMs"), it.getInt("attempt"), it.getInt("retryBonusBp"),
                    it.strOrNull("lastRootCause")?.let(RootCause::valueOf), it.strOrNull("styleFlavor"),
                )
            },
            assignments = rows("assignment").map { Assignment(it.getLong("citizenId"), it.getLong("projectId"), it.getLong("assignedAtWorldMs")) },
            needs = rows("role_need").map {
                RoleNeed(it.getString("roleId"), NeedReason.valueOf(it.getString("reason")), it.longOrNull("sourceProjectId"), it.getLong("requestedAtWorldMs"), NeedStatus.valueOf(it.getString("status")))
            },
        )
    }

    @Test fun `a real v6 world grows civic life gradually and catches up fast`() {
        assumeTrue("set DXW_FIXTURE to run", dir?.isDirectory == true)
        val engine = SimulationEngine()
        val world = load()
        val year = (world.world.worldTimeMs / TimeScale.YEAR_MS)
        println("Loaded: year $year, ${world.citizens.size} citizens, era ${world.world.currentEra}")

        // The first month: nobody retires at once.
        val month = engine.advance(world, world.world.worldTimeMs + 31 * TimeScale.DAY_MS)
        assertEquals(0, month.retired.size)
        // Phase 6B: new Physicians and Life Scientists may be seeded; nobody leaves.
        assertTrue(month.snapshot.citizens.size >= world.citizens.size)
        assertTrue(month.snapshot.citizens.all { it.surname.isNotEmpty() && it.birthWorldMs != Citizen.UNKNOWN_BIRTH })
        val ages = month.snapshot.citizens.map { CivicPlanner.ageYears(it, month.snapshot.world.worldTimeMs) }
        println("Ages ${ages.min()}..${ages.max()}")
        assertTrue(ages.min() >= 18 && ages.max() <= 56)

        // Seven real days away (about 19 world years).
        val sevenDays = 7 * 24 * 3_600_000L
        repeat(30) { engine.advanceReal(world, sevenDays) } // JIT warm-up
        var best = Long.MAX_VALUE
        var r = engine.advanceReal(world, sevenDays)
        repeat(10) {
            val mark = TimeSource.Monotonic.markNow()
            r = engine.advanceReal(world, sevenDays)
            best = minOf(best, mark.elapsedNow().inWholeMilliseconds)
        }
        println("7-day catch-up of the real world: best $best ms, ${r.steps} steps")
        val s = r.snapshot
        println("After 7 days: year ${s.world.worldTimeMs / TimeScale.YEAR_MS}, ${s.citizens.size} citizens, ${r.retired.size} retired")
        println("Government: ${s.civic.government}")
        s.civic.works.forEach { println("Work: $it") }
        s.civic.policies.forEach { println("Policy: ${it.name}") }
        r.events.filter { it.type in setOf(SimEventType.CIVIC_PROPOSED, SimEventType.CIVIC_ESTABLISHED, SimEventType.GOVERNMENT_FORMED, SimEventType.LEADER_CHOSEN, SimEventType.POLICY_PASSED) }
            .forEach { println("  ${TimeScale.formatWorld(it.worldTimeMs)} ${it.message}") }
        r.events.filter { it.type == SimEventType.CITIZEN_RETIRED }.take(3).forEach { println("  ${it.message}") }
        assertTrue("took $best ms", best < 20)
    }

    @Test fun bench() {
        assumeTrue(System.getenv("DXW_BENCH") != null && dir?.isDirectory == true)
        val engine = SimulationEngine(); val world = load(); val d = 7 * 24 * 3_600_000L
        repeat(40) { engine.advanceReal(world, d) }
        val t = LongArray(40) { val m = System.nanoTime(); engine.advanceReal(world, d); System.nanoTime() - m }.sorted()
        println("BENCH min ${t[0] / 1e6} p25 ${t[10] / 1e6} median ${t[20] / 1e6}")
    }

    /** Phase 6B: the copy of the Year 2083 world migrates with no brownout and no spawned facilities. */
    @Test fun `the real Year 2083 world gets Phase 6B with no brownout`() {
        assumeTrue("set DXW_FIXTURE to run", dir?.isDirectory == true)
        val engine = SimulationEngine()
        val world = load()
        val g = com.deanxworld.domain.engine.Grid.status(com.deanxworld.domain.engine.SnapshotView(world))
        println("Grid on load: known=${g.powerKnown} supply ${g.supplyKw / 1000} MW, demand ${g.demandKw / 1000} MW, water ${g.waterLoad}/${g.waterCapacity}, throttle ${g.throttleBp}")
        assertEquals(10_000, g.throttleBp)
        val month = engine.advance(world, world.world.worldTimeMs + 31 * TimeScale.DAY_MS)
        assertTrue(month.events.none { it.type == SimEventType.GRID_STRAINED })
        assertTrue(month.snapshot.civic.works.none { it.key.isFacility && it.status == com.deanxworld.domain.model.CivicStatus.ESTABLISHED })
        val st = month.snapshot.techStates.associateBy { it.techId }
        println("Anatomy: ${st["ANATOMY"]?.status}, Water Treatment: ${st["WATER_TREATMENT"]?.status}, frontier open ${month.snapshot.frontier.open.size}")
        assertTrue(st["ANATOMY"]?.status != com.deanxworld.domain.model.TechStatus.LOCKED)
        // Seven real days later: every throttle stays at half speed or more, and the catch-up stays fast.
        val sevenDays = 7 * 24 * 3_600_000L
        repeat(30) { engine.advanceReal(world, sevenDays) } // JIT warm-up
        var best = Long.MAX_VALUE
        var r = engine.advanceReal(world, sevenDays)
        repeat(10) {
            val mark = TimeSource.Monotonic.markNow()
            r = engine.advanceReal(world, sevenDays)
            best = minOf(best, mark.elapsedNow().inWholeMilliseconds)
        }
        val after = com.deanxworld.domain.engine.Grid.status(com.deanxworld.domain.engine.SnapshotView(r.snapshot))
        println("After 7 days: supply ${after.supplyKw / 1000} MW, demand ${after.demandKw / 1000} MW, throttle ${after.throttleBp}; frontier ${r.snapshot.frontier.total}; best $best ms")
        r.snapshot.civic.works.filter { it.key.isFacility }.forEach { println("Facility: $it") }
        r.events.filter { it.type in setOf(SimEventType.CITIZEN_RETRAINED, SimEventType.GRID_STRAINED, SimEventType.FRONTIER_BREAKTHROUGH) }.take(8)
            .forEach { println("  ${TimeScale.formatWorld(it.worldTimeMs)} ${it.message}") }
        assertTrue(after.throttleBp >= com.deanxworld.domain.engine.Grid.MIN_THROTTLE_BP)
        assertTrue("took $best ms", best < 20)
    }

    @Test fun `new towns never move what already stood, and one sits across the river`() {
        assumeTrue("set DXW_FIXTURE to run", dir?.isDirectory == true)
        val engine = SimulationEngine()
        val world = load()
        val later = engine.advanceReal(world, 7 * 24 * 3_600_000L).snapshot
        val map = com.deanxworld.ui.world.island.IslandGenerator.generate(world.world.rngSeed)
        val before = com.deanxworld.ui.world.island.TownInputs.of(later.copy(civic = com.deanxworld.domain.model.CivicState()))
        val after = before.copy(civic = com.deanxworld.ui.world.island.TownInputs.of(later).civic)
        val t0 = com.deanxworld.ui.world.island.TownPlanner(map, before).plan()
        val t1 = com.deanxworld.ui.world.island.TownPlanner(map, after).plan()
        // Every road and every non-forest structure that stood before is exactly where it was.
        System.getenv("DXW_OUT")?.let { out ->
            for ((name, town) in listOf("before" to t0, "after" to t1)) {
                val b = com.deanxworld.ui.world.island.Bake.of(town)
                val px = b.px.copyOf()
                // Mark structures as dots so the plan is readable without sprites.
                for (st in town.structures) if (st.kind != com.deanxworld.ui.world.island.Kind.TREE) {
                    val c = when {
                        st.civicKey != null -> 0xFFFF2222.toInt(); st.kind == com.deanxworld.ui.world.island.Kind.BRIDGE -> 0xFF00FFFF.toInt(); else -> 0xFF222222.toInt()
                    }
                    for (dy in -2..0) for (dx in -1..1) { val x = st.x + dx; val y = st.y + dy; if (x in 0 until b.w && y in 0 until b.h) px[y * b.w + x] = c }
                }
                java.io.DataOutputStream(File(out, "town-$name.argb").outputStream().buffered()).use { o ->
                    o.writeInt(b.w); o.writeInt(b.h); px.forEach(o::writeInt)
                }
            }
        }
        t0.roads.forEachIndexed { i, r -> assertTrue("road $i moved", r.tiles.contentEquals(t1.roads[i].tiles)) }
        val at1 = t1.structures.map { Triple(it.x, it.y, it.kind) }.toSet()
        val moved = t0.structures.filter { !(it.kind == com.deanxworld.ui.world.island.Kind.TREE && it.title == "Forest") }
            .filter { Triple(it.x, it.y, it.kind) !in at1 && it.kind.ordinal > com.deanxworld.ui.world.island.Kind.ECO_TOWER.ordinal }
        assertTrue("moved: ${moved.take(5)}", moved.isEmpty())
        println("Zones: ${t1.zones}; river tiles: ${map.count(com.deanxworld.ui.world.island.Tile.RIVER)}")
        val civicRoads = t1.roads.withIndex().filter { (_, r) -> later.civic.works.any { it.name == r.to } }.map { it.index }.toSet()
        val bridges = t1.structures.filter { it.kind == com.deanxworld.ui.world.island.Kind.BRIDGE }
        println("Bridges: ${bridges.size} (${t0.structures.count { it.kind == com.deanxworld.ui.world.island.Kind.BRIDGE }} before), on civic roads: ${bridges.count { it.road in civicRoads }}")
        assertTrue("a town across the river needs a bridge", bridges.any { it.road in civicRoads })
        t1.structures.filter { it.civicKey != null || it.heritage }.forEach { println("  ${it.kind} ${it.title} @${it.x / 4},${it.y / 4} ${if (it.scaffold) "(rising)" else ""} ${if (it.heritage) "heritage" else ""}") }
    }
}
