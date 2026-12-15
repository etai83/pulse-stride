package com.harpaz.pulsestride.debug

import com.harpaz.pulsestride.cadence.CadenceEvent
import com.harpaz.pulsestride.cadence.CadenceZones
import com.harpaz.pulsestride.health.FakeWorkoutTracker
import com.harpaz.pulsestride.model.LiveWorkoutState
import com.harpaz.pulsestride.model.SettingsRepository
import com.harpaz.pulsestride.model.WorkoutTracker
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/**
 * DEBUG-ONLY [WorkoutTracker] that replays [WalkReplayFixture] step + heart-rate series
 * through [FakeWorkoutTracker] and [com.harpaz.pulsestride.health.WorkoutSessionAccumulator].
 *
 * Supports both synchronous deterministic playback (for unit tests) and paced coroutine
 * playback (for live UI + Wear OS tile verification on `emulator-5554`).
 */
class ReplayWorkoutTracker(
    initialTargetBpm: Int = SettingsRepository.DEFAULT_TARGET_BPM,
    initialTimeMs: Long = 1_000L,
) : WorkoutTracker {

    private var fake = FakeWorkoutTracker(
        initialTargetBpm = initialTargetBpm,
        initialTimeMs = initialTimeMs,
    )
    private var cadenceListener: ((CadenceEvent) -> Unit)? = null

    override val state: StateFlow<LiveWorkoutState>
        get() = fake.state

    fun setCadenceEventListener(listener: ((CadenceEvent) -> Unit)?) {
        cadenceListener = listener
        fake.setCadenceEventListener(listener)
    }

    override suspend fun startWalk() {
        fake.startWalk()
    }

    override suspend fun pause() {
        fake.pause()
    }

    override suspend fun resume() {
        fake.resume()
    }

    override suspend fun endWalkToRecovery() {
        fake.endWalkToRecovery()
    }

    override suspend fun updateCadenceZones(zones: CadenceZones) {
        fake.updateCadenceZones(zones)
    }

    override suspend fun updateTargetBpm(bpm: Int) {
        fake.updateTargetBpm(bpm)
    }

    override suspend fun finish() {
        fake.finish()
    }

    /** Advances [idleSeconds] with zero steps so [com.harpaz.pulsestride.cadence.CadenceEngine] auto-pauses (>5s). */
    fun triggerAutoPause(idleSeconds: Int = 6) {
        repeat(idleSeconds) {
            fake.advanceTimeMs(1_000L)
        }
    }

    /** Feeds [seconds] of low HR (<= targetRestBpm) during recovery so `recoveryMet` becomes true. */
    fun completeRecovery(hrBpm: Int = 74, seconds: Int = 4) {
        repeat(seconds) {
            fake.advanceTimeMs(1_000L)
            fake.emitHeartRate(hrBpm)
        }
    }

    /**
     * Plays [fixture] synchronously with zero wall-clock delay.
     * Ideal for deterministic unit/integration tests.
     */
    suspend fun playFixtureSync(
        fixture: WalkReplayFixture,
        stopBeforeRecovery: Boolean = false,
        onFrame: (ReplayFrame, LiveWorkoutState) -> Unit = { _, _ -> },
    ) {
        fake.updateTargetBpm(fixture.targetRestBpm)
        fake.startWalk()

        for (frame in fixture.frames) {
            if (stopBeforeRecovery && frame.action == ReplayAction.END_TO_RECOVERY) {
                break
            }
            applyFrame(frame)
            onFrame(frame, fake.state.value)
        }
    }

    /**
     * Plays [fixture] over wall-clock time at [speedMultiplier]x speed on `emulator-5554`.
     */
    suspend fun playFixtureAsync(
        fixture: WalkReplayFixture,
        speedMultiplier: Int = 2,
        stopBeforeRecovery: Boolean = false,
        onSaveRequested: (suspend (LiveWorkoutState) -> Unit)? = null,
        onFrame: (ReplayFrame, LiveWorkoutState) -> Unit = { _, _ -> },
    ) {
        val stepDelayMs = (1_000L / speedMultiplier.coerceIn(1, 20)).coerceAtLeast(50L)
        fake.updateTargetBpm(fixture.targetRestBpm)
        fake.startWalk()

        for (frame in fixture.frames) {
            if (stopBeforeRecovery && frame.action == ReplayAction.END_TO_RECOVERY) {
                break
            }
            delay(stepDelayMs)
            applyFrame(frame, onSaveRequested)
            onFrame(frame, fake.state.value)
        }
    }

    private suspend fun applyFrame(
        frame: ReplayFrame,
        onSaveRequested: (suspend (LiveWorkoutState) -> Unit)? = null,
    ) {
        when (frame.action) {
            ReplayAction.PAUSE -> {
                fake.advanceTimeMs(1_000L)
                fake.pause()
            }
            ReplayAction.RESUME -> {
                fake.advanceTimeMs(1_000L)
                fake.resume()
            }
            ReplayAction.END_TO_RECOVERY -> {
                fake.advanceTimeMs(1_000L)
                fake.endWalkToRecovery()
            }
            ReplayAction.SAVE_AND_FINISH -> {
                onSaveRequested?.invoke(fake.state.value)
                fake.finish()
            }
            null -> {
                fake.advanceTimeMs(1_000L)
                if (frame.deltaDistanceMeters > 0.0) {
                    fake.addDistanceMeters(frame.deltaDistanceMeters)
                }
                if (frame.deltaSteps > 0L) {
                    fake.addSteps(frame.deltaSteps)
                }
                if (frame.hrBpm > 0) {
                    fake.emitHeartRate(frame.hrBpm)
                }
                // Re-tick at the same timestamp so CadenceEngine & RecoveryStateMachine
                // immediately reflect the newly ingested steps/HR for this frame.
                fake.advanceTimeMs(0L)
            }
        }
    }
}
