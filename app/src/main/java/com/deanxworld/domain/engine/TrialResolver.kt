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
        val node = TechCatalog.byId.getValue(p.base.techId!!)
        val team = s.team(p)
        val raw = math.breakdown(node, team, s.currentEra, p.retryBonusBp, s::roleHasCitizens)
        // Phase 6A: Institutional Memory and policy, within a failure floor for genuinely novel prototypes.
        val memoryBp = CivicPlanner.memoryBonusBp(
            s.lessons.values, node, raw, s.currentEra, config.skillGapLevel,
            s.established(com.deanxworld.domain.model.CivicKey.GRAND_LIBRARY), s.hasPolicy(CivicPlanner.OPEN_STACKS), s.hasPolicy(CivicPlanner.RESEARCH_GRANTS),
        )
        val novel = p.attempt == 1 && s.lessons.keys.none { it.first == node.id }
        val b = if (memoryBp == 0) raw else {
            val cap = if (novel) minOf(config.trialMaxBp, CivicPlanner.NOVEL_MAX_BP) else config.trialMaxBp
            raw.copy(memoryBp = memoryBp, chanceBp = maxOf(raw.chanceBp, (raw.chanceBp + memoryBp).coerceAtMost(cap)))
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
        val k = node.id to d.cause
        val old = s.lessons[k]
        s.lessons[k] = old?.copy(failures = old.failures + 1, lastWorldMs = s.worldTimeMs)
            ?: com.deanxworld.domain.model.Lesson(node.id, d.cause, 1, s.worldTimeMs, s.worldTimeMs)
        s.log(
            SimEventType.PROTOTYPE_FAILED, node.id,
            "${node.name} prototype ${p.attempt} ${failurePhrase(node.id)} (${pct(b.chanceBp)} odds). " +
                "Root cause: ${causeText(d)}.",
        )

        // Rebuild: redo part of the work, regroup the team, and carry the lesson forward.
        p.attempt++
        p.retryBonusBp += StyleRules.retryBonusBp(b.mix)
        p.lastRootCause = d.cause
        p.workDone = p.base.workRequired - p.base.workRequired * config.reworkPct / 100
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
        else -> "failed"
    }
}
