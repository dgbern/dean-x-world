package com.deanxworld.data.repository

import com.deanxworld.data.db.AppDatabase
import com.deanxworld.data.mapper.toDomain
import com.deanxworld.data.mapper.toEntity
import com.deanxworld.domain.model.Artifact
import com.deanxworld.domain.model.DivinePreference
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

    override suspend fun byId(id: Long) = dao.byId(id)?.toDomain()
    override suspend fun pendingArtifacts() = dao.pendingArtifacts().map { it.toDomain() }
    override suspend fun artifacts(commandId: Long) = db.artifactDao().forCommand(commandId).map { it.toDomain() }
    override suspend fun insertArtifact(artifact: Artifact) = db.artifactDao().insert(artifact.toEntity())
    override fun observeArtifacts(commandId: Long): Flow<List<Artifact>> =
        db.artifactDao().observe(commandId).map { list -> list.map { it.toDomain() } }
    override suspend fun activePreferences() = db.divinePreferenceDao().active().map { it.toDomain() }
    override suspend fun insertPreference(preference: DivinePreference) = db.divinePreferenceDao().insert(preference.toEntity())
    override suspend fun setPreferenceActive(id: Long, active: Boolean) = db.divinePreferenceDao().setActive(id, active)
    override fun observePreferences(): Flow<List<DivinePreference>> =
        db.divinePreferenceDao().observeActive().map { list -> list.map { it.toDomain() } }
}
