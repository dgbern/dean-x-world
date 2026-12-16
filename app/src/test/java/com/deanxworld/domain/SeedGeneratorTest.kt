package com.deanxworld.domain

import com.deanxworld.domain.catalog.RoleCatalog
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.seed.SeedGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeedGeneratorTest {
    private val g = SeedGenerator.genesis(seed = 42, nowRealMs = 1_000)

    @Test fun `creates 200 seed citizens across six disciplines`() {
        val citizens = g.snapshot.citizens
        assertEquals(200, citizens.size)
        assertTrue(citizens.all { it.isSeed && it.skillLevel == 1 && it.focusBandwidth == 1 })
        val counts = citizens.groupingBy { it.roleId }.eachCount()
        assertEquals(RoleCatalog.seedRoles.map { it.id }.toSet(), counts.keys)
        assertTrue(counts.values.all { it == 33 || it == 34 })
    }

    @Test fun `is deterministic for a seed`() {
        assertEquals(g.snapshot, SeedGenerator.genesis(seed = 42, nowRealMs = 1_000).snapshot)
    }

    @Test fun `tech catalog has 80 valid nodes and roots start available`() {
        assertEquals(80, TechCatalog.nodes.size)
        assertEquals(TechCatalog.nodes.size, TechCatalog.byId.size)
        TechCatalog.nodes.forEach { n ->
            n.prerequisites.forEach { p ->
                val pre = TechCatalog.byId.getValue(p)
                assertTrue("${n.id} prereq $p must not be in a later era", pre.era <= n.era)
            }
        }
        g.snapshot.techStates.forEach { t ->
            val root = TechCatalog.byId.getValue(t.techId).prerequisites.isEmpty()
            assertEquals(if (root) TechStatus.AVAILABLE else TechStatus.LOCKED, t.status)
        }
    }
}
