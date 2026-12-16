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
import com.deanxworld.domain.model.CommandIntent
import com.deanxworld.domain.model.CommandStatus
import com.deanxworld.domain.model.ProphetCommand
import com.deanxworld.domain.model.SimEvent
import com.deanxworld.domain.model.SimEventType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A Phase 2 (v2) world migrates to v3 with every row kept; decrees and the digest marker work after. */
@RunWith(AndroidJUnit4::class)
class Migration2To3Test {
    private val dbName = "migration-2-3-test.db"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test fun migratesPhase2WorldWithoutDataLoss() {
        helper.createDatabase(dbName, 2).use { db ->
            db.execSQL(
                "INSERT INTO world_state (id, worldTimeMs, lastRealTimeMs, timeScale, rngSeed, rngState, currentEra, " +
                    "populationCap, lastCatchUpRealMs, lastCatchUpWorldMs, lastCatchUpDurationMs) " +
                    "VALUES (1, 1568000000000, 1700000000000, 1000, 7, 4242, 2, 2000, 0, 0, 15)",
            )
            db.execSQL("INSERT INTO role (id, name, tier, parentRoleAId, parentRoleBId, createdAtWorldMs) VALUES ('THINKER', 'Thinker', 0, NULL, NULL, 0)")
            db.execSQL("INSERT INTO role (id, name, tier, parentRoleAId, parentRoleBId, createdAtWorldMs) VALUES ('MAKER', 'Maker', 0, NULL, NULL, 0)")
            db.execSQL("INSERT INTO role (id, name, tier, parentRoleAId, parentRoleBId, createdAtWorldMs) VALUES ('ENGINEER', 'Engineer', 1, 'THINKER', 'MAKER', 5)")
            for (id in 1..3) {
                db.execSQL(
                    "INSERT INTO citizen (id, name, roleId, skillLevel, skillXp, focusBandwidth, bornAtWorldMs, isSeed, " +
                        "methodStyle, scaleStyle, parentCitizenAId, parentCitizenBId) " +
                        "VALUES ($id, 'C$id', 'ENGINEER', 7, 10, 1, 5, 0, 'THEORETICAL', 'MONUMENTAL', NULL, NULL)",
                )
            }
            db.execSQL(
                "INSERT INTO project (id, title, kind, origin, techId, requiredRoleId, status, priority, workRequired, " +
                    "workDone, maxAssignees, createdAtWorldMs, completedAtWorldMs, attempt, retryBonusBp, lastRootCause, styleFlavor) " +
                    "VALUES (9, 'Prototype: Steam Power', 'PROTOTYPE', 'AUTONOMOUS', 'STEAM_POWER', 'MAKER', 'ACTIVE', 0, 900000, 630000, 40, 0, NULL, 2, 1500, 'MISSING_SPECIALIST', NULL)",
            )
            db.execSQL("INSERT INTO role_need (roleId, reason, sourceProjectId, requestedAtWorldMs, status) VALUES ('MECHANICAL_ENGINEER', 'PROTOTYPE_FAILURE', 9, 10, 'PENDING')")
            db.execSQL(
                "INSERT INTO prototype_trial (projectId, techId, attempt, worldTimeMs, chanceBp, roll, succeeded, rootCause, missingRoleId) " +
                    "VALUES (9, 'STEAM_POWER', 1, 10, 4350, 7000, 0, 'MISSING_SPECIALIST', 'MECHANICAL_ENGINEER')",
            )
            for (i in 1..3) db.execSQL("INSERT INTO sim_event (worldTimeMs, type, refId, message) VALUES ($i, 'TECH_UNLOCKED', NULL, 'E$i')")
        }

        helper.runMigrationsAndValidate(dbName, 3, true, MIGRATION_2_3).close()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, com.deanxworld.data.db.MIGRATION_4_5, com.deanxworld.data.db.MIGRATION_5_6, com.deanxworld.data.db.MIGRATION_6_7, com.deanxworld.data.db.MIGRATION_7_8, com.deanxworld.data.db.MIGRATION_8_9, com.deanxworld.data.db.MIGRATION_9_10).build()
        try {
            val repo = WorldRepositoryImpl(db)
            val snapshot = runBlocking { repo.loadSnapshot() }
            assertNotNull(snapshot)
            snapshot!!
            assertEquals(1568000000000L, snapshot.world.worldTimeMs)
            assertEquals(4242L, snapshot.world.rngState)
            // The first digest after the update starts from where the world was, not from Year 1.
            assertEquals(snapshot.world.worldTimeMs, snapshot.world.lastDigestWorldMs)
            assertEquals(3, snapshot.roles.size)
            assertEquals(3, snapshot.citizens.size)
            assertTrue(snapshot.citizens.all { it.skillLevel == 7 })
            val p = snapshot.projects.single()
            assertEquals(2, p.attempt)
            assertEquals(1500, p.retryBonusBp)
            assertEquals(1, snapshot.needs.size)
            assertEquals(3, runBlocking { repo.eventsSince(0) }.size)

            // New v3 table works, and saving prunes nothing below the cap.
            val commands = CommandRepositoryImpl(db)
            val id = runBlocking {
                commands.insert(
                    ProphetCommand(
                        text = "Build a sanctuary", intent = CommandIntent.BUILD, subject = "Sanctuary", targetTechId = null,
                        projectId = 10, status = CommandStatus.ACTIVE, prophetReply = "It will rise.", createdAtWorldMs = 1,
                    ),
                )
            }
            assertTrue(id > 0)
            assertEquals(1, runBlocking { commands.active() }.size)
            runBlocking {
                repo.saveSnapshot(snapshot, listOf(SimEvent(worldTimeMs = 99, type = SimEventType.COMMAND_ISSUED, refId = null, message = "x")))
            }
            assertEquals(4, runBlocking { repo.eventsSince(0) }.size)
        } finally {
            db.close()
        }
    }
}
