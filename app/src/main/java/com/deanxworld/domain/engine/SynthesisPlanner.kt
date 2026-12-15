package com.deanxworld.domain.engine

import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.model.Citizen
import com.deanxworld.domain.model.MethodStyle
import com.deanxworld.domain.model.NeedReason
import com.deanxworld.domain.model.NeedStatus
import com.deanxworld.domain.model.RoleNeed
import com.deanxworld.domain.model.ScaleStyle
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.seed.NameGenerator

/**
 * Role-Synthesis Matrix with Controlled Seeding. Runs at each review boundary:
 * raise needs, wait for ready parents, then seed a cohort below 90% of the cap or upskill above it.
 * The population never exceeds the cap.
 */
internal class SynthesisPlanner(private val config: EngineConfig) {

    fun review(s: SimState) {
        raiseSpecialistNeeds(s)
        raiseParentNeeds(s)
        var cohorts = 0
        for (need in s.needsInOrder()) {
            if (need.status != NeedStatus.PENDING) continue
            val recipe = SynthesisCatalog.byId[need.roleId] ?: continue
            if (!parentsReady(s, recipe)) continue

            val threshold = s.populationCap.toLong() * config.seedingThresholdPct / 100
            val room = minOf(threshold, s.populationCap.toLong()) - s.citizens.size
            if (room > 0) {
                if (cohorts >= config.maxCohortsPerReview) continue
                seedCohort(s, recipe, minOf(config.cohortSize.toLong(), room).toInt())
                cohorts++
            } else {
                upskill(s, recipe)
            }
        }
    }

    /** A need for every active project's specialist that nobody holds yet. */
    private fun raiseSpecialistNeeds(s: SimState) {
        for (p in s.activeResearch()) {
            val sid = p.base.techId?.let { com.deanxworld.domain.catalog.Techs.node(it)?.specialistRoleId } ?: continue
            if (!s.roleHasCitizens(sid)) raise(s, sid, NeedReason.SPECIALIST_ABSENT, p.id)
        }
    }

    /** A synthesized parent with no citizens becomes a need of its own, recursively. */
    private fun raiseParentNeeds(s: SimState) {
        var changed = true
        while (changed) {
            changed = false
            for (need in s.needsInOrder()) {
                if (need.status != NeedStatus.PENDING) continue
                val recipe = SynthesisCatalog.byId[need.roleId] ?: continue
                for (parent in listOf(recipe.parentA, recipe.parentB)) {
                    if (SynthesisCatalog.isSynthesized(parent) && !s.roleHasCitizens(parent) &&
                        s.needs[parent]?.status != NeedStatus.PENDING
                    ) {
                        raise(s, parent, NeedReason.PARENT_OF, need.sourceProjectId)
                        changed = true
                    }
                }
            }
        }
    }

    private fun parentsReady(s: SimState, r: SynthesisCatalog.Recipe): Boolean =
        eligibleParents(s, r.parentA).size >= config.parentMinCount &&
            eligibleParents(s, r.parentB).size >= config.parentMinCount

    /** Parent-role citizens at the minimum level, highest level first, then id. */
    private fun eligibleParents(s: SimState, roleId: String): List<MCitizen> =
        s.citizens.filter { it.roleId == roleId && it.level >= config.parentMinLevel }
            .sortedWith(compareByDescending<MCitizen> { it.level }.thenBy { it.id })

    private fun ensureRole(s: SimState, roleId: String) {
        if (s.roles.none { it.id == roleId }) s.roles.add(SynthesisCatalog.role(roleId, s.worldTimeMs))
    }

    private fun seedCohort(s: SimState, r: SynthesisCatalog.Recipe, size: Int) {
        ensureRole(s, r.id)
        val pa = eligibleParents(s, r.parentA)
        val pb = eligibleParents(s, r.parentB)
        var id = s.nextCitizenId()
        repeat(size) { i ->
            val a = pa[i % pa.size]
            val b = pb[i % pb.size]
            // One style axis from each parent; which parent gives which is a coin flip.
            val aGivesMethod = s.rng.nextInt(2) == 0
            val method: MethodStyle = if (aGivesMethod) a.base.methodStyle else b.base.methodStyle
            val scale: ScaleStyle = if (aGivesMethod) b.base.scaleStyle else a.base.scaleStyle
            s.addCitizen(
                MCitizen(
                    Citizen(
                        id = id++, name = NameGenerator.next(s.rng), roleId = r.id,
                        skillLevel = maxOf(1, (a.level + b.level) / 4), skillXp = 0, focusBandwidth = 1,
                        bornAtWorldMs = s.worldTimeMs, isSeed = false,
                        methodStyle = method, scaleStyle = scale,
                        parentCitizenAId = a.id, parentCitizenBId = b.id,
                        // Phase 6A: a family name from the first parent; young adults, 18..27.
                        surname = a.base.surname, birthWorldMs = s.worldTimeMs - (18 + (id % 10)) * CivicPlanner.YEAR_MS,
                    ),
                ),
            )
        }
        s.needs[r.id] = s.needs.getValue(r.id).copy(status = NeedStatus.SEEDED)
        s.log(
            SimEventType.SPECIALIST_SEEDED, r.id,
            "$size ${r.name}s seeded from ${SynthesisCatalog.name(r.parentA)} + ${SynthesisCatalog.name(r.parentB)}",
        )
    }

    /** Near the cap: level up holders of the role, or cross-train the best parent-role citizens into it. */
    private fun upskill(s: SimState, r: SynthesisCatalog.Recipe) {
        val holders = s.citizens.filter { it.roleId == r.id }
        val message = if (holders.isNotEmpty()) {
            for (c in holders) c.xp += config.xpPerLevel * c.level
            "${holders.size} ${r.name}s upskilled instead of seeding (near the population cap)"
        } else {
            ensureRole(s, r.id)
            val picks = (eligibleParents(s, r.parentA) + eligibleParents(s, r.parentB))
                .sortedWith(compareByDescending<MCitizen> { it.level }.thenBy { it.id })
                .take(config.crossTrainCount)
            for (c in picks) s.changeRole(c, r.id)
            "${picks.size} citizens cross-trained into ${r.name} (near the population cap)"
        }
        s.needs[r.id] = s.needs.getValue(r.id).copy(status = NeedStatus.UPSKILLED)
        s.log(SimEventType.CITIZEN_UPSKILLED, r.id, message)
    }

    companion object {
        /** Adds or re-opens a need. Shared with the trial resolver and debug tools. */
        fun raise(s: SimState, roleId: String, reason: NeedReason, sourceProjectId: Long?) {
            if (s.needs[roleId]?.status == NeedStatus.PENDING) return
            s.needs[roleId] = RoleNeed(roleId, reason, sourceProjectId, s.worldTimeMs, NeedStatus.PENDING)
            s.log(SimEventType.NEED_RAISED, roleId, "Need raised: ${SynthesisCatalog.name(roleId)} (${reason.label()})")
        }

        private fun NeedReason.label() = when (this) {
            NeedReason.SPECIALIST_ABSENT -> "no specialist for active research"
            NeedReason.PROTOTYPE_FAILURE -> "prototype failure"
            NeedReason.PARENT_OF -> "parent of a needed specialist"
            NeedReason.DEBUG -> "debug"
        }
    }
}
