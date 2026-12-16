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

/**
 * Phase 4. Adds revision links and artifact status to decrees, a versioned artifact table
 * (existing finished works become version 1) and the divine_preference memory. Nothing is dropped.
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `prophet_command` ADD COLUMN `parentCommandId` INTEGER DEFAULT NULL")
        db.execSQL("ALTER TABLE `prophet_command` ADD COLUMN `artifactStatus` TEXT NOT NULL DEFAULT 'NONE'")
        db.execSQL("UPDATE `prophet_command` SET `artifactStatus` = 'READY' WHERE `artifact` IS NOT NULL")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `artifact` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`commandId` INTEGER NOT NULL, `version` INTEGER NOT NULL, `title` TEXT NOT NULL, `format` TEXT NOT NULL, " +
                "`content` TEXT NOT NULL, `source` TEXT NOT NULL, `critique` TEXT, `createdAtWorldMs` INTEGER NOT NULL)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_artifact_commandId` ON `artifact` (`commandId`)")
        db.execSQL(
            "INSERT INTO `artifact` (`commandId`, `version`, `title`, `format`, `content`, `source`, `critique`, `createdAtWorldMs`) " +
                "SELECT `id`, 1, `subject`, CASE WHEN `intent` = 'CREATE' THEN 'VERSE' ELSE 'PROSE' END, `artifact`, 'LOCAL', NULL, " +
                "COALESCE(`completedAtWorldMs`, `createdAtWorldMs`) FROM `prophet_command` WHERE `artifact` IS NOT NULL",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `divine_preference` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`rule` TEXT NOT NULL, `sourceCommandId` INTEGER, `createdAtWorldMs` INTEGER NOT NULL, `active` INTEGER NOT NULL)",
        )
    }
}

/**
 * Phase 5.2. Adds the conversation with the Prophet and building remodels. Only new tables;
 * nothing existing is touched.
 */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `prophet_message` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`role` TEXT NOT NULL, `text` TEXT NOT NULL, `source` TEXT, `actionType` TEXT, `commandId` INTEGER, " +
                "`createdAtWorldMs` INTEGER NOT NULL, `createdAtRealMs` INTEGER NOT NULL)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `building_remodel` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`targetKey` TEXT NOT NULL, `targetName` TEXT NOT NULL, `motif` TEXT NOT NULL, `tier` INTEGER NOT NULL, " +
                "`projectId` INTEGER NOT NULL, `commandId` INTEGER, `status` TEXT NOT NULL, " +
                "`createdAtWorldMs` INTEGER NOT NULL, `completedAtWorldMs` INTEGER)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_building_remodel_targetKey` ON `building_remodel` (`targetKey`)")
    }
}

/**
 * Phase 5.3. Works and chat replies keep the Prophet's in-character intro apart from the clean
 * deliverable. Only new nullable columns; every existing row is kept as it was.
 */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `artifact` ADD COLUMN `intro` TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE `prophet_message` ADD COLUMN `title` TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE `prophet_message` ADD COLUMN `body` TEXT DEFAULT NULL")
    }
}

/**
 * Phase 6A. Families, ages and civic life. Only new columns and new tables: every citizen, work,
 * chat message and remodel is kept. Existing citizens get a family name and a staggered adult age
 * (18..55) counted back from the world's current year, never year 0, so nobody retires at once.
 * Past prototype failures seed Institutional Memory. The formulas match [Families].
 */
val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val names = com.deanxworld.domain.seed.Families.SURNAMES
        val year = com.deanxworld.domain.engine.TimeScale.YEAR_MS
        db.execSQL("ALTER TABLE `world_state` ADD COLUMN `citizenIdHigh` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE `world_state` SET `citizenIdHigh` = (SELECT IFNULL(MAX(id), 0) FROM `citizen`)")
        db.execSQL("ALTER TABLE `citizen` ADD COLUMN `surname` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `citizen` ADD COLUMN `birthWorldMs` INTEGER NOT NULL DEFAULT ${Long.MIN_VALUE}")
        db.execSQL("ALTER TABLE `citizen` ADD COLUMN `mentorId` INTEGER DEFAULT NULL")
        db.execSQL("ALTER TABLE `citizen` ADD COLUMN `mentorName` TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE `citizen` ADD COLUMN `catchUpLevel` INTEGER NOT NULL DEFAULT 0")
        val cases = names.withIndex().joinToString(" ") { (i, n) -> "WHEN $i THEN '$n'" }
        db.execSQL("UPDATE `citizen` SET `surname` = CASE ((id * 31 + 7) % ${names.size}) $cases END")
        db.execSQL(
            "UPDATE `citizen` SET `birthWorldMs` = (SELECT worldTimeMs FROM `world_state` WHERE id = 1) - " +
                "(18 + ((id * 7919 + 13) % 38)) * $year",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `government` (`id` INTEGER NOT NULL, `form` TEXT NOT NULL, `leaderId` INTEGER, " +
                "`leaderName` TEXT NOT NULL, `formedAtWorldMs` INTEGER NOT NULL, `formSinceWorldMs` INTEGER NOT NULL, " +
                "`leaderSinceWorldMs` INTEGER NOT NULL, `nextElectionWorldMs` INTEGER, `lastPolicyWorldMs` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `civic_work` (`key` TEXT NOT NULL, `name` TEXT NOT NULL, `status` TEXT NOT NULL, " +
                "`projectId` INTEGER, `proposedAtWorldMs` INTEGER NOT NULL, `establishedAtWorldMs` INTEGER, PRIMARY KEY(`key`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `policy` (`key` TEXT NOT NULL, `name` TEXT NOT NULL, `summary` TEXT NOT NULL, " +
                "`form` TEXT NOT NULL, `passedAtWorldMs` INTEGER NOT NULL, PRIMARY KEY(`key`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `lesson` (`techId` TEXT NOT NULL, `cause` TEXT NOT NULL, `failures` INTEGER NOT NULL, " +
                "`firstWorldMs` INTEGER NOT NULL, `lastWorldMs` INTEGER NOT NULL, PRIMARY KEY(`techId`, `cause`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `elder` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `surname` TEXT NOT NULL, " +
                "`roleId` TEXT NOT NULL, `level` INTEGER NOT NULL, `birthWorldMs` INTEGER NOT NULL, `retiredAtWorldMs` INTEGER NOT NULL, " +
                "`mentorId` INTEGER, `mentorName` TEXT, `apprenticeId` INTEGER, `apprenticeName` TEXT, `ledAs` TEXT, PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_elder_retiredAtWorldMs` ON `elder` (`retiredAtWorldMs`)")
        db.execSQL(
            "INSERT OR IGNORE INTO `lesson` (techId, cause, failures, firstWorldMs, lastWorldMs) " +
                "SELECT techId, rootCause, COUNT(*), MIN(worldTimeMs), MAX(worldTimeMs) FROM `prototype_trial` " +
                "WHERE succeeded = 0 AND rootCause IS NOT NULL GROUP BY techId, rootCause",
        )
    }
}

/**
 * Phase 6B (v7 -> v8), additive only: the Creator's frontier focus and the frontier node table.
 * Nothing is spawned: no facility, frontier node or role appears until the engine's checks are met.
 */
val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `world_state` ADD COLUMN `frontierFocusTags` TEXT NOT NULL DEFAULT ''")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `frontier_tech_node` (`id` TEXT NOT NULL, `pairId` TEXT NOT NULL, `disciplineA` TEXT NOT NULL, " +
                "`disciplineB` TEXT NOT NULL, `mechanism` TEXT NOT NULL, `depth` INTEGER NOT NULL, `name` TEXT NOT NULL, `effect` TEXT NOT NULL, " +
                "`status` TEXT NOT NULL, `discoveredAtWorldMs` INTEGER NOT NULL, `unlockedAtWorldMs` INTEGER, `abstract` TEXT, " +
                "`paper` TEXT, `paperSource` TEXT, PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_frontier_tech_node_pairId_mechanism_depth` ON `frontier_tech_node` (`pairId`, `mechanism`, `depth`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_frontier_tech_node_status` ON `frontier_tech_node` (`status`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_frontier_tech_node_unlockedAtWorldMs` ON `frontier_tech_node` (`unlockedAtWorldMs`)")
    }
}

/** Phase 7: festivals and expedition finds on the world row; expeditions and cached bulletin articles. Nothing else changes. */
val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `world_state` ADD COLUMN `festivalName` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `world_state` ADD COLUMN `festivalKind` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `world_state` ADD COLUMN `festivalUntilWorldMs` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `world_state` ADD COLUMN `unlockedMotifs` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `world_state` ADD COLUMN `floraPalettes` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `world_state` ADD COLUMN `mineralBoostUntilWorldMs` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `world_state` ADD COLUMN `lastExpeditionWorldMs` INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `expedition` (`id` INTEGER NOT NULL, `kind` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                "`leader` TEXT NOT NULL, `departedAtWorldMs` INTEGER NOT NULL, `returnsAtWorldMs` INTEGER NOT NULL, " +
                "`status` TEXT NOT NULL, `destination` TEXT NOT NULL, `finding` TEXT, `payoff` TEXT, `payoffKey` TEXT, PRIMARY KEY(`id`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `bulletin_article` (`periodKey` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                "`content` TEXT NOT NULL, `source` TEXT NOT NULL, `createdAtRealMs` INTEGER NOT NULL, PRIMARY KEY(`periodKey`))",
        )
    }
}

/**
 * Phase 8A: free will. Three new tables and four world_state columns, nothing else: no rows are
 * created here (the people conceive their first project at a later review, not on migration).
 * The Phase 8B columns (originSource, inspirationSummary, cachedNoteMarkdown) are nullable, so 8B
 * needs no migration of its own.
 */
val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `world_state` ADD COLUMN `mapVisualRevision` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `world_state` ADD COLUMN `systemMods` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `world_state` ADD COLUMN `canopyPermille` INTEGER NOT NULL DEFAULT -1")
        db.execSQL("ALTER TABLE `world_state` ADD COLUMN `lastFreeWillWorldMs` INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `custom_creation` (`id` INTEGER NOT NULL, `kind` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                "`summary` TEXT NOT NULL, `blueprintJson` TEXT NOT NULL, `rulesJson` TEXT NOT NULL, `status` TEXT NOT NULL, " +
                "`projectId` INTEGER, `designers` TEXT NOT NULL, `lineage` TEXT, `inspiration` TEXT, `linkedDiscoveryId` TEXT, " +
                "`proposedAtWorldMs` INTEGER NOT NULL, `completedAtWorldMs` INTEGER, `attempt` INTEGER NOT NULL, `version` INTEGER NOT NULL, " +
                "`siteKey` TEXT, `originSource` TEXT, `inspirationSummary` TEXT, `cachedNoteMarkdown` TEXT, PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_creation_status` ON `custom_creation` (`status`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `terrain_mod` (`id` INTEGER NOT NULL, `kind` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                "`status` TEXT NOT NULL, `projectId` INTEGER, `tiles` INTEGER NOT NULL, `rulesJson` TEXT NOT NULL, `siteKey` TEXT, " +
                "`creationId` INTEGER, `designers` TEXT NOT NULL, `proposedAtWorldMs` INTEGER NOT NULL, `completedAtWorldMs` INTEGER, " +
                "`attempt` INTEGER NOT NULL, `originSource` TEXT, `inspirationSummary` TEXT, `cachedNoteMarkdown` TEXT, PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_terrain_mod_status` ON `terrain_mod` (`status`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `custom_culture_entity` (`id` INTEGER NOT NULL, `type` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                "`description` TEXT NOT NULL, `rulesJson` TEXT NOT NULL, `status` TEXT NOT NULL, `projectId` INTEGER, `founder` TEXT NOT NULL, " +
                "`roleId` TEXT, `holderId` INTEGER, `holderName` TEXT, `foundedAtWorldMs` INTEGER NOT NULL, `lastHeldWorldMs` INTEGER NOT NULL, " +
                "`creationId` INTEGER, `originSource` TEXT, `inspirationSummary` TEXT, `cachedNoteMarkdown` TEXT, PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_culture_entity_status` ON `custom_culture_entity` (`status`)")
    }
}
