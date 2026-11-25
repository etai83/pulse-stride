package com.harpaz.pulsestride.model

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class WalkSession(
    val id: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val activeDurationSec: Long,
    val distanceMiles: Double,
    val avgHrBpm: Int,
    val avgCadenceSpm: Int,
    val recoverySec: Long,
    val targetRestBpm: Int,
)

enum class WorkoutPhase {
    IDLE,
    ACTIVE,
    PAUSED,
    RECOVERING,
    COMPLETED,
}

data class LiveWorkoutState(
    val phase: WorkoutPhase,
    val activeDurationSec: Long,
    val distanceMiles: Double,
    val currentHrBpm: Int,
    val avgHrBpm: Int,
    val avgCadenceSpm: Int,
    val recoveryElapsedSec: Long,
    val consecutiveAtTargetSec: Int,
    val targetRestBpm: Int,
    val recoveryMet: Boolean,
    val recoveryPaused: Boolean = false,
)

data class MetricRank(
    val rank: Int,
    val total: Int,
    val deltaFromMean: Double,
)

data class WalkComparison(
    val recovery: MetricRank,
    val distance: MetricRank,
    val duration: MetricRank,
    val avgHr: MetricRank,
    val cadence: MetricRank,
)

interface WalkRepository {
    suspend fun save(session: WalkSession)
    suspend fun all(): List<WalkSession>
    fun observeAll(): Flow<List<WalkSession>>
}

interface SettingsRepository {
    val targetRestBpm: Flow<Int>
    suspend fun setTargetRestBpm(bpm: Int)

    companion object {
        const val DEFAULT_TARGET_BPM = 75
        const val MIN_TARGET_BPM = 50
        const val MAX_TARGET_BPM = 110
    }
}

interface WorkoutTracker {
    val state: StateFlow<LiveWorkoutState>
    suspend fun startWalk()
    suspend fun pause()
    suspend fun resume()
    suspend fun endWalkToRecovery()
    suspend fun updateTargetBpm(bpm: Int)
    suspend fun finish()
}
