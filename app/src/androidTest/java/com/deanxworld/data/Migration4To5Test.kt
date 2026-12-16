package com.deanxworld.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deanxworld.data.db.AppDatabase
import com.deanxworld.data.db.MIGRATION_1_2
import com.deanxworld.data.db.MIGRATION_2_3
import com.deanxworld.data.db.MIGRATION_3_4
import com.deanxworld.data.db.MIGRATION_4_5
import com.deanxworld.data.repository.ChatRepositoryImpl
import com.deanxworld.data.repository.CommandRepositoryImpl
import com.deanxworld.data.repository.WorldRepositoryImpl
import com.deanxworld.domain.model.BuildingRemodel
import com.deanxworld.domain.model.ChatRole
import com.deanxworld.domain.model.Motif
import com.deanxworld.domain.model.ProphetMessage
import com.deanxworld.domain.model.RemodelStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A Phase 4/5 (v4) world migrates to v5: everything is kept and the chat and remodel tables open empty. */
@RunWith(AndroidJUnit4::class)
class Migration4To5Test {
    private val dbName = "migration-4-5-test.db"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test fun migratesV4WorldWithoutDataLoss() {
        helper.createDatabase(dbName, 4).use { db ->
            db.execSQL(
                "INSERT INTO world_state (id, worldTimeMs, lastRealTimeMs, timeScale, rngSeed, rngState, currentEra, " +
                    "populationCap, lastCatchUpRealMs, lastCatchUpWorldMs, lastCatchUpDurationMs, lastDigestWorldMs) " +
                    "VALUES (1, 1570145467000, 1700000000000, 1000, 1797320969088, 4242, 2, 400, 0, 0, 12, 1570000000000)",
            )
            db.execSQL("INSERT INTO role (id, name, tier, parentRoleAId, parentRoleBId, createdAtWorldMs) VALUES ('BUILDER', 'Builder', 0, NULL, NULL, 0)")
            for (id in 1..5) {
                db.execSQL(
                    "INSERT INTO citizen (id, name, roleId, skillLevel, skillXp, focusBandwidth, bornAtWorldMs, isSeed, " +
                        "methodStyle, scaleStyle, parentCitizenAId, parentCitizenBId) " +
                        "VALUES ($id, 'C$id', 'BUILDER', 20, 10, 1, 0, 1, 'THEORETICAL', 'MONUMENTAL', NULL, NULL)",
                )
            }
            db.execSQL(
                "INSERT INTO prophet_command (text, intent, subject, targetTechId, projectId, status, prophetReply, artifact, " +
                    "createdAtWorldMs, completedAtWorldMs, parentCommandId, artifactStatus) " +
                    "VALUES ('Build a sanctuary', 'BUILD', 'Sanctuary', NULL, 39, 'COMPLETED', 'ok', NULL, 10, 20, NULL, 'READY')",
            )
            db.execSQL(
                "INSERT INTO artifact (commandId, version, title, format, content, source, critique, createdAtWorldMs) " +
                    "VALUES (1, 2, 'The Sanctuary of Still Light', 'PROSE', 'Still light.', 'GEMINI', 'more light', 30)",
            )
            db.execSQL("INSERT INTO divine_preference (rule, sourceCommandId, createdAtWorldMs, active) VALUES ('Prefer gold trim', 1, 30, 1)")
        }

        helper.runMigrationsAndValidate(dbName, 5, true, MIGRATION_4_5).close()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, com.deanxworld.data.db.MIGRATION_5_6, com.deanxworld.data.db.MIGRATION_6_7, com.deanxworld.data.db.MIGRATION_7_8, com.deanxworld.data.db.MIGRATION_8_9, com.deanxworld.data.db.MIGRATION_9_10).build()
        try {
            runBlocking {
                val world = WorldRepositoryImpl(db).loadSnapshot()
                assertNotNull(world)
                assertEquals(5, world!!.citizens.size)
                assertEquals(1797320969088L, world.world.rngSeed)
                val commands = CommandRepositoryImpl(db)
                assertEquals("The Sanctuary of Still Light", commands.artifacts(1).single().title)
                assertEquals("Prefer gold trim", commands.activePreferences().single().rule)

                val chat = ChatRepositoryImpl(db)
                assertEquals(0, chat.recentMessages(10).size)
                chat.insertMessage(ProphetMessage(role = ChatRole.CREATOR, text = "gawin mong palasyo yung sanctuary", createdAtWorldMs = 1, createdAtRealMs = 2))
                chat.insertMessage(ProphetMessage(role = ChatRole.PROPHET, text = "Masusunod.", source = "LOCAL", actionType = "REMODEL", commandId = 2, createdAtWorldMs = 1, createdAtRealMs = 3))
                assertEquals(listOf(ChatRole.CREATOR, ChatRole.PROPHET), chat.recentMessages(10).map { it.role })
                val id = chat.insertRemodel(BuildingRemodel(targetKey = "SANCTUARY", targetName = "Prophet's Sanctuary", motif = Motif.PALACE, tier = 1, projectId = 50, commandId = 2, status = RemodelStatus.ACTIVE, createdAtWorldMs = 1))
                chat.updateRemodel(chat.remodels().single { it.id == id }.copy(status = RemodelStatus.DONE, completedAtWorldMs = 9))
                assertEquals(RemodelStatus.DONE, chat.remodels().single().status)
            }
        } finally {
            db.close()
            context.deleteDatabase(dbName)
        }
    }
}
