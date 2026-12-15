package com.deanxworld.domain.repository

import com.deanxworld.domain.model.ProphetCommand
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** The user's decrees to the Prophet, newest last. */
interface CommandRepository {
    suspend fun active(): List<ProphetCommand>
    suspend fun completedSince(worldMs: Long): List<ProphetCommand>
    /** Returns the new id. */
    suspend fun insert(command: ProphetCommand): Long
    suspend fun update(command: ProphetCommand)
    suspend fun deleteAll()
    fun observeRecent(limit: Int): Flow<List<ProphetCommand>>

    /** For tests and tools that don't use decrees. */
    object None : CommandRepository {
        override suspend fun active() = emptyList<ProphetCommand>()
        override suspend fun completedSince(worldMs: Long) = emptyList<ProphetCommand>()
        override suspend fun insert(command: ProphetCommand) = 0L
        override suspend fun update(command: ProphetCommand) = Unit
        override suspend fun deleteAll() = Unit
        override fun observeRecent(limit: Int): Flow<List<ProphetCommand>> = emptyFlow()
    }
}
