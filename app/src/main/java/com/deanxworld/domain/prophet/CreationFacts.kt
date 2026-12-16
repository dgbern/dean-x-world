package com.deanxworld.domain.prophet

import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.CreationStatus
import com.deanxworld.domain.model.OriginSource
import com.deanxworld.domain.model.WorldSnapshot

/**
 * Phase 8A: the people's own creations, compact for the Prophet. Bounded whatever the world's age:
 * counts, the work in hand, and the latest few. [latestAi] stays empty until Phase 8B's mind speaks.
 */
data class CreationFacts(
    val standing: Int,
    val building: Int,
    val terrainShaped: Int,
    val traditions: Int,
    val aiCount: Int = 0,
    /** e.g. "Wind Terrace of Dawn (Year 341, by Ilsa Varn and Toma Reyes)". */
    val latest: List<String>,
    val underway: List<String>,
    val latestAi: List<String> = emptyList(),
    /** Invented titles, guilds and traditions, e.g. "Tidewright (title, held by Mara Quill)". */
    val culture: List<String>,
) {
    companion object {
        const val LATEST = 3
        const val CULTURE = 4

        fun of(s: WorldSnapshot): CreationFacts? {
            val cs = s.creations
            if (cs.creations.isEmpty() && cs.terrain.isEmpty() && cs.culture.isEmpty()) return null
            val year = { ms: Long -> TimeScale.calendar(ms).first }
            fun line(title: String, done: Long?, designers: String) =
                "$title (" + (done?.let { "Year ${year(it)}" } ?: "rising") + (if (designers.isNotBlank()) ", by ${designers.split(", ").take(2).joinToString(" and ")}" else "") + ")"
            val standing = cs.creations.filter { it.status == CreationStatus.STANDING }
            val terrainDone = cs.terrain.filter { it.status == CreationStatus.STANDING }
            val all = standing.map { Triple(it.completedAtWorldMs ?: 0L, line(it.title, it.completedAtWorldMs, it.designers), it.originSource) } +
                terrainDone.filter { it.creationId == null }.map { Triple(it.completedAtWorldMs ?: 0L, line(it.name, it.completedAtWorldMs, it.designers), it.originSource) }
            val sorted = all.sortedByDescending { it.first }
            val aiItems = (cs.creations.filter { it.originSource == OriginSource.AI_MIND }.map { (it.completedAtWorldMs ?: it.proposedAtWorldMs) to line(it.title, it.completedAtWorldMs, it.designers) } +
                cs.terrain.filter { it.originSource == OriginSource.AI_MIND }.map { (it.completedAtWorldMs ?: it.proposedAtWorldMs) to line(it.name, it.completedAtWorldMs, it.designers) } +
                cs.culture.filter { it.originSource == OriginSource.AI_MIND }.map { it.foundedAtWorldMs to "${it.name} (${it.type.label.lowercase()})" })
                .sortedByDescending { it.first }
            val culture = cs.culture.filter { it.status == CreationStatus.STANDING }.sortedByDescending { it.foundedAtWorldMs }.take(CULTURE).map {
                "${it.name} (${it.type.label.lowercase()}" + (it.holderName?.let { h -> ", held by $h" } ?: "") + ")"
            }
            val underway = cs.creations.filter { it.status == CreationStatus.BUILDING }.map { "${it.title} (rising)" } +
                cs.terrain.filter { it.status == CreationStatus.BUILDING && it.creationId == null }.map { "${it.name} (${it.kind.label.lowercase()}, being shaped)" } +
                cs.culture.filter { it.status == CreationStatus.BUILDING }.map { "${it.name} (${it.type.label.lowercase()}, being founded)" }
            return CreationFacts(
                standing = standing.size,
                building = underway.size,
                terrainShaped = terrainDone.size,
                traditions = cs.culture.count { it.status == CreationStatus.STANDING },
                aiCount = aiItems.size,
                latest = sorted.take(LATEST).map { it.second },
                underway = underway.take(LATEST),
                latestAi = aiItems.take(LATEST).map { it.second },
                culture = culture,
            )
        }
    }
}
