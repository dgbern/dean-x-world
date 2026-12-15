package com.deanxworld.domain.repository

import com.deanxworld.domain.model.BuildingRemodel
import com.deanxworld.domain.model.ProphetMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** Phase 5.2: the conversation with the Prophet and the buildings it remodeled. */
interface ChatRepository {
    suspend fun insertMessage(message: ProphetMessage): Long
    /** Newest last. */
    suspend fun recentMessages(limit: Int): List<ProphetMessage>
    /** Newest last. */
    fun observeMessages(limit: Int): Flow<List<ProphetMessage>>
    suspend fun deleteMessages()

    suspend fun remodels(): List<BuildingRemodel>
    fun observeRemodels(): Flow<List<BuildingRemodel>>
    suspend fun insertRemodel(remodel: BuildingRemodel): Long
    suspend fun updateRemodel(remodel: BuildingRemodel)
    suspend fun deleteRemodels()
}

/** In memory, for tests and for code paths that don't keep a conversation. */
class InMemoryChatRepository : ChatRepository {
    val messages = MutableStateFlow<List<ProphetMessage>>(emptyList())
    val remodelRows = MutableStateFlow<List<BuildingRemodel>>(emptyList())

    override suspend fun insertMessage(message: ProphetMessage): Long {
        val id = (messages.value.maxOfOrNull { it.id } ?: 0L) + 1
        messages.value = messages.value + message.copy(id = id)
        return id
    }
    override suspend fun recentMessages(limit: Int) = messages.value.takeLast(limit)
    override fun observeMessages(limit: Int): Flow<List<ProphetMessage>> = messages.map { it.takeLast(limit) }
    override suspend fun deleteMessages() { messages.value = emptyList() }

    override suspend fun remodels() = remodelRows.value
    override fun observeRemodels(): Flow<List<BuildingRemodel>> = remodelRows
    override suspend fun insertRemodel(remodel: BuildingRemodel): Long {
        val id = (remodelRows.value.maxOfOrNull { it.id } ?: 0L) + 1
        remodelRows.value = remodelRows.value + remodel.copy(id = id)
        return id
    }
    override suspend fun updateRemodel(remodel: BuildingRemodel) {
        remodelRows.value = remodelRows.value.map { if (it.id == remodel.id) remodel else it }
    }
    override suspend fun deleteRemodels() { remodelRows.value = emptyList() }
}
