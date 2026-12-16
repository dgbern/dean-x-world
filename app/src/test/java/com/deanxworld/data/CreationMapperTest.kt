package com.deanxworld.data

import com.deanxworld.data.mapper.toDomain
import com.deanxworld.data.mapper.toEntity
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.model.TechState
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.seed.SeedGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 8A: every creation, terrain project and culture row the engine makes survives Room exactly. */
class CreationMapperTest {
    @Test fun everyFreeWillRowRoundTrips() {
        val g = SeedGenerator.genesis(seed = 1797320969088L, nowRealMs = 0L, population = 390).snapshot
        val w = g.copy(techStates = TechCatalog.nodes.map { TechState(it.id, TechStatus.UNLOCKED, 0L) })
        val s = SimulationEngine().advanceReal(w, 7 * 24 * 3_600_000L).snapshot
        val cs = s.creations
        assertTrue(cs.creations.isNotEmpty())
        for (c in cs.creations) assertEquals(c, c.toEntity().toDomain())
        for (t in cs.terrain) assertEquals(t, t.toEntity().toDomain())
        for (u in cs.culture) assertEquals(u, u.toEntity().toDomain())
        // A fallback blueprint keeps its flag too.
        val fb = com.deanxworld.domain.creation.BlueprintSanitizer.fallback(3L, 2, 2, com.deanxworld.domain.creation.BlueprintPalette.JADE)
        val c = cs.creations.first().copy(blueprint = fb)
        assertEquals(c, c.toEntity().toDomain())
    }
}
