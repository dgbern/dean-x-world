package com.deanxworld.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deanxworld.data.db.AppDatabase
import com.deanxworld.data.db.MIGRATION_1_2
import com.deanxworld.data.db.MIGRATION_2_3
import com.deanxworld.data.db.MIGRATION_3_4
import com.deanxworld.data.repository.CommandRepositoryImpl
import com.deanxworld.data.repository.WorldRepositoryImpl
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.model.ArtifactFormat
import com.deanxworld.domain.model.ArtifactStatus
import com.deanxworld.domain.model.DivinePreference
import com.deanxworld.domain.model.TechStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A Phase 3 (v3) world migrates to v4: decrees keep their works (as version 1) and Era 3 opens. */
@RunWith(AndroidJUnit4::class)
class Migration3To4Test {
    private val dbName = "migration-3-4-test.db"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test fun migratesPhase3WorldWithoutDataLoss() {
        helper.createDatabase(dbName, 3).use { db ->
            db.execSQL(
                "INSERT INTO world_state (id, worldTimeMs, lastRealTimeMs, timeScale, rngSeed, rngState, currentEra, " +
                    "populationCap, lastCatchUpRealMs, lastCatchUpWorldMs, lastCatchUpDurationMs, lastDigestWorldMs) " +
                    "VALUES (1, 1570145467000, 1700000000000, 1000, 7, 4242, 2, 250, 0, 0, 15, 1570000000000)",
            )
            for ((id, name) in listOf("THINKER" to "Thinker", "STORYTELLER" to "Storyteller", "BUILDER" to "Builder")) {
                db.execSQL("INSERT INTO role (id, name, tier, parentRoleAId, parentRoleBId, createdAtWorldMs) VALUES ('$id', '$name', 0, NULL, NULL, 0)")
            }
            for (id in 1..6) {
                val role = listOf("THINKER", "STORYTELLER", "BUILDER")[id % 3]
                db.execSQL(
                    "INSERT INTO citizen (id, name, roleId, skillLevel, skillXp, focusBandwidth, bornAtWorldMs, isSeed, " +
                        "methodStyle, scaleStyle, parentCitizenAId, parentCitizenBId) " +
                        "VALUES ($id, 'C$id', '$role', 20, 10, 1, 0, 1, 'THEORETICAL', 'MONUMENTAL', NULL, NULL)",
                )
            }
            // The Phase 1 tree, fully unlocked (as in the user's world).
            TechCatalog.nodes.filter { it.era <= 2 }.forEach {
                db.execSQL("INSERT INTO tech_state (techId, status, unlockedAtWorldMs) VALUES ('${it.id}', 'UNLOCKED', 1)")
            }
            db.execSQL(
                "INSERT INTO project (id, title, kind, origin, techId, requiredRoleId, status, priority, workRequired, " +
                    "workDone, maxAssignees, createdAtWorldMs, completedAtWorldMs, attempt, retryBonusBp, lastRootCause, styleFlavor) " +
                    "VALUES (1, 'Knowledge Archive', 'ARCHIVE', 'AUTONOMOUS', NULL, NULL, 'ACTIVE', 0, 0, 0, 2147483647, 0, NULL, 1, 0, NULL, NULL)",
            )
            db.execSQL(
                "INSERT INTO prophet_command (text, intent, subject, targetTechId, projectId, status, prophetReply, artifact, createdAtWorldMs, completedAtWorldMs) " +
                    "VALUES ('Write a poem about the stars', 'CREATE', 'poem about the stars', NULL, 40, 'COMPLETED', 'ok', 'O stars,\nwe keep you', 10, 20)",
            )
            db.execSQL(
                "INSERT INTO prophet_command (text, intent, subject, targetTechId, projectId, status, prophetReply, artifact, createdAtWorldMs, completedAtWorldMs) " +
                    "VALUES ('Build a great sanctuary', 'BUILD', 'Sanctuary', NULL, 39, 'ACTIVE', 'ok', NULL, 10, NULL)",
            )
        }

        helper.runMigrationsAndValidate(dbName, 4, true, MIGRATION_3_4).close()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, com.deanxworld.data.db.MIGRATION_4_5, com.deanxworld.data.db.MIGRATION_5_6, com.deanxworld.data.db.MIGRATION_6_7, com.deanxworld.data.db.MIGRATION_7_8, com.deanxworld.data.db.MIGRATION_8_9, com.deanxworld.data.db.MIGRATION_9_10).build()
        try {
            val repo = WorldRepositoryImpl(db)
            val commands = CommandRepositoryImpl(db)
            val snapshot = runBlocking { repo.loadSnapshot() }!!
            assertEquals(1570145467000L, snapshot.world.worldTimeMs)
            assertEquals(1570000000000L, snapshot.world.lastDigestWorldMs)
            assertEquals(6, snapshot.citizens.size)

            val poem = runBlocking { commands.byId(1) }!!
            assertEquals(ArtifactStatus.READY, poem.artifactStatus)
            assertNull(poem.parentCommandId)
            val v1 = runBlocking { commands.artifacts(1) }.single()
            assertEquals(1, v1.version)
            assertEquals(ArtifactFormat.VERSE, v1.format)
            assertEquals("O stars,\nwe keep you", v1.content)
            assertEquals("LOCAL", v1.source)
            assertEquals(ArtifactStatus.NONE, runBlocking { commands.byId(2) }!!.artifactStatus)

            runBlocking { commands.insertPreference(DivinePreference(rule = "Prefer depth", sourceCommandId = 1, createdAtWorldMs = 5)) }
            assertEquals(listOf("Prefer depth"), runBlocking { commands.activePreferences() }.map { it.rule })

            // Era 3 opens for a world that had finished the old tree, and saves cleanly.
            val next = SimulationEngine().advance(snapshot, snapshot.world.worldTimeMs + 86_400_000L).snapshot
            runBlocking { repo.saveSnapshot(next, emptyList()) }
            val reloaded = runBlocking { repo.loadSnapshot() }!!
            assertEquals(TechCatalog.nodes.size, reloaded.techStates.size)
            val electricity = reloaded.techStates.single { it.techId == "ELECTRICITY" }.status
            assertTrue(electricity == TechStatus.RESEARCHING || electricity == TechStatus.AVAILABLE)
            // Phase 7 adds more one-step techs (boats, carts), so the first project may be any of them.
            assertNotNull(reloaded.projects.firstOrNull { it.techId != null })
        } finally {
            db.close()
        }
    }
}
