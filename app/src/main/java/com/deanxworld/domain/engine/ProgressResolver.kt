package com.deanxworld.domain.engine

import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TechStatus

/** Work rates, time-to-next-event, work application, completions and level-ups. Integer math only. */
internal class ProgressResolver(private val config: EngineConfig) {

    fun rate(c: MCitizen, p: MProject): Long {
        val r = config.baseRate + config.ratePerLevel * (c.level - 1)
        return if (c.roleId == p.base.requiredRoleId) r else r / config.helperDivisor
    }

    fun projectRate(s: SimState, p: MProject): Long = p.assignees.keys.sumOf { rate(s.citizen(it), p) }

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
            p.workDone = p.base.workRequired
            p.status = ProjectStatus.COMPLETED
            p.completedAt = s.worldTimeMs
            for (cid in p.assignees.keys) s.citizen(cid).research.remove(p.id)
            p.assignees.clear()
            s.log(SimEventType.PROJECT_COMPLETED, p.id.toString(), "Completed ${p.base.title}")

            val techId = p.base.techId ?: continue
            val node = TechCatalog.byId.getValue(techId)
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
