package com.deanxworld.domain

import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.EngineConfig
import com.deanxworld.domain.engine.Member
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.engine.TimeScale.DAY_MS
import com.deanxworld.domain.engine.TrialMath
import com.deanxworld.domain.model.MethodStyle.EXPERIMENTAL
import com.deanxworld.domain.model.MethodStyle.THEORETICAL
import com.deanxworld.domain.model.NeedStatus
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.RootCause
import com.deanxworld.domain.model.ScaleStyle.MINIMALIST
import com.deanxworld.domain.model.ScaleStyle.MONUMENTAL
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.model.TrialOverride
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.seed.SeedGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrialResolverTest {
    private val config = EngineConfig()
    private val math = TrialMath(config)
    private val engine = SimulationEngine()
    private val metallurgy = TechCatalog.byId.getValue("METALLURGY")

    private fun team(n: Int, level: Int, role: String = "MAKER") =
        (0 until n).map { Member(role, level, if (it % 2 == 0) THEORETICAL else EXPERIMENTAL, if (it % 4 < 2) MINIMALIST else MONUMENTAL) }

    @Test fun `chance adds every term and clamps`() {
        val b = math.breakdown(metallurgy, team(8, 5), worldEra = 1, retryBonusBp = 0) { false }
        // base 5000 + era 0 + skill 600 + specialist absent -2000 + style -250 + cross 1000 = 4350
        assertEquals(600, b.skillBp)
        assertEquals(-2_000, b.specialistBp)
        assertEquals(-250, b.styleBp)
        assertEquals(1_000, b.crossBp)
        assertEquals(4_350, b.chanceBp)
        val high = math.breakdown(metallurgy, team(8, 50), worldEra = 2, retryBonusBp = 9_000) { true }
        assertEquals(config.trialMaxBp, high.chanceBp)
        val bold = (0 until 8).map { Member("MAKER", 1, EXPERIMENTAL, MONUMENTAL) }
        val low = math.breakdown(metallurgy, bold, worldEra = 0, retryBonusBp = 0) { false } // 500 before clamping
        assertEquals(config.trialMinBp, low.chanceBp)
    }

    @Test fun `retries strictly improve the odds until the ceiling`() {
        var bonus = 0
        var last = -1
        repeat(6) {
            val b = math.breakdown(metallurgy, team(8, 3), worldEra = 1, retryBonusBp = bonus) { false }
            assertTrue(b.chanceBp > last || b.chanceBp == config.trialMaxBp)
            last = b.chanceBp
            bonus += 1_250
        }
    }

    @Test fun `root cause order is specialist, skill, era, scale, chance`() {
        fun cause(team: List<Member>, era: Int, has: Boolean) =
            math.diagnose(metallurgy, math.breakdown(metallurgy, team, era, 0) { has }, era) { has }
        assertEquals(RootCause.MISSING_SPECIALIST, cause(team(4, 9), 1, has = false).cause)
        assertEquals(SynthesisCatalog.MATERIALS_SCIENTIST, cause(team(4, 9), 1, has = false).missingRoleId)
        assertEquals(RootCause.SKILL_GAP, cause(team(4, 2), 1, has = true).cause)
        assertEquals(RootCause.TECH_IMMATURITY, cause(team(4, 9), 0, has = true).cause)
        val mono = (0 until 4).map { Member("MAKER", 9, THEORETICAL, MONUMENTAL) }
        assertEquals(RootCause.DESIGN_OVERREACH, cause(mono, 1, has = true).cause)
        val mini = (0 until 4).map { Member("MAKER", 9, THEORETICAL, MINIMALIST) }
        assertEquals(RootCause.CHANCE, cause(mini, 1, has = true).cause)
    }

    /** Runs a fresh world until a prototype is in progress, then sets it one day from done. */
    private fun nearlyDonePrototype(): Pair<WorldSnapshot, Long> {
        var s = SeedGenerator.genesis(7, nowRealMs = 0).snapshot
        repeat(400) {
            val p = s.projects.firstOrNull { it.kind == ProjectKind.PROTOTYPE && it.status == ProjectStatus.ACTIVE }
            if (p != null && s.assignments.any { it.projectId == p.id }) {
                val bumped = s.projects.map { if (it.id == p.id) it.copy(workDone = it.workRequired - 1) else it }
                return s.copy(projects = bumped) to p.id
            }
            s = engine.advance(s, s.world.worldTimeMs + 30 * DAY_MS).snapshot
        }
        error("no prototype started")
    }

    @Test fun `forced failure diagnoses, reworks 30 percent and retries`() {
        val (start, pid) = nearlyDonePrototype()
        val r = engine.advance(start, start.world.worldTimeMs + DAY_MS, TrialOverride.FORCE_FAIL)
        assertTrue(r.overrideUsed)
        val trial = r.trials.single()
        assertFalse(trial.succeeded)
        assertNotNull(trial.rootCause)
        val p = r.snapshot.projects.single { it.id == pid }
        assertEquals(ProjectStatus.ACTIVE, p.status)
        assertEquals(2, p.attempt)
        assertTrue(p.retryBonusBp in 1_000..1_500)
        assertEquals(trial.rootCause, p.lastRootCause)
        assertTrue(p.workDone < p.workRequired && p.workDone >= p.workRequired * 70 / 100)
        assertTrue(r.events.any { it.type == SimEventType.PROTOTYPE_FAILED })
        if (trial.rootCause == RootCause.MISSING_SPECIALIST) {
            assertEquals(NeedStatus.PENDING, r.snapshot.needs.single { it.roleId == trial.missingRoleId }.status)
        }
    }

    @Test fun `forced success unlocks the tech`() {
        val (start, pid) = nearlyDonePrototype()
        val r = engine.advance(start, start.world.worldTimeMs + DAY_MS, TrialOverride.FORCE_SUCCESS)
        assertTrue(r.trials.single().succeeded)
        val p = r.snapshot.projects.single { it.id == pid }
        assertEquals(ProjectStatus.COMPLETED, p.status)
        assertNotNull(p.styleFlavor)
        assertEquals(TechStatus.UNLOCKED, r.snapshot.techStates.single { it.techId == p.techId }.status)
    }

    @Test fun `an override still draws the same roll`() {
        val (start, _) = nearlyDonePrototype()
        val natural = engine.advance(start, start.world.worldTimeMs + DAY_MS).trials.single()
        val forced = engine.advance(start, start.world.worldTimeMs + DAY_MS, TrialOverride.FORCE_FAIL).trials.single()
        assertEquals(natural.roll, forced.roll)
        assertEquals(natural.chanceBp, forced.chanceBp)
    }
}
