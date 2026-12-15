package com.deanxworld.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Phase 2. Adds Creative Friction styles and lineage to citizens, trial state to projects,
 * and the role_need / prototype_trial tables. Existing rows are kept; styles are backfilled
 * with the same formula as [com.deanxworld.domain.model.Styles].
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `citizen` ADD COLUMN `methodStyle` TEXT NOT NULL DEFAULT 'THEORETICAL'")
        db.execSQL("ALTER TABLE `citizen` ADD COLUMN `scaleStyle` TEXT NOT NULL DEFAULT 'MINIMALIST'")
        db.execSQL("ALTER TABLE `citizen` ADD COLUMN `parentCitizenAId` INTEGER")
        db.execSQL("ALTER TABLE `citizen` ADD COLUMN `parentCitizenBId` INTEGER")
        db.execSQL(
            "UPDATE `citizen` SET " +
                "`methodStyle` = CASE WHEN `id` % 2 = 0 THEN 'THEORETICAL' ELSE 'EXPERIMENTAL' END, " +
                "`scaleStyle` = CASE WHEN (`id` / 2) % 2 = 0 THEN 'MINIMALIST' ELSE 'MONUMENTAL' END",
        )

        db.execSQL("ALTER TABLE `project` ADD COLUMN `attempt` INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE `project` ADD COLUMN `retryBonusBp` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `project` ADD COLUMN `lastRootCause` TEXT")
        db.execSQL("ALTER TABLE `project` ADD COLUMN `styleFlavor` TEXT")

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `role_need` (`roleId` TEXT NOT NULL, `reason` TEXT NOT NULL, " +
                "`sourceProjectId` INTEGER, `requestedAtWorldMs` INTEGER NOT NULL, `status` TEXT NOT NULL, " +
                "PRIMARY KEY(`roleId`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `prototype_trial` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`projectId` INTEGER NOT NULL, `techId` TEXT NOT NULL, `attempt` INTEGER NOT NULL, " +
                "`worldTimeMs` INTEGER NOT NULL, `chanceBp` INTEGER NOT NULL, `roll` INTEGER NOT NULL, " +
                "`succeeded` INTEGER NOT NULL, `rootCause` TEXT, `missingRoleId` TEXT)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_prototype_trial_projectId` ON `prototype_trial` (`projectId`)")
    }
}

/**
 * Phase 3. Adds the digest read marker (set to "now" so the first digest covers only time away
 * after the update) and the prophet_command table. Nothing is dropped or rewritten.
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `world_state` ADD COLUMN `lastDigestWorldMs` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE `world_state` SET `lastDigestWorldMs` = `worldTimeMs`")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `prophet_command` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`text` TEXT NOT NULL, `intent` TEXT NOT NULL, `subject` TEXT NOT NULL, `targetTechId` TEXT, " +
                "`projectId` INTEGER, `status` TEXT NOT NULL, `prophetReply` TEXT NOT NULL, `artifact` TEXT, " +
                "`createdAtWorldMs` INTEGER NOT NULL, `completedAtWorldMs` INTEGER)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_prophet_command_status` ON `prophet_command` (`status`)")
    }
}
