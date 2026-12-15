package com.deanxworld.data.db

import androidx.room.TypeConverter
import com.deanxworld.domain.model.ProjectKind
import com.deanxworld.domain.model.ProjectOrigin
import com.deanxworld.domain.model.ProjectStatus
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
}
