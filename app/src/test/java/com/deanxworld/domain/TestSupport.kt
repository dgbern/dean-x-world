package com.deanxworld.domain

import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.repository.WorldRepository
import com.deanxworld.domain.usecase.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeClock(var now: Long) : Clock {
    override fun nowMs() = now
}

class InMemoryWorldRepository : WorldRepository {
    var snapshot: WorldSnapshot? = null
    val events = MutableStateFlow<List<SimEvent>>(emptyList())
    var saves = 0

    override suspend fun loadSnapshot() = snapshot
    override suspend fun saveSnapshot(snapshot: WorldSnapshot, newEvents: List<SimEvent>) {
        this.snapshot = snapshot
        events.value = events.value + newEvents
        saves++
    }
    override suspend fun replaceWorld(snapshot: WorldSnapshot, newEvents: List<SimEvent>) {
        events.value = emptyList()
        saveSnapshot(snapshot, newEvents)
    }
    override fun observeRecentEvents(limit: Int): Flow<List<SimEvent>> = events.map { it.takeLast(limit).reversed() }
}
