package com.harpaz.pulsestride.tile

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.LayoutElementBuilders
import com.harpaz.pulsestride.cadence.CadenceSnapshot
import com.harpaz.pulsestride.cadence.CadenceStatus
import com.harpaz.pulsestride.cadence.CadenceZone
import com.harpaz.pulsestride.health.WorkoutSessionAccumulator
import com.harpaz.pulsestride.model.LiveWorkoutState
import com.harpaz.pulsestride.model.WorkoutPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CadenceTileSyncTest {

    @Test
    fun `zero-step baseline observation prevents stretching next walking batch across idle gap`() {
        val acc = WorkoutSessionAccumulator()
        acc.startWalk(0L)
        // Simulate 20s idle/baseline before walking starts, with WHS reporting 0 delta at 20s.
        for (sec in 1..20) acc.onTick(sec * 1000L)
        acc.onStepBaselineObserved(20_000L)

        // Walk 10s at ~108 SPM (18 steps between 20s and 30s).
        acc.onActiveDelta(deltaDistanceMeters = 12.0, deltaSteps = 18L, nowMs = 30_000L)
        acc.onTick(30_000L)
        acc.onActiveDelta(deltaDistanceMeters = 2.0, deltaSteps = 2L, nowMs = 31_000L)
        acc.onTick(31_000L)

        val spm = acc.state.value.cadence.spm!!
        // Previously stretched 18 steps over 30s = 36 SPM; now reflects real ~108 SPM.
        assertTrue("spm=$spm should reflect ~108 SPM, not ~36 SPM", spm in 95..118)
    }

    @Test
    fun `hardware step intervals feed exact span without double-counting total steps`() {
        val acc = WorkoutSessionAccumulator()
        acc.startWalk(0L)
        for (sec in 1..25) acc.onTick(sec * 1000L)

        // Exact interval [25s, 35s] with 19 steps (~114 SPM), plus cumulative delta of 19.
        acc.onStepInterval(steps = 19L, startMs = 25_000L, endMs = 35_000L, nowMs = 35_000L)
        acc.onActiveDelta(deltaDistanceMeters = 14.0, deltaSteps = 19L, nowMs = 35_000L, feedCadenceSteps = false)
        acc.onTick(35_000L)
        acc.onStepInterval(steps = 2L, startMs = 35_000L, endMs = 36_000L, nowMs = 36_000L)
        acc.onActiveDelta(deltaDistanceMeters = 1.5, deltaSteps = 2L, nowMs = 36_000L, feedCadenceSteps = false)
        acc.onTick(36_000L)

        val state = acc.state.value
        assertEquals(35, state.avgCadenceSpm) // 21 steps over 36s = 35 avg SPM (not doubled to 70)
        assertTrue("live spm=${state.cadence.spm}", state.cadence.spm!! in 100..120)
    }

    @Test
    fun `platform steps per minute immediately updates LiveWorkoutState and tile model`() {
        val acc = WorkoutSessionAccumulator()
        acc.startWalk(0L)
        acc.onStepsPerMinute(spm = 112.0, sampleTimeMs = 5_000L, nowMs = 5_000L)

        val model = CadenceTileModel.from(acc.state.value)
        assertEquals(CadenceTileModel.Mode.LIVE, model.mode)
        assertEquals("112", model.spmText)
        assertEquals(112, model.needleSpm)
        assertEquals(CadenceZone.OPTIMAL, model.zone)
    }

    @Test
    fun `tile layout preserves PR 3 battery fix - idle has no dynamic heart rate binding while live does`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val deviceParams = DeviceParameters.Builder()
            .setScreenWidthDp(227)
            .setScreenHeightDp(227)
            .build()

        val idleLayout = CadenceTileLayout.build(context, CadenceTileModel.from(null), deviceParams)
        assertFalse(
            "IDLE tile must not bind PlatformHealthSources.heartRateBpm()",
            containsDynamicText(idleLayout),
        )

        val activeState = sampleState(
            phase = WorkoutPhase.ACTIVE,
            avgCadenceSpm = 110,
            cadence = CadenceSnapshot(
                status = CadenceStatus.LIVE,
                spm = 112,
                zone = CadenceZone.OPTIMAL,
                inZonePercent = 92,
                countedSeconds = 120,
                inZoneSeconds = 110,
                bpm = 104,
            ),
        )
        val liveLayout = CadenceTileLayout.build(context, CadenceTileModel.from(activeState), deviceParams)
        assertTrue(
            "LIVE tile should bind PlatformHealthSources.heartRateBpm()",
            containsDynamicText(liveLayout),
        )
    }

    @Test
    fun `tile updater stays quiet when idle, updates every 2s when visible, and throttles to 10s when hidden`() {
        var nowMs = 1_000L
        var visible = false
        var requests = 0
        val updater = CadenceTileUpdater(
            requestUpdate = { requests++ },
            clockMs = { nowMs },
            isTileVisible = { visible },
        )

        val idle = sampleState(phase = WorkoutPhase.IDLE)
        updater.onState(idle)
        assertEquals(1, requests) // initial key transition

        // Repeated idle emissions over minutes must produce zero extra tile requests.
        nowMs += 60_000L
        updater.onState(idle)
        nowMs += 60_000L
        updater.onState(idle)
        assertEquals(1, requests)

        // Transition to ACTIVE/LIVE requests immediately.
        fun liveState(spm: Int) = sampleState(
            phase = WorkoutPhase.ACTIVE,
            avgCadenceSpm = 110,
            cadence = CadenceSnapshot(
                status = CadenceStatus.LIVE,
                spm = spm,
                zone = CadenceZone.OPTIMAL,
                inZonePercent = 90,
                countedSeconds = 60,
                inZoneSeconds = 54,
                bpm = 104,
            ),
        )
        updater.onState(liveState(110))
        assertEquals(2, requests)

        // Hidden tile: same zone, changed SPM waits 10s.
        nowMs += 5_000L
        updater.onState(liveState(112))
        assertEquals(2, requests)
        nowMs += 5_000L
        updater.onState(liveState(113))
        assertEquals(3, requests)

        // Visible tile: changed SPM refreshes every 2s; unchanged values skip requests.
        visible = true
        nowMs += 2_000L
        updater.onState(liveState(113)) // unchanged
        assertEquals(3, requests)
        updater.onState(liveState(115)) // changed after 2s
        assertEquals(4, requests)
    }

    private fun sampleState(
        phase: WorkoutPhase,
        avgCadenceSpm: Int = 0,
        cadence: CadenceSnapshot = CadenceSnapshot(),
    ) = LiveWorkoutState(
        phase = phase,
        activeDurationSec = 60L,
        distanceMiles = 0.1,
        currentHrBpm = cadence.bpm ?: 0,
        avgHrBpm = cadence.bpm ?: 0,
        avgCadenceSpm = avgCadenceSpm,
        recoveryElapsedSec = 0L,
        consecutiveAtTargetSec = 0,
        targetRestBpm = 75,
        recoveryMet = false,
        cadence = cadence,
    )

    private fun containsDynamicText(element: LayoutElementBuilders.LayoutElement): Boolean =
        when (element) {
            is LayoutElementBuilders.Text -> element.text?.dynamicValue != null
            is LayoutElementBuilders.Box -> element.contents.any { containsDynamicText(it) }
            is LayoutElementBuilders.Column -> element.contents.any { containsDynamicText(it) }
            is LayoutElementBuilders.Row -> element.contents.any { containsDynamicText(it) }
            else -> false
        }
}
