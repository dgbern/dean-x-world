package com.deanxworld.domain.usecase

import com.deanxworld.domain.catalog.FrontierCatalog
import com.deanxworld.domain.engine.Grid
import com.deanxworld.domain.engine.Institutions
import com.deanxworld.domain.engine.Medicine
import com.deanxworld.domain.engine.SnapshotView
import com.deanxworld.domain.model.CivicKey
import com.deanxworld.domain.model.CivicStatus
import com.deanxworld.domain.model.FrontierDiscipline
import com.deanxworld.domain.model.FrontierStatus
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.prophet.FrontierFocus
import com.deanxworld.domain.prophet.FrontierSummary
import com.deanxworld.domain.prophet.SystemsFacts

/**
 * Phase 6B: read-only telemetry for the Civic tab and the Prophet. Everything here is computed from
 * the snapshot in O(facilities + open frontier nodes); history is only ever seen through the
 * persisted aggregates (pair counts, the latest five), so a Year 3,000 world reads as fast as a young one.
 */
object SystemsView {
    data class Telemetry(
        val powerKnown: Boolean, val supplyMw: Int, val demandMw: Int,
        val waterKnown: Boolean, val waterCapacity: Long, val waterLoad: Long,
        val computeKnown: Boolean, val computeLoadPct: Int,
        val throttlePct: Int,
        val medicalKnown: Boolean, val medicalIndex: Int, val longevityYears: Int,
        val researchPaceX10: Int,
        val ai: String?, val archive: String?,
        val frontierTotal: Int, val frontierByDiscipline: List<Pair<String, Int>>,
        val activeHypothesis: String?, val recent: List<String>, val focus: List<String>,
        /** Phase 7: what this month's weather adds to supply (never negative). */
        val weatherMw: Int = 0,
    )

    fun telemetry(s: WorldSnapshot): Telemetry {
        val v = SnapshotView(s)
        val g = Grid.status(v)
        val byDiscipline = HashMap<FrontierDiscipline, Int>()
        for ((pairId, n) in s.frontier.pairCounts) {
            val p = FrontierCatalog.pairs.firstOrNull { it.id == pairId } ?: continue
            byDiscipline.merge(p.a, n, Int::plus)
            byDiscipline.merge(p.b, n, Int::plus)
        }
        val active = s.frontier.open.firstOrNull { it.status == FrontierStatus.RESEARCHING }
            ?: s.frontier.open.firstOrNull()
        return Telemetry(
            powerKnown = g.powerKnown, supplyMw = (g.supplyKw / 1_000).toInt(), demandMw = (g.demandKw / 1_000).toInt(),
            waterKnown = g.waterKnown, waterCapacity = g.waterCapacity, waterLoad = g.waterLoad,
            computeKnown = g.computeKnown, computeLoadPct = g.computeLoadPct,
            throttlePct = g.throttleBp / 100,
            medicalKnown = Medicine.known(v), medicalIndex = Medicine.index(v), longevityYears = Medicine.longevityYears(v),
            researchPaceX10 = Institutions.speedBp(v) / 1_000,
            ai = facility(s, CivicKey.ISLAND_AI, "online, trimming prototype waste"),
            archive = facility(s, CivicKey.CLOUD_ARCHIVE, "island-wide instant access; the Grand Library stands as a landmark"),
            frontierTotal = s.frontier.total,
            frontierByDiscipline = byDiscipline.entries.sortedByDescending { it.value }.map { it.key.label to it.value },
            activeHypothesis = active?.let { FrontierCatalog.node(it.id)?.name },
            recent = s.frontier.recent.take(5).mapNotNull { FrontierCatalog.node(it.id)?.name },
            focus = s.world.frontierFocusTags.mapNotNull { n -> FrontierDiscipline.entries.firstOrNull { it.name == n }?.label },
            weatherMw = (g.weatherKw / 1_000).toInt(),
        )
    }

    private fun facility(s: WorldSnapshot, key: CivicKey, online: String): String? {
        val w = s.civic.work(key) ?: return null
        return if (w.status == CivicStatus.ESTABLISHED) "${key.label} ($online)" else "${key.label} (building ${CivicView.pct(s, w.projectId)}%)"
    }

    fun facts(s: WorldSnapshot): SystemsFacts? {
        val t = telemetry(s)
        if (!t.powerKnown && !t.waterKnown && !t.medicalKnown && t.frontierTotal == 0 && s.frontier.open.isEmpty()) return null
        return SystemsFacts(
            power = if (t.powerKnown) "Supply ${t.supplyMw} MW vs demand ${t.demandMw} MW" +
                (if (t.weatherMw > 0) " (weather adds ${t.weatherMw} MW)" else "") +
                if (t.throttlePct < 100) " (strained: research at ${t.throttlePct}%)" else " (ok)" else null,
            water = if (t.waterKnown) "Water/cooling load ${t.waterLoad} of ${t.waterCapacity} m³/day" else null,
            compute = if (t.computeKnown) "Data Center compute load ${t.computeLoadPct}%" else null,
            medicine = if (t.medicalKnown) "Medical Index ${t.medicalIndex}/100" +
                (if (t.longevityYears > 0) "; lifespans +${t.longevityYears} years" else "") else null,
            ai = t.ai, archive = t.archive,
            researchPace = if (t.researchPaceX10 > 10) "Research pace ${t.researchPaceX10 / 10}.${t.researchPaceX10 % 10}x (never past 3x)" else null,
            frontier = if (t.frontierTotal == 0 && t.activeHypothesis == null) null else FrontierSummary(
                t.frontierTotal, t.frontierByDiscipline.take(8).toMap(), t.activeHypothesis, t.recent, t.focus,
            ),
        )
    }

    fun focusNote(tags: List<String>): String =
        if (tags.isEmpty()) "The people return to balanced research." else "The people's frontier work will lean toward ${FrontierFocus.labels(tags)}."
}
