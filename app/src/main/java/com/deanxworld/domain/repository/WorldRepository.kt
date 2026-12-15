package com.deanxworld.domain.repository

import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.WorldSnapshot
import kotlinx.coroutines.flow.Flow

interface WorldRepository {
    /** Null when no world has been created yet. */
    suspend fun loadSnapshot(): WorldSnapshot?

    /** Writes the whole snapshot and appends [newEvents] in a single transaction. */
    suspend fun saveSnapshot(snapshot: WorldSnapshot, newEvents: List<SimEvent>)

    /** Deletes everything, then saves [snapshot]. */
    suspend fun replaceWorld(snapshot: WorldSnapshot, newEvents: List<SimEvent>)

    fun observeRecentEvents(limit: Int): Flow<List<SimEvent>>
}
