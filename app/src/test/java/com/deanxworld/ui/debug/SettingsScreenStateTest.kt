package com.deanxworld.ui.debug

import com.deanxworld.domain.catalog.FrontierCatalog
import com.deanxworld.domain.model.Assignment
import com.deanxworld.domain.model.Project
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectOrigin
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.PrototypeTrial
import com.deanxworld.domain.seed.SeedGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * Regression: tapping the gear (Settings & Debug) crashed with "Key F:… is missing in the map"
 * once a Phase 6B frontier node was being prototyped, because the screen looked prototypes up in
 * the static tech catalog only. The screen's state must build for any world.
 */
class SettingsScreenStateTest {
    private val frontierId = "F:THERMO_NUC:SUPERCRITICAL_CO2:14"

    @Test fun settingsStateBuildsWithFrontierPrototypeAndStaleAssignment() {
        assertNotNull("the crash's node id must be a real frontier node", FrontierCatalog.node(frontierId))
        val g = SeedGenerator.genesis(seed = 42L, nowRealMs = 0L).snapshot
        val proto = Project(
            id = 9_001, title = "Prototype: Supercritical CO2", kind = ProjectKind.PROTOTYPE, origin = ProjectOrigin.AUTONOMOUS,
            techId = frontierId, requiredRoleId = null, status = ProjectStatus.ACTIVE, priority = 0,
            workRequired = 10_000, workDone = 2_500, maxAssignees = 5, createdAtWorldMs = 0,
        )
        val s = g.copy(
            projects = g.projects + proto,
            // A citizen who has since retired is still listed on a team: the screen must skip them, not crash.
            assignments = g.assignments + Assignment(9_999_999L, proto.id, 0) + Assignment(g.citizens.first().id, proto.id, 0),
        )
        val trial = PrototypeTrial(1, proto.id, frontierId, 1, 0, 9_000, 9_500, false, null, null)
        val state = DebugStateBuilder().build(s, false, emptyList(), listOf(trial), null)
        assertFalse(state.loading)
        assertEquals(1, state.prototypes.count { it.title == proto.title })
        assertEquals(1, state.recentTrials.size)
        assertFalse(state.recentTrials.first().label.startsWith("F:"))
    }

    @Test fun settingsStateBuildsForEmptyAndFreshWorlds() {
        assertEquals(true, DebugStateBuilder().build(null, false, emptyList(), emptyList(), null).loading)
        val g = SeedGenerator.genesis(seed = 7L, nowRealMs = 0L).snapshot
        assertFalse(DebugStateBuilder().build(g, false, emptyList(), emptyList(), null).loading)
    }
}
