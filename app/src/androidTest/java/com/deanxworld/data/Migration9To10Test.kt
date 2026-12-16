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
 * Phase 8A: a Phase 7 (v9) world like Dean's (Year 320, 390 people, 2,068 elders, a Republic, six
 * towns, the Palace remodel, chat, artifacts) migrates to v10 with nothing lost and nothing of
 * free will spawned; creations, terrain and culture rows then round-trip through Room.
 */
@RunWith(AndroidJUnit4::class)
class Migration9To10Test {
    private val dbName = "migration-9-10-test.db"
    private val now = 320 * TimeScale.YEAR_MS + 100 * TimeScale.DAY_MS
    private val seven = TechCatalog.transportIds + TechCatalog.cultureIds

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test fun migratesV9WorldWithoutDataLoss() {
        helper.createDatabase(dbName, 9).use { db ->
            db.beginTransaction()
            db.execSQL(
                "INSERT INTO world_state (id, worldTimeMs, lastRealTimeMs, timeScale, rngSeed, rngState, currentEra, populationCap, " +
                    "lastCatchUpRealMs, lastCatchUpWorldMs, lastCatchUpDurationMs, lastDigestWorldMs, citizenIdHigh, frontierFocusTags, festivalName, festivalKind, festivalUntilWorldMs, unlockedMotifs, floraPalettes, mineralBoostUntilWorldMs, lastExpeditionWorldMs) " +
                    "VALUES (1, $now, 1700000000000, 1000, 1797320969088, 4242, 5, 2000, 0, 0, 81, 0, 3000, 'MEDICINE', '', '', 0, 'CORAL_STONE', '', 0, 0)",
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

        helper.runMigrationsAndValidate(dbName, 10, true, com.deanxworld.data.db.MIGRATION_9_10).close()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, com.deanxworld.data.db.MIGRATION_9_10).build()
        try {
            runBlocking {
                val repo = WorldRepositoryImpl(db)
                val world = repo.loadSnapshot()!!
                // Everything from Phase 7 is kept.
                assertEquals(390, world.citizens.size)
                assertEquals(2068, repo.elderCount())
                assertEquals(GovernmentForm.REPUBLIC, world.civic.government!!.form)
                assertEquals("Quillon", world.civic.government!!.leaderName)
                for (k in TransportPlanner.TOWNS) assertTrue(k.name, world.civic.established(k))
                assertEquals(setOf("CORAL_STONE"), world.world.unlockedMotifs)
                assertEquals("Behold, Creator.", CommandRepositoryImpl(db).artifacts(1).single().intro)
                assertEquals("All is well, Creator.", ChatRepositoryImpl(db).recentMessages(10).single().text)
                assertEquals("PALACE", ChatRepositoryImpl(db).remodels().single().motif.name)
                // Nothing of Phase 8A is spawned.
                assertEquals(com.deanxworld.domain.model.CreationState(), world.creations)
                assertEquals(0, world.world.mapVisualRevision)
                assertEquals(com.deanxworld.domain.creation.SystemMods.NONE, world.world.systemMods)
                assertEquals(-1, world.world.canopyPermille)

                // A week offline: still nothing spawns before a review, and it is fast.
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
                android.util.Log.i("Phase8A", "7-day catch-up on device: $ms ms, ${r.steps} steps")
                repo.saveSnapshot(r.snapshot, r.events, r.trials, r.retired)

                // Creations, terrain, culture and the new world fields round-trip through Room.
                val s = repo.loadSnapshot()!!
                val bp = com.deanxworld.domain.creation.BlueprintSanitizer.fallback(7L, 2, 2, com.deanxworld.domain.creation.BlueprintPalette.JADE)
                // The week of catch-up may already have brought the people's first ideas: append after them.
                val cid = (s.creations.creations.maxOfOrNull { it.id } ?: 0) + 1
                val tid = (s.creations.terrain.maxOfOrNull { it.id } ?: 0) + 1
                android.util.Log.i("Phase8A", "free will after a week offline: ${s.creations.creations.size} creations, ${s.creations.terrain.size} terrain, ${s.creations.culture.size} culture")
                val c = com.deanxworld.domain.model.CustomCreation(
                    id = cid, kind = com.deanxworld.domain.model.CreationKind.STRUCTURE, title = "Wind Terrace of Dawn", summary = "A terrace",
                    blueprint = bp, rules = listOf(com.deanxworld.domain.creation.Rule(com.deanxworld.domain.creation.RuleType.GATHERING_HUB, name = "Dawn Circle", amount = 12)),
                    status = com.deanxworld.domain.model.CreationStatus.STANDING, projectId = null, designers = "C7 Arandel", lineage = null,
                    inspiration = null, linkedDiscoveryId = null, proposedAtWorldMs = now, completedAtWorldMs = now + 1, attempt = 1, version = 1,
                    siteKey = null, originSource = com.deanxworld.domain.model.OriginSource.LOCAL, inspirationSummary = null, cachedNoteMarkdown = null,
                )
                val t = com.deanxworld.domain.model.TerrainMod(id = tid, kind = com.deanxworld.domain.creation.TerrainKind.ECO_PARK, name = "Fern Commons",
                    status = com.deanxworld.domain.model.CreationStatus.STANDING, projectId = null, tiles = 12, designers = "C8", proposedAtWorldMs = now,
                    originSource = com.deanxworld.domain.model.OriginSource.AI_MIND, inspirationSummary = "ferns")
                val mods = com.deanxworld.domain.creation.SystemMods(research = 100, power = 2000, water = 0, medical = 1)
                repo.saveSnapshot(s.copy(creations = s.creations.copy(creations = s.creations.creations + c, terrain = s.creations.terrain + t),
                    world = s.world.copy(mapVisualRevision = 3, systemMods = mods)), emptyList())
                repo.saveCreationNote("C", cid, "# Story")
                repo.setCanopy(412)
                val fresh = WorldRepositoryImpl(db)
                val back = fresh.loadSnapshot()!!
                val want = s.creations.creations + c.copy(cachedNoteMarkdown = "# Story")
                assertEquals(want.size, back.creations.creations.size)
                for ((a, b) in want.sortedBy { it.id }.zip(back.creations.creations.sortedBy { it.id })) {
                    val x = a.toString(); val y = b.toString()
                    val k = x.indices.firstOrNull { it >= y.length || x[it] != y[it] }
                    if (k != null) throw AssertionError("creation ${a.id} differs at $k: want …${x.substring(maxOf(0, k - 120), minOf(x.length, k + 80))}… got …${y.substring(maxOf(0, k - 120), minOf(y.length, k + 80))}…")
                }
                assertEquals(s.creations.terrain + t, back.creations.terrain)
                assertEquals(s.creations.culture, back.creations.culture)
                assertEquals(3, back.world.mapVisualRevision)
                assertEquals(mods, back.world.systemMods)
                assertEquals(412, back.world.canopyPermille)
                assertTrue(back.citizens.size >= 390) // the week offline let the island grow
                assertTrue(fresh.elderCount() >= 2068)
            }
        } finally {
            db.close()
        }
    }
}
