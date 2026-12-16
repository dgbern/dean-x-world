package com.deanxworld.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deanxworld.data.db.AppDatabase
import com.deanxworld.data.db.MIGRATION_1_2
import com.deanxworld.data.db.MIGRATION_2_3
import com.deanxworld.data.db.MIGRATION_3_4
import com.deanxworld.data.repository.WorldRepositoryImpl
import com.deanxworld.domain.model.MethodStyle
import com.deanxworld.domain.model.ScaleStyle
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A Phase 1 (v1) database migrates to v2 with every row kept and styles backfilled. */
@RunWith(AndroidJUnit4::class)
class Migration1To2Test {
    private val dbName = "migration-test.db"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test fun migratesPhase1WorldWithoutDataLoss() {
        helper.createDatabase(dbName, 1).use { db ->
            db.execSQL(
                "INSERT INTO world_state (id, worldTimeMs, lastRealTimeMs, timeScale, rngSeed, rngState, currentEra, " +
                    "populationCap, lastCatchUpRealMs, lastCatchUpWorldMs, lastCatchUpDurationMs) " +
                    "VALUES (1, 864000000, 1700000000000, 1000, 7, 99, 1, 2000, 0, 0, 12)",
            )
            db.execSQL("INSERT INTO role (id, name, tier, parentRoleAId, parentRoleBId, createdAtWorldMs) VALUES ('THINKER', 'Thinker', 0, NULL, NULL, 0)")
            for (id in 1..4) {
                db.execSQL(
                    "INSERT INTO citizen (id, name, roleId, skillLevel, skillXp, focusBandwidth, bornAtWorldMs, isSeed) " +
                        "VALUES ($id, 'C$id', 'THINKER', 3, 50, 1, 0, 1)",
                )
            }
            db.execSQL(
                "INSERT INTO project (id, title, kind, origin, techId, requiredRoleId, status, priority, workRequired, " +
                    "workDone, maxAssignees, createdAtWorldMs, completedAtWorldMs) " +
                    "VALUES (2, 'Research: Counting', 'RESEARCH', 'AUTONOMOUS', 'COUNTING', 'THINKER', 'ACTIVE', 0, 300000, 1200, 40, 0, NULL)",
            )
            db.execSQL("INSERT INTO assignment (citizenId, projectId, assignedAtWorldMs) VALUES (1, 2, 0)")
            db.execSQL("INSERT INTO tech_state (techId, status, unlockedAtWorldMs) VALUES ('COUNTING', 'RESEARCHING', NULL)")
            db.execSQL("INSERT INTO sim_event (worldTimeMs, type, refId, message) VALUES (0, 'WORLD_CREATED', NULL, 'Genesis')")
        }

        // Validates the migrated schema against the exported 2.json.
        helper.runMigrationsAndValidate(dbName, 2, true, MIGRATION_1_2).close()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, com.deanxworld.data.db.MIGRATION_4_5, com.deanxworld.data.db.MIGRATION_5_6, com.deanxworld.data.db.MIGRATION_6_7, com.deanxworld.data.db.MIGRATION_7_8, com.deanxworld.data.db.MIGRATION_8_9, com.deanxworld.data.db.MIGRATION_9_10).build()
        try {
            val snapshot = runBlocking { WorldRepositoryImpl(db).loadSnapshot() }
            assertNotNull(snapshot)
            snapshot!!
            assertEquals(864000000L, snapshot.world.worldTimeMs)
            assertEquals(99L, snapshot.world.rngState)
            assertEquals(4, snapshot.citizens.size)
            assertTrue(snapshot.citizens.all { it.skillLevel == 3 && it.skillXp == 50L })
            val styles = snapshot.citizens.associate { it.id to (it.methodStyle to it.scaleStyle) }
            assertEquals(MethodStyle.EXPERIMENTAL to ScaleStyle.MINIMALIST, styles[1])
            assertEquals(MethodStyle.THEORETICAL to ScaleStyle.MONUMENTAL, styles[2])
            assertEquals(MethodStyle.EXPERIMENTAL to ScaleStyle.MONUMENTAL, styles[3])
            assertEquals(MethodStyle.THEORETICAL to ScaleStyle.MINIMALIST, styles[4])
            assertTrue(snapshot.citizens.all { it.parentCitizenAId == null && it.parentCitizenBId == null })
            val p = snapshot.projects.single()
            assertEquals(1200L, p.workDone)
            assertEquals(1, p.attempt)
            assertEquals(0, p.retryBonusBp)
            assertNull(p.lastRootCause)
            assertEquals(1, snapshot.assignments.size)
            assertTrue(snapshot.needs.isEmpty())
        } finally {
            db.close()
        }
    }
}
