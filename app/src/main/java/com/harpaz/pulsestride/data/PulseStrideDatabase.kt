package com.harpaz.pulsestride.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [WalkSessionEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class PulseStrideDatabase : RoomDatabase() {
    abstract fun walkSessionDao(): WalkSessionDao

    companion object {
        @Volatile
        private var instance: PulseStrideDatabase? = null

        fun getInstance(context: Context): PulseStrideDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    PulseStrideDatabase::class.java,
                    "pulse_stride.db",
                ).build().also { instance = it }
            }
        }
    }
}
