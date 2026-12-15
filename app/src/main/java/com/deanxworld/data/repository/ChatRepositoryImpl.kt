package com.deanxworld.data.repository

import com.deanxworld.data.db.AppDatabase
import com.deanxworld.data.db.entity.BuildingRemodelEntity
import com.deanxworld.data.db.entity.ProphetMessageEntity
import com.deanxworld.domain.model.BuildingRemodel
import com.deanxworld.domain.model.ProphetMessage
import com.deanxworld.domain.repository.ChatRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ChatRepositoryImpl(private val db: AppDatabase) : ChatRepository {
    private val messages get() = db.prophetMessageDao()
    private val remodelDao get() = db.buildingRemodelDao()

    override suspend fun insertMessage(message: ProphetMessage) = messages.insert(message.toEntity())
    override suspend fun recentMessages(limit: Int) = messages.recent(limit).map { it.toDomain() }.reversed()
    override fun observeMessages(limit: Int): Flow<List<ProphetMessage>> =
        messages.observeRecent(limit).map { l -> l.map { it.toDomain() }.reversed() }
    override suspend fun deleteMessages() = messages.deleteAll()

    override suspend fun remodels() = remodelDao.all().map { it.toDomain() }
    override fun observeRemodels(): Flow<List<BuildingRemodel>> = remodelDao.observeAll().map { l -> l.map { it.toDomain() } }
    override suspend fun insertRemodel(remodel: BuildingRemodel) = remodelDao.insert(remodel.toEntity())
    override suspend fun updateRemodel(remodel: BuildingRemodel) = remodelDao.update(remodel.toEntity())
    override suspend fun deleteRemodels() = remodelDao.deleteAll()

    private fun ProphetMessage.toEntity() = ProphetMessageEntity(id, role, text, source, actionType, commandId, createdAtWorldMs, createdAtRealMs, title, body)
    private fun ProphetMessageEntity.toDomain() = ProphetMessage(id, role, text, source, actionType, commandId, createdAtWorldMs, createdAtRealMs, title, body)
    private fun BuildingRemodel.toEntity() =
        BuildingRemodelEntity(id, targetKey, targetName, motif, tier, projectId, commandId, status, createdAtWorldMs, completedAtWorldMs)
    private fun BuildingRemodelEntity.toDomain() =
        BuildingRemodel(id, targetKey, targetName, motif, tier, projectId, commandId, status, createdAtWorldMs, completedAtWorldMs)
}
