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
import com.deanxworld.data.db.MIGRATION_5_6
import com.deanxworld.data.repository.ChatRepositoryImpl
import com.deanxworld.data.repository.CommandRepositoryImpl
import com.deanxworld.data.repository.WorldRepositoryImpl
import com.deanxworld.domain.model.Artifact
import com.deanxworld.domain.model.ArtifactFormat
import com.deanxworld.domain.model.ChatRole
import com.deanxworld.domain.model.ProphetMessage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A Phase 5.2 (v5) world migrates to v6: works and chat keep every row; intros and answers get their own columns. */
@RunWith(AndroidJUnit4::class)
class Migration5To6Test {
    private val dbName = "migration-5-6-test.db"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test fun migratesV5WorldWithoutDataLoss() {
        helper.createDatabase(dbName, 5).use { db ->
            db.execSQL(
                "INSERT INTO world_state (id, worldTimeMs, lastRealTimeMs, timeScale, rngSeed, rngState, currentEra, " +
                    "populationCap, lastCatchUpRealMs, lastCatchUpWorldMs, lastCatchUpDurationMs, lastDigestWorldMs) " +
                    "VALUES (1, 65662000000000, 1700000000000, 1000, 1797320969088, 4242, 5, 1000, 0, 0, 12, 0)",
            )
            db.execSQL("INSERT INTO role (id, name, tier, parentRoleAId, parentRoleBId, createdAtWorldMs) VALUES ('THINKER', 'Thinker', 0, NULL, NULL, 0)")
            for (id in 1..3) {
                db.execSQL(
                    "INSERT INTO citizen (id, name, roleId, skillLevel, skillXp, focusBandwidth, bornAtWorldMs, isSeed, " +
                        "methodStyle, scaleStyle, parentCitizenAId, parentCitizenBId) " +
                        "VALUES ($id, 'C$id', 'THINKER', 20, 10, 1, 0, 1, 'THEORETICAL', 'MONUMENTAL', NULL, NULL)",
                )
            }
            db.execSQL(
                "INSERT INTO prophet_command (text, intent, subject, targetTechId, projectId, status, prophetReply, artifact, " +
                    "createdAtWorldMs, completedAtWorldMs, parentCommandId, artifactStatus) " +
                    "VALUES ('beautify the world', 'BEAUTIFY', 'Beautify the island', NULL, 70, 'COMPLETED', 'ok', NULL, 10, 20, NULL, 'READY')",
            )
            db.execSQL(
                "INSERT INTO artifact (commandId, version, title, format, content, source, critique, createdAtWorldMs) " +
                    "VALUES (1, 1, 'The Beautification of the Island', 'PROSE', 'Every hand answered.', 'LOCAL', NULL, 30)",
            )
            db.execSQL(
                "INSERT INTO prophet_message (role, text, source, actionType, commandId, createdAtWorldMs, createdAtRealMs) " +
                    "VALUES ('PROPHET', 'All is well, Creator.', 'GEMINI', 'CONVERSE', NULL, 40, 50)",
            )
        }

        helper.runMigrationsAndValidate(dbName, 6, true, MIGRATION_5_6).close()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, com.deanxworld.data.db.MIGRATION_6_7, com.deanxworld.data.db.MIGRATION_7_8, com.deanxworld.data.db.MIGRATION_8_9, com.deanxworld.data.db.MIGRATION_9_10).build()
        try {
            runBlocking {
                val world = WorldRepositoryImpl(db).loadSnapshot()
                assertNotNull(world)
                assertEquals(3, world!!.citizens.size)
                val commands = CommandRepositoryImpl(db)
                val old = commands.artifacts(1).single()
                assertEquals("Every hand answered.", old.content)
                assertNull(old.intro)
                commands.insertArtifact(Artifact(commandId = 1, version = 2, title = "Report", format = ArtifactFormat.MARKDOWN,
                    content = "# Report\n\n- clean", source = "GEMINI", createdAtWorldMs = 60, intro = "Behold, Creator."))
                assertEquals("Behold, Creator.", commands.artifacts(1).last().intro)

                val chat = ChatRepositoryImpl(db)
                assertEquals("All is well, Creator.", chat.recentMessages(10).single().text)
                chat.insertMessage(ProphetMessage(role = ChatRole.PROPHET, text = "Here it is.", source = "GEMINI", actionType = "ANSWER",
                    createdAtWorldMs = 70, createdAtRealMs = 80, title = "Superheat", body = "# Superheat\n\n1. Measure"))
                val last = chat.recentMessages(10).last()
                assertEquals("Superheat", last.title)
                assertEquals("# Superheat\n\n1. Measure", last.body)
            }
        } finally {
            db.close()
        }
    }
}
