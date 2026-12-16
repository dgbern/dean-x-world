package com.deanxworld.domain.engine

import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.model.NeedReason
import com.deanxworld.domain.model.PrototypeTrial
import com.deanxworld.domain.model.RootCause
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TrialOverride

/**
 * Trial-and-error: a prototype whose work is done rolls against its success chance.
 * A failure is diagnosed, answered (seeding need or team upskill), and retried with better odds.
 */
internal class TrialResolver(private val config: EngineConfig) {
    private val math = TrialMath(config)

    /** Returns true when the prototype succeeded and the project should complete. */
    fun roll(s: SimState, p: MProject): Boolean {
        val node = com.deanxworld.domain.catalog.Techs.node(p.base.techId!!)!!
        val lessonKey = (node as? com.deanxworld.domain.model.TechNode.Frontier)?.lessonKey ?: node.id
        val ai = s.established(com.deanxworld.domain.model.CivicKey.ISLAND_AI)
        val team = s.team(p)
        val raw = math.breakdown(node, team, s.currentEra, p.retryBonusBp, s::roleHasCitizens)
        // Phase 6A: Institutional Memory and policy, within a failure floor for genuinely novel prototypes.
        val memoryBp = CivicPlanner.memoryBonusBp(
            s.lessons.values, node, raw, s.currentEra, config.skillGapLevel,
            s.established(com.deanxworld.domain.model.CivicKey.GRAND_LIBRARY), s.hasPolicy(CivicPlanner.OPEN_STACKS), s.hasPolicy(CivicPlanner.RESEARCH_GRANTS),
        )
        // Phase 6B: the island's own AI trims waste, but a novel prototype still keeps its failure floor.
        val bonusBp = memoryBp + if (ai) Institutions.AI_TRIAL_BONUS_BP else 0
        val novel = p.attempt == 1 && s.lessons.keys.none { it.first == lessonKey }
        val b0 = if (bonusBp == 0) raw else {
            val cap = if (novel) minOf(config.trialMaxBp, CivicPlanner.NOVEL_MAX_BP) else config.trialMaxBp
            raw.copy(memoryBp = bonusBp, chanceBp = maxOf(raw.chanceBp, (raw.chanceBp + bonusBp).coerceAtMost(cap)))
        }
        // Phase 7: a world's first vehicles, hulls and wings are genuinely novel, however advanced the world
        // (at least a 7% chance to fail), and the very first gliders and engines rarely work at once.
        val pioneer = if (p.attempt == 1) PIONEER_CAP_BP[node.id] else null
        val b = when {
            pioneer != null -> b0.copy(chanceBp = minOf(b0.chanceBp, pioneer))
            novel && node.id in com.deanxworld.domain.catalog.TechCatalog.transportIds -> b0.copy(chanceBp = minOf(b0.chanceBp, CivicPlanner.NOVEL_MAX_BP))
            else -> b0
        }
        // Always draw, even when overridden, so the random sequence after this roll is unchanged.
        val roll = s.rng.nextInt(10_000)
        val succeeded = when (s.trialOverride) {
            TrialOverride.FORCE_SUCCESS -> true
            TrialOverride.FORCE_FAIL -> false
            null -> roll < b.chanceBp
        }
        if (s.trialOverride != null) {
            s.trialOverride = null
            s.overrideUsed = true
        }

        if (succeeded) {
            s.trials.add(trial(s, p, b.chanceBp, roll, true, null, null))
            if (b.mix.monumentalMajority) {
                for (cid in p.assignees.keys) s.citizen(cid).let { it.xp += config.xpPerLevel * it.level }
            }
            s.log(
                SimEventType.PROTOTYPE_SUCCEEDED, node.id,
                "${node.name} prototype ${p.attempt} succeeded (${pct(b.chanceBp)} odds): ${flavorLine(b.mix)}",
            )
            return true
        }

        val d = math.diagnose(node, b, s.currentEra, s::roleHasCitizens)
        when (d.cause) {
            RootCause.MISSING_SPECIALIST -> SynthesisPlanner.raise(s, d.missingRoleId!!, NeedReason.PROTOTYPE_FAILURE, p.id)
            RootCause.SKILL_GAP -> for (cid in p.assignees.keys) {
                s.citizen(cid).let { it.xp += config.xpPerLevel * it.level / 2 }
            }
            else -> Unit
        }
        s.trials.add(trial(s, p, b.chanceBp, roll, false, d.cause, d.missingRoleId))
        // Phase 6A: the failure and its root cause go into Institutional Memory.
        val k = lessonKey to d.cause
        val old = s.lessons[k]
        s.lessons[k] = old?.copy(failures = old.failures + 1, lastWorldMs = s.worldTimeMs)
            ?: com.deanxworld.domain.model.Lesson(lessonKey, d.cause, 1, s.worldTimeMs, s.worldTimeMs)
        s.log(
            SimEventType.PROTOTYPE_FAILED, node.id,
            "${node.name} prototype ${p.attempt} ${failurePhrase(node.id)} (${pct(b.chanceBp)} odds). " +
                "Root cause: ${causeText(d)}.",
        )

        // Rebuild: redo part of the work, regroup the team, and carry the lesson forward.
        p.attempt++
        p.retryBonusBp += StyleRules.retryBonusBp(b.mix)
        p.lastRootCause = d.cause
        val rework = if (ai) minOf(config.reworkPct, Institutions.AI_REWORK_PCT) else config.reworkPct
        p.workDone = p.base.workRequired - p.base.workRequired * rework / 100
        for (cid in p.assignees.keys) s.citizen(cid).research.remove(p.id)
        p.assignees.clear()
        return false
    }

    private fun trial(s: SimState, p: MProject, chance: Int, roll: Int, ok: Boolean, cause: RootCause?, missing: String?) =
        PrototypeTrial(
            projectId = p.id, techId = p.base.techId!!, attempt = p.attempt, worldTimeMs = s.worldTimeMs,
            chanceBp = chance, roll = roll, succeeded = ok, rootCause = cause, missingRoleId = missing,
        )

    private fun pct(bp: Int) = "${bp / 100}%"

    private fun flavorLine(mix: StyleMix): String = when (mix.flavor()) {
        "Theoretical, Minimalist" -> "derived on paper first, a lean design"
        "Theoretical, Monumental" -> "derived on paper first, built to last centuries"
        "Experimental, Minimalist" -> "built and broken early, a lean design"
        "Experimental, Monumental" -> "built and broken early, built to last centuries"
        else -> "a ${mix.flavor().lowercase()} build"
    }

    private fun causeText(d: TrialMath.Diagnosis) = when (d.cause) {
        RootCause.MISSING_SPECIALIST -> "no ${SynthesisCatalog.name(d.missingRoleId!!)}"
        RootCause.SKILL_GAP -> "the team needs more practice"
        RootCause.TECH_IMMATURITY -> "the supporting science is not there yet"
        RootCause.DESIGN_OVERREACH -> "the design was too ambitious"
        RootCause.CHANCE -> "no single cause, an unlucky run"
    }

    private fun failurePhrase(techId: String) = when (techId) {
        "POTTERY_KILNS" -> "cracked in its first firing"
        "METALLURGY" -> "came out brittle"
        "WHEEL" -> "split its axle"
        "MASONRY" -> "settled and cracked"
        "OPTICS" -> "ground a warped lens"
        "PRINTING" -> "smeared every page"
        "MECHANICS" -> "jammed under load"
        "PRECISION_TOOLS" -> "drifted out of tolerance"
        "STEAM_POWER" -> "ruptured during pressure test"
        "CHEMISTRY" -> "gave an unstable reaction"
        "CIVIL_ENGINEERING" -> "sagged under its test load"
        // Phase 6B
        "SURGERY" -> "lost a patient to infection"
        "VACCINES" -> "gave no lasting immunity"
        "WATER_TREATMENT" -> "let turbidity through its filters"
        "HYDROELECTRIC_DAM" -> "seeped at the spillway gates"
        "NUCLEAR_POWER" -> "scrammed when its coolant pumps tripped"
        "WATER_RECYCLING" -> "fouled its membranes"
        "DATA_CENTERS" -> "overheated as its cooling loops stalled"
        // Phase 7
        "CARTWRIGHTS" -> "threw a wheel on the first rut"
        "ELECTRIC_TRAMS" -> "sparked and stalled on its overhead line"
        "MOTOR_VEHICLES" -> "backfired and stalled on the first hill"
        "BOATBUILDING" -> "took on water at the dock"
        "MARITIME_ENGINEERING" -> "saw its pier piles scoured by the tide"
        "GLIDERS" -> "ran down the hill but would not lift"
        "POWERED_FLIGHT" -> "hopped once and nosed into the field"
        "RADIO" -> "hissed static past the harbor"
        "WIND_SOLAR" -> "feathered its blades in the first gale"
        else -> com.deanxworld.domain.catalog.FrontierCatalog.node(techId)?.let { "stalled at ${it.name.substringAfter(": ").lowercase()} scale" } ?: "failed"
    }

    companion object {
        /** Phase 7: the first attempt at flight is a long shot, whatever else the world knows. */
        val PIONEER_CAP_BP = mapOf("GLIDERS" to 4_500, "POWERED_FLIGHT" to 6_000)
    }
}
