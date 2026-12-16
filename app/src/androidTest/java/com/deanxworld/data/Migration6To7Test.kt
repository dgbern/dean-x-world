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
import com.deanxworld.data.db.MIGRATION_6_7
import com.deanxworld.data.repository.ChatRepositoryImpl
import com.deanxworld.data.repository.CommandRepositoryImpl
import com.deanxworld.data.repository.WorldRepositoryImpl
import com.deanxworld.domain.engine.CivicPlanner
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.RootCause
import com.deanxworld.domain.seed.Families
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A Phase 5.3 (v6) world in year 2083 migrates to v7: every citizen, work, chat message and remodel
 * is kept; citizens get family names and staggered adult ages counted back from 2083 (never year 0);
 * past failed prototypes become Institutional Memory. Then a week offline runs fast and retires nobody at once.
 */
@RunWith(AndroidJUnit4::class)
class Migration6To7Test {
    private val dbName = "migration-6-7-test.db"
    private val now = 65_678_790_991_000L // Year 2083

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test fun migratesV6WorldWithoutDataLoss() {
        helper.createDatabase(dbName, 6).use { db ->
            db.execSQL(
                "INSERT INTO world_state (id, worldTimeMs, lastRealTimeMs, timeScale, rngSeed, rngState, currentEra, " +
                    "populationCap, lastCatchUpRealMs, lastCatchUpWorldMs, lastCatchUpDurationMs, lastDigestWorldMs) " +
                    "VALUES (1, $now, 1700000000000, 1000, 1797320969088, 4242, 5, 2000, 0, 0, 12, 0)",
            )
            for (r in listOf("THINKER", "MAKER", "BUILDER", "OBSERVER", "STORYTELLER", "ORGANIZER")) {
                db.execSQL("INSERT INTO role (id, name, tier, parentRoleAId, parentRoleBId, createdAtWorldMs) VALUES ('$r', '$r', 0, NULL, NULL, 0)")
            }
            for (id in 1..380) {
                val role = listOf("THINKER", "MAKER", "BUILDER", "OBSERVER", "STORYTELLER", "ORGANIZER")[id % 6]
                db.execSQL(
                    "INSERT INTO citizen (id, name, roleId, skillLevel, skillXp, focusBandwidth, bornAtWorldMs, isSeed, " +
                        "methodStyle, scaleStyle, parentCitizenAId, parentCitizenBId) " +
                        "VALUES ($id, 'C$id', '$role', 80, 10, 1, 0, 1, 'THEORETICAL', '${if (id % 2 == 0) "MONUMENTAL" else "MINIMALIST"}', NULL, NULL)",
                )
            }
            for (t in com.deanxworld.domain.catalog.TechCatalog.byId.keys) {
                db.execSQL("INSERT INTO tech_state (techId, status, unlockedAtWorldMs) VALUES ('$t', 'UNLOCKED', 0)")
            }
            db.execSQL(
                "INSERT INTO prophet_command (text, intent, subject, targetTechId, projectId, status, prophetReply, artifact, " +
                    "createdAtWorldMs, completedAtWorldMs, parentCommandId, artifactStatus) " +
                    "VALUES ('report on superheat', 'COMMISSION', 'report on superheat', NULL, 70, 'COMPLETED', 'ok', NULL, 10, 20, NULL, 'READY')",
            )
            db.execSQL(
                "INSERT INTO artifact (commandId, version, title, format, content, source, critique, createdAtWorldMs, intro) " +
                    "VALUES (1, 1, 'Superheat', 'MARKDOWN', '# Superheat', 'GEMINI', NULL, 30, 'Behold, Creator.')",
            )
            db.execSQL(
                "INSERT INTO prophet_message (role, text, source, actionType, commandId, createdAtWorldMs, createdAtRealMs, title, body) " +
                    "VALUES ('PROPHET', 'All is well, Creator.', 'GEMINI', 'CONVERSE', NULL, 40, 50, NULL, NULL)",
            )
            db.execSQL(
                "INSERT INTO building_remodel (targetKey, targetName, motif, tier, projectId, commandId, status, createdAtWorldMs, completedAtWorldMs) " +
                    "VALUES ('SANCTUARY', 'Prophet''s Sanctuary', 'PALACE', 1, 71, NULL, 'DONE', 50, 60)",
            )
            for ((i, cause) in listOf("DESIGN_OVERREACH", "DESIGN_OVERREACH", "CHANCE").withIndex()) {
                db.execSQL(
                    "INSERT INTO prototype_trial (projectId, techId, attempt, worldTimeMs, chanceBp, roll, succeeded, rootCause, missingRoleId) " +
                        "VALUES (5, 'ROCKETRY', ${i + 1}, ${100 + i}, 6000, 9000, 0, '$cause', NULL)",
                )
            }
            db.execSQL(
                "INSERT INTO prototype_trial (projectId, techId, attempt, worldTimeMs, chanceBp, roll, succeeded, rootCause, missingRoleId) " +
                    "VALUES (5, 'ROCKETRY', 4, 200, 6000, 100, 1, NULL, NULL)",
            )
        }

        helper.runMigrationsAndValidate(dbName, 7, true, MIGRATION_6_7).close()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, com.deanxworld.data.db.MIGRATION_7_8, com.deanxworld.data.db.MIGRATION_8_9, com.deanxworld.data.db.MIGRATION_9_10).build()
        try {
            runBlocking {
                val repo = WorldRepositoryImpl(db)
                val world = repo.loadSnapshot()!!
                assertEquals(380, world.citizens.size)
                assertEquals(now, world.world.worldTimeMs)
                assertEquals(380L, world.world.citizenIdHigh)
                for (c in world.citizens) {
                    assertEquals(Families.forExisting(c.id), c.surname)
                    assertEquals(now - Families.staggeredAge(c.id) * TimeScale.YEAR_MS, c.birthWorldMs)
                    assertTrue(CivicPlanner.ageYears(c, now) in 18..55)
                }
                // Institutional Memory from the old failures.
                val lessons = world.civic.lessons.associateBy { it.cause }
                assertEquals(2, lessons.getValue(RootCause.DESIGN_OVERREACH).failures)
                assertEquals(1, lessons.getValue(RootCause.CHANCE).failures)
                // Works, chat and remodels are untouched.
                assertEquals("Behold, Creator.", CommandRepositoryImpl(db).artifacts(1).single().intro)
                val chat = ChatRepositoryImpl(db)
                assertEquals("All is well, Creator.", chat.recentMessages(10).single().text)
                assertEquals("PALACE", chat.remodels().single().motif.name)

                // A week offline: fast, and nobody retires at once.
                val engine = SimulationEngine()
                var ms = Long.MAX_VALUE
                var r = engine.advanceReal(world, 7 * 24 * 3_600_000L) // warm-up
                repeat(5) {
                    val t0 = System.nanoTime()
                    r = engine.advanceReal(world, 7 * 24 * 3_600_000L)
                    ms = minOf(ms, (System.nanoTime() - t0) / 1_000_000)
                }
                android.util.Log.i("Phase6A", "7-day catch-up on device: $ms ms, ${r.steps} steps, ${r.retired.size} retired")
                val month = engine.advance(world, now + 31 * TimeScale.DAY_MS)
                assertEquals(0, month.retired.size)
                repo.saveSnapshot(r.snapshot, r.events, r.trials, r.retired)
                val reloaded = WorldRepositoryImpl(db).loadSnapshot()!!
                assertEquals(r.snapshot.citizens.size, reloaded.citizens.size)
                assertEquals(r.retired.size, repo.elderCount())
                assertNotNull(reloaded.civic.government)
                assertTrue(repo.elders(20, 0).size <= 20)
            }
        } finally {
            db.close()
        }
    }
}
