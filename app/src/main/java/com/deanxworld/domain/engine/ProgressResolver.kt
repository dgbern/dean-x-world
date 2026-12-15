package com.deanxworld.domain.engine

import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TechStatus

/** A citizen works at full rate on their own discipline or as the tech's specialist; others help at half. */
internal fun isSpecialistFor(c: MCitizen, p: MProject): Boolean =
    c.roleId == p.base.requiredRoleId || c.roleId == specialistOf(p)

/** The synthesized specialist that works at full rate on a project, if any. */
internal fun specialistOf(p: MProject): String? = when (p.base.kind) {
    ProjectKind.CONSTRUCTION -> SynthesisCatalog.ARCHITECT
    ProjectKind.CREATIVE -> SynthesisCatalog.LINGUIST
    ProjectKind.SOFTWARE -> SynthesisCatalog.SOFTWARE_ENGINEER
    else -> p.base.techId?.let { com.deanxworld.domain.catalog.Techs.node(it)?.specialistRoleId }
}

/** Work rates, time-to-next-event, work application, completions and level-ups. Integer math only. */
internal class ProgressResolver(private val config: EngineConfig) {

    private val trials = TrialResolver(config)

    fun rate(c: MCitizen, p: MProject): Long {
        val r = config.baseRate + config.ratePerLevel * (c.level - 1)
        return if (isSpecialistFor(c, p)) r else r / config.helperDivisor
    }

    /** Creative Friction adjusts the whole team's rate by -10%..+10%; the archive is unaffected. */
    fun projectRate(s: SimState, p: MProject): Long {
        val raw = p.assignees.keys.sumOf { rate(s.citizen(it), p) }
        if (p.base.kind == ProjectKind.ARCHIVE || raw == 0L) return raw
        val pct = StyleRules.ratePct(StyleMix.of(s.team(p)))
        // Phase 6B: research runs at the institutions' speed, throttled gently when the grid is short.
        if (p.base.kind == ProjectKind.RESEARCH || p.base.kind == ProjectKind.PROTOTYPE) {
            return maxOf(1L, raw * (100 + pct) * s.speedBp / 1_000_000L * s.throttleBp / 10_000L)
        }
        return maxOf(1L, raw * (100 + pct) / 100)
    }

    /** Whole days until the first research project completes, or null if nothing is progressing. */
    fun daysToNextCompletion(s: SimState): Long? {
        var best: Long? = null
        for (p in s.activeResearch()) {
            val r = projectRate(s, p)
            if (r <= 0) continue
            val remaining = (p.base.workRequired - p.workDone).coerceAtLeast(0)
            val days = maxOf(1L, (remaining + r - 1) / r)
            if (best == null || days < best) best = days
        }
        return best
    }

    fun applyWork(s: SimState, days: Long) {
        if (days <= 0) return
        for (p in s.activeResearch()) p.workDone += projectRate(s, p) * days
        for (c in s.citizens) {
            val perDay = config.researchXpPerDay * c.research.size + if (c.onArchive) config.archiveXpPerDay else 0
            c.xp += perDay * days
        }
    }

    fun resolveCompletions(s: SimState) {
        var unlockedAny = false
        for (p in s.activeResearch()) {
            if (p.workDone < p.base.workRequired) continue
            if (p.base.kind == ProjectKind.PROTOTYPE && !trials.roll(s, p)) continue
            p.styleFlavor = StyleMix.of(s.team(p)).flavor()
            p.workDone = p.base.workRequired
            p.status = ProjectStatus.COMPLETED
            p.completedAt = s.worldTimeMs
            for (cid in p.assignees.keys) s.citizen(cid).research.remove(p.id)
            p.assignees.clear()
            s.log(SimEventType.PROJECT_COMPLETED, p.id.toString(), "Completed ${p.base.title}")

            val techId = p.base.techId ?: continue
            val node = com.deanxworld.domain.catalog.Techs.node(techId) ?: continue
            if (node is com.deanxworld.domain.model.TechNode.Frontier) {
                s.tech.remove(techId)
                FrontierPlanner.onBreakthrough(s, node, p)
                continue
            }
            val t = s.tech.getValue(techId)
            t.status = TechStatus.UNLOCKED
            t.unlockedAt = s.worldTimeMs
            unlockedAny = true
            s.log(SimEventType.TECH_UNLOCKED, techId, "Unlocked ${node.name}")
            if (node.era > s.currentEra) {
                s.currentEra = node.era
                s.log(SimEventType.ERA_ADVANCED, node.era.toString(), "Entered the ${TechCatalog.eraName(node.era)} era")
            }
        }
        if (unlockedAny) TechRules.refreshAvailability(s.tech)
    }

    fun applyLevelUps(s: SimState) {
        for (c in s.citizens) {
            while (c.level < config.maxLevel && c.xp >= config.xpPerLevel * c.level) {
                c.xp -= config.xpPerLevel * c.level
                c.level++
                s.levelUps++
            }
        }
    }
}
