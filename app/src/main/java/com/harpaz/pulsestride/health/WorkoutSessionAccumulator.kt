package com.harpaz.pulsestride.health

import com.harpaz.pulsestride.model.LiveWorkoutState
import com.harpaz.pulsestride.model.SettingsRepository
import com.harpaz.pulsestride.model.WorkoutPhase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

/**
 * Pure state accumulator for workout metrics, phase transitions, and recovery tracking.
 * Shared between [HealthServicesWorkoutTracker] and [FakeWorkoutTracker].
 */
class WorkoutSessionAccumulator(
    initialTargetBpm: Int = SettingsRepository.DEFAULT_TARGET_BPM,
) {
    private val recoveryStateMachine = RecoveryStateMachine(initialTargetBpm)

    private var phase: WorkoutPhase = WorkoutPhase.IDLE
    private var accumulatedActiveMs: Long = 0L
    private var activeSegmentStartMs: Long? = null
    private var totalActiveDistanceMeters: Double = 0.0
    private var totalActiveSteps: Long = 0L
    private var currentHrBpm: Int = 0
    private var activeHrSum: Long = 0L
    private var activeHrCount: Long = 0L
    private var avgHrBpm: Int = 0

    private val _state = MutableStateFlow(buildState(nowMs = 0L))
    val state: StateFlow<LiveWorkoutState> = _state.asStateFlow()

    @Synchronized
    fun startWalk(nowMs: Long) {
        phase = WorkoutPhase.ACTIVE
        accumulatedActiveMs = 0L
        activeSegmentStartMs = nowMs
        totalActiveDistanceMeters = 0.0
        totalActiveSteps = 0L
        currentHrBpm = 0
        activeHrSum = 0L
        activeHrCount = 0L
        avgHrBpm = 0
        _state.value = buildState(nowMs)
    }

    @Synchronized
    fun pause(nowMs: Long) {
        if (phase != WorkoutPhase.ACTIVE) return
        accumulatedActiveMs = currentActiveMs(nowMs)
        activeSegmentStartMs = null
        phase = WorkoutPhase.PAUSED
        _state.value = buildState(nowMs)
    }

    @Synchronized
    fun resume(nowMs: Long) {
        if (phase != WorkoutPhase.PAUSED) return
        activeSegmentStartMs = nowMs
        phase = WorkoutPhase.ACTIVE
        _state.value = buildState(nowMs)
    }

    @Synchronized
    fun endWalkToRecovery(nowMs: Long) {
        if (phase != WorkoutPhase.ACTIVE && phase != WorkoutPhase.PAUSED) return
        if (phase == WorkoutPhase.ACTIVE) {
            accumulatedActiveMs = currentActiveMs(nowMs)
            activeSegmentStartMs = null
        }
        phase = WorkoutPhase.RECOVERING
        recoveryStateMachine.start(nowMs)
        _state.value = buildState(nowMs)
    }

    @Synchronized
    fun updateTargetBpm(bpm: Int) {
        recoveryStateMachine.updateTargetBpm(bpm)
        val current = _state.value
        val snap = recoveryStateMachine.snapshot()
        _state.value = current.copy(
            targetRestBpm = snap.targetRestBpm,
            consecutiveAtTargetSec = snap.consecutiveAtTargetSec,
            recoveryMet = snap.recoveryMet,
        )
    }

    @Synchronized
    fun onHeartRate(hrBpm: Int, nowMs: Long) {
        if (hrBpm <= 0) return
        when (phase) {
            WorkoutPhase.ACTIVE -> {
                currentHrBpm = hrBpm
                activeHrSum += hrBpm
                activeHrCount += 1L
                avgHrBpm = (activeHrSum.toDouble() / activeHrCount.toDouble()).roundToInt()
                _state.value = buildState(nowMs)
            }
            WorkoutPhase.RECOVERING -> {
                currentHrBpm = hrBpm
                recoveryStateMachine.onHeartRateSample(hrBpm, nowMs)
                _state.value = buildState(nowMs)
            }
            WorkoutPhase.IDLE, WorkoutPhase.PAUSED, WorkoutPhase.COMPLETED -> Unit
        }
    }

    @Synchronized
    fun onActiveDelta(deltaDistanceMeters: Double, deltaSteps: Long, nowMs: Long) {
        if (phase != WorkoutPhase.ACTIVE) return
        if (deltaDistanceMeters > 0.0) {
            totalActiveDistanceMeters += deltaDistanceMeters
        }
        if (deltaSteps > 0L) {
            totalActiveSteps += deltaSteps
        }
        _state.value = buildState(nowMs)
    }

    @Synchronized
    fun onTick(nowMs: Long) {
        when (phase) {
            WorkoutPhase.ACTIVE -> _state.value = buildState(nowMs)
            WorkoutPhase.RECOVERING -> {
                recoveryStateMachine.onTick(nowMs)
                _state.value = buildState(nowMs)
            }
            WorkoutPhase.IDLE, WorkoutPhase.PAUSED, WorkoutPhase.COMPLETED -> Unit
        }
    }

    @Synchronized
    fun finish(nowMs: Long) {
        if (phase == WorkoutPhase.ACTIVE) {
            accumulatedActiveMs = currentActiveMs(nowMs)
            activeSegmentStartMs = null
        }
        phase = WorkoutPhase.COMPLETED
        _state.value = buildState(nowMs)
    }

    private fun currentActiveMs(nowMs: Long): Long {
        val segmentStart = activeSegmentStartMs ?: return accumulatedActiveMs
        return accumulatedActiveMs + (nowMs - segmentStart).coerceAtLeast(0L)
    }

    private fun buildState(nowMs: Long): LiveWorkoutState {
        val activeSec = currentActiveMs(nowMs) / 1000L
        val cadenceSpm = if (activeSec <= 0L) {
            0
        } else {
            (totalActiveSteps.toDouble() / (activeSec.toDouble() / 60.0)).roundToInt()
        }
        val recoverySnap = recoveryStateMachine.snapshot()
        return LiveWorkoutState(
            phase = phase,
            activeDurationSec = activeSec,
            distanceMiles = totalActiveDistanceMeters / METERS_PER_MILE,
            currentHrBpm = currentHrBpm,
            avgHrBpm = avgHrBpm,
            avgCadenceSpm = cadenceSpm,
            recoveryElapsedSec = recoverySnap.recoveryElapsedSec,
            consecutiveAtTargetSec = recoverySnap.consecutiveAtTargetSec,
            targetRestBpm = recoverySnap.targetRestBpm,
            recoveryMet = recoverySnap.recoveryMet,
        )
    }

    companion object {
        const val METERS_PER_MILE = 1609.344
    }
}
