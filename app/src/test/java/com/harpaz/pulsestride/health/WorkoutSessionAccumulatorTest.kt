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
}
