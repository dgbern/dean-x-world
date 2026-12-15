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

    /** Deletes everything, then saves [snapshot]. */
    suspend fun replaceWorld(snapshot: WorldSnapshot, newEvents: List<SimEvent>)

    fun observeRecentEvents(limit: Int): Flow<List<SimEvent>>

    /** Events after [worldMs], oldest first (subject to the event cap). */
    suspend fun eventsSince(worldMs: Long): List<SimEvent>

    fun observeRecentTrials(limit: Int): Flow<List<PrototypeTrial>>
}
