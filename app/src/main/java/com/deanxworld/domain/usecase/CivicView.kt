package com.deanxworld.domain.usecase

import com.deanxworld.domain.catalog.SynthesisCatalog
import com.deanxworld.domain.engine.CivicPlanner
import com.deanxworld.domain.engine.Governance
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.CivicKey
import com.deanxworld.domain.model.CivicStatus
import com.deanxworld.domain.model.Elder
import com.deanxworld.domain.model.LibraryAccess
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.prophet.CivicFacts

/** Phase 6A: read-only views of civic life for the Prophet and the screens. */
object CivicView {
    fun libraryAccess(s: WorldSnapshot): LibraryAccess = CivicPlanner.libraryAccess(
        s.civic.established(CivicKey.GRAND_LIBRARY),
        s.techStates.any { it.techId == "ARCHIVES" && it.status == TechStatus.UNLOCKED },
    )

    fun pct(s: WorldSnapshot, projectId: Long?): Int {
        val p = s.projects.firstOrNull { it.id == projectId } ?: return 0
        return if (p.workRequired <= 0) 0 else (p.workDone * 100 / p.workRequired).toInt().coerceIn(0, 100)
    }

    fun leader(s: WorldSnapshot): String? {
        val g = s.civic.government ?: return null
        val c = s.citizens.firstOrNull { it.id == g.leaderId }
        return Governance.leaderLine(g) + (c?.let { " (${SynthesisCatalog.name(it.roleId)}, level ${it.skillLevel})" } ?: "")
    }

    fun towns(s: WorldSnapshot): List<String> = s.civic.works.filter { it.key.isDistrict }.map { w ->
        val name = if (w.key == CivicKey.CAPITOL) "Capitol District (${w.name})" else w.name
        if (w.status == CivicStatus.ESTABLISHED) "$name (founded ${TimeScale.calendar(w.establishedAtWorldMs ?: 0).first})"
        else "$name (building ${pct(s, w.projectId)}%)"
    }

    fun library(s: WorldSnapshot): String {
        val access = libraryAccess(s)
        val lessons = s.civic.lessons.sumOf { it.failures }
        val w = s.civic.work(CivicKey.GRAND_LIBRARY)
        return when {
            w != null && w.status == CivicStatus.BUILDING -> "${access.label}, expanding into the Grand Library (${pct(s, w.projectId)}%)"
            access == LibraryAccess.GRAND_LIBRARY -> "Grand Library (Institutional Memory: $lessons recorded failures in ${s.civic.lessons.size} lessons)"
            else -> access.label
        }
    }

    fun elderLine(e: Elder): String =
        "${e.fullName}, ${SynthesisCatalog.name(e.roleId)}, level ${e.level}, retired ${TimeScale.calendar(e.retiredAtWorldMs).first}" +
            (e.ledAs?.let { ", once $it" } ?: "") + (e.apprenticeName?.let { "; apprentice $it" } ?: "")

    fun facts(s: WorldSnapshot, notableElders: List<Elder>, elderCount: Int): CivicFacts {
        val g = s.civic.government
        return CivicFacts(
            government = g?.form?.label,
            leader = leader(s),
            seat = g?.let { if (s.civic.established(CivicKey.CAPITOL)) it.form.seat else "${it.form.seat} (not yet built)" },
            policies = s.civic.policies.takeLast(5).map { it.name },
            towns = towns(s),
            library = library(s),
            elders = notableElders.take(3).map(::elderLine),
            elderCount = elderCount,
        )
    }
}
