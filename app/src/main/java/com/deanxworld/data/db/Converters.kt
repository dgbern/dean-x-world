package com.deanxworld.data.db

import androidx.room.TypeConverter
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

/** Enums are stored by name so reordering them never corrupts saved data. */
class Converters {
    @TypeConverter fun techStatus(v: TechStatus): String = v.name
    @TypeConverter fun techStatus(v: String): TechStatus = TechStatus.valueOf(v)
    @TypeConverter fun projectKind(v: ProjectKind): String = v.name
    @TypeConverter fun projectKind(v: String): ProjectKind = ProjectKind.valueOf(v)
    @TypeConverter fun projectOrigin(v: ProjectOrigin): String = v.name
    @TypeConverter fun projectOrigin(v: String): ProjectOrigin = ProjectOrigin.valueOf(v)
    @TypeConverter fun projectStatus(v: ProjectStatus): String = v.name
    @TypeConverter fun projectStatus(v: String): ProjectStatus = ProjectStatus.valueOf(v)
    @TypeConverter fun eventType(v: SimEventType): String = v.name
    @TypeConverter fun eventType(v: String): SimEventType = SimEventType.valueOf(v)

    // v2
    @TypeConverter fun methodStyle(v: MethodStyle): String = v.name
    @TypeConverter fun methodStyle(v: String): MethodStyle = MethodStyle.valueOf(v)
    @TypeConverter fun scaleStyle(v: ScaleStyle): String = v.name
    @TypeConverter fun scaleStyle(v: String): ScaleStyle = ScaleStyle.valueOf(v)
    @TypeConverter fun rootCause(v: RootCause?): String? = v?.name
    @TypeConverter fun rootCause(v: String?): RootCause? = v?.let(RootCause::valueOf)
    @TypeConverter fun needReason(v: NeedReason): String = v.name
    @TypeConverter fun needReason(v: String): NeedReason = NeedReason.valueOf(v)
    @TypeConverter fun needStatus(v: NeedStatus): String = v.name
    @TypeConverter fun needStatus(v: String): NeedStatus = NeedStatus.valueOf(v)

    // v3
    @TypeConverter fun commandIntent(v: CommandIntent): String = v.name
    @TypeConverter fun commandIntent(v: String): CommandIntent = CommandIntent.valueOf(v)
    @TypeConverter fun chatRole(v: com.deanxworld.domain.model.ChatRole): String = v.name
    @TypeConverter fun chatRole(v: String): com.deanxworld.domain.model.ChatRole = com.deanxworld.domain.model.ChatRole.valueOf(v)
    @TypeConverter fun motif(v: com.deanxworld.domain.model.Motif): String = v.name
    @TypeConverter fun motif(v: String): com.deanxworld.domain.model.Motif = com.deanxworld.domain.model.Motif.valueOf(v)
    @TypeConverter fun remodelStatus(v: com.deanxworld.domain.model.RemodelStatus): String = v.name
    @TypeConverter fun remodelStatus(v: String): com.deanxworld.domain.model.RemodelStatus = com.deanxworld.domain.model.RemodelStatus.valueOf(v)
    @TypeConverter fun commandStatus(v: CommandStatus): String = v.name
    @TypeConverter fun commandStatus(v: String): CommandStatus = CommandStatus.valueOf(v)

    // v4
    @TypeConverter fun artifactStatus(v: ArtifactStatus): String = v.name
    @TypeConverter fun artifactStatus(v: String): ArtifactStatus = ArtifactStatus.valueOf(v)
    @TypeConverter fun artifactFormat(v: ArtifactFormat): String = v.name
    @TypeConverter fun artifactFormat(v: String): ArtifactFormat = ArtifactFormat.valueOf(v)
}
