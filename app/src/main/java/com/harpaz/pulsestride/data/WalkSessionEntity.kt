package com.harpaz.pulsestride.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.harpaz.pulsestride.model.WalkSession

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
    val recoverySec: Long,
    val targetRestBpm: Int,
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
    recoverySec = recoverySec,
    targetRestBpm = targetRestBpm,
)
