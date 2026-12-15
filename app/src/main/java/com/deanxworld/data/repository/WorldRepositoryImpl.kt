package com.deanxworld.data.repository

import androidx.room.withTransaction
import com.deanxworld.data.db.AppDatabase
import com.deanxworld.data.mapper.toDomain
import com.deanxworld.data.mapper.toEntity
import com.deanxworld.domain.model.PrototypeTrial
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.WorldSnapshot
import com.deanxworld.domain.repository.WorldRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Room-backed repository. Keeps the last snapshot in memory so live ticks don't re-read
 * every row; Room stays the source of truth across process death.
 */
class WorldRepositoryImpl(private val db: AppDatabase) : WorldRepository {

    @Volatile private var cache: WorldSnapshot? = null

    override suspend fun loadSnapshot(): WorldSnapshot? {
        cache?.let { return it }
        val loaded = db.withTransaction {
            val world = db.worldStateDao().get() ?: return@withTransaction null
            WorldSnapshot(
                world = world.toDomain(),
                roles = db.roleDao().getAll().map { it.toDomain() },
                citizens = db.citizenDao().getAll().map { it.toDomain() },
                techStates = db.techDao().getAll().map { it.toDomain() },
                projects = db.projectDao().getAll().map { it.toDomain() },
                assignments = db.assignmentDao().getAll().map { it.toDomain() },
                needs = db.roleNeedDao().getAll().map { it.toDomain() },
            )
        }
        cache = loaded
        return loaded
    }

    override suspend fun saveSnapshot(snapshot: WorldSnapshot, newEvents: List<SimEvent>, newTrials: List<PrototypeTrial>) {
        db.withTransaction { write(snapshot, newEvents, newTrials) }
        cache = snapshot
    }

    override suspend fun replaceWorld(snapshot: WorldSnapshot, newEvents: List<SimEvent>) {
        db.withTransaction {
            db.assignmentDao().deleteAll()
            db.prototypeTrialDao().deleteAll()
            db.roleNeedDao().deleteAll()
            db.prophetCommandDao().deleteAll()
            db.artifactDao().deleteAll()
            db.prophetMessageDao().deleteAll()
            db.buildingRemodelDao().deleteAll()
            db.projectDao().deleteAll()
            db.citizenDao().deleteAll()
            db.techDao().deleteAll()
            db.roleDao().deleteAll()
            db.simEventDao().deleteAll()
            db.worldStateDao().deleteAll()
            write(snapshot, newEvents, emptyList())
        }
        cache = snapshot
    }

    private suspend fun write(snapshot: WorldSnapshot, newEvents: List<SimEvent>, newTrials: List<PrototypeTrial>) {
        db.worldStateDao().upsert(snapshot.world.toEntity())
        db.roleDao().upsertAll(snapshot.roles.map { it.toEntity() })
        db.citizenDao().upsertAll(snapshot.citizens.map { it.toEntity() })
        db.techDao().upsertAll(snapshot.techStates.map { it.toEntity() })
        db.projectDao().upsertAll(snapshot.projects.map { it.toEntity() })
        db.assignmentDao().deleteAll()
        db.assignmentDao().insertAll(snapshot.assignments.map { it.toEntity() })
        db.roleNeedDao().upsertAll(snapshot.needs.map { it.toEntity() })
        if (newEvents.isNotEmpty()) db.simEventDao().insertAll(newEvents.map { it.toEntity() })
        if (newTrials.isNotEmpty()) db.prototypeTrialDao().insertAll(newTrials.map { it.toEntity() })
        // Phase 3: cap the logs so they never grow without bound.
        if (newEvents.isNotEmpty()) db.simEventDao().pruneTo(EVENT_CAP)
        if (newTrials.isNotEmpty()) db.prototypeTrialDao().pruneTo(TRIAL_CAP)
    }

    override fun observeRecentEvents(limit: Int): Flow<List<SimEvent>> =
        db.simEventDao().observeRecent(limit).map { list -> list.map { it.toDomain() } }

    override suspend fun eventsSince(worldMs: Long): List<SimEvent> =
        db.simEventDao().since(worldMs).map { it.toDomain() }

    override fun observeRecentTrials(limit: Int): Flow<List<PrototypeTrial>> =
        db.prototypeTrialDao().observeRecent(limit).map { list -> list.map { it.toDomain() } }

    companion object {
        const val EVENT_CAP = 5_000
        const val TRIAL_CAP = 1_000
    }
}
