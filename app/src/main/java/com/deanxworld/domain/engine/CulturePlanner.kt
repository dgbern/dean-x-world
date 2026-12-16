package com.deanxworld.domain.engine

import com.deanxworld.domain.model.CivicKey
import com.deanxworld.domain.model.GovernmentForm
import com.deanxworld.domain.model.SimEventType

/**
 * Phase 7 (DESIGN.md §12.E): festivals. The people hold a peaceful festival the moment a genuine
 * milestone happens (a new or reformed government, an election, the first powered flight, a new
 * era, a great breakthrough, a new harbor or airport, an expedition home) or on Founding Day once
 * a year; a greater festival is never cut short by a smaller one. No randomness and no stored
 * history beyond the festival itself; the island draws the crowds and fireworks.
 */
internal class CulturePlanner(private val config: EngineConfig) {

    /** Founding Day, once a year, at the first review of the new year (reviews fall on fixed days). */
    fun review(s: SimState) {
        val day = TimeScale.worldDay(s.worldTimeMs)
        if (Math.floorDiv(day - config.reviewIntervalDays, 365L) < Math.floorDiv(day, 365L)) consider(s, KIND_FOUNDING, 3, "Founding Day")
    }

    companion object {
        /**
         * Called as each event is logged: the festival starts at the milestone itself, and only from
         * state already in the world (the festival in progress), so split advances stay identical.
         */
        fun onEvent(s: SimState, e: com.deanxworld.domain.model.SimEvent) {
            when (e.type) {
                SimEventType.GOVERNMENT_FORMED, SimEventType.GOVERNMENT_REFORMED -> {
                    val form = GovernmentForm.entries.firstOrNull { it.name == e.refId }
                    consider(s, KIND_GOVERNMENT, 8, "Festival of the ${form?.label ?: "New Government"}")
                }
                SimEventType.LEADER_CHOSEN -> if (s.government?.form == GovernmentForm.REPUBLIC) consider(s, KIND_ELECTION, 5, "Election Day Festival")
                SimEventType.TECH_UNLOCKED -> when (e.refId) {
                    "POWERED_FLIGHT" -> consider(s, KIND_FLIGHT, 9, "First Flight Festival")
                    in MAJOR -> consider(s, KIND_BREAKTHROUGH, 6, "Festival of ${com.deanxworld.domain.catalog.TechCatalog.byId[e.refId]?.name ?: "Discovery"}")
                }
                SimEventType.ERA_ADVANCED -> consider(s, KIND_ERA, 7, "Festival of a New Era")
                SimEventType.CIVIC_ESTABLISHED -> when (e.refId) {
                    CivicKey.AIRPORT.name -> consider(s, KIND_OPENING, 6, "Airport Opening Day")
                    CivicKey.SEAPORT.name -> consider(s, KIND_OPENING, 6, "Harbor Festival")
                }
                SimEventType.EXPEDITION_RETURNED -> consider(s, KIND_HOMECOMING, 4, "Homecoming Festival")
                else -> {}
            }
        }

        /** Hold [name] unless a greater festival is still under way. */
        fun consider(s: SimState, kind: String, rank: Int, name: String) {
            if (!s.unlocked("GATHERINGS")) return
            if (s.festivalUntilWorldMs > s.worldTimeMs && (RANK[s.festivalKind] ?: 0) >= rank) return
            s.festivalKind = kind
            s.festivalName = name
            s.festivalUntilWorldMs = s.worldTimeMs + LENGTH_DAYS * TimeScale.DAY_MS
            val fireworks = if (s.unlocked("CHEMISTRY")) ", and fireworks light the night sky" else ", with bonfires and lanterns after dark"
            s.log(SimEventType.FESTIVAL, kind, "The people hold the $name: citizens gather in the plazas$fireworks")
        }

        const val LENGTH_DAYS = 3L
        const val KIND_GOVERNMENT = "GOVERNMENT"
        const val KIND_ELECTION = "ELECTION"
        const val KIND_FLIGHT = "FLIGHT"
        const val KIND_BREAKTHROUGH = "BREAKTHROUGH"
        const val KIND_ERA = "ERA"
        const val KIND_OPENING = "OPENING"
        const val KIND_HOMECOMING = "HOMECOMING"
        const val KIND_FOUNDING = "FOUNDING"
        /** Phase 8A: a citizen-built gathering place opens; a citizen-invented tradition is held. */
        const val KIND_CREATION = "CREATION"
        const val KIND_TRADITION = "TRADITION"
        private val RANK = mapOf(
            KIND_FLIGHT to 9, KIND_GOVERNMENT to 8, KIND_ERA to 7, KIND_BREAKTHROUGH to 6, KIND_OPENING to 6,
            KIND_ELECTION to 5, KIND_HOMECOMING to 4, KIND_CREATION to 4, KIND_FOUNDING to 3, KIND_TRADITION to 2,
        )
        val MAJOR = setOf(
            "WRITING", "ELECTRICITY", "COMPUTING", "ARTIFICIAL_INTELLIGENCE", "ROCKETRY", "FUSION_POWER",
            "SPACE_ELEVATOR", "LONGEVITY_MEDICINE", "RADIO",
        )
    }
}
