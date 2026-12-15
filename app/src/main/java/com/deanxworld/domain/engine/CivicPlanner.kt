package com.deanxworld.domain.engine

import com.deanxworld.domain.catalog.RoleCatalog
import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.model.CivicKey
import com.deanxworld.domain.model.CivicStatus
import com.deanxworld.domain.model.CivicWork
import com.deanxworld.domain.model.Citizen
import com.deanxworld.domain.model.Elder
import com.deanxworld.domain.model.Government
import com.deanxworld.domain.model.GovernmentForm
import com.deanxworld.domain.model.LibraryAccess
import com.deanxworld.domain.model.Lesson
import com.deanxworld.domain.model.MethodStyle
import com.deanxworld.domain.model.Policy
import com.deanxworld.domain.model.Project
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectOrigin
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.RootCause
import com.deanxworld.domain.model.ScaleStyle
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TechNode
import com.deanxworld.domain.seed.Families
import com.deanxworld.domain.seed.NameGenerator

/**
 * Phase 6A: civic life, checked at every review boundary (every 30 world days). Every rule is
 * level-triggered: it looks at the world as it is now, so an old, mature world proposes the same
 * things a young one would once it crosses the thresholds. Integer math and the world's own RNG
 * only; no I/O, no network.
 */
internal class CivicPlanner(private val config: EngineConfig) {

    fun review(s: SimState) {
        settleWorks(s)
        generations(s)
        propose(s)
        govern(s)
    }

    // ---- Civic works ----

    private fun settleWorks(s: SimState) {
        val byId = s.projects.associateBy { it.id }
        for ((key, w) in s.works.toList()) {
            if (w.status != CivicStatus.BUILDING) continue
            val p = w.projectId?.let { byId[it] } ?: continue
            if (p.status != ProjectStatus.COMPLETED) continue
            s.works[key] = w.copy(status = CivicStatus.ESTABLISHED, establishedAtWorldMs = s.worldTimeMs)
            s.log(SimEventType.CIVIC_ESTABLISHED, key.name, establishedLine(s, key, w.name))
        }
    }

    private fun establishedLine(s: SimState, key: CivicKey, name: String) = when (key) {
        CivicKey.GRAND_LIBRARY -> "The $name opens: the people's failures and breakthroughs are now kept as Institutional Memory"
        CivicKey.CAPITOL -> "The ${s.government?.form?.seat ?: "Seat of Government"} stands in the new Capitol District"
        CivicKey.HERITAGE_ZONE -> "Civic Planners protect the oldest hut, windmill and monument as a Heritage Zone and National Museum"
        CivicKey.WATER_PLANT -> "The $name opens: clean water for every home, and cooling water for industry"
        CivicKey.HYDRO_DAM -> "The $name spans the river and its turbines join the grid (+60 MW)"
        CivicKey.NUCLEAR_PLANT -> "The $name reaches full power (+250 MW)"
        CivicKey.DATA_CENTER -> "The old Computing Hub becomes the island's Data Center"
        CivicKey.TEACHING_HOSPITAL -> "The $name admits its first patients and its first students"
        CivicKey.ISLAND_AI -> "Engineers finish training the island's own AI: prototypes waste less and disciplines share what they learn"
        CivicKey.CLOUD_ARCHIVE -> "The Grand Library is digitized into the Cloud Archive: every workshop can read it without walking there"
        else -> "$name founded: a new town takes shape on the island"
    }

    /** Level-triggered: whichever works the world is ready for are proposed, two at a time. */
    private fun propose(s: SimState) {
        // Phase 6B facilities have their own stream (UtilityPlanner).
        val active = s.works.values.count { it.status == CivicStatus.BUILDING && !it.key.isFacility }
        if (active >= MAX_ACTIVE_WORKS) return
        // One new proposal per review at most, so towns rise one after another.
        CivicKey.entries.firstOrNull { !it.isFacility && it !in s.works && ready(s, it) }?.let { queue(s, it) }
    }

    fun ready(s: SimState, key: CivicKey): Boolean {
        val pop = s.citizens.size
        return when (key) {
            CivicKey.GRAND_LIBRARY -> (s.unlocked("PRINTING") || (s.unlocked("WRITING") && s.unlocked("ARCHIVES"))) &&
                s.tech.values.count { it.status == com.deanxworld.domain.model.TechStatus.UNLOCKED } >= LIBRARY_BREAKTHROUGHS
            CivicKey.PORT_TOWN -> pop >= 120 && s.unlocked("LOGISTICS")
            CivicKey.TECH_DISTRICT -> s.unlocked("UNIVERSITIES") &&
                s.tech.values.count { it.status == com.deanxworld.domain.model.TechStatus.UNLOCKED } >= 20
            CivicKey.RESIDENTIAL_PARKS -> pop >= 250 && s.unlocked("CIVIC_PLANNING")
            CivicKey.CAPITOL -> s.government != null
            CivicKey.HERITAGE_ZONE -> s.currentEra >= 4 && s.roleCount(SynthesisCatalog.CIVIC_PLANNER) >= 3 && districts(s) >= 2
            else -> false
        }
    }

    private fun districts(s: SimState) = s.works.values.count { it.key.isDistrict && it.key != CivicKey.CAPITOL && it.status == CivicStatus.ESTABLISHED }

    private fun queue(s: SimState, key: CivicKey) {
        val (name, title) = when (key) {
            CivicKey.GRAND_LIBRARY ->
                if (s.unlocked("ARCHIVES")) "Grand Library" to "Expand the Knowledge Archive into the Grand Library"
                else "Grand Library" to "Build the Grand Library"
            CivicKey.CAPITOL -> s.government!!.form.seat to "Build the ${s.government!!.form.seat}"
            CivicKey.HERITAGE_ZONE -> "National Museum" to "Designate the Heritage Zone and National Museum"
            else -> key.label to "Found ${key.label}"
        }
        val cost = (s.currentEra + 1L) * DecreePlanner.CONSTRUCTION_COST * COST_FACTOR *
            (if (s.hasPolicy(PUBLIC_WORKS)) 85 else 100) / 100
        val p = MProject(
            Project(
                id = s.nextProjectId++, title = "$CIVIC_PREFIX$title", kind = ProjectKind.CONSTRUCTION,
                origin = ProjectOrigin.AUTONOMOUS, techId = null,
                requiredRoleId = if (key == CivicKey.HERITAGE_ZONE) SynthesisCatalog.CIVIC_PLANNER else RoleCatalog.BUILDER,
                status = ProjectStatus.ACTIVE, priority = CIVIC_PRIORITY, workRequired = cost, workDone = 0,
                maxAssignees = config.maxAssigneesPerProject, createdAtWorldMs = s.worldTimeMs,
            ),
        )
        s.projects.add(p)
        s.works[key] = CivicWork(key, name, CivicStatus.BUILDING, p.id, s.worldTimeMs)
        s.log(SimEventType.CIVIC_PROPOSED, key.name, "The people propose: $title")
    }

    // ---- Generations ----

    private fun generations(s: SimState) {
        val longevity = Longevity.bonusYears(s)
        // Retire in id order (deterministic); each veteran hands their craft to an apprentice.
        val retiring = s.citizens.filter { ageYears(it.base, s.worldTimeMs) >= retirementAge(it.id, longevity) }
        for (c in retiring) retire(s, c)
        // Apprentices catch up on what their mentors knew, at a bounded pace.
        val pct = CATCH_UP_PCT + (if (s.established(CivicKey.GRAND_LIBRARY)) CATCH_UP_PCT else 0) +
            (if (s.hasPolicy(APPRENTICESHIP)) CATCH_UP_PCT / 2 else 0)
        for (c in s.citizens) {
            if (c.catchUpLevel == 0) continue
            if (c.level >= c.catchUpLevel) { c.catchUpLevel = 0; continue }
            c.xp += config.xpPerLevel * c.level * pct / 100
        }
    }

    private fun retire(s: SimState, c: MCitizen) {
        val mentorLevel = c.level
        val share = if (s.hasPolicy(ELDERS_COUNSEL)) 40 else 30
        val id = s.nextCitizenId()
        val surname = if (s.rng.nextInt(2) == 0) c.base.surname else Families.draw(s.rng)
        val apprentice = MCitizen(
            Citizen(
                id = id, name = NameGenerator.next(s.rng), roleId = c.roleId,
                skillLevel = maxOf(1, mentorLevel * share / 100), skillXp = 0, focusBandwidth = c.bandwidth,
                bornAtWorldMs = s.worldTimeMs, isSeed = false,
                methodStyle = c.base.methodStyle, scaleStyle = if (s.rng.nextInt(2) == 0) ScaleStyle.MINIMALIST else ScaleStyle.MONUMENTAL,
                surname = surname, birthWorldMs = s.worldTimeMs - (18 + s.rng.nextInt(6)) * YEAR_MS,
                mentorId = c.id, mentorName = c.base.fullName, catchUpLevel = mentorLevel * 70 / 100,
            ),
        )
        s.citizenIdHigh = maxOf(s.citizenIdHigh, id)
        val gov = s.government
        val led = if (gov != null && gov.leaderId == c.id) gov.form.leaderTitle else null
        s.retired += Elder(
            id = c.id, name = c.base.name, surname = c.base.surname, roleId = c.roleId, level = c.level,
            birthWorldMs = c.base.birthWorldMs, retiredAtWorldMs = s.worldTimeMs, mentorId = c.base.mentorId,
            mentorName = c.base.mentorName, apprenticeId = id, apprenticeName = apprentice.base.fullName, ledAs = led,
        )
        s.removeCitizen(c)
        s.addCitizen(apprentice)
        s.log(
            SimEventType.CITIZEN_RETIRED, c.id.toString(),
            "${c.base.fullName} (${SynthesisCatalog.name(c.roleId)}, level ${c.level}) retired at ${ageYears(c.base, s.worldTimeMs)}; " +
                "apprentice ${apprentice.base.fullName} carries on the craft",
        )
        if (led != null) chooseLeader(s, gov!!.form, succession = c.base.surname)
    }

    // ---- Government ----

    private fun govern(s: SimState) {
        val gov = s.government
        if (gov == null) {
            if (s.citizens.size >= GOVERNMENT_POPULATION && districts(s) >= 1) {
                val form = bestForm(s).first
                s.government = Government(form, null, "", s.worldTimeMs, s.worldTimeMs, s.worldTimeMs)
                s.log(SimEventType.GOVERNMENT_FORMED, form.name, formedLine(form))
                chooseLeader(s, form, succession = null)
            }
            return
        }
        // Constitutional review once a century: the people's makeup may have shifted.
        if (s.worldTimeMs - gov.formSinceWorldMs >= REFORM_YEARS * YEAR_MS) {
            val (best, margin) = bestForm(s)
            if (best != gov.form && margin >= REFORM_MARGIN) {
                s.government = gov.copy(form = best, formSinceWorldMs = s.worldTimeMs, nextElectionWorldMs = null)
                s.works[CivicKey.CAPITOL]?.let { s.works[CivicKey.CAPITOL] = it.copy(name = best.seat) }
                s.log(SimEventType.GOVERNMENT_REFORMED, best.name, "The people reform their government: the ${gov.form.label} becomes a ${best.label}")
                chooseLeader(s, best, succession = null)
            } else {
                s.government = gov.copy(formSinceWorldMs = s.worldTimeMs)
            }
        }
        val g = s.government!!
        if (g.form == GovernmentForm.REPUBLIC && (g.nextElectionWorldMs ?: 0) <= s.worldTimeMs) chooseLeader(s, g.form, succession = null)
        if (s.worldTimeMs - s.government!!.lastPolicyWorldMs >= POLICY_YEARS * YEAR_MS) passPolicy(s)
    }

    /** The form the people lean to now, and its lead over the runner-up (points). */
    fun bestForm(s: SimState): Pair<GovernmentForm, Int> {
        val pop = maxOf(1, s.citizens.size)
        val mono = s.citizens.count { it.base.scaleStyle == ScaleStyle.MONUMENTAL } * 100 / pop
        val mini = 100 - mono
        val theory = s.citizens.count { it.base.methodStyle == MethodStyle.THEORETICAL } * 100 / pop
        val civic = (s.roleCount(SynthesisCatalog.CIVIC_PLANNER) + s.roleCount(RoleCatalog.ORGANIZER)) * 100 / pop
        // Creative Friction: a people balanced between the scales argues its way to a republic.
        val friction = if (kotlin.math.abs(mono - mini) < 20) 10 else 0
        val scores = listOf(
            GovernmentForm.MONARCHY to mono,
            GovernmentForm.TECHNOCRACY to (mini + theory) / 2,
            GovernmentForm.REPUBLIC to civic * 4 + friction,
        ).sortedWith(compareByDescending<Pair<GovernmentForm, Int>> { it.second }.thenBy { it.first.ordinal })
        return scores[0].first to (scores[0].second - scores[1].second)
    }

    private fun formedLine(f: GovernmentForm) = when (f) {
        GovernmentForm.MONARCHY -> "With several towns to steer, the people raise a Monarchy; a Royal Court will govern"
        GovernmentForm.TECHNOCRACY -> "With several towns to steer, the people form a Technocratic Council of their ablest minds"
        GovernmentForm.REPUBLIC -> "With several towns to steer, the people found a Constitutional Republic with elections and a Cabinet"
    }

    private fun chooseLeader(s: SimState, form: GovernmentForm, succession: String?) {
        val g = s.government ?: return
        fun best(pool: List<MCitizen>) = pool.maxWithOrNull(compareBy<MCitizen> { it.level }.thenByDescending { it.id })
        val all = s.citizens
        val leader: MCitizen = when (form) {
            GovernmentForm.MONARCHY ->
                best(all.filter { succession != null && it.base.surname == succession })
                    ?: best(all.filter { it.base.scaleStyle == ScaleStyle.MONUMENTAL }) ?: best(all)
            GovernmentForm.TECHNOCRACY -> best(all.filter { it.roleId in TECHNOCRATS }) ?: best(all)
            GovernmentForm.REPUBLIC -> {
                val candidates = all.filter { it.roleId in CIVIC_ROLES }
                    .sortedWith(compareByDescending<MCitizen> { it.level }.thenBy { it.id }).take(4).ifEmpty { listOfNotNull(best(all)) }
                if (candidates.isEmpty()) null else {
                    val total = candidates.sumOf { it.level.toLong() }
                    var roll = s.rng.nextInt(maxOf(1, total.toInt()))
                    candidates.firstOrNull { roll -= it.level; roll < 0 } ?: candidates.first()
                }
            }
        } ?: return
        val name = leader.base.fullName
        s.government = g.copy(
            leaderId = leader.id, leaderName = name, leaderSinceWorldMs = s.worldTimeMs,
            nextElectionWorldMs = if (form == GovernmentForm.REPUBLIC) s.worldTimeMs + TERM_YEARS * YEAR_MS else null,
        )
        val how = when {
            form == GovernmentForm.REPUBLIC -> "elected President"
            succession != null && leader.base.surname == succession -> "succeeds to the throne"
            form == GovernmentForm.MONARCHY -> "is crowned Monarch"
            else -> "is named First Councillor"
        }
        s.log(SimEventType.LEADER_CHOSEN, leader.id.toString(), "$name (${SynthesisCatalog.name(leader.roleId)}, level ${leader.level}) $how")
    }

    private fun passPolicy(s: SimState) {
        val g = s.government ?: return
        val next = POLICIES.filter { !s.hasPolicy(it.key) && it.ready(s) }
            .sortedWith(compareByDescending<PolicySpec> { if (it.favoredBy == g.form) 1 else 0 }.thenBy { POLICIES.indexOf(it) })
            .firstOrNull()
        s.government = g.copy(lastPolicyWorldMs = s.worldTimeMs)
        if (next == null) return
        val by = when (g.form) {
            GovernmentForm.MONARCHY -> "The Royal Court proclaims"
            GovernmentForm.TECHNOCRACY -> "The Council adopts"
            GovernmentForm.REPUBLIC -> "The Cabinet and Congress pass"
        }
        s.policies += Policy(next.key, next.name, next.summary, g.form, s.worldTimeMs)
        s.log(SimEventType.POLICY_PASSED, next.key, "$by the ${next.name}: ${next.summary}")
    }

    private class PolicySpec(val key: String, val name: String, val summary: String, val favoredBy: GovernmentForm?, val ready: (SimState) -> Boolean = { true })

    companion object {
        const val YEAR_MS = TimeScale.YEAR_MS
        const val CIVIC_PREFIX = "Civic: "
        const val CIVIC_PRIORITY = 50
        const val MAX_ACTIVE_WORKS = 2
        /** A district is a much bigger job than a single decreed landmark. */
        const val COST_FACTOR = 3L
        const val LIBRARY_BREAKTHROUGHS = 12
        const val GOVERNMENT_POPULATION = 150
        const val REFORM_YEARS = 100L
        const val REFORM_MARGIN = 5
        const val TERM_YEARS = 6L
        const val POLICY_YEARS = 12L
        const val RETIRE_BASE_YEARS = 65
        const val RETIRE_SPREAD_YEARS = 20
        const val CATCH_UP_PCT = 50

        const val APPRENTICESHIP = "APPRENTICESHIP_CHARTER"
        const val RESEARCH_GRANTS = "RESEARCH_GRANTS"
        const val PUBLIC_WORKS = "PUBLIC_WORKS_ACT"
        const val OPEN_STACKS = "OPEN_STACKS_ACT"
        const val ELDERS_COUNSEL = "ELDERS_COUNSEL"

        private val TECHNOCRATS = setOf(
            RoleCatalog.THINKER, SynthesisCatalog.MATHEMATICIAN, SynthesisCatalog.PHYSICIST, SynthesisCatalog.ENGINEER,
            SynthesisCatalog.SYSTEMS_ENGINEER, SynthesisCatalog.AI_ARCHITECT, SynthesisCatalog.NATURAL_PHILOSOPHER,
        )
        private val CIVIC_ROLES = setOf(RoleCatalog.ORGANIZER, SynthesisCatalog.CIVIC_PLANNER, RoleCatalog.STORYTELLER, SynthesisCatalog.EDUCATOR)

        private val POLICIES = listOf(
            PolicySpec(APPRENTICESHIP, "Apprenticeship Charter", "every retiring veteran trains an apprentice, who catches up faster", GovernmentForm.REPUBLIC),
            PolicySpec(RESEARCH_GRANTS, "Research Grants", "prototype teams get 3% better odds", GovernmentForm.TECHNOCRACY),
            PolicySpec(PUBLIC_WORKS, "Public Works Act", "new civic works cost 15% less to build", GovernmentForm.MONARCHY),
            PolicySpec(OPEN_STACKS, "Open Stacks Act", "the Grand Library's lessons reach every workshop (half again as strong)", GovernmentForm.TECHNOCRACY) { it.established(CivicKey.GRAND_LIBRARY) },
            PolicySpec(ELDERS_COUNSEL, "Elders' Counsel", "retired masters keep teaching; apprentices start at 40% of their mentor's skill", null) { it.retired.isNotEmpty() || it.citizens.any { c -> c.base.mentorId != null } },
            PolicySpec("HARBOR_CHARTER", "Harbor Charter", "fishing and trade routes for Port Town", GovernmentForm.MONARCHY) { it.established(CivicKey.PORT_TOWN) },
            PolicySpec("PARKS_AND_COMMONS", "Parks and Commons Act", "green space for every household", GovernmentForm.REPUBLIC) { it.established(CivicKey.RESIDENTIAL_PARKS) },
            PolicySpec("HERITAGE_ACT", "Heritage Protection Act", "the oldest buildings may never be torn down", null) { it.established(CivicKey.HERITAGE_ZONE) },
            PolicySpec("OPEN_BALLOT", "Open Ballot Act", "every adult votes for the President every six years", GovernmentForm.REPUBLIC) { it.government?.form == GovernmentForm.REPUBLIC },
            PolicySpec("ROYAL_PATRONAGE", "Royal Patronage of the Arts", "the Crown funds Storytellers and Architects", GovernmentForm.MONARCHY) { it.government?.form == GovernmentForm.MONARCHY },
            PolicySpec("EVIDENCE_MANDATE", "Evidence Mandate", "every council decision cites the Library's records", GovernmentForm.TECHNOCRACY) { it.government?.form == GovernmentForm.TECHNOCRACY },
        )

        fun ageYears(c: Citizen, nowMs: Long): Int =
            if (c.birthWorldMs == Citizen.UNKNOWN_BIRTH) 30 else ((nowMs - c.birthWorldMs) / YEAR_MS).toInt()

        /** Generous and staggered: 65..84 years, plus whatever Longevity tech adds (Phase 6B). */
        fun retirementAge(id: Long, longevityBonus: Int): Int =
            RETIRE_BASE_YEARS + (((id * -7046029254386353131L) ushr 33) % RETIRE_SPREAD_YEARS).toInt() + longevityBonus

        fun libraryAccess(grandLibrary: Boolean, archives: Boolean, cloud: Boolean = false): LibraryAccess = when {
            cloud -> LibraryAccess.DIGITAL_CLOUD
            grandLibrary -> LibraryAccess.GRAND_LIBRARY
            archives -> LibraryAccess.ARCHIVE
            else -> LibraryAccess.ORAL_TRADITION
        }

        /**
         * Institutional Memory (DESIGN.md §10.C): lessons from past failures raise a prototype's odds
         * against the same kinds of failure. Only a Grand Library keeps them well enough to use.
         */
        fun memoryBonusBp(
            lessons: Collection<Lesson>, node: TechNode, b: TrialBreakdown, worldEra: Int, skillGapLevel: Int,
            grandLibrary: Boolean, openStacks: Boolean, grants: Boolean,
        ): Int {
            var bp = if (grants) 300 else 0
            if (grandLibrary && lessons.isNotEmpty()) {
                val risks = buildList {
                    if (b.mix.monumentalMajority) add(RootCause.DESIGN_OVERREACH)
                    if (b.avgDisciplineLevel < skillGapLevel) add(RootCause.SKILL_GAP)
                    if (node.era > worldEra) add(RootCause.TECH_IMMATURITY)
                    add(RootCause.CHANCE)
                }
                var memory = 0
                for (r in risks) {
                    val all = lessons.filter { it.cause == r }.sumOf { it.failures }.coerceAtMost(5)
                    val key = (node as? TechNode.Frontier)?.lessonKey ?: node.id
                    val same = lessons.firstOrNull { it.cause == r && it.techId == key }?.failures?.coerceAtMost(3) ?: 0
                    val per = when (r) { RootCause.DESIGN_OVERREACH -> 200; RootCause.SKILL_GAP, RootCause.TECH_IMMATURITY -> 150; else -> 60 }
                    memory += per * (all + same)
                }
                if (openStacks) memory = memory * 3 / 2
                bp += memory
            }
            return bp.coerceAtMost(MEMORY_CAP_BP)
        }

        const val MEMORY_CAP_BP = 1_500
        /** Genuinely novel prototypes (first attempt, nothing recorded about this tech) always keep a 7% chance to fail. */
        const val NOVEL_MAX_BP = 9_300
    }
}

/** Phase 6B: extra healthy years from medicine, bounded and forward-only (DESIGN.md §11.C). */
internal object Longevity {
    fun bonusYears(s: SimState): Int = Medicine.longevityYears(s)
}
