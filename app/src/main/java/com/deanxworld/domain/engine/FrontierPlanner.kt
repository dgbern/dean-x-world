package com.deanxworld.domain.engine

import com.deanxworld.domain.catalog.FrontierCatalog
import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.model.FrontierRecord
import com.deanxworld.domain.model.FrontierStatus
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TechNode
import com.deanxworld.domain.model.TechStatus

/**
 * Phase 6B (DESIGN.md §11.D): the Limitless Combinatorial Frontier.
 *
 * At each review, if research has room, a new frontier node is drawn from the curated pair matrix:
 * only pairs whose two branches' capstone core techs are known, the shallowest line first, one
 * step deeper than before. Unfinished core techs always come first; the Creator's focus tags let
 * one frontier line run beside them. Every loop here is over the static catalog or the handful of
 * open nodes, never over history, so a Year 3,000 world costs the same as a young one.
 */
internal class FrontierPlanner {

    fun review(s: SimState) {
        val coreLeft = TechCatalog.nodes.any { s.tech.getValue(it.id).status.let { st -> st == TechStatus.AVAILABLE || st == TechStatus.RESEARCHING } }
        val target = when {
            !coreLeft -> MAX_OPEN
            s.focusTags.isNotEmpty() -> 1
            else -> 0
        }
        var tries = 0
        while (s.frontierOpen.size < target && tries++ < MAX_OPEN) {
            if (!discover(s, coreLeft)) break
        }
    }

    private fun discover(s: SimState, coreLeft: Boolean): Boolean {
        val eligible = FrontierCatalog.pairs.filter { p ->
            (p.a.capstones + p.b.capstones).all { s.unlocked(it) } &&
                (!coreLeft || p.a.name in s.focusTags || p.b.name in s.focusTags)
        }
        if (eligible.isEmpty()) return false
        // The Creator's focus weighs four times; otherwise every mature pair is equally likely.
        val weights = eligible.map { p -> if (p.a.name in s.focusTags || p.b.name in s.focusTags) FOCUS_WEIGHT else 1 }
        var roll = s.rng.nextInt(weights.sum())
        val pair = eligible.first { p -> roll -= weights[eligible.indexOf(p)]; roll < 0 }
        val openLines = s.frontierOpen.keys.mapNotNull { FrontierCatalog.node(it) }.mapTo(HashSet()) { it.pairId + "|" + it.mechanismKey }
        val mech = pair.mechanisms
            .filter { (pair.id + "|" + it.key) !in openLines }
            .minWithOrNull(compareBy { s.frontierDepths[pair.id + "|" + it.key] ?: 0 }) ?: return false
        val depth = (s.frontierDepths[pair.id + "|" + mech.key] ?: 0) + 1
        val id = FrontierCatalog.id(pair.id, mech.key, depth)
        val node = FrontierCatalog.node(id) ?: return false
        s.frontierDepths[pair.id + "|" + mech.key] = depth
        s.putFrontier(FrontierRecord(id, FrontierStatus.AVAILABLE, s.worldTimeMs))
        s.tech[id] = MTech(TechStatus.AVAILABLE, null)
        s.log(SimEventType.FRONTIER_OPENED, id, "A new frontier opens in ${pair.label}: ${node.name}")
        return true
    }

    companion object {
        const val MAX_OPEN = 2
        const val FOCUS_WEIGHT = 4

        /** Work for a frontier node: its depth ramp, plus a gentle ramp for everything already known. */
        fun workFor(s: SimState, node: TechNode.Frontier): Long {
            val known = s.frontierPairCounts.values.sum().coerceAtMost(1_000)
            return node.cost * (100 + known) / 100
        }

        fun onBreakthrough(s: SimState, node: TechNode.Frontier, p: MProject) {
            val old = s.frontierOpen[node.id] ?: FrontierRecord(node.id, FrontierStatus.RESEARCHING, p.base.createdAtWorldMs)
            val rec = old.copy(status = FrontierStatus.UNLOCKED, unlockedAtWorldMs = s.worldTimeMs, abstract = Abstracts.local(node, p))
            s.putFrontier(rec)
            s.frontierRecent.add(0, rec)
            while (s.frontierRecent.size > SimState.RECENT_FRONTIER) s.frontierRecent.removeAt(s.frontierRecent.size - 1)
            s.frontierPairCounts.merge(node.pairId, 1, Int::plus)
            s.effectPointsMap.merge(node.effect, 1, Int::plus)
            s.log(SimEventType.FRONTIER_BREAKTHROUGH, node.id, "Frontier breakthrough: ${node.name} (${node.disciplineA.label} × ${node.disciplineB.label})")
        }
    }
}

/** Phase 6B: the instant, local scientific abstract every breakthrough gets. No network. */
internal object Abstracts {
    fun local(node: TechNode.Frontier, p: MProject): String {
        val mech = FrontierCatalog.mechanism(node)
        val tries = if (p.attempt > 1) " after ${p.attempt - 1} failed prototype${if (p.attempt > 2) "s" else ""}" else ""
        val style = p.styleFlavor?.lowercase()?.let { " The team's approach was $it." } ?: ""
        return "${FrontierCatalog.stage(node.depth)} of ${mech.name.lowercase().replaceFirstChar { it.uppercase() }}, a joint result of " +
            "${node.disciplineA.label} and ${node.disciplineB.label}. Key finding: ${mech.finding}. " +
            "Led by ${SynthesisCatalog.name(node.specialistRoleId ?: node.disciplineRoleId)}s with " +
            "${SynthesisCatalog.name(node.retrySpecialistRoleId ?: node.disciplineRoleId)}s$tries.$style " +
            "Contribution: ${node.effect.label}."
    }
}
