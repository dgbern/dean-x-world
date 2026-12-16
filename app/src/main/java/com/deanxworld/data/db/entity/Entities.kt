package com.deanxworld.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.deanxworld.domain.model.ArtifactFormat
import com.deanxworld.domain.model.ArtifactStatus
import com.deanxworld.domain.model.CommandIntent
import com.deanxworld.domain.model.CommandStatus
import com.deanxworld.domain.model.MethodStyle
import com.deanxworld.domain.model.NeedReason
import com.deanxworld.domain.model.NeedStatus
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectOrigin
import com.deanxworld.domain.model.ProjectStatus
import com.deanxworld.domain.model.RootCause
import com.deanxworld.domain.model.ScaleStyle
import com.deanxworld.domain.model.SimEventType
import com.deanxworld.domain.model.TechStatus
import com.deanxworld.domain.model.ChatRole
import com.deanxworld.domain.model.Motif
import com.deanxworld.domain.model.RemodelStatus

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
    // v3
    val lastDigestWorldMs: Long,
    // v7
    val citizenIdHigh: Long = 0,
    // v8: comma-separated FrontierDiscipline names the Creator asked the people to favour
    val frontierFocusTags: String = "",
    // v9: festivals, expedition finds
    val festivalName: String = "",
    val festivalKind: String = "",
    val festivalUntilWorldMs: Long = 0,
    val unlockedMotifs: String = "",
    val floraPalettes: String = "",
    val mineralBoostUntilWorldMs: Long = 0,
    val lastExpeditionWorldMs: Long = 0,
    // v10: free will
    val mapVisualRevision: Int = 0,
    val systemMods: String = "",
    val canopyPermille: Int = -1,
    val lastFreeWillWorldMs: Long = 0,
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
    // v2
    val methodStyle: MethodStyle,
    val scaleStyle: ScaleStyle,
    val parentCitizenAId: Long?,
    val parentCitizenBId: Long?,
    // v7
    val surname: String = "",
    val birthWorldMs: Long = Long.MIN_VALUE,
    val mentorId: Long? = null,
    val mentorName: String? = null,
    val catchUpLevel: Int = 0,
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
    // v2
    val attempt: Int,
    val retryBonusBp: Int,
    val lastRootCause: RootCause?,
    val styleFlavor: String?,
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

@Entity(tableName = "role_need")
data class RoleNeedEntity(
    @PrimaryKey val roleId: String,
    val reason: NeedReason,
    val sourceProjectId: Long?,
    val requestedAtWorldMs: Long,
    val status: NeedStatus,
)

@Entity(tableName = "prototype_trial", indices = [Index("projectId")])
data class PrototypeTrialEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val techId: String,
    val attempt: Int,
    val worldTimeMs: Long,
    val chanceBp: Int,
    val roll: Int,
    val succeeded: Boolean,
    val rootCause: RootCause?,
    val missingRoleId: String?,
)

@Entity(tableName = "prophet_command", indices = [Index("status")])
data class ProphetCommandEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val intent: CommandIntent,
    val subject: String,
    val targetTechId: String?,
    val projectId: Long?,
    val status: CommandStatus,
    val prophetReply: String,
    val artifact: String?,
    val createdAtWorldMs: Long,
    val completedAtWorldMs: Long?,
    // v4
    val parentCommandId: Long?,
    val artifactStatus: ArtifactStatus,
)

@Entity(tableName = "artifact", indices = [Index("commandId")])
data class ArtifactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val commandId: Long,
    val version: Int,
    val title: String,
    val format: ArtifactFormat,
    val content: String,
    val source: String,
    val critique: String?,
    val createdAtWorldMs: Long,
    // v6
    val intro: String? = null,
)

@Entity(tableName = "divine_preference")
data class DivinePreferenceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rule: String,
    val sourceCommandId: Long?,
    val createdAtWorldMs: Long,
    val active: Boolean,
)

@Entity(tableName = "prophet_message")
data class ProphetMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: ChatRole,
    val text: String,
    val source: String?,
    val actionType: String?,
    val commandId: Long?,
    val createdAtWorldMs: Long,
    val createdAtRealMs: Long,
    // v6
    val title: String? = null,
    val body: String? = null,
)

@Entity(tableName = "building_remodel", indices = [Index("targetKey")])
data class BuildingRemodelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val targetKey: String,
    val targetName: String,
    val motif: Motif,
    val tier: Int,
    val projectId: Long,
    val commandId: Long?,
    val status: RemodelStatus,
    val createdAtWorldMs: Long,
    val completedAtWorldMs: Long?,
)

// ---- v7: Phase 6A civic life ----

@Entity(tableName = "government")
data class GovernmentEntity(
    @PrimaryKey val id: Int = 1,
    val form: String,
    val leaderId: Long?,
    val leaderName: String,
    val formedAtWorldMs: Long,
    val formSinceWorldMs: Long,
    val leaderSinceWorldMs: Long,
    val nextElectionWorldMs: Long?,
    val lastPolicyWorldMs: Long,
)

@Entity(tableName = "civic_work")
data class CivicWorkEntity(
    @PrimaryKey val key: String,
    val name: String,
    val status: String,
    val projectId: Long?,
    val proposedAtWorldMs: Long,
    val establishedAtWorldMs: Long?,
)

@Entity(tableName = "policy")
data class PolicyEntity(
    @PrimaryKey val key: String,
    val name: String,
    val summary: String,
    val form: String,
    val passedAtWorldMs: Long,
)

@Entity(tableName = "lesson", primaryKeys = ["techId", "cause"])
data class LessonEntity(
    val techId: String,
    val cause: String,
    val failures: Int,
    val firstWorldMs: Long,
    val lastWorldMs: Long,
)

@Entity(tableName = "elder", indices = [Index("retiredAtWorldMs")])
data class ElderEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val surname: String,
    val roleId: String,
    val level: Int,
    val birthWorldMs: Long,
    val retiredAtWorldMs: Long,
    val mentorId: Long?,
    val mentorName: String?,
    val apprenticeId: Long?,
    val apprenticeName: String?,
    val ledAs: String?,
)

/** Phase 6B: one discovered frontier node. Its definition comes from its id; this row is its progress. */
@Entity(
    tableName = "frontier_tech_node",
    indices = [Index(value = ["pairId", "mechanism", "depth"], unique = true), Index("status"), Index("unlockedAtWorldMs")],
)
data class FrontierNodeEntity(
    @PrimaryKey val id: String,
    val pairId: String,
    val disciplineA: String,
    val disciplineB: String,
    val mechanism: String,
    val depth: Int,
    val name: String,
    val effect: String,
    val status: String,
    val discoveredAtWorldMs: Long,
    val unlockedAtWorldMs: Long?,
    val abstract: String?,
    val paper: String?,
    val paperSource: String?,
)

/** Phase 7 (v9): a peaceful expedition beyond the map's edge. */
@Entity(tableName = "expedition")
data class ExpeditionEntity(
    @PrimaryKey val id: Long,
    val kind: String,
    val name: String,
    val leader: String,
    val departedAtWorldMs: Long,
    val returnsAtWorldMs: Long,
    val status: String,
    val destination: String,
    val finding: String?,
    val payoff: String?,
    val payoffKey: String?,
)

/** Phase 7 (v9): the full newspaper article for one bulletin, cached forever once written. */
@Entity(tableName = "bulletin_article")
data class BulletinArticleEntity(
    @PrimaryKey val periodKey: String,
    val title: String,
    val content: String,
    val source: String,
    val createdAtRealMs: Long,
)

data class PairCount(val pairId: String, val n: Int)
data class LineDepth(val pairId: String, val mechanism: String, val depth: Int)
data class EffectCount(val effect: String, val n: Int)


/** Phase 8A (v10): a citizen-conceived creation (blueprint and rules as sanitized JSON). */
@Entity(tableName = "custom_creation", indices = [Index("status")])
data class CustomCreationEntity(
    @PrimaryKey val id: Long,
    val kind: String,
    val title: String,
    val summary: String,
    val blueprintJson: String,
    val rulesJson: String,
    val status: String,
    val projectId: Long?,
    val designers: String,
    val lineage: String?,
    val inspiration: String?,
    val linkedDiscoveryId: String?,
    val proposedAtWorldMs: Long,
    val completedAtWorldMs: Long?,
    val attempt: Int,
    val version: Int,
    val siteKey: String?,
    // Phase 8B fields, nullable so 8B needs no migration (null origin = LOCAL).
    val originSource: String?,
    val inspirationSummary: String?,
    val cachedNoteMarkdown: String?,
)

/** Phase 8A (v10): an additive terrain project (the generated island itself never changes). */
@Entity(tableName = "terrain_mod", indices = [Index("status")])
data class TerrainModEntity(
    @PrimaryKey val id: Long,
    val kind: String,
    val name: String,
    val status: String,
    val projectId: Long?,
    val tiles: Int,
    val rulesJson: String,
    val siteKey: String?,
    val creationId: Long?,
    val designers: String,
    val proposedAtWorldMs: Long,
    val completedAtWorldMs: Long?,
    val attempt: Int,
    val originSource: String?,
    val inspirationSummary: String?,
    val cachedNoteMarkdown: String?,
)

/** Phase 8A (v10): a profession, guild, tradition or civic charter the people invented. */
@Entity(tableName = "custom_culture_entity", indices = [Index("status")])
data class CustomCultureEntityEntity(
    @PrimaryKey val id: Long,
    val type: String,
    val name: String,
    val description: String,
    val rulesJson: String,
    val status: String,
    val projectId: Long?,
    val founder: String,
    val roleId: String?,
    val holderId: Long?,
    val holderName: String?,
    val foundedAtWorldMs: Long,
    val lastHeldWorldMs: Long,
    val creationId: Long?,
    val originSource: String?,
    val inspirationSummary: String?,
    val cachedNoteMarkdown: String?,
)
