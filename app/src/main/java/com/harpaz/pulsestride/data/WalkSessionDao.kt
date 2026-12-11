package com.harpaz.pulsestride.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface WalkSessionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: WalkSessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<WalkSessionEntity>)

    @Query("DELETE FROM walk_sessions WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("SELECT * FROM walk_sessions ORDER BY startedAtMs DESC")
    suspend fun getAll(): List<WalkSessionEntity>

    @Query("SELECT * FROM walk_sessions ORDER BY startedAtMs DESC")
    fun observeAll(): Flow<List<WalkSessionEntity>>

    @Transaction
    suspend fun applyImport(deleteIds: List<String>, upserts: List<WalkSessionEntity>) {
        if (deleteIds.isNotEmpty()) deleteByIds(deleteIds)
        if (upserts.isNotEmpty()) upsertAll(upserts)
    }
}
