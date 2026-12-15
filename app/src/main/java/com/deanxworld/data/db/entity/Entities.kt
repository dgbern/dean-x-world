package com.deanxworld.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectOrigin
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TechStatus

@Entity(tableName = "world_state")
data class WorldStateEntity(
    @PrimaryKey val id: Int = 1,
    val worldTimeMs: Long,
    val lastRealTimeMs: Long,
    val timeScale: Int,
    val rngSeed: Long,
    val rngState: Long,
    val currentEra: Int,
    val populationCap: Int,
    val lastCatchUpRealMs: Long,
    val lastCatchUpWorldMs: Long,
    val lastCatchUpDurationMs: Long,
)

@Entity(tableName = "role")
data class RoleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val tier: Int,
    val parentRoleAId: String?,
    val parentRoleBId: String?,
    val createdAtWorldMs: Long,
)

@Entity(
    tableName = "citizen",
    foreignKeys = [ForeignKey(entity = RoleEntity::class, parentColumns = ["id"], childColumns = ["roleId"])],
    indices = [Index("roleId")],
)
data class CitizenEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val roleId: String,
    val skillLevel: Int,
    val skillXp: Long,
    val focusBandwidth: Int,
    val bornAtWorldMs: Long,
    val isSeed: Boolean,
)

@Entity(tableName = "tech_state")
data class TechStateEntity(
    @PrimaryKey val techId: String,
    val status: TechStatus,
    val unlockedAtWorldMs: Long?,
)

@Entity(tableName = "project", indices = [Index("status")])
data class ProjectEntity(
    @PrimaryKey val id: Long,
    val title: String,
    val kind: ProjectKind,
    val origin: ProjectOrigin,
    val techId: String?,
    val requiredRoleId: String?,
    val status: ProjectStatus,
    val priority: Int,
    val workRequired: Long,
    val workDone: Long,
    val maxAssignees: Int,
    val createdAtWorldMs: Long,
    val completedAtWorldMs: Long?,
)

@Entity(
    tableName = "assignment",
    primaryKeys = ["citizenId", "projectId"],
    foreignKeys = [
        ForeignKey(entity = CitizenEntity::class, parentColumns = ["id"], childColumns = ["citizenId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = ProjectEntity::class, parentColumns = ["id"], childColumns = ["projectId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("projectId")],
)
data class AssignmentEntity(
    val citizenId: Long,
    val projectId: Long,
    val assignedAtWorldMs: Long,
)

@Entity(tableName = "sim_event", indices = [Index("worldTimeMs")])
data class SimEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val worldTimeMs: Long,
    val type: SimEventType,
    val refId: String?,
    val message: String,
)
