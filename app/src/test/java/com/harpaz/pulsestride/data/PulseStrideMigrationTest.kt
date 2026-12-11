package com.harpaz.pulsestride.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.harpaz.pulsestride.model.WalkSession
import com.harpaz.pulsestride.model.WalkSource
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Builds a database with the exact v1 schema that shipped (Room 2.6.1, exportSchema=false),
 * then opens it with the v2 Room database + MIGRATION_1_2. Room validates the migrated
 * schema against the v2 entity on open, so a bad migration fails this test.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PulseStrideMigrationTest {
    private val dbName = "migration-test.db"
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(dbName)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    private fun createV1Database() {
        val file = context.getDatabasePath(dbName)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `walk_sessions` (`id` TEXT NOT NULL, " +
                    "`startedAtMs` INTEGER NOT NULL, `endedAtMs` INTEGER NOT NULL, " +
                    "`activeDurationSec` INTEGER NOT NULL, `distanceMiles` REAL NOT NULL, " +
                    "`avgHrBpm` INTEGER NOT NULL, `avgCadenceSpm` INTEGER NOT NULL, " +
                    "`recoverySec` INTEGER NOT NULL, `targetRestBpm` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`id`))",
            )
            db.execSQL(
                "INSERT INTO walk_sessions VALUES ('walk_1000', 1000, 1801000, 1800, 1.75, " +
                    "118, 112, 95, 75)",
            )
            db.version = 1
        }
    }

    private fun openV2(): PulseStrideDatabase =
        Room.databaseBuilder(context, PulseStrideDatabase::class.java, dbName)
            .addMigrations(*PulseStrideDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()

    @Test
    fun `migrating v1 to v2 keeps existing walks as pulsestride walks`() = runBlocking {
        createV1Database()
        val db = openV2()
        try {
            val walks = db.walkSessionDao().getAll().map { it.toModel() }
            assertEquals(1, walks.size)
            val walk = walks.single()
            assertEquals("walk_1000", walk.id)
            assertEquals(95L, walk.recoverySec)
            assertEquals(1.75, walk.distanceMiles, 1e-9)
            assertEquals(WalkSource.PULSESTRIDE, walk.source)
            assertFalse(walk.isImported)
        } finally {
            db.close()
        }
    }

    @Test
    fun `imported walks round trip with their source after migration`() = runBlocking {
        createV1Database()
        val db = openV2()
        try {
            val repo = RoomWalkRepository(db.walkSessionDao())
            val imported = WalkSession(
                id = "hc_10000000",
                startedAtMs = 10_000_000L,
                endedAtMs = 10_900_000L,
                activeDurationSec = 900L,
                distanceMiles = 0.8,
                avgHrBpm = 0,
                avgCadenceSpm = 105,
                recoverySec = 42L, // must be dropped for imported rows
                targetRestBpm = 0,
                source = WalkSource.HEALTH_CONNECT,
            )
            val result = repo.importWalks(listOf(imported))
            assertEquals(1, result.inserted)
            val stored = repo.all().first { it.id == "hc_10000000" }
            assertTrue(stored.isImported)
            assertEquals(WalkSource.HEALTH_CONNECT, stored.source)
            assertEquals(0L, stored.recoverySec)
            assertEquals(2, repo.all().size)
        } finally {
            db.close()
        }
    }
}
