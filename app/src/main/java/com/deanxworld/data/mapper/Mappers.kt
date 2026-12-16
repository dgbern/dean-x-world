package com.deanxworld.data.mapper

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
import com.deanxworld.domain.model.Assignment
import com.deanxworld.domain.model.Citizen
import com.deanxworld.domain.model.Project
import com.deanxworld.domain.model.ProphetCommand
import com.deanxworld.domain.model.Artifact
import com.deanxworld.domain.model.DivinePreference
import com.deanxworld.domain.model.PrototypeTrial
import com.deanxworld.domain.model.RoleNeed
import com.deanxworld.domain.model.Role
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.TechState
import com.deanxworld.domain.model.WorldState

fun WorldStateEntity.toDomain() = WorldState(
    worldTimeMs, lastRealTimeMs, timeScale, rngSeed, rngState, currentEra, populationCap,
    lastCatchUpRealMs, lastCatchUpWorldMs, lastCatchUpDurationMs, lastDigestWorldMs, citizenIdHigh,
    frontierFocusTags.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
    festivalName, festivalKind, festivalUntilWorldMs,
    unlockedMotifs.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
    floraPalettes.split(',').mapNotNull { it.trim().toIntOrNull() }.toSet(),
    mineralBoostUntilWorldMs, lastExpeditionWorldMs,
)
fun WorldState.toEntity() = WorldStateEntity(
    1, worldTimeMs, lastRealTimeMs, timeScale, rngSeed, rngState, currentEra, populationCap,
    lastCatchUpRealMs, lastCatchUpWorldMs, lastCatchUpDurationMs, lastDigestWorldMs, citizenIdHigh,
    frontierFocusTags.sorted().joinToString(","),
    festivalName, festivalKind, festivalUntilWorldMs,
    unlockedMotifs.sorted().joinToString(","), floraPalettes.sorted().joinToString(","),
    mineralBoostUntilWorldMs, lastExpeditionWorldMs,
)

fun com.deanxworld.data.db.entity.ExpeditionEntity.toDomain() = com.deanxworld.domain.model.Expedition(
    id, com.deanxworld.domain.model.ExpeditionKind.valueOf(kind), name, leader, departedAtWorldMs, returnsAtWorldMs,
    com.deanxworld.domain.model.ExpeditionStatus.valueOf(status), destination, finding,
    payoff?.let { p -> com.deanxworld.domain.model.ExpeditionPayoff.entries.firstOrNull { it.name == p } }, payoffKey,
)
fun com.deanxworld.domain.model.Expedition.toEntity() = com.deanxworld.data.db.entity.ExpeditionEntity(
    id, kind.name, name, leader, departedAtWorldMs, returnsAtWorldMs, status.name, destination, finding, payoff?.name, payoffKey,
)

fun RoleEntity.toDomain() = Role(id, name, tier, parentRoleAId, parentRoleBId, createdAtWorldMs)
fun Role.toEntity() = RoleEntity(id, name, tier, parentRoleAId, parentRoleBId, createdAtWorldMs)

fun CitizenEntity.toDomain() = Citizen(
    id, name, roleId, skillLevel, skillXp, focusBandwidth, bornAtWorldMs, isSeed,
    methodStyle, scaleStyle, parentCitizenAId, parentCitizenBId,
    surname, birthWorldMs, mentorId, mentorName, catchUpLevel,
)
fun Citizen.toEntity() = CitizenEntity(
    id, name, roleId, skillLevel, skillXp, focusBandwidth, bornAtWorldMs, isSeed,
    methodStyle, scaleStyle, parentCitizenAId, parentCitizenBId,
    surname, birthWorldMs, mentorId, mentorName, catchUpLevel,
)

// ---- Phase 6A ----
fun com.deanxworld.data.db.entity.GovernmentEntity.toDomain() = com.deanxworld.domain.model.Government(
    com.deanxworld.domain.model.GovernmentForm.valueOf(form), leaderId, leaderName, formedAtWorldMs, formSinceWorldMs,
    leaderSinceWorldMs, nextElectionWorldMs, lastPolicyWorldMs,
)
fun com.deanxworld.domain.model.Government.toEntity() = com.deanxworld.data.db.entity.GovernmentEntity(
    1, form.name, leaderId, leaderName, formedAtWorldMs, formSinceWorldMs, leaderSinceWorldMs, nextElectionWorldMs, lastPolicyWorldMs,
)
fun com.deanxworld.data.db.entity.CivicWorkEntity.toDomain() = com.deanxworld.domain.model.CivicWork(
    com.deanxworld.domain.model.CivicKey.valueOf(key), name, com.deanxworld.domain.model.CivicStatus.valueOf(status),
    projectId, proposedAtWorldMs, establishedAtWorldMs,
)
fun com.deanxworld.domain.model.CivicWork.toEntity() = com.deanxworld.data.db.entity.CivicWorkEntity(
    key.name, name, status.name, projectId, proposedAtWorldMs, establishedAtWorldMs,
)
fun com.deanxworld.data.db.entity.PolicyEntity.toDomain() = com.deanxworld.domain.model.Policy(
    key, name, summary, com.deanxworld.domain.model.GovernmentForm.valueOf(form), passedAtWorldMs,
)
fun com.deanxworld.domain.model.Policy.toEntity() = com.deanxworld.data.db.entity.PolicyEntity(key, name, summary, form.name, passedAtWorldMs)
fun com.deanxworld.data.db.entity.LessonEntity.toDomain() = com.deanxworld.domain.model.Lesson(
    techId, com.deanxworld.domain.model.RootCause.valueOf(cause), failures, firstWorldMs, lastWorldMs,
)
fun com.deanxworld.domain.model.Lesson.toEntity() = com.deanxworld.data.db.entity.LessonEntity(techId, cause.name, failures, firstWorldMs, lastWorldMs)
fun com.deanxworld.data.db.entity.ElderEntity.toDomain() = com.deanxworld.domain.model.Elder(
    id, name, surname, roleId, level, birthWorldMs, retiredAtWorldMs, mentorId, mentorName, apprenticeId, apprenticeName, ledAs,
)
fun com.deanxworld.domain.model.Elder.toEntity() = com.deanxworld.data.db.entity.ElderEntity(
    id, name, surname, roleId, level, birthWorldMs, retiredAtWorldMs, mentorId, mentorName, apprenticeId, apprenticeName, ledAs,
)

fun TechStateEntity.toDomain() = TechState(techId, status, unlockedAtWorldMs)
fun TechState.toEntity() = TechStateEntity(techId, status, unlockedAtWorldMs)

fun ProjectEntity.toDomain() = Project(
    id, title, kind, origin, techId, requiredRoleId, status, priority, workRequired, workDone,
    maxAssignees, createdAtWorldMs, completedAtWorldMs, attempt, retryBonusBp, lastRootCause, styleFlavor,
)
fun Project.toEntity() = ProjectEntity(
    id, title, kind, origin, techId, requiredRoleId, status, priority, workRequired, workDone,
    maxAssignees, createdAtWorldMs, completedAtWorldMs, attempt, retryBonusBp, lastRootCause, styleFlavor,
)

fun AssignmentEntity.toDomain() = Assignment(citizenId, projectId, assignedAtWorldMs)
fun Assignment.toEntity() = AssignmentEntity(citizenId, projectId, assignedAtWorldMs)

fun SimEventEntity.toDomain() = SimEvent(id, worldTimeMs, type, refId, message)
fun SimEvent.toEntity() = SimEventEntity(0, worldTimeMs, type, refId, message)

fun RoleNeedEntity.toDomain() = RoleNeed(roleId, reason, sourceProjectId, requestedAtWorldMs, status)
fun RoleNeed.toEntity() = RoleNeedEntity(roleId, reason, sourceProjectId, requestedAtWorldMs, status)

fun PrototypeTrialEntity.toDomain() =
    PrototypeTrial(id, projectId, techId, attempt, worldTimeMs, chanceBp, roll, succeeded, rootCause, missingRoleId)
fun PrototypeTrial.toEntity() =
    PrototypeTrialEntity(0, projectId, techId, attempt, worldTimeMs, chanceBp, roll, succeeded, rootCause, missingRoleId)

fun ProphetCommandEntity.toDomain() = ProphetCommand(
    id, text, intent, subject, targetTechId, projectId, status, prophetReply, artifact, createdAtWorldMs, completedAtWorldMs,
    parentCommandId, artifactStatus,
)
fun ProphetCommand.toEntity() = ProphetCommandEntity(
    id, text, intent, subject, targetTechId, projectId, status, prophetReply, artifact, createdAtWorldMs, completedAtWorldMs,
    parentCommandId, artifactStatus,
)
fun ArtifactEntity.toDomain() = Artifact(id, commandId, version, title, format, content, source, critique, createdAtWorldMs, intro)
fun Artifact.toEntity() = ArtifactEntity(id, commandId, version, title, format, content, source, critique, createdAtWorldMs, intro)
fun DivinePreferenceEntity.toDomain() = DivinePreference(id, rule, sourceCommandId, createdAtWorldMs, active)
fun DivinePreference.toEntity() = DivinePreferenceEntity(id, rule, sourceCommandId, createdAtWorldMs, active)

// ---- Phase 6B ----
fun com.deanxworld.data.db.entity.FrontierNodeEntity.toDomain() = com.deanxworld.domain.model.FrontierRecord(
    id, com.deanxworld.domain.model.FrontierStatus.valueOf(status), discoveredAtWorldMs, unlockedAtWorldMs, abstract, paper, paperSource,
)

/** Null if the id no longer names a curated node (never written then). */
fun com.deanxworld.domain.model.FrontierRecord.toEntity(): com.deanxworld.data.db.entity.FrontierNodeEntity? {
    val n = com.deanxworld.domain.catalog.FrontierCatalog.node(id) ?: return null
    return com.deanxworld.data.db.entity.FrontierNodeEntity(
        id, n.pairId, n.disciplineA.name, n.disciplineB.name, n.mechanismKey, n.depth, n.name, n.effect.name, status.name,
        discoveredAtWorldMs, unlockedAtWorldMs, abstract, paper, paperSource,
    )
}

