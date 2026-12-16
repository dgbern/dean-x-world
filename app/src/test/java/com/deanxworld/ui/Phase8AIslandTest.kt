package com.deanxworld.ui

import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.creation.BlueprintPalette
import com.deanxworld.domain.creation.BlueprintSanitizer
import com.deanxworld.domain.creation.CraftKind
import com.deanxworld.domain.creation.TerrainKind
import com.deanxworld.domain.creation.WorldSafetyValidator
import com.deanxworld.domain.model.CivicKey
import com.deanxworld.domain.model.CreationKind
import com.deanxworld.domain.model.GovernmentForm
import com.deanxworld.domain.model.ScaleStyle
import com.deanxworld.domain.usecase.CultureView
import com.deanxworld.ui.world.island.CivicTown
import com.deanxworld.ui.world.island.CreationLook
import com.deanxworld.ui.world.island.IslandGenerator
import com.deanxworld.ui.world.island.Kind
import com.deanxworld.ui.world.island.TerrainLook
import com.deanxworld.ui.world.island.Town
import com.deanxworld.ui.world.island.TownInputs
import com.deanxworld.ui.world.island.TownPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 8A on the island, under heavy terraforming: the Sacred Mask, the shipping lanes and the
 * canopy floor hold; the generated terrain never changes; earlier creations never move.
 */
class Phase8AIslandTest {
    private val dean = 1797320969088L
    private val six = listOf(
        CivicKey.GRAND_LIBRARY, CivicKey.RESIDENTIAL_PARKS, CivicKey.CAPITOL, CivicKey.PORT_TOWN, CivicKey.TECH_DISTRICT, CivicKey.HERITAGE_ZONE,
    )
    private val kinds = TerrainKind.entries

    private fun terrain(n: Int) = (1L..n).map { i ->
        val k = kinds[(i % kinds.size).toInt()]
        TerrainLook(i, k, "${k.label} $i", 40, null, building = i % 7 == 0L, projectId = 500 + i, creationId = null, proposedAtWorldMs = i * 1000,
            crafts = if (k.onWater) listOf(CraftKind.FERRY to 1) else emptyList())
    }

    private fun creations(n: Int) = (1L..n).map { i ->
        CreationLook(i, CreationKind.STRUCTURE, "Creation $i", null,
            BlueprintSanitizer.fallback(i, 1 + (i % 3).toInt(), 1 + ((i / 3) % 3).toInt(), BlueprintPalette.entries[(i % 8).toInt()]),
            building = i % 9 == 0L, projectId = 900 + i, version = 1, proposedAtWorldMs = i * 1000 + 500,
            crafts = if (i % 10 == 0L) listOf(CraftKind.AIRSHIP to 1) else emptyList(), hub = if (i % 4 == 0L) 12 else 0)
    }

    private fun inputs(c: List<CreationLook>, t: List<TerrainLook>) = TownInputs(
        unlocked = TechCatalog.nodes.map { it.id }.toSet(),
        era = 5, population = 390, avgLevel = 40, years = 320, civicPlanners = 20, civicLevel = 400, architects = 12,
        scale = ScaleStyle.MONUMENTAL, buildingTechProjects = emptyMap(), sites = emptyList(), landmarks = emptyList(),
        civic = CivicTown(
            works = six.mapIndexed { i, k -> CivicTown.Work(k, k.label, true, null, i.toLong()) } +
                CultureView.TRANSPORT.mapIndexed { i, k -> CivicTown.Work(k, k.label, true, 900L + i, 100L + i) },
            form = GovernmentForm.REPUBLIC, leader = "President Quillon",
        ),
        creations = c, terrain = t, mapRevision = c.size + t.size,
    )

    private fun plan(inp: TownInputs): Town = TownPlanner(IslandGenerator.generate(dean), inp).plan()

    @Test fun `heavy terraforming keeps the sacred mask, the lanes and the canopy floor`() {
        val base = plan(inputs(emptyList(), emptyList()))
        val heavy = plan(inputs(creations(130), terrain(80)))
        val fw = heavy.freeWill!!
        // Never on a sacred or lane tile.
        for (p in fw.patches) for (t in p.tiles) {
            assertTrue("${p.name} on a sacred tile", !fw.sacred[t])
            assertTrue("${p.name} in a shipping lane", !fw.lanes[t])
        }
        val m = heavy.map
        for (s in heavy.structures.filter { it.kind == Kind.CREATION }) {
            val t = (s.y / 4 - 1).coerceAtLeast(0) * m.w + s.x / 4
            assertTrue("${s.title} on the Sacred Mask", !fw.sacred[t])
        }
        // Lanes are a 3-4 tile perimeter: every map-edge tile is a lane.
        for (x in 0 until m.w) { assertTrue(fw.lanes[x]); assertTrue(fw.lanes[(m.h - 1) * m.w + x]) }
        // Every sacred and civic building stands where it stood.
        val kept = setOf(Kind.TEMPLE, Kind.LIBRARY, Kind.HARBOR, Kind.PIER, Kind.RUNWAY, Kind.CONTROL_TOWER, Kind.HANGAR, Kind.BRIDGE)
        val before = base.structures.filter { it.kind in kept || it.civicKey != null || it.heritage }.map { Triple(it.x, it.y, it.kind) }.toSet()
        val after = heavy.structures.map { Triple(it.x, it.y, it.kind) }.toSet()
        assertTrue("moved: ${before - after}", (before - after).isEmpty())
        // Canopy floor holds (when the island started above it).
        val start = base.freeWill?.canopyPermille ?: 1000
        if (start >= WorldSafetyValidator.CANOPY_FLOOR_PERMILLE) assertTrue("canopy ${fw.canopyPermille}", fw.canopyPermille >= WorldSafetyValidator.CANOPY_FLOOR_PERMILLE)
        // Bounded live layer.
        assertTrue(fw.accents.size <= 24 && fw.crafts.size <= 8)
        // The seed's terrain is untouched (terrain mods are drawn on top).
        assertEquals(IslandGenerator.generate(dean).ascii(), heavy.map.ascii())
        println("placed ${heavy.structures.count { it.kind == Kind.CREATION }} creations, ${fw.patches.size} patches, canopy ${fw.canopyPermille}‰")
    }

    @Test fun `adding creations never moves earlier ones`() {
        val fewer = plan(inputs(creations(40), terrain(20)))
        // Later ideas come later in time (placement is chronological).
        val more = plan(inputs(
            creations(40) + creations(90).drop(40).map { it.copy(proposedAtWorldMs = it.proposedAtWorldMs + 1_000_000) },
            terrain(20) + terrain(45).drop(20).map { it.copy(proposedAtWorldMs = it.proposedAtWorldMs + 1_000_000) },
        ))
        val a = fewer.structures.filter { it.kind == Kind.CREATION }.associate { it.creationId to (it.x to it.y) }
        val b = more.structures.filter { it.kind == Kind.CREATION }.associate { it.creationId to (it.x to it.y) }
        for ((id, at) in a) assertEquals("creation $id moved", at, b[id])
        val pa = fewer.freeWill!!.patches.associate { it.id to it.tiles.toList() }
        val pb = more.freeWill!!.patches.associate { it.id to it.tiles.toList() }
        for ((id, tiles) in pa) assertEquals("patch $id reshaped", tiles, pb[id])
    }
}
