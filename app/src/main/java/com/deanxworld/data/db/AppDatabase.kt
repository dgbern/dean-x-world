package com.deanxworld.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.deanxworld.data.db.dao.AssignmentDao
import com.deanxworld.data.db.dao.CitizenDao
import com.deanxworld.data.db.dao.ProjectDao
import com.deanxworld.data.db.dao.ProphetCommandDao
import com.deanxworld.data.db.dao.ArtifactDao
import com.deanxworld.data.db.dao.DivinePreferenceDao
import com.deanxworld.data.db.dao.PrototypeTrialDao
import com.deanxworld.data.db.dao.RoleNeedDao
import com.deanxworld.data.db.dao.RoleDao
import com.deanxworld.data.db.dao.SimEventDao
import com.deanxworld.data.db.dao.TechDao
import com.deanxworld.data.db.dao.WorldStateDao
import com.deanxworld.data.db.entity.AssignmentEntity
import com.deanxworld.data.db.entity.CitizenEntity
import com.deanxworld.data.db.entity.ProjectEntity
import com.deanxworld.data.db.entity.ProphetCommandEntity
import com.deanxworld.data.db.entity.ArtifactEntity
import com.deanxworld.data.db.entity.DivinePreferenceEntity
import com.deanxworld.data.db.entity.PrototypeTrialEntity
import com.deanxworld.data.db.entity.RoleNeedEntity
import com.deanxworld.data.db.entity.RoleEntity
import com.deanxworld.data.db.entity.SimEventEntity
import com.deanxworld.data.db.entity.TechStateEntity
import com.deanxworld.data.db.entity.WorldStateEntity

@Database(
    entities = [
        WorldStateEntity::class, RoleEntity::class, CitizenEntity::class, TechStateEntity::class,
        ProjectEntity::class, AssignmentEntity::class, SimEventEntity::class,
        RoleNeedEntity::class, PrototypeTrialEntity::class, ProphetCommandEntity::class,
        ArtifactEntity::class, DivinePreferenceEntity::class,
        com.deanxworld.data.db.entity.ProphetMessageEntity::class, com.deanxworld.data.db.entity.BuildingRemodelEntity::class,
        com.deanxworld.data.db.entity.GovernmentEntity::class, com.deanxworld.data.db.entity.CivicWorkEntity::class,
        com.deanxworld.data.db.entity.PolicyEntity::class, com.deanxworld.data.db.entity.LessonEntity::class,
        com.deanxworld.data.db.entity.ElderEntity::class, com.deanxworld.data.db.entity.FrontierNodeEntity::class,
        com.deanxworld.data.db.entity.ExpeditionEntity::class, com.deanxworld.data.db.entity.BulletinArticleEntity::class,
        com.deanxworld.data.db.entity.CustomCreationEntity::class, com.deanxworld.data.db.entity.TerrainModEntity::class,
        com.deanxworld.data.db.entity.CustomCultureEntityEntity::class,
    ],
    version = 10,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun worldStateDao(): WorldStateDao
    abstract fun roleDao(): RoleDao
    abstract fun citizenDao(): CitizenDao
    abstract fun techDao(): TechDao
    abstract fun projectDao(): ProjectDao
    abstract fun assignmentDao(): AssignmentDao
    abstract fun simEventDao(): SimEventDao
    abstract fun roleNeedDao(): RoleNeedDao
    abstract fun prototypeTrialDao(): PrototypeTrialDao
    abstract fun prophetCommandDao(): ProphetCommandDao
    abstract fun artifactDao(): ArtifactDao
    abstract fun divinePreferenceDao(): DivinePreferenceDao
    abstract fun prophetMessageDao(): com.deanxworld.data.db.dao.ProphetMessageDao
    abstract fun buildingRemodelDao(): com.deanxworld.data.db.dao.BuildingRemodelDao
    abstract fun civicDao(): com.deanxworld.data.db.dao.CivicDao
    abstract fun elderDao(): com.deanxworld.data.db.dao.ElderDao
    abstract fun frontierDao(): com.deanxworld.data.db.dao.FrontierDao
    abstract fun expeditionDao(): com.deanxworld.data.db.dao.ExpeditionDao
    abstract fun bulletinDao(): com.deanxworld.data.db.dao.BulletinDao
    abstract fun creationDao(): com.deanxworld.data.db.dao.CreationDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, NAME)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10)
                .build()

        const val NAME = "dean_x_world.db"
    }
}
