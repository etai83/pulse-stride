package com.harpaz.pulsestride.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecoveryStateMachineTest {

    @Test
    fun `single sample at or below target does not meet recovery`() {
        val sm = RecoveryStateMachine(initialTargetBpm = 75)
        sm.start(nowMs = 10_000L)

        val snap = sm.onHeartRateSample(hrBpm = 72, timestampMs = 10_000L)

        assertFalse(snap.recoveryMet)
        assertEquals(0, snap.consecutiveAtTargetSec)
    }

    @Test
    fun `under target for 2_9 seconds does not meet recovery`() {
        val sm = RecoveryStateMachine(initialTargetBpm = 75)
        sm.start(nowMs = 1_000L)

        sm.onHeartRateSample(hrBpm = 74, timestampMs = 1_000L)
        val snap = sm.onHeartRateSample(hrBpm = 70, timestampMs = 3_900L)

        assertFalse(snap.recoveryMet)
        assertEquals(2, snap.consecutiveAtTargetSec)
    }

    @Test
    fun `at or under target for 3_0 seconds meets recovery`() {
        val sm = RecoveryStateMachine(initialTargetBpm = 75)
        sm.start(nowMs = 1_000L)

        sm.onHeartRateSample(hrBpm = 75, timestampMs = 1_000L)
        val before = sm.onHeartRateSample(hrBpm = 74, timestampMs = 3_999L)
        assertFalse(before.recoveryMet)

        val met = sm.onHeartRateSample(hrBpm = 75, timestampMs = 4_000L)
        assertTrue(met.recoveryMet)
        assertEquals(3, met.consecutiveAtTargetSec)
    }

    @Test
    fun `spike above target resets consecutive streak`() {
        val sm = RecoveryStateMachine(initialTargetBpm = 75)
        sm.start(nowMs = 0L)

        sm.onHeartRateSample(hrBpm = 70, timestampMs = 0L)
        val atTwoSec = sm.onHeartRateSample(hrBpm = 70, timestampMs = 2_000L)
        assertEquals(2, atTwoSec.consecutiveAtTargetSec)
        assertFalse(atTwoSec.recoveryMet)

        // Spike above target resets streak
        val spike = sm.onHeartRateSample(hrBpm = 76, timestampMs = 2_500L)
        assertEquals(0, spike.consecutiveAtTargetSec)
        assertFalse(spike.recoveryMet)

        // 2.9s after new streak starts is still not met
        sm.onHeartRateSample(hrBpm = 72, timestampMs = 3_000L)
        val atTwoNine = sm.onHeartRateSample(hrBpm = 72, timestampMs = 5_900L)
        assertFalse(atTwoNine.recoveryMet)
        assertEquals(2, atTwoNine.consecutiveAtTargetSec)

        // 3.0s after new streak starts meets recovery
        val met = sm.onHeartRateSample(hrBpm = 72, timestampMs = 6_000L)
        assertTrue(met.recoveryMet)
        assertEquals(3, met.consecutiveAtTargetSec)
    }

    @Test
    fun `updateTargetBpm clamps to 50_110 and applies live`() {
        val sm = RecoveryStateMachine(initialTargetBpm = 75)
        sm.start(nowMs = 0L)

        assertEquals(50, sm.updateTargetBpm(30).targetRestBpm)
        assertEquals(110, sm.updateTargetBpm(150).targetRestBpm)

        sm.updateTargetBpm(80)
        sm.onHeartRateSample(hrBpm = 78, timestampMs = 1_000L)
        sm.onHeartRateSample(hrBpm = 78, timestampMs = 3_000L)
        assertEquals(2, sm.snapshot().consecutiveAtTargetSec)

        // Lowering target below current HR (78) resets streak
        val lowered = sm.updateTargetBpm(70)
        assertEquals(70, lowered.targetRestBpm)
        assertEquals(0, lowered.consecutiveAtTargetSec)
        assertFalse(lowered.recoveryMet)
    }

    @Test
    fun `reset clears recoveryMet and elapsed time while preserving targetRestBpm`() {
        val sm = RecoveryStateMachine(initialTargetBpm = 82)
        sm.start(nowMs = 1_000L)
        sm.onHeartRateSample(hrBpm = 70, timestampMs = 1_000L)
        sm.onHeartRateSample(hrBpm = 70, timestampMs = 5_000L)
        assertTrue(sm.snapshot(nowMs = 5_000L).recoveryMet)
        assertEquals(4L, sm.snapshot(nowMs = 5_000L).recoveryElapsedSec)

        sm.reset()
        val afterReset = sm.snapshot(nowMs = 10_000L)
        assertFalse(afterReset.recoveryMet)
        assertEquals(0L, afterReset.recoveryElapsedSec)
        assertEquals(0, afterReset.consecutiveAtTargetSec)
        assertEquals(82, afterReset.targetRestBpm)
    }
}
