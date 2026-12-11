package com.harpaz.pulsestride.model

import com.harpaz.pulsestride.cadence.CadenceSnapshot
import com.harpaz.pulsestride.cadence.CadenceZones
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.StateFlow

/**
 * Where a walk came from. Stored in the `source` column (Room schema v2).
 *
 * Imported walks (Health Connect via the phone companion, or a Google Takeout export)
 * have no PulseStride recovery measurement, so [WalkSession.recoverySec] is meaningless
 * for them and is treated as "n/a" everywhere.
 */
object WalkSource {
    const val PULSESTRIDE = "pulsestride"
    const val HEALTH_CONNECT = "health_connect"
    const val TAKEOUT = "takeout"

    /** Higher wins when two walks start within the de-duplication window. */
    fun priority(source: String): Int = when (source) {
        PULSESTRIDE -> 3
        HEALTH_CONNECT -> 2
        TAKEOUT -> 1
        else -> 0
    }
}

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
    val source: String = WalkSource.PULSESTRIDE,
) {
    /** True for walks that came from Google (Health Connect or Takeout). */
    val isImported: Boolean
        get() = source != WalkSource.PULSESTRIDE
}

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
    /** Live cadence engine output (rolling SPM, zone, In Zone %, BPM lock). */
    val cadence: CadenceSnapshot = CadenceSnapshot(),
)

data class MetricRank(
    val rank: Int,
    val total: Int,
    val deltaFromMean: Double,
) {
    /** A rank with no comparable data (for example recovery on an imported walk). */
    val isNotApplicable: Boolean
        get() = total == 0

    companion object {
        val NotApplicable = MetricRank(rank = 0, total = 0, deltaFromMean = 0.0)
    }
}

data class WalkComparison(
    val recovery: MetricRank,
    val distance: MetricRank,
    val duration: MetricRank,
    val avgHr: MetricRank,
    val cadence: MetricRank,
)

/** Outcome of merging imported walks into the local history. */
data class WalkImportResult(
    val inserted: Int,
    val updated: Int,
    val replaced: Int,
    val skippedDuplicates: Int,
)

interface WalkRepository {
    suspend fun save(session: WalkSession)
    suspend fun all(): List<WalkSession>
    fun observeAll(): Flow<List<WalkSession>>

    /**
     * Upserts imported walks, de-duplicating against existing walks by start time
     * (see [com.harpaz.pulsestride.data.WalkImportMerger]).
     */
    suspend fun importWalks(walks: List<WalkSession>): WalkImportResult
}

interface SettingsRepository {
    val targetRestBpm: Flow<Int>
    suspend fun setTargetRestBpm(bpm: Int)

    /** Optimal cadence window (PRD 3.2, adjustable 90..135 SPM). */
    val cadenceZones: Flow<CadenceZones> get() = flowOf(CadenceZones())
    suspend fun setCadenceZones(zones: CadenceZones) = Unit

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
    suspend fun updateCadenceZones(zones: CadenceZones) = Unit
}
