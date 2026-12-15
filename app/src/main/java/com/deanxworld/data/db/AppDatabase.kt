package com.deanxworld.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.deanxworld.data.db.dao.AssignmentDao
import com.deanxworld.data.db.dao.CitizenDao
import com.deanxworld.data.db.dao.ProjectDao
import com.deanxworld.data.db.dao.RoleDao
import com.deanxworld.data.db.dao.SimEventDao
import com.deanxworld.data.db.dao.TechDao
import com.deanxworld.data.db.dao.WorldStateDao
import com.deanxworld.data.db.entity.AssignmentEntity
import com.deanxworld.data.db.entity.CitizenEntity
import com.deanxworld.data.db.entity.ProjectEntity
import com.deanxworld.data.db.entity.RoleEntity
import com.deanxworld.data.db.entity.SimEventEntity
import com.deanxworld.data.db.entity.TechStateEntity
import com.deanxworld.data.db.entity.WorldStateEntity

@Database(
    entities = [
        WorldStateEntity::class, RoleEntity::class, CitizenEntity::class, TechStateEntity::class,
        ProjectEntity::class, AssignmentEntity::class, SimEventEntity::class,
    ],
    version = 1,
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

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "dean_x_world.db").build()
    }
}
