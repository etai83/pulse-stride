package com.harpaz.pulsestride.health

import com.harpaz.pulsestride.cadence.CadenceEvent
import com.harpaz.pulsestride.cadence.CadenceZones
import com.harpaz.pulsestride.model.LiveWorkoutState
import com.harpaz.pulsestride.model.SettingsRepository
import com.harpaz.pulsestride.model.WorkoutTracker
import kotlinx.coroutines.flow.StateFlow

/**
 * Controllable [WorkoutTracker] for headless Wear emulator runs and tests.
 * Requires no physical sensors or Health Services daemon.
 */
class FakeWorkoutTracker(
    initialTargetBpm: Int = SettingsRepository.DEFAULT_TARGET_BPM,
    initialTimeMs: Long = 0L,
) : WorkoutTracker {

    private val accumulator = WorkoutSessionAccumulator(initialTargetBpm)
    private var nowMs: Long = initialTimeMs

    override val state: StateFlow<LiveWorkoutState> = accumulator.state

    override suspend fun startWalk() {
        accumulator.startWalk(nowMs)
    }

    override suspend fun pause() {
        accumulator.pause(nowMs)
    }

    override suspend fun resume() {
        accumulator.resume(nowMs)
    }

    override suspend fun endWalkToRecovery() {
        accumulator.endWalkToRecovery(nowMs)
    }

    fun setCadenceEventListener(listener: ((CadenceEvent) -> Unit)?) {
        accumulator.cadenceEventListener = listener
    }

    override suspend fun updateCadenceZones(zones: CadenceZones) {
        accumulator.updateCadenceZones(zones, nowMs)
    }

    override suspend fun updateTargetBpm(bpm: Int) {
        accumulator.updateTargetBpm(bpm)
    }

    override suspend fun finish() {
        accumulator.finish(nowMs)
    }

    fun advanceTimeMs(deltaMs: Long) {
        if (deltaMs > 0L) {
            nowMs += deltaMs
        }
        accumulator.onTick(nowMs)
    }

    fun emitHeartRate(bpm: Int) {
        accumulator.onHeartRate(bpm, nowMs)
    }

    fun addSteps(steps: Long) {
        accumulator.onActiveDelta(deltaDistanceMeters = 0.0, deltaSteps = steps, nowMs = nowMs)
    }

    fun addDistanceMeters(meters: Double) {
        accumulator.onActiveDelta(deltaDistanceMeters = meters, deltaSteps = 0L, nowMs = nowMs)
    }

    fun addDistanceMiles(miles: Double) {
        addDistanceMeters(miles * WorkoutSessionAccumulator.METERS_PER_MILE)
    }
}
