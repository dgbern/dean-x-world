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
import com.deanxworld.domain.engine.TransportPlanner
import com.deanxworld.domain.model.BulletinArticle
import com.deanxworld.domain.model.Expedition
import com.deanxworld.domain.model.ExpeditionKind
import com.deanxworld.domain.model.ExpeditionPayoff
import com.deanxworld.domain.model.ExpeditionStatus
import com.deanxworld.domain.model.SimEventType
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
/**
 * A Phase 6B (v8) world like Dean's (Year 320, 390 people, 2,068 elders, a Republic, six towns, a
 * remodel, chat, artifacts and a frontier focus) migrates to v9 with nothing lost and nothing of
 * Phase 7 spawned; expeditions and cached bulletin articles then round-trip through Room.
 */
@RunWith(AndroidJUnit4::class)
class Migration8To9Test {
    private val dbName = "migration-8-9-test.db"
    private val now = 320 * TimeScale.YEAR_MS + 100 * TimeScale.DAY_MS
    private val seven = TechCatalog.transportIds + TechCatalog.cultureIds

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test fun migratesV8WorldWithoutDataLoss() {
        helper.createDatabase(dbName, 8).use { db ->
            db.beginTransaction()
            db.execSQL(
                "INSERT INTO world_state (id, worldTimeMs, lastRealTimeMs, timeScale, rngSeed, rngState, currentEra, populationCap, " +
                    "lastCatchUpRealMs, lastCatchUpWorldMs, lastCatchUpDurationMs, lastDigestWorldMs, citizenIdHigh, frontierFocusTags) " +
                    "VALUES (1, $now, 1700000000000, 1000, 1797320969088, 4242, 5, 2000, 0, 0, 81, 0, 3000, 'MEDICINE')",
            )
            val roles = listOf("THINKER", "MAKER", "BUILDER", "OBSERVER", "STORYTELLER", "ORGANIZER")
            for (r in roles) db.execSQL("INSERT INTO role (id, name, tier, parentRoleAId, parentRoleBId, createdAtWorldMs) VALUES ('$r', '$r', 0, NULL, NULL, 0)")
            for (id in 1..390) {
                db.execSQL(
                    "INSERT INTO citizen (id, name, roleId, skillLevel, skillXp, focusBandwidth, bornAtWorldMs, isSeed, methodStyle, scaleStyle, " +
                        "parentCitizenAId, parentCitizenBId, surname, birthWorldMs, mentorId, mentorName, catchUpLevel) " +
                        "VALUES ($id, 'C$id', '${roles[id % 6]}', 80, 10, 1, 0, 1, 'THEORETICAL', 'MINIMALIST', NULL, NULL, 'Arandel', " +
                        "${now - (20 + id % 30) * TimeScale.YEAR_MS}, NULL, NULL, 0)",
                )
            }
            for (id in 1..2068) {
                db.execSQL(
                    "INSERT INTO elder (id, name, surname, roleId, level, birthWorldMs, retiredAtWorldMs, mentorId, mentorName, apprenticeId, apprenticeName, ledAs) " +
                        "VALUES (${1000 + id}, 'E$id', 'Arandel', 'THINKER', 90, 0, ${id.toLong() * 1000}, NULL, NULL, NULL, NULL, NULL)",
                )
            }
            for (t in TechCatalog.byId.keys - seven) db.execSQL("INSERT INTO tech_state (techId, status, unlockedAtWorldMs) VALUES ('$t', 'UNLOCKED', 0)")
            db.execSQL(
                "INSERT INTO government (id, form, leaderId, leaderName, formedAtWorldMs, formSinceWorldMs, leaderSinceWorldMs, nextElectionWorldMs, lastPolicyWorldMs) " +
                    "VALUES (1, 'REPUBLIC', 7, 'Quillon', 10, 10, 10, ${now + TimeScale.YEAR_MS}, 10)",
            )
            for (k in TransportPlanner.TOWNS + listOf(CivicKey.HYDRO_DAM, CivicKey.DATA_CENTER)) {
                db.execSQL("INSERT INTO civic_work (`key`, name, status, projectId, proposedAtWorldMs, establishedAtWorldMs) VALUES ('${k.name}', '${k.label.replace("'", "''")}', 'ESTABLISHED', NULL, 5, 6)")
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
            db.setTransactionSuccessful()
            db.endTransaction()
        }

        helper.runMigrationsAndValidate(dbName, 9, true, MIGRATION_8_9).close()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, com.deanxworld.data.db.MIGRATION_9_10).build()
        try {
            runBlocking {
                val repo = WorldRepositoryImpl(db)
                val world = repo.loadSnapshot()!!
                // Everything from Phase 6B is kept.
                assertEquals(390, world.citizens.size)
                assertEquals(2068, repo.elderCount())
                assertEquals(GovernmentForm.REPUBLIC, world.civic.government!!.form)
                assertEquals("Quillon", world.civic.government!!.leaderName)
                for (k in TransportPlanner.TOWNS) assertTrue(k.name, world.civic.established(k))
                assertTrue(world.civic.established(CivicKey.HYDRO_DAM))
                assertEquals(setOf("MEDICINE"), world.world.frontierFocusTags)
                assertEquals("Behold, Creator.", CommandRepositoryImpl(db).artifacts(1).single().intro)
                assertEquals("All is well, Creator.", ChatRepositoryImpl(db).recentMessages(10).single().text)
                assertEquals("PALACE", ChatRepositoryImpl(db).remodels().single().motif.name)
                // Nothing of Phase 7 is spawned.
                assertTrue(world.civic.works.none { it.key.isTransport })
                assertTrue(world.expeditions.isEmpty())
                assertTrue(world.world.festivalName.isEmpty() && world.world.festivalUntilWorldMs == 0L)
                assertTrue(world.world.unlockedMotifs.isEmpty() && world.world.floraPalettes.isEmpty())
                assertEquals(0L, world.world.mineralBoostUntilWorldMs)
                assertTrue(seven.all { id -> world.techStates.none { it.techId == id && it.status == TechStatus.UNLOCKED } })

                // A week offline on the phone, then a month: Phase 7 surfaces, no false grid alert.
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
                android.util.Log.i("Phase7", "7-day catch-up on device: $ms ms, ${r.steps} steps")
                val month = engine.advance(world, now + 31 * TimeScale.DAY_MS)
                assertTrue(month.snapshot.techStates.single { it.techId == "CARTWRIGHTS" }.status != TechStatus.LOCKED)
                assertTrue(month.events.none { it.type == SimEventType.GRID_STRAINED })
                repo.saveSnapshot(r.snapshot, r.events, r.trials, r.retired)

                // Expeditions, the new world fields and a cached article round-trip through Room.
                val s = repo.loadSnapshot()!!
                val nextId = (s.expeditions.maxOfOrNull { it.id } ?: 0) + 1
                val e = Expedition(nextId, ExpeditionKind.SEA, "The Wayfinder Expedition", "C7 Arandel", now, now + 200 * TimeScale.DAY_MS,
                    ExpeditionStatus.RETURNED, "the Coral Reaches", "coral-stone builders", ExpeditionPayoff.MOTIF, "CORAL_STONE")
                repo.saveSnapshot(s.copy(expeditions = s.expeditions + e, world = s.world.copy(unlockedMotifs = setOf("CORAL_STONE"), floraPalettes = setOf(1, 3))), emptyList())
                repo.saveBulletinArticle(BulletinArticle("12", "Island news", "# Island news", "GEMINI"), 99)
                val fresh = WorldRepositoryImpl(db)
                val back = fresh.loadSnapshot()!!
                assertEquals(s.expeditions + e, back.expeditions)
                assertEquals(setOf("CORAL_STONE"), back.world.unlockedMotifs)
                assertEquals(setOf(1, 3), back.world.floraPalettes)
                assertEquals("# Island news", fresh.bulletinArticle("12")!!.content)
                assertNull(fresh.bulletinArticle("13"))
                assertEquals(2068, fresh.elderCount())
            }
        } finally {
            db.close()
        }
    }
}
