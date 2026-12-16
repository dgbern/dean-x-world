package com.deanxworld.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import com.deanxworld.data.db.entity.AssignmentEntity
import com.deanxworld.data.db.entity.CitizenEntity
import com.deanxworld.data.db.entity.ProjectEntity
import com.deanxworld.data.db.entity.ArtifactEntity
import com.deanxworld.data.db.entity.DivinePreferenceEntity
import com.deanxworld.data.db.entity.ProphetCommandEntity
import com.deanxworld.data.db.entity.PrototypeTrialEntity
import com.deanxworld.data.db.entity.RoleNeedEntity
import com.deanxworld.data.db.entity.RoleEntity
import com.deanxworld.data.db.entity.SimEventEntity
import com.deanxworld.data.db.entity.TechStateEntity
import com.deanxworld.data.db.entity.WorldStateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WorldStateDao {
    @Query("SELECT * FROM world_state WHERE id = 1") suspend fun get(): WorldStateEntity?
    @Upsert suspend fun upsert(entity: WorldStateEntity)
    @Query("DELETE FROM world_state") suspend fun deleteAll()
}

@Dao
interface RoleDao {
    @Query("SELECT * FROM role ORDER BY tier, id") suspend fun getAll(): List<RoleEntity>
    @Upsert suspend fun upsertAll(items: List<RoleEntity>)
    @Query("DELETE FROM role") suspend fun deleteAll()
}

@Dao
interface CitizenDao {
    @Query("SELECT * FROM citizen ORDER BY id") suspend fun getAll(): List<CitizenEntity>
    @Upsert suspend fun upsertAll(items: List<CitizenEntity>)
    @Query("DELETE FROM citizen") suspend fun deleteAll()
    @Query("DELETE FROM citizen WHERE id IN (:ids)") suspend fun deleteIds(ids: List<Long>)
}

@Dao
interface TechDao {
    @Query("SELECT * FROM tech_state") suspend fun getAll(): List<TechStateEntity>
    @Upsert suspend fun upsertAll(items: List<TechStateEntity>)
    @Query("DELETE FROM tech_state") suspend fun deleteAll()
}

@Dao
interface ProjectDao {
    @Query("SELECT * FROM project ORDER BY id") suspend fun getAll(): List<ProjectEntity>
    @Upsert suspend fun upsertAll(items: List<ProjectEntity>)
    @Query("DELETE FROM project") suspend fun deleteAll()
}

@Dao
interface AssignmentDao {
    @Query("SELECT * FROM assignment ORDER BY projectId, citizenId") suspend fun getAll(): List<AssignmentEntity>
    @Insert suspend fun insertAll(items: List<AssignmentEntity>)
    @Query("DELETE FROM assignment") suspend fun deleteAll()
}

@Dao
interface SimEventDao {
    @Insert suspend fun insertAll(items: List<SimEventEntity>)
    @Query("SELECT * FROM sim_event ORDER BY id DESC LIMIT :limit") fun observeRecent(limit: Int): Flow<List<SimEventEntity>>
    @Query("SELECT * FROM sim_event WHERE worldTimeMs > :sinceWorldMs ORDER BY id") suspend fun since(sinceWorldMs: Long): List<SimEventEntity>
    @Query("DELETE FROM sim_event") suspend fun deleteAll()
    /** Keeps only the newest [keep] events. */
    @Query("DELETE FROM sim_event WHERE id <= (SELECT id FROM sim_event ORDER BY id DESC LIMIT 1 OFFSET :keep)")
    suspend fun pruneTo(keep: Int)
    @Query("SELECT COUNT(*) FROM sim_event") suspend fun count(): Int
}

@Dao
interface RoleNeedDao {
    @Query("SELECT * FROM role_need ORDER BY requestedAtWorldMs, roleId") suspend fun getAll(): List<RoleNeedEntity>
    @Upsert suspend fun upsertAll(items: List<RoleNeedEntity>)
    @Query("DELETE FROM role_need") suspend fun deleteAll()
}

@Dao
interface PrototypeTrialDao {
    @Insert suspend fun insertAll(items: List<PrototypeTrialEntity>)
    @Query("SELECT * FROM prototype_trial ORDER BY id DESC LIMIT :limit") fun observeRecent(limit: Int): Flow<List<PrototypeTrialEntity>>
    @Query("DELETE FROM prototype_trial") suspend fun deleteAll()
    @Query("DELETE FROM prototype_trial WHERE id <= (SELECT id FROM prototype_trial ORDER BY id DESC LIMIT 1 OFFSET :keep)")
    suspend fun pruneTo(keep: Int)
}

@Dao
interface ProphetCommandDao {
    @Query("SELECT * FROM prophet_command WHERE status = 'ACTIVE' ORDER BY id") suspend fun active(): List<ProphetCommandEntity>
    @Query("SELECT * FROM prophet_command WHERE status = 'COMPLETED' AND completedAtWorldMs > :worldMs ORDER BY id")
    suspend fun completedSince(worldMs: Long): List<ProphetCommandEntity>
    @Insert suspend fun insert(item: ProphetCommandEntity): Long
    @Update suspend fun update(item: ProphetCommandEntity)
    @Query("SELECT * FROM prophet_command ORDER BY id DESC LIMIT :limit") fun observeRecent(limit: Int): Flow<List<ProphetCommandEntity>>
    @Query("DELETE FROM prophet_command") suspend fun deleteAll()
    // v4
    @Query("SELECT * FROM prophet_command WHERE id = :id") suspend fun byId(id: Long): ProphetCommandEntity?
    @Query("SELECT * FROM prophet_command WHERE artifactStatus = 'PENDING' ORDER BY id") suspend fun pendingArtifacts(): List<ProphetCommandEntity>
}

@Dao
interface ArtifactDao {
    @Query("SELECT * FROM artifact WHERE commandId = :commandId ORDER BY version") suspend fun forCommand(commandId: Long): List<ArtifactEntity>
    @Query("SELECT * FROM artifact WHERE commandId = :commandId ORDER BY version") fun observe(commandId: Long): Flow<List<ArtifactEntity>>
    @Insert suspend fun insert(item: ArtifactEntity): Long
    @Query("DELETE FROM artifact") suspend fun deleteAll()
}

@Dao
interface DivinePreferenceDao {
    @Query("SELECT * FROM divine_preference WHERE active = 1 ORDER BY id") suspend fun active(): List<DivinePreferenceEntity>
    @Query("SELECT * FROM divine_preference WHERE active = 1 ORDER BY id DESC") fun observeActive(): Flow<List<DivinePreferenceEntity>>
    @Insert suspend fun insert(item: DivinePreferenceEntity): Long
    @Query("UPDATE divine_preference SET active = :active WHERE id = :id") suspend fun setActive(id: Long, active: Boolean)
    @Query("DELETE FROM divine_preference") suspend fun deleteAll()
}

@Dao
interface ProphetMessageDao {
    @Insert suspend fun insert(item: com.deanxworld.data.db.entity.ProphetMessageEntity): Long
    @Query("SELECT * FROM prophet_message ORDER BY id DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<com.deanxworld.data.db.entity.ProphetMessageEntity>
    @Query("SELECT * FROM prophet_message ORDER BY id DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<com.deanxworld.data.db.entity.ProphetMessageEntity>>
    @Query("DELETE FROM prophet_message") suspend fun deleteAll()
}

@Dao
interface BuildingRemodelDao {
    @Insert suspend fun insert(item: com.deanxworld.data.db.entity.BuildingRemodelEntity): Long
    @Update suspend fun update(item: com.deanxworld.data.db.entity.BuildingRemodelEntity)
    @Query("SELECT * FROM building_remodel ORDER BY id") suspend fun all(): List<com.deanxworld.data.db.entity.BuildingRemodelEntity>
    @Query("SELECT * FROM building_remodel ORDER BY id") fun observeAll(): Flow<List<com.deanxworld.data.db.entity.BuildingRemodelEntity>>
    @Query("DELETE FROM building_remodel") suspend fun deleteAll()
}

/** Phase 6A: government, civic works, policies and Institutional Memory. */
@Dao
interface CivicDao {
    @Query("SELECT * FROM government WHERE id = 1") suspend fun government(): com.deanxworld.data.db.entity.GovernmentEntity?
    @Upsert suspend fun upsertGovernment(item: com.deanxworld.data.db.entity.GovernmentEntity)
    @Query("DELETE FROM government") suspend fun deleteGovernment()
    @Query("SELECT * FROM civic_work ORDER BY proposedAtWorldMs, `key`") suspend fun works(): List<com.deanxworld.data.db.entity.CivicWorkEntity>
    @Upsert suspend fun upsertWorks(items: List<com.deanxworld.data.db.entity.CivicWorkEntity>)
    @Query("SELECT * FROM policy ORDER BY passedAtWorldMs") suspend fun policies(): List<com.deanxworld.data.db.entity.PolicyEntity>
    @Upsert suspend fun upsertPolicies(items: List<com.deanxworld.data.db.entity.PolicyEntity>)
    @Query("SELECT * FROM lesson ORDER BY techId, cause") suspend fun lessons(): List<com.deanxworld.data.db.entity.LessonEntity>
    @Upsert suspend fun upsertLessons(items: List<com.deanxworld.data.db.entity.LessonEntity>)
    @Query("DELETE FROM civic_work") suspend fun deleteWorks()
    @Query("DELETE FROM policy") suspend fun deletePolicies()
    @Query("DELETE FROM lesson") suspend fun deleteLessons()
}

/** Phase 6A: the Hall of Elders, read a page at a time. */
@Dao
interface ElderDao {
    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE) suspend fun insertAll(items: List<com.deanxworld.data.db.entity.ElderEntity>)
    @Query("SELECT * FROM elder ORDER BY retiredAtWorldMs DESC, id DESC LIMIT :limit OFFSET :offset")
    suspend fun page(limit: Int, offset: Int): List<com.deanxworld.data.db.entity.ElderEntity>
    @Query("SELECT * FROM elder ORDER BY level DESC, retiredAtWorldMs DESC LIMIT :limit")
    suspend fun notable(limit: Int): List<com.deanxworld.data.db.entity.ElderEntity>
    @Query("SELECT * FROM elder WHERE id = :id") suspend fun byId(id: Long): com.deanxworld.data.db.entity.ElderEntity?
    @Query("SELECT COUNT(*) FROM elder") suspend fun count(): Int
    @Query("SELECT COUNT(*) FROM elder") fun observeCount(): Flow<Int>
    @Query("DELETE FROM elder") suspend fun deleteAll()
}

/** Phase 7: expeditions (bounded) and cached bulletin articles. */
@Dao
interface ExpeditionDao {
    @Upsert suspend fun upsertAll(items: List<com.deanxworld.data.db.entity.ExpeditionEntity>)
    @Query("SELECT * FROM (SELECT * FROM expedition ORDER BY id DESC LIMIT :limit) ORDER BY id")
    suspend fun recent(limit: Int): List<com.deanxworld.data.db.entity.ExpeditionEntity>
    @Query("DELETE FROM expedition WHERE id NOT IN (SELECT id FROM expedition ORDER BY id DESC LIMIT :keep)")
    suspend fun pruneTo(keep: Int)
    @Query("DELETE FROM expedition") suspend fun deleteAll()
}

@Dao
interface BulletinDao {
    @Query("SELECT * FROM bulletin_article WHERE periodKey = :key") suspend fun get(key: String): com.deanxworld.data.db.entity.BulletinArticleEntity?
    @Upsert suspend fun upsert(item: com.deanxworld.data.db.entity.BulletinArticleEntity)
    @Query("DELETE FROM bulletin_article") suspend fun deleteAll()
}

/** Phase 6B: the frontier. Ticks never read history: only open rows, the latest few, and GROUP BY aggregates. */
@Dao
interface FrontierDao {
    @Upsert suspend fun upsertAll(items: List<com.deanxworld.data.db.entity.FrontierNodeEntity>)
    @Query("SELECT * FROM frontier_tech_node WHERE status != 'UNLOCKED' ORDER BY discoveredAtWorldMs, id")
    suspend fun open(): List<com.deanxworld.data.db.entity.FrontierNodeEntity>
    @Query("SELECT * FROM frontier_tech_node WHERE status = 'UNLOCKED' ORDER BY unlockedAtWorldMs DESC, id LIMIT :limit")
    suspend fun recent(limit: Int): List<com.deanxworld.data.db.entity.FrontierNodeEntity>
    @Query("SELECT pairId, COUNT(*) AS n FROM frontier_tech_node WHERE status = 'UNLOCKED' GROUP BY pairId")
    suspend fun pairCounts(): List<com.deanxworld.data.db.entity.PairCount>
    @Query("SELECT pairId, mechanism, MAX(depth) AS depth FROM frontier_tech_node GROUP BY pairId, mechanism")
    suspend fun depths(): List<com.deanxworld.data.db.entity.LineDepth>
    @Query("SELECT effect, COUNT(*) AS n FROM frontier_tech_node WHERE status = 'UNLOCKED' GROUP BY effect")
    suspend fun effectCounts(): List<com.deanxworld.data.db.entity.EffectCount>
    @Query("SELECT * FROM frontier_tech_node WHERE status = 'UNLOCKED' AND (disciplineA = :d OR disciplineB = :d) ORDER BY unlockedAtWorldMs DESC, id LIMIT :limit OFFSET :offset")
    suspend fun page(d: String, limit: Int, offset: Int): List<com.deanxworld.data.db.entity.FrontierNodeEntity>
    @Query("SELECT * FROM frontier_tech_node WHERE id = :id") suspend fun byId(id: String): com.deanxworld.data.db.entity.FrontierNodeEntity?
    @Query("UPDATE frontier_tech_node SET paper = :paper, paperSource = :source WHERE id = :id")
    suspend fun setPaper(id: String, paper: String, source: String)
    @Query("DELETE FROM frontier_tech_node") suspend fun deleteAll()
}


/** Phase 8A: creations, terrain projects and culture (bounded by the free-will planner's caps). */
@Dao
interface CreationDao {
    @Query("SELECT * FROM custom_creation ORDER BY id") suspend fun creations(): List<com.deanxworld.data.db.entity.CustomCreationEntity>
    @Query("SELECT * FROM terrain_mod ORDER BY id") suspend fun terrain(): List<com.deanxworld.data.db.entity.TerrainModEntity>
    @Query("SELECT * FROM custom_culture_entity ORDER BY id") suspend fun culture(): List<com.deanxworld.data.db.entity.CustomCultureEntityEntity>
    @Upsert suspend fun upsertCreations(items: List<com.deanxworld.data.db.entity.CustomCreationEntity>)
    @Upsert suspend fun upsertTerrain(items: List<com.deanxworld.data.db.entity.TerrainModEntity>)
    @Upsert suspend fun upsertCulture(items: List<com.deanxworld.data.db.entity.CustomCultureEntityEntity>)
    @Query("UPDATE custom_creation SET cachedNoteMarkdown = :md WHERE id = :id") suspend fun setCreationNote(id: Long, md: String)
    @Query("UPDATE terrain_mod SET cachedNoteMarkdown = :md WHERE id = :id") suspend fun setTerrainNote(id: Long, md: String)
    @Query("UPDATE custom_culture_entity SET cachedNoteMarkdown = :md WHERE id = :id") suspend fun setCultureNote(id: Long, md: String)
    @Query("UPDATE world_state SET canopyPermille = :permille WHERE id = 1") suspend fun setCanopy(permille: Int)
    @Query("DELETE FROM custom_creation") suspend fun deleteCreations()
    @Query("DELETE FROM terrain_mod") suspend fun deleteTerrain()
    @Query("DELETE FROM custom_culture_entity") suspend fun deleteCulture()
}
