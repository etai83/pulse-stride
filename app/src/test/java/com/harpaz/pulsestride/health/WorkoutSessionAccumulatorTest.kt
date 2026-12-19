package com.harpaz.pulsestride.health

import com.harpaz.pulsestride.model.WorkoutPhase
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutSessionAccumulatorTest {

    @Test
    fun `paused time and samples do not enter activeDurationSec or averages`() = runTest {
        val tracker = FakeWorkoutTracker(initialTargetBpm = 75, initialTimeMs = 0L)
        tracker.startWalk()

        tracker.emitHeartRate(120)
        tracker.addSteps(120)
        tracker.addDistanceMiles(0.25)
        tracker.advanceTimeMs(60_000L) // 60s active

        tracker.pause()
        assertEquals(WorkoutPhase.PAUSED, tracker.state.value.phase)

        // During pause: advance 120s, emit HR/steps/distance -> must be ignored/frozen
        tracker.advanceTimeMs(120_000L)
        tracker.emitHeartRate(180)
        tracker.addSteps(500)
        tracker.addDistanceMiles(1.0)

        val pausedState = tracker.state.value
        assertEquals(60L, pausedState.activeDurationSec)
        assertEquals(120, pausedState.avgHrBpm)
        assertEquals(120, pausedState.avgCadenceSpm)
        assertEquals(0.25, pausedState.distanceMiles, 1e-6)

        tracker.resume()
        assertEquals(WorkoutPhase.ACTIVE, tracker.state.value.phase)
        tracker.emitHeartRate(140)
        tracker.addSteps(120)
        tracker.advanceTimeMs(60_000L) // total 120s active

        val resumedState = tracker.state.value
        assertEquals(120L, resumedState.activeDurationSec)
        assertEquals(130, resumedState.avgHrBpm) // (120 + 140) / 2
        assertEquals(120, resumedState.avgCadenceSpm) // 240 steps / 2 min
    }

    @Test
    fun `cadence is zero when activeDurationSec is zero`() = runTest {
        val tracker = FakeWorkoutTracker()
        tracker.startWalk()
        tracker.addSteps(10)

        assertEquals(0L, tracker.state.value.activeDurationSec)
        assertEquals(0, tracker.state.value.avgCadenceSpm)
    }

    @Test
    fun `endWalkToRecovery freezes walk metrics and tracks recovery`() = runTest {
        val tracker = FakeWorkoutTracker(initialTargetBpm = 75, initialTimeMs = 0L)
        tracker.startWalk()
        tracker.emitHeartRate(130)
        tracker.addSteps(100)
        tracker.addDistanceMiles(0.5)
        tracker.advanceTimeMs(60_000L)

        tracker.endWalkToRecovery()
        assertEquals(WorkoutPhase.RECOVERING, tracker.state.value.phase)

        // Attempt to add steps/distance during recovery -> frozen
        tracker.addSteps(50)
        tracker.addDistanceMiles(0.2)
        tracker.emitHeartRate(72)
        tracker.advanceTimeMs(2_900L)
        tracker.emitHeartRate(72)
        assertFalse(tracker.state.value.recoveryMet)

        tracker.advanceTimeMs(100L)
        tracker.emitHeartRate(72)
        val recovered = tracker.state.value
        assertTrue(recovered.recoveryMet)
        assertEquals(60L, recovered.activeDurationSec)
        assertEquals(0.5, recovered.distanceMiles, 1e-6)
        assertEquals(130, recovered.avgHrBpm)
        assertEquals(100, recovered.avgCadenceSpm)

        tracker.finish()
        assertEquals(WorkoutPhase.COMPLETED, tracker.state.value.phase)
    }

    @Test
    fun `pause during recovery freezes elapsed time across time advance then resume continues`() = runTest {
        val tracker = FakeWorkoutTracker(initialTargetBpm = 75, initialTimeMs = 0L)
        tracker.startWalk()
        tracker.advanceTimeMs(30_000L)

        tracker.endWalkToRecovery()
        assertEquals(WorkoutPhase.RECOVERING, tracker.state.value.phase)
        assertFalse(tracker.state.value.recoveryPaused)

        tracker.advanceTimeMs(5_000L)
        assertEquals(5L, tracker.state.value.recoveryElapsedSec)

        tracker.pause()
        assertEquals(WorkoutPhase.RECOVERING, tracker.state.value.phase)
        assertTrue(tracker.state.value.recoveryPaused)

        // Advance time and emit target HR while recoveryPaused:
        // live bpm updates, but elapsedSec, streak, and recoveryMet remain frozen.
        tracker.advanceTimeMs(10_000L)
        tracker.emitHeartRate(70)
        tracker.advanceTimeMs(4_000L)
        tracker.emitHeartRate(70)

        val pausedRecovery = tracker.state.value
        assertEquals(70, pausedRecovery.currentHrBpm)
        assertEquals(5L, pausedRecovery.recoveryElapsedSec)
        assertEquals(0, pausedRecovery.consecutiveAtTargetSec)
        assertFalse(pausedRecovery.recoveryMet)

        tracker.resume()
        assertEquals(WorkoutPhase.RECOVERING, tracker.state.value.phase)
        assertFalse(tracker.state.value.recoveryPaused)
        assertEquals(5L, tracker.state.value.recoveryElapsedSec)

        tracker.emitHeartRate(70)
        tracker.advanceTimeMs(3_000L)
        tracker.emitHeartRate(70)

        val resumedRecovery = tracker.state.value
        assertEquals(8L, resumedRecovery.recoveryElapsedSec)
        assertTrue(resumedRecovery.recoveryMet)
    }

    @Test
    fun `replay from RECOVERING resets recovery elapsed and recoveryMet without changing walk metrics`() = runTest {
        val tracker = FakeWorkoutTracker(initialTargetBpm = 75, initialTimeMs = 0L)
        tracker.startWalk()
        tracker.emitHeartRate(140)
        tracker.addSteps(180)
        tracker.addDistanceMiles(0.75)
        tracker.advanceTimeMs(90_000L)

        tracker.endWalkToRecovery()
        tracker.emitHeartRate(70)
        tracker.advanceTimeMs(4_000L)
        tracker.emitHeartRate(70)
        assertTrue(tracker.state.value.recoveryMet)
        assertEquals(4L, tracker.state.value.recoveryElapsedSec)

        // Replay via endWalkToRecovery() while already RECOVERING
        tracker.endWalkToRecovery()
        val replayed = tracker.state.value
        assertEquals(WorkoutPhase.RECOVERING, replayed.phase)
        assertFalse(replayed.recoveryPaused)
        assertFalse(replayed.recoveryMet)
        assertEquals(0L, replayed.recoveryElapsedSec)
        assertEquals(0, replayed.consecutiveAtTargetSec)
        assertEquals(90L, replayed.activeDurationSec)
        assertEquals(0.75, replayed.distanceMiles, 1e-6)
        assertEquals(140, replayed.avgHrBpm)
        assertEquals(120, replayed.avgCadenceSpm)
    }

    @Test
    fun `finish clears recoveryMet so post-save navigation cannot loop back to summary`() = runTest {
        val tracker = FakeWorkoutTracker(initialTargetBpm = 75, initialTimeMs = 0L)
        tracker.startWalk()
        tracker.emitHeartRate(130)
        tracker.addSteps(120)
        tracker.advanceTimeMs(60_000L)

        tracker.endWalkToRecovery()
        tracker.emitHeartRate(70)
        tracker.advanceTimeMs(3_500L)
        tracker.emitHeartRate(70)
        assertTrue(tracker.state.value.recoveryMet)

        tracker.finish()
        val finished = tracker.state.value
        assertEquals(WorkoutPhase.COMPLETED, finished.phase)
        assertFalse(finished.recoveryMet)
        assertEquals(0L, finished.recoveryElapsedSec)
        assertEquals(0, finished.consecutiveAtTargetSec)
    }

    @Test
    fun `starting a second walk after finish resets all walk and recovery state cleanly`() = runTest {
        val tracker = FakeWorkoutTracker(initialTargetBpm = 75, initialTimeMs = 0L)
        tracker.startWalk()
        tracker.emitHeartRate(130)
        tracker.addSteps(120)
        tracker.addDistanceMiles(0.5)
        tracker.advanceTimeMs(60_000L)
        tracker.endWalkToRecovery()
        tracker.emitHeartRate(70)
        tracker.advanceTimeMs(4_000L)
        tracker.emitHeartRate(70)
        assertTrue(tracker.state.value.recoveryMet)
        tracker.finish()

        // Start a brand-new walk in the same process
        tracker.advanceTimeMs(10_000L)
        tracker.startWalk()
        val secondWalkStart = tracker.state.value
        assertEquals(WorkoutPhase.ACTIVE, secondWalkStart.phase)
        assertFalse(secondWalkStart.recoveryMet)
        assertEquals(0L, secondWalkStart.activeDurationSec)
        assertEquals(0.0, secondWalkStart.distanceMiles, 1e-6)
        assertEquals(0, secondWalkStart.avgHrBpm)
        assertEquals(0, secondWalkStart.avgCadenceSpm)
        assertEquals(0L, secondWalkStart.recoveryElapsedSec)

        tracker.emitHeartRate(125)
        tracker.addSteps(110)
        tracker.advanceTimeMs(60_000L)
        tracker.endWalkToRecovery()
        assertFalse(tracker.state.value.recoveryMet)
        tracker.emitHeartRate(72)
        tracker.advanceTimeMs(3_000L)
        tracker.emitHeartRate(72)
        assertTrue(tracker.state.value.recoveryMet)
    }
}
