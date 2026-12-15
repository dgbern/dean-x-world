package com.deanxworld.data.mapper

import com.deanxworld.data.db.entity.AssignmentEntity
import com.deanxworld.data.db.entity.CitizenEntity
import com.deanxworld.data.db.entity.ProjectEntity
import com.deanxworld.data.db.entity.RoleEntity
import com.deanxworld.data.db.entity.SimEventEntity
import com.deanxworld.data.db.entity.TechStateEntity
import com.deanxworld.data.db.entity.WorldStateEntity
import com.deanxworld.domain.model.Assignment
import com.deanxworld.domain.model.Citizen
import com.deanxworld.domain.model.Project
import com.deanxworld.domain.model.Role
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.TechState
import com.deanxworld.domain.model.WorldState

fun WorldStateEntity.toDomain() = WorldState(
    worldTimeMs, lastRealTimeMs, timeScale, rngSeed, rngState, currentEra, populationCap,
    lastCatchUpRealMs, lastCatchUpWorldMs, lastCatchUpDurationMs,
)
fun WorldState.toEntity() = WorldStateEntity(
    1, worldTimeMs, lastRealTimeMs, timeScale, rngSeed, rngState, currentEra, populationCap,
    lastCatchUpRealMs, lastCatchUpWorldMs, lastCatchUpDurationMs,
)

fun RoleEntity.toDomain() = Role(id, name, tier, parentRoleAId, parentRoleBId, createdAtWorldMs)
fun Role.toEntity() = RoleEntity(id, name, tier, parentRoleAId, parentRoleBId, createdAtWorldMs)

fun CitizenEntity.toDomain() = Citizen(id, name, roleId, skillLevel, skillXp, focusBandwidth, bornAtWorldMs, isSeed)
fun Citizen.toEntity() = CitizenEntity(id, name, roleId, skillLevel, skillXp, focusBandwidth, bornAtWorldMs, isSeed)

fun TechStateEntity.toDomain() = TechState(techId, status, unlockedAtWorldMs)
fun TechState.toEntity() = TechStateEntity(techId, status, unlockedAtWorldMs)

fun ProjectEntity.toDomain() = Project(
    id, title, kind, origin, techId, requiredRoleId, status, priority, workRequired, workDone,
    maxAssignees, createdAtWorldMs, completedAtWorldMs,
)
fun Project.toEntity() = ProjectEntity(
    id, title, kind, origin, techId, requiredRoleId, status, priority, workRequired, workDone,
    maxAssignees, createdAtWorldMs, completedAtWorldMs,
)

fun AssignmentEntity.toDomain() = Assignment(citizenId, projectId, assignedAtWorldMs)
fun Assignment.toEntity() = AssignmentEntity(citizenId, projectId, assignedAtWorldMs)

fun SimEventEntity.toDomain() = SimEvent(id, worldTimeMs, type, refId, message)
fun SimEvent.toEntity() = SimEventEntity(0, worldTimeMs, type, refId, message)
