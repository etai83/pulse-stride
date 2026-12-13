package com.harpaz.pulsestride.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [WalkSessionEntity::class],
    version = 2,
    exportSchema = true,
)
abstract class PulseStrideDatabase : RoomDatabase() {
    abstract fun walkSessionDao(): WalkSessionDao

    companion object {
        const val DATABASE_NAME = "pulse_stride.db"

        /**
         * v1 -> v2: add the `source` column so imported Google walks (Health Connect or
         * Takeout) can be told apart from walks recorded by PulseStride. Existing rows
         * keep their data and become source = 'pulsestride'.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE walk_sessions ADD COLUMN source TEXT NOT NULL DEFAULT 'pulsestride'",
                )
            }
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2)

        @Volatile
        private var instance: PulseStrideDatabase? = null

        fun getInstance(context: Context): PulseStrideDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    PulseStrideDatabase::class.java,
                    DATABASE_NAME,
                )
                    .addMigrations(*ALL_MIGRATIONS)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
