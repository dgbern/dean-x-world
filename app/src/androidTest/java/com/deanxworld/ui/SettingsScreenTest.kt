package com.deanxworld.ui

import androidx.room.Room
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
import com.deanxworld.data.repository.WorldRepositoryImpl
import com.deanxworld.ui.debug.DebugStateBuilder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Regression for the gear (Settings & Debug) crash: builds the Settings screen's state from a
 * read-only COPY of the world saved on this phone, exactly as tapping the gear does. The live
 * world file is only read and copied, never opened for writing. Skips on a phone with no world.
 */
@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {
    @Test fun settingsOpensOnThePhonesRealWorld() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val live = ctx.getDatabasePath(AppDatabase.NAME)
        assumeTrue("no saved world on this device", live.exists())
        val dir = File(ctx.cacheDir, "settings-test").apply { deleteRecursively(); mkdirs() }
        val copy = File(dir, "world-copy.db")
        for (suffix in listOf("", "-wal", "-shm")) {
            val src = File(live.path + suffix)
            if (src.exists()) src.copyTo(File(copy.path + suffix), overwrite = true)
        }
        val db = Room.databaseBuilder(ctx, AppDatabase::class.java, copy.absolutePath)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, com.deanxworld.data.db.MIGRATION_9_10)
            .build()
        try {
            val repo = WorldRepositoryImpl(db)
            val world = repo.loadSnapshot()
            assumeTrue("no world in the copy", world != null)
            val events = repo.observeRecentEvents(60).first()
            val trials = repo.observeRecentTrials(5).first()
            val state = DebugStateBuilder().build(world, false, events, trials, null)
            assertFalse(state.loading)
            assertTrue(state.population > 0)
            println("SETTINGS_OK population=${state.population} prototypes=${state.prototypes.size} trials=${state.recentTrials.size}")
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }
}
