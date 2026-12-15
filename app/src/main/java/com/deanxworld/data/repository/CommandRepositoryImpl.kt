package com.deanxworld.data.repository

import com.deanxworld.data.db.AppDatabase
import com.deanxworld.data.mapper.toDomain
import com.deanxworld.data.mapper.toEntity
import com.deanxworld.domain.model.ProphetCommand
import com.deanxworld.domain.repository.CommandRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class CommandRepositoryImpl(private val db: AppDatabase) : CommandRepository {
    private val dao get() = db.prophetCommandDao()

    override suspend fun active() = dao.active().map { it.toDomain() }
    override suspend fun completedSince(worldMs: Long) = dao.completedSince(worldMs).map { it.toDomain() }
    override suspend fun insert(command: ProphetCommand) = dao.insert(command.toEntity())
    override suspend fun update(command: ProphetCommand) = dao.update(command.toEntity())
    override suspend fun deleteAll() = dao.deleteAll()
    override fun observeRecent(limit: Int): Flow<List<ProphetCommand>> =
        dao.observeRecent(limit).map { list -> list.map { it.toDomain() } }
}
