package com.harpaz.pulsestride.health

import com.harpaz.pulsestride.cadence.CadenceEngine
import com.harpaz.pulsestride.cadence.CadenceEvent
import com.harpaz.pulsestride.cadence.CadenceZones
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
    private var recoveryPaused: Boolean = false
    private var accumulatedActiveMs: Long = 0L
    private var activeSegmentStartMs: Long? = null
    private var totalActiveDistanceMeters: Double = 0.0
    private var totalActiveSteps: Long = 0L
    private var currentHrBpm: Int = 0
    private var activeHrSum: Long = 0L
    private var activeHrCount: Long = 0L
    private var avgHrBpm: Int = 0
    private val cadenceEngine = CadenceEngine()
    private var lastStepBatchMs: Long? = null

    /** Receives haptic cadence events (zone entry, under-pace warning). */
    @Volatile
    var cadenceEventListener: ((CadenceEvent) -> Unit)? = null

    private val _state = MutableStateFlow(buildState(nowMs = 0L))
    val state: StateFlow<LiveWorkoutState> = _state.asStateFlow()

    @Synchronized
    fun startWalk(nowMs: Long) {
        phase = WorkoutPhase.ACTIVE
        recoveryPaused = false
        accumulatedActiveMs = 0L
        activeSegmentStartMs = nowMs
        totalActiveDistanceMeters = 0.0
        totalActiveSteps = 0L
        currentHrBpm = 0
        activeHrSum = 0L
        activeHrCount = 0L
        avgHrBpm = 0
        lastStepBatchMs = nowMs
        cadenceEngine.start(nowMs)
        recoveryStateMachine.reset()
        _state.value = buildState(nowMs)
    }

    @Synchronized
    fun updateCadenceZones(zones: CadenceZones, nowMs: Long) {
        cadenceEngine.updateZones(zones, nowMs)
        _state.value = _state.value.copy(cadence = cadenceEngine.snapshot)
    }

    @Synchronized
    fun pause(nowMs: Long) {
        when (phase) {
            WorkoutPhase.ACTIVE -> {
                accumulatedActiveMs = currentActiveMs(nowMs)
                activeSegmentStartMs = null
                phase = WorkoutPhase.PAUSED
                cadenceEngine.setManualPause(true, nowMs)
                _state.value = buildState(nowMs)
            }
            WorkoutPhase.RECOVERING -> {
                if (!recoveryPaused) {
                    recoveryPaused = true
                    recoveryStateMachine.pause(nowMs)
                    _state.value = buildState(nowMs)
                }
            }
            WorkoutPhase.IDLE, WorkoutPhase.PAUSED, WorkoutPhase.COMPLETED -> Unit
        }
    }

    @Synchronized
    fun resume(nowMs: Long) {
        when (phase) {
            WorkoutPhase.PAUSED -> {
                activeSegmentStartMs = nowMs
                phase = WorkoutPhase.ACTIVE
                lastStepBatchMs = nowMs
                cadenceEngine.setManualPause(false, nowMs)
                _state.value = buildState(nowMs)
            }
            WorkoutPhase.RECOVERING -> {
                if (recoveryPaused) {
                    recoveryPaused = false
                    recoveryStateMachine.resume(nowMs)
                    _state.value = buildState(nowMs)
                }
            }
            WorkoutPhase.IDLE, WorkoutPhase.ACTIVE, WorkoutPhase.COMPLETED -> Unit
        }
    }

    @Synchronized
    fun endWalkToRecovery(nowMs: Long) {
        if (phase == WorkoutPhase.COMPLETED) return
        if (phase == WorkoutPhase.ACTIVE) {
            accumulatedActiveMs = currentActiveMs(nowMs)
            activeSegmentStartMs = null
        }
        phase = WorkoutPhase.RECOVERING
        recoveryPaused = false
        cadenceEngine.stop(nowMs)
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
                cadenceEngine.onHeartRate(hrBpm, nowMs)
                _state.value = buildState(nowMs)
            }
            WorkoutPhase.RECOVERING -> {
                currentHrBpm = hrBpm
                if (!recoveryPaused) {
                    recoveryStateMachine.onHeartRateSample(hrBpm, nowMs)
                }
                _state.value = buildState(nowMs)
            }
            WorkoutPhase.IDLE, WorkoutPhase.PAUSED, WorkoutPhase.COMPLETED -> Unit
        }
    }

    @Synchronized
    fun onStepsPerMinute(spm: Double, sampleTimeMs: Long, nowMs: Long) {
        if (phase != WorkoutPhase.ACTIVE) return
        val events = cadenceEngine.onStepsPerMinute(spm, sampleTimeMs, nowMs)
        _state.value = buildState(nowMs)
        val listener = cadenceEventListener
        if (listener != null) events.forEach(listener)
    }

    @Synchronized
    fun onStepInterval(steps: Long, startMs: Long, endMs: Long, nowMs: Long) {
        if (phase != WorkoutPhase.ACTIVE || steps <= 0L) return
        cadenceEngine.onSteps(steps, startMs, endMs)
        lastStepBatchMs = maxOf(lastStepBatchMs ?: endMs, endMs)
        _state.value = buildState(nowMs)
    }

    /**
     * Advances the step-batch baseline timestamp when a cumulative [STEPS_TOTAL] update is
     * delivered with zero new steps (initial baseline or an idle interval), so the next walking
     * batch is not stretched across an idle gap into an artificially low SPM.
     */
    @Synchronized
    fun onStepBaselineObserved(nowMs: Long) {
        if (phase != WorkoutPhase.ACTIVE) return
        lastStepBatchMs = nowMs
    }

    @Synchronized
    fun onActiveDelta(
        deltaDistanceMeters: Double,
        deltaSteps: Long,
        nowMs: Long,
        feedCadenceSteps: Boolean = true,
    ) {
        if (phase != WorkoutPhase.ACTIVE) return
        if (deltaDistanceMeters > 0.0) {
            totalActiveDistanceMeters += deltaDistanceMeters
        }
        if (deltaSteps > 0L) {
            totalActiveSteps += deltaSteps
            if (feedCadenceSteps) {
                cadenceEngine.onSteps(deltaSteps, lastStepBatchMs ?: nowMs, nowMs)
            }
            lastStepBatchMs = nowMs
        }
        _state.value = buildState(nowMs)
    }

    @Synchronized
    fun onTick(nowMs: Long) {
        when (phase) {
            WorkoutPhase.ACTIVE -> {
                val events = cadenceEngine.tick(nowMs)
                _state.value = buildState(nowMs)
                val listener = cadenceEventListener
                if (listener != null) events.forEach(listener)
            }
            WorkoutPhase.RECOVERING -> {
                if (!recoveryPaused) {
                    recoveryStateMachine.onTick(nowMs)
                }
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
        recoveryPaused = false
        cadenceEngine.stop(nowMs)
        recoveryStateMachine.reset()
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
        val recoverySnap = recoveryStateMachine.snapshot(
            nowMs = if (phase == WorkoutPhase.RECOVERING && !recoveryPaused) nowMs else null,
        )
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
            recoveryPaused = recoveryPaused,
            cadence = cadenceEngine.snapshot,
        )
    }

    companion object {
        const val METERS_PER_MILE = 1609.344
    }
}
