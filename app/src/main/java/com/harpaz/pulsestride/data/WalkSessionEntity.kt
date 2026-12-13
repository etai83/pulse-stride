package com.harpaz.pulsestride.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.harpaz.pulsestride.model.WalkSession
import com.harpaz.pulsestride.model.WalkSource

@Entity(tableName = "walk_sessions")
data class WalkSessionEntity(
    @PrimaryKey
    val id: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val activeDurationSec: Long,
    val distanceMiles: Double,
    val avgHrBpm: Int,
    val avgCadenceSpm: Int,
    /** Always 0 for imported rows; treated as n/a when [source] is not pulsestride. */
    val recoverySec: Long,
    val targetRestBpm: Int,
    /** Added in schema v2. See [WalkSource]. */
    @ColumnInfo(defaultValue = WalkSource.PULSESTRIDE)
    val source: String = WalkSource.PULSESTRIDE,
) {
    fun toModel(): WalkSession = WalkSession(
        id = id,
        startedAtMs = startedAtMs,
        endedAtMs = endedAtMs,
        activeDurationSec = activeDurationSec,
        distanceMiles = distanceMiles,
        avgHrBpm = avgHrBpm,
        avgCadenceSpm = avgCadenceSpm,
        recoverySec = recoverySec,
        targetRestBpm = targetRestBpm,
        source = source,
    )
}

fun WalkSession.toEntity(): WalkSessionEntity = WalkSessionEntity(
    id = id,
    startedAtMs = startedAtMs,
    endedAtMs = endedAtMs,
    activeDurationSec = activeDurationSec,
    distanceMiles = distanceMiles,
    avgHrBpm = avgHrBpm,
    avgCadenceSpm = avgCadenceSpm,
    recoverySec = if (isImported) 0L else recoverySec,
    targetRestBpm = targetRestBpm,
    source = source,
)
