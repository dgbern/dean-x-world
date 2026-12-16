package com.deanxworld.domain.repository

import com.deanxworld.domain.model.PrototypeTrial
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.WorldSnapshot
import kotlinx.coroutines.flow.Flow

interface WorldRepository {
    /** Null when no world has been created yet. */
    suspend fun loadSnapshot(): WorldSnapshot?

    /** Writes the whole snapshot and appends [newEvents] and [newTrials] in a single transaction. */
    suspend fun saveSnapshot(
        snapshot: WorldSnapshot, newEvents: List<SimEvent>, newTrials: List<PrototypeTrial> = emptyList(),
        /** Phase 6A: citizens who retired; they leave the citizen table for the Hall of Elders. */
        newElders: List<com.deanxworld.domain.model.Elder> = emptyList(),
    )

    /** Phase 6A: the Hall of Elders, newest first, [limit] at a time. */
    suspend fun elders(limit: Int, offset: Int): List<com.deanxworld.domain.model.Elder> = emptyList()
    /** Phase 6A: the most accomplished elders, for the Prophet's snapshot. */
    suspend fun notableElders(limit: Int): List<com.deanxworld.domain.model.Elder> = emptyList()
    suspend fun elderCount(): Int = 0
    suspend fun elder(id: Long): com.deanxworld.domain.model.Elder? = null

    /** Phase 6B: breakthroughs in one frontier discipline, newest first, [limit] at a time. */
    suspend fun frontierPage(discipline: com.deanxworld.domain.model.FrontierDiscipline, limit: Int, offset: Int): List<com.deanxworld.domain.model.FrontierRecord> = emptyList()
    suspend fun frontierNode(id: String): com.deanxworld.domain.model.FrontierRecord? = null
    /** Phase 6B: caches a full paper forever, so it is never generated twice. */
    suspend fun saveFrontierPaper(id: String, paper: String, source: String) {}
    /** Phase 6B: the Creator's frontier focus (FrontierDiscipline names); empty clears it. */
    suspend fun setFrontierFocus(tags: Set<String>) {}
    /** Phase 7: the cached full article for one newspaper bulletin, if one was ever written. */
    suspend fun bulletinArticle(periodKey: String): com.deanxworld.domain.model.BulletinArticle? = null
    suspend fun saveBulletinArticle(a: com.deanxworld.domain.model.BulletinArticle, realMs: Long) {}
    /** Phase 8A/8B: cache a Story & Design Note for a creation ("C"), terrain project ("T") or culture entity ("U"). */
    suspend fun saveCreationNote(kind: String, id: Long, markdown: String) {}
    /** Phase 8A: the island reports its green canopy share (per mille); the people steer by it. */
    suspend fun setCanopy(permille: Int) {}

    /** Deletes everything, then saves [snapshot]. */
    suspend fun replaceWorld(snapshot: WorldSnapshot, newEvents: List<SimEvent>)

    fun observeRecentEvents(limit: Int): Flow<List<SimEvent>>

    /** Events after [worldMs], oldest first (subject to the event cap). */
    suspend fun eventsSince(worldMs: Long): List<SimEvent>

    fun observeRecentTrials(limit: Int): Flow<List<PrototypeTrial>>
}
