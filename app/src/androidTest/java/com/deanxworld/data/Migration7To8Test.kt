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
import com.deanxworld.data.db.MIGRATION_7_8
import com.deanxworld.data.db.MIGRATION_8_9
import com.deanxworld.data.repository.ChatRepositoryImpl
import com.deanxworld.data.repository.CommandRepositoryImpl
import com.deanxworld.data.repository.WorldRepositoryImpl
import com.deanxworld.domain.catalog.FrontierCatalog
import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.Grid
import com.deanxworld.domain.engine.SimulationEngine
import com.deanxworld.domain.engine.SnapshotView
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.CivicKey
import com.deanxworld.domain.model.CivicStatus
import com.deanxworld.domain.model.FrontierRecord
import com.deanxworld.domain.model.FrontierState
import com.deanxworld.domain.model.FrontierStatus
import com.deanxworld.domain.model.GovernmentForm
import com.deanxworld.domain.model.TechStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A Phase 6A (v7) world in year 2083 migrates to v8: government, towns, Library lessons, elders,
 * families and ages, chat, works and remodels are all kept; nothing of Phase 6B is spawned; the
 * grid starts with no brownout; frontier rows and cached papers round-trip through Room.
 */
@RunWith(AndroidJUnit4::class)
class Migration7To8Test {
    private val dbName = "migration-7-8-test.db"
    private val now = 65_678_790_991_000L // Year 2083
    private val sixB = TechCatalog.medicineIds + TechCatalog.utilityIds

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test fun migratesV7WorldWithoutDataLoss() {
        helper.createDatabase(dbName, 7).use { db ->
            db.execSQL(
                "INSERT INTO world_state (id, worldTimeMs, lastRealTimeMs, timeScale, rngSeed, rngState, currentEra, populationCap, " +
                    "lastCatchUpRealMs, lastCatchUpWorldMs, lastCatchUpDurationMs, lastDigestWorldMs, citizenIdHigh) " +
                    "VALUES (1, $now, 1700000000000, 1000, 1797320969088, 4242, 5, 2000, 0, 0, 12, 0, 400)",
            )
            val roles = listOf("THINKER", "MAKER", "BUILDER", "OBSERVER", "STORYTELLER", "ORGANIZER")
            for (r in roles) db.execSQL("INSERT INTO role (id, name, tier, parentRoleAId, parentRoleBId, createdAtWorldMs) VALUES ('$r', '$r', 0, NULL, NULL, 0)")
            for (id in 1..380) {
                db.execSQL(
                    "INSERT INTO citizen (id, name, roleId, skillLevel, skillXp, focusBandwidth, bornAtWorldMs, isSeed, methodStyle, scaleStyle, " +
                        "parentCitizenAId, parentCitizenBId, surname, birthWorldMs, mentorId, mentorName, catchUpLevel) " +
                        "VALUES ($id, 'C$id', '${roles[id % 6]}', 80, 10, 1, 0, 1, 'THEORETICAL', 'MINIMALIST', NULL, NULL, 'Arandel', " +
                        "${now - (20 + id % 30) * TimeScale.YEAR_MS}, NULL, NULL, 0)",
                )
            }
            for (t in TechCatalog.byId.keys - sixB) db.execSQL("INSERT INTO tech_state (techId, status, unlockedAtWorldMs) VALUES ('$t', 'UNLOCKED', 0)")
            db.execSQL(
                "INSERT INTO government (id, form, leaderId, leaderName, formedAtWorldMs, formSinceWorldMs, leaderSinceWorldMs, nextElectionWorldMs, lastPolicyWorldMs) " +
                    "VALUES (1, 'REPUBLIC', 7, 'Koti Belmara', 10, 10, 10, ${now + TimeScale.YEAR_MS}, 10)",
            )
            for ((k, n) in listOf("GRAND_LIBRARY" to "Grand Library", "TECH_DISTRICT" to "Tech & University District", "CAPITOL" to "Capitol Hall")) {
                db.execSQL("INSERT INTO civic_work (`key`, name, status, projectId, proposedAtWorldMs, establishedAtWorldMs) VALUES ('$k', '$n', 'ESTABLISHED', NULL, 5, 6)")
            }
            db.execSQL("INSERT INTO policy (`key`, name, summary, form, passedAtWorldMs) VALUES ('APPRENTICESHIP_CHARTER', 'Apprenticeship Charter', 's', 'REPUBLIC', 20)")
            db.execSQL("INSERT INTO lesson (techId, cause, failures, firstWorldMs, lastWorldMs) VALUES ('ROCKETRY', 'DESIGN_OVERREACH', 3, 1, 2)")
            db.execSQL(
                "INSERT INTO elder (id, name, surname, roleId, level, birthWorldMs, retiredAtWorldMs, mentorId, mentorName, apprenticeId, apprenticeName, ledAs) " +
                    "VALUES (400, 'Tenosus', 'Arandel', 'THINKER', 100, 0, ${now - 5}, NULL, NULL, 12, 'C12 Arandel', NULL)",
            )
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
        }

        helper.runMigrationsAndValidate(dbName, 8, true, MIGRATION_7_8).close()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, com.deanxworld.data.db.MIGRATION_9_10).build()
        try {
            runBlocking {
                val repo = WorldRepositoryImpl(db)
                val world = repo.loadSnapshot()!!
                // Everything from Phase 6A is kept.
                assertEquals(380, world.citizens.size)
                assertTrue(world.citizens.all { it.surname == "Arandel" })
                assertEquals(GovernmentForm.REPUBLIC, world.civic.government!!.form)
                assertEquals("Koti Belmara", world.civic.government!!.leaderName)
                assertTrue(world.civic.established(CivicKey.GRAND_LIBRARY) && world.civic.established(CivicKey.TECH_DISTRICT))
                assertEquals(3, world.civic.lessons.single().failures)
                assertEquals(1, repo.elderCount())
                assertEquals("Behold, Creator.", CommandRepositoryImpl(db).artifacts(1).single().intro)
                assertEquals("All is well, Creator.", ChatRepositoryImpl(db).recentMessages(10).single().text)
                assertEquals("PALACE", ChatRepositoryImpl(db).remodels().single().motif.name)
                // Nothing of 6B is spawned; the focus starts empty; the grid has no brownout.
                assertTrue(world.world.frontierFocusTags.isEmpty())
                assertEquals(0, world.frontier.total)
                assertTrue(world.frontier.open.isEmpty())
                assertTrue(world.civic.works.none { it.key.isFacility })
                val g = Grid.status(SnapshotView(world))
                assertTrue(g.supplyKw > g.demandKw)
                assertEquals(10_000, g.throttleBp)

                // A week offline on the phone, then a save.
                val engine = SimulationEngine()
                val week = 7 * 24 * 3_600_000L
                var r = engine.advanceReal(world, week)
                repeat(4) { engine.advanceReal(world, week) }
                var ms = Long.MAX_VALUE
                repeat(5) {
                    val t0 = System.nanoTime()
                    r = engine.advanceReal(world, week)
                    ms = minOf(ms, (System.nanoTime() - t0) / 1_000_000)
                }
                android.util.Log.i("Phase6B", "7-day catch-up on device: $ms ms, ${r.steps} steps, frontier ${r.snapshot.frontier.total}")
                val month = engine.advance(world, now + 31 * TimeScale.DAY_MS)
                assertTrue(month.snapshot.techStates.single { it.techId == "ANATOMY" }.status != TechStatus.LOCKED)
                assertTrue(month.events.none { it.type == com.deanxworld.domain.model.SimEventType.GRID_STRAINED })
                repo.saveSnapshot(r.snapshot, r.events, r.trials, r.retired)

                // Frontier rows, a cached paper and the focus round-trip through Room.
                val pair = FrontierCatalog.pairs.first()
                val id = FrontierCatalog.id(pair.id, pair.mechanisms[0].key, 1)
                val s = repo.loadSnapshot()!!
                val rec = FrontierRecord(id, FrontierStatus.UNLOCKED, now, now + 1, "Abstract.")
                repo.saveSnapshot(s.copy(frontier = s.frontier.copy(changed = listOf(rec))), emptyList())
                repo.saveFrontierPaper(id, "# Paper\n\nBody.", "GEMINI")
                repo.setFrontierFocus(setOf("MEDICINE", "AI"))
                // A later save without the paper never erases it.
                repo.saveSnapshot(repo.loadSnapshot()!!.let { it.copy(frontier = it.frontier.copy(changed = listOf(rec))) }, emptyList())
                val fresh = WorldRepositoryImpl(db)
                assertEquals("# Paper\n\nBody.", fresh.frontierNode(id)!!.paper)
                assertEquals(setOf("MEDICINE", "AI"), fresh.loadSnapshot()!!.world.frontierFocusTags)
                assertTrue(fresh.frontierPage(pair.a, 20, 0).any { it.id == id })
                assertTrue(fresh.loadSnapshot()!!.frontier.total >= 1)
                assertNull(fresh.frontierNode("F:NOPE:X:1"))
            }
        } finally {
            db.close()
        }
    }
}
