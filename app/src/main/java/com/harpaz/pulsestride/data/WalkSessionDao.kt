package com.harpaz.pulsestride.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface WalkSessionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: WalkSessionEntity)

    @Query("SELECT * FROM walk_sessions ORDER BY startedAtMs DESC")
    suspend fun getAll(): List<WalkSessionEntity>

    @Query("SELECT * FROM walk_sessions ORDER BY startedAtMs DESC")
    fun observeAll(): Flow<List<WalkSessionEntity>>
}
