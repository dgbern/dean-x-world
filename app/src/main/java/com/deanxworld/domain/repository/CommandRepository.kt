package com.deanxworld.domain.repository

import com.deanxworld.domain.model.Artifact
import com.deanxworld.domain.model.DivinePreference
import com.deanxworld.domain.model.ProphetCommand
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** The user's decrees to the Prophet, their finished works, and the Creator's learned taste. */
interface CommandRepository {
    suspend fun active(): List<ProphetCommand>
    suspend fun completedSince(worldMs: Long): List<ProphetCommand>
    /** Returns the new id. */
    suspend fun insert(command: ProphetCommand): Long
    suspend fun update(command: ProphetCommand)
    suspend fun deleteAll()
    fun observeRecent(limit: Int): Flow<List<ProphetCommand>>

    // Phase 4
    suspend fun byId(id: Long): ProphetCommand?
    /** Completed decrees whose finished work has not been written yet. */
    suspend fun pendingArtifacts(): List<ProphetCommand>
    suspend fun artifacts(commandId: Long): List<Artifact>
    suspend fun insertArtifact(artifact: Artifact): Long
    fun observeArtifacts(commandId: Long): Flow<List<Artifact>>
    suspend fun activePreferences(): List<DivinePreference>
    suspend fun insertPreference(preference: DivinePreference): Long
    suspend fun setPreferenceActive(id: Long, active: Boolean)
    fun observePreferences(): Flow<List<DivinePreference>>

    /** For tests and tools that don't use decrees. */
    object None : CommandRepository {
        override suspend fun active() = emptyList<ProphetCommand>()
        override suspend fun completedSince(worldMs: Long) = emptyList<ProphetCommand>()
        override suspend fun insert(command: ProphetCommand) = 0L
        override suspend fun update(command: ProphetCommand) = Unit
        override suspend fun deleteAll() = Unit
        override fun observeRecent(limit: Int): Flow<List<ProphetCommand>> = emptyFlow()
        override suspend fun byId(id: Long): ProphetCommand? = null
        override suspend fun pendingArtifacts() = emptyList<ProphetCommand>()
        override suspend fun artifacts(commandId: Long) = emptyList<Artifact>()
        override suspend fun insertArtifact(artifact: Artifact) = 0L
        override fun observeArtifacts(commandId: Long): Flow<List<Artifact>> = emptyFlow()
        override suspend fun activePreferences() = emptyList<DivinePreference>()
        override suspend fun insertPreference(preference: DivinePreference) = 0L
        override suspend fun setPreferenceActive(id: Long, active: Boolean) = Unit
        override fun observePreferences(): Flow<List<DivinePreference>> = emptyFlow()
    }
}
