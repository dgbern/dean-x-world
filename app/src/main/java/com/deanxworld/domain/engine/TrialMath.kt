package com.deanxworld.domain.engine

import com.deanxworld.domain.model.RootCause
import com.deanxworld.domain.model.TechNode

/** Every term of a prototype's success chance, in basis points. Shown as-is on the Debug Screen. */
data class TrialBreakdown(
    val baseBp: Int,
    val eraBp: Int,
    val skillBp: Int,
    val specialistBp: Int,
    val styleBp: Int,
    val crossBp: Int,
    val retryBp: Int,
    val chanceBp: Int,
    val avgDisciplineLevel: Int,
    val mix: StyleMix,
    /** Phase 6A: Institutional Memory and policy bonus, already inside [chanceBp]. */
    val memoryBp: Int = 0,
)

/**
 * Pure success-chance and root-cause math, shared by the engine and the Debug Screen.
 * chance = base + era + skill + specialist + styles + cross-pollination + retry, clamped.
 */
class TrialMath(private val config: EngineConfig = EngineConfig()) {

    fun breakdown(
        node: TechNode,
        team: Collection<Member>,
        worldEra: Int,
        retryBonusBp: Int,
        roleHasCitizens: (String) -> Boolean,
    ): TrialBreakdown {
        val era = config.trialEraStepBp * (worldEra - node.era)
        val avg = avgDisciplineLevel(node, team)
        val skill = minOf(config.trialSkillCapBp, config.trialSkillPerLevelBp * (avg - 1))
        val spec = node.specialistRoleId?.let { sid ->
            when {
                team.any { it.roleId == sid } -> config.trialSpecialistBonusBp
                !roleHasCitizens(sid) -> config.trialSpecialistAbsentBp
                else -> 0
            }
        } ?: 0
        val mix = StyleMix.of(team)
        val style = StyleRules.styleSuccessBp(mix)
        val cross = StyleRules.crossBonusBp(mix)
        val raw = config.trialBaseBp + era + skill + spec + style + cross + retryBonusBp
        return TrialBreakdown(
            baseBp = config.trialBaseBp, eraBp = era, skillBp = skill, specialistBp = spec,
            styleBp = style, crossBp = cross, retryBp = retryBonusBp,
            chanceBp = raw.coerceIn(config.trialMinBp, config.trialMaxBp),
            avgDisciplineLevel = avg, mix = mix,
        )
    }

    /** Average level of the team members in the tech's discipline (or its specialist); else the whole team. */
    fun avgDisciplineLevel(node: TechNode, team: Collection<Member>): Int {
        val matching = team.filter { it.roleId == node.disciplineRoleId || it.roleId == node.specialistRoleId }
        val pool = matching.ifEmpty { team }
        return if (pool.isEmpty()) 1 else pool.sumOf { it.level } / pool.size
    }

    data class Diagnosis(val cause: RootCause, val missingRoleId: String?)

    /** Root cause of a failure, checked in a fixed order: specialist, skill, era, scale, chance. */
    fun diagnose(node: TechNode, b: TrialBreakdown, worldEra: Int, roleHasCitizens: (String) -> Boolean): Diagnosis {
        listOfNotNull(node.specialistRoleId, node.retrySpecialistRoleId)
            .firstOrNull { !roleHasCitizens(it) }
            ?.let { return Diagnosis(RootCause.MISSING_SPECIALIST, it) }
        if (b.avgDisciplineLevel < config.skillGapLevel) return Diagnosis(RootCause.SKILL_GAP, null)
        if (node.era > worldEra) return Diagnosis(RootCause.TECH_IMMATURITY, null)
        if (b.mix.monumentalMajority) return Diagnosis(RootCause.DESIGN_OVERREACH, null)
        return Diagnosis(RootCause.CHANCE, null)
    }
}
