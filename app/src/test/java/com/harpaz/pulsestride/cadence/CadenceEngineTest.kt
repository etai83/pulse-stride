package com.harpaz.pulsestride.cadence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CadenceEngineTest {

    /** Feeds a steady cadence: one batch per second, then ticks. Returns all events. */
    private fun CadenceEngine.walk(fromMs: Long, seconds: Int, spm: Int): List<CadenceEvent> {
        val events = mutableListOf<CadenceEvent>()
        var stepsCarry = 0.0
        for (s in 1..seconds) {
            val t = fromMs + s * 1000L
            stepsCarry += spm / 60.0
            val n = stepsCarry.toLong()
            stepsCarry -= n
            onSteps(n, t - 1000L, t)
            events += tick(t)
        }
        return events
    }

    @Test
    fun `starts acquiring with no spm`() {
        val e = CadenceEngine()
        e.start(0L)
        e.tick(1000L)
        assertEquals(CadenceStatus.ACQUIRING, e.snapshot.status)
        assertNull(e.snapshot.spm)
        assertNull(e.snapshot.bpm)
    }

    @Test
    fun `idle before start`() {
        val e = CadenceEngine()
        assertEquals(CadenceStatus.IDLE, e.snapshot.status)
        assertTrue(e.tick(1000L).isEmpty())
    }

    @Test
    fun `steady 120 spm converges to 120 and optimal zone`() {
        val e = CadenceEngine()
        e.start(0L)
        e.walk(0L, 20, 120)
        assertEquals(CadenceStatus.LIVE, e.snapshot.status)
        val spm = e.snapshot.spm!!
        assertTrue("spm=$spm", spm in 117..123)
        assertEquals(CadenceZone.OPTIMAL, e.snapshot.zone)
    }

    @Test
    fun `smoothing is 0_7 new plus 0_3 previous`() {
        val e = CadenceEngine()
        e.start(0L)
        // 11 steps exactly 0.5s apart within the window = 120 spm instantaneous.
        e.onSteps(10, 0L, 5000L)
        e.tick(5000L)
        // previous rolling 0 -> 0.7 * 120 = 84
        assertEquals(84, e.snapshot.spm)
        e.onSteps(2, 5000L, 6000L)
        e.tick(6000L)
        // window now has steps at 500..6000 = 12 steps over 5.5s -> 120 spm; 0.7*120 + 0.3*84 = 109.2
        assertEquals(109, e.snapshot.spm)
    }

    @Test
    fun `outliers above 220 are discarded`() {
        val e = CadenceEngine()
        e.start(0L)
        e.walk(0L, 15, 110)
        val before = e.snapshot.spm!!
        // 300 steps in one second = 18000 spm artifact
        e.onSteps(300, 15_000L, 16_000L)
        e.tick(16_000L)
        assertEquals(before, e.snapshot.spm)
    }

    @Test
    fun `zero clamp after 3s without steps and auto pause after 5s`() {
        val e = CadenceEngine()
        e.start(0L)
        e.walk(0L, 10, 110)
        e.tick(12_000L)
        assertEquals(CadenceStatus.LIVE, e.snapshot.status)
        assertTrue(e.snapshot.spm!! > 0)
        e.tick(13_000L) // 3s since last step
        assertEquals(0, e.snapshot.spm)
        assertEquals(CadenceStatus.LIVE, e.snapshot.status)
        e.tick(15_000L)
        assertEquals(CadenceStatus.LIVE, e.snapshot.status) // exactly 5s
        e.tick(16_000L)
        assertEquals(CadenceStatus.PAUSED, e.snapshot.status)
        assertEquals(0, e.snapshot.spm)
    }

    @Test
    fun `auto paused seconds are excluded from in zone percent`() {
        val e = CadenceEngine()
        e.start(0L)
        e.walk(0L, 30, 110)
        val counted = e.snapshot.countedSeconds
        for (t in 31..90) e.tick(t * 1000L) // stand still for a minute
        // only the first 5s after the last step are still counted (before auto-pause)
        assertTrue(e.snapshot.countedSeconds <= counted + 5)
    }

    @Test
    fun `in zone percent tracks time inside the optimal window`() {
        val e = CadenceEngine()
        e.start(0L)
        e.walk(0L, 60, 110)
        e.walk(60_000L, 60, 150)
        val pct = e.snapshot.inZonePercent
        assertTrue("pct=$pct", pct in 40..55)
    }

    @Test
    fun `manual pause excludes time and resets window`() {
        val e = CadenceEngine()
        e.start(0L)
        e.walk(0L, 20, 110)
        val counted = e.snapshot.countedSeconds
        e.setManualPause(true, 20_000L)
        for (t in 21..60) e.tick(t * 1000L)
        assertEquals(CadenceStatus.PAUSED, e.snapshot.status)
        assertEquals(counted, e.snapshot.countedSeconds)
        e.setManualPause(false, 60_000L)
        assertEquals(CadenceStatus.ACQUIRING, e.snapshot.status)
    }

    @Test
    fun `entering optimal emits a single event`() {
        val e = CadenceEngine()
        e.start(0L)
        val events = e.walk(0L, 30, 112)
        assertEquals(1, events.count { it == CadenceEvent.ENTERED_OPTIMAL })
    }

    @Test
    fun `under pace for more than 10s emits one warning`() {
        val e = CadenceEngine()
        e.start(0L)
        e.walk(0L, 20, 112)
        val events = e.walk(20_000L, 30, 80)
        assertEquals(1, events.count { it == CadenceEvent.UNDER_PACE_WARNING })
        val short = CadenceEngine().apply { start(0L); walk(0L, 20, 112) }.walk(20_000L, 8, 80)
        assertFalse(short.contains(CadenceEvent.UNDER_PACE_WARNING))
    }

    @Test
    fun `heart rate loss shows null bpm and hrLost`() {
        val e = CadenceEngine()
        e.start(0L)
        e.onHeartRate(128, 1000L)
        e.tick(1000L)
        assertEquals(128, e.snapshot.bpm)
        assertFalse(e.snapshot.hrLost)
        e.tick(12_000L)
        assertNull(e.snapshot.bpm)
        assertTrue(e.snapshot.hrLost)
    }

    @Test
    fun `zones classify and clamp configured window`() {
        val z = CadenceZones()
        assertEquals(CadenceZone.WARM_UP, z.zoneFor(99))
        assertEquals(CadenceZone.OPTIMAL, z.zoneFor(100))
        assertEquals(CadenceZone.OPTIMAL, z.zoneFor(120))
        assertEquals(CadenceZone.FAST, z.zoneFor(121))
        assertEquals(CadenceZone.FAST, z.zoneFor(135))
        assertEquals(CadenceZone.PEAK, z.zoneFor(136))
        val custom = CadenceZones.of(80, 150)
        assertEquals(90, custom.optimalMin)
        assertEquals(135, custom.optimalMax)
        assertEquals(145, custom.fastMax)
        assertEquals(CadenceZones(95, 110), CadenceZones.of(110, 95))
    }
}

class CadenceGaugeTest {
    @Test
    fun `arc spans 210 degrees centered on top`() {
        assertEquals(-105f, CadenceGauge.angleFor(0), 0.01f)
        assertEquals(105f, CadenceGauge.angleFor(500), 0.01f)
        // default optimal 100..120 is centered at 12 o'clock
        val opt = CadenceGauge.segments(CadenceZones()).first { it.zone == CadenceZone.OPTIMAL }
        assertEquals(0f, opt.centerDeg, 0.01f)
    }

    @Test
    fun `segments recalculate and cover the whole arc`() {
        val segs = CadenceGauge.segments(CadenceZones.of(90, 130))
        assertEquals(210f, segs.sumOf { it.sweepDeg.toDouble() }.toFloat(), 0.01f)
        assertEquals(90, segs[1].fromSpm)
        assertEquals(130, segs[1].toSpm)
    }
}

class CadenceEngineBatchingTest {
    @Test
    fun `slow batches stretch auto pause so walking is not shown as stopped`() {
        val e = CadenceEngine()
        e.start(0L)
        // 110 spm delivered as one batch every 8s (screen-off batching).
        var t = 0L
        repeat(6) {
            val next = t + 8_000L
            e.onSteps(15, t, next)
            for (s in (t / 1000 + 1)..(next / 1000)) e.tick(s * 1000L)
            t = next
        }
        // 6s after the last batch: beyond the 5s PRD threshold but within 2x batch interval.
        e.tick(t + 6_000L)
        assertEquals(CadenceStatus.LIVE, e.snapshot.status)
        // Long silence still auto-pauses.
        e.tick(t + 30_000L)
        assertEquals(CadenceStatus.PAUSED, e.snapshot.status)
    }

    @Test
    fun `batched 15s and 30s steps stay live at walking spm without decaying to warm-up or ruining in-zone`() {
        for (batchSec in listOf(15, 30)) {
            val e = CadenceEngine()
            e.start(0L)
            val stepsPerBatch = (110 * batchSec / 60.0).toLong()
            var t = 0L
            // Establish walking over several slow batches (longer than WINDOW_MS = 10s).
            repeat(6) { batchIndex ->
                val next = t + batchSec * 1000L
                // Ticks arrive every second while waiting for the next WHS batch.
                for (s in (t / 1000 + 1) until (next / 1000)) {
                    e.tick(s * 1000L)
                    if (batchIndex >= 2) {
                        assertEquals("batchSec=$batchSec s=$s", CadenceStatus.LIVE, e.snapshot.status)
                        val spm = e.snapshot.spm!!
                        assertTrue("batchSec=$batchSec s=$s spm=$spm decayed below optimal", spm in 100..120)
                    }
                }
                e.onSteps(stepsPerBatch, t, next)
                e.tick(next)
                t = next
            }
            assertEquals(CadenceStatus.LIVE, e.snapshot.status)
            assertEquals(CadenceZone.OPTIMAL, e.snapshot.zone)
            assertTrue("batchSec=$batchSec inZone=${e.snapshot.inZonePercent}", e.snapshot.inZonePercent >= 80)
        }
    }

    @Test
    fun `switching from 1s foreground updates to 20s screen-off batches recovers immediately`() {
        val e = CadenceEngine()
        e.start(0L)
        // 10s of screen-on 1s updates at 112 SPM.
        var t = 0L
        repeat(10) {
            val next = t + 1000L
            e.onSteps(if (it % 5 == 0) 1L else 2L, t, next)
            e.tick(next)
            t = next
        }
        assertEquals(CadenceZone.OPTIMAL, e.snapshot.zone)

        // Screen turns off: WHS buffers for 20s while ticking continues every second.
        repeat(4) {
            val next = t + 20_000L
            for (s in (t / 1000 + 1) until (next / 1000)) {
                e.tick(s * 1000L)
            }
            // 37 steps over 20s = 111 SPM.
            e.onSteps(37, t, next)
            // Snapshot must already be recovered to LIVE ~111 SPM without waiting for another tick.
            assertEquals(CadenceStatus.LIVE, e.snapshot.status)
            assertTrue("spm=${e.snapshot.spm}", (e.snapshot.spm ?: 0) in 102..118)
            e.tick(next)
            t = next
        }
        assertTrue("inZone=${e.snapshot.inZonePercent}", e.snapshot.inZonePercent >= 80)
    }

    @Test
    fun `doze wakeup tick jump does not charge 20s sleep gap as zero spm`() {
        val e = CadenceEngine()
        e.start(0L)
        var t = 0L
        repeat(30) {
            val next = t + 1000L
            e.onSteps(if (it % 5 == 0) 1L else 2L, t, next)
            e.tick(next)
            t = next
        }
        val beforeInZone = e.snapshot.inZonePercent
        assertTrue("before=$beforeInZone", beforeInZone >= 85)

        // CPU sleeps for 20s and wakes up on tick before WHS flushes.
        e.tick(t + 20_000L)
        assertTrue("after=${e.snapshot.inZonePercent}", e.snapshot.inZonePercent >= 80)
    }
}

class CadenceEnginePlatformSpmTest {
    @Test
    fun `platform steps per minute updates immediately and stays accurate across screen-off batches`() {
        val e = CadenceEngine()
        e.start(0L)

        // Initial platform sample arrives at t=5s -> immediately LIVE at 112 SPM (no tick needed).
        e.onStepsPerMinute(112.0, sampleTimeMs = 5_000L, nowMs = 5_000L)
        assertEquals(CadenceStatus.LIVE, e.snapshot.status)
        assertEquals(112, e.snapshot.spm)
        assertEquals(CadenceZone.OPTIMAL, e.snapshot.zone)

        // Screen turns off and CPU sleeps until t=30s; WHS flushes 5 buffered samples at t=30s.
        for (sampleSec in listOf(10, 15, 20, 25, 30)) {
            e.onStepsPerMinute(112.0, sampleTimeMs = sampleSec * 1000L, nowMs = 30_000L)
        }
        assertEquals(CadenceStatus.LIVE, e.snapshot.status)
        assertEquals(112, e.snapshot.spm)
        assertEquals(25L, e.snapshot.countedSeconds)
        assertEquals(100, e.snapshot.inZonePercent)

        // Ticking between t=31s..54s while waiting for next 25s batch holds 112 SPM (no 37 SPM decay).
        for (sec in 31..54) {
            e.tick(sec * 1000L)
            assertEquals(CadenceStatus.LIVE, e.snapshot.status)
            assertEquals("sec=$sec", 112, e.snapshot.spm)
        }

        // Next batch arrives at t=55s with overlapping sample timestamps -> zero double-counting.
        for (sampleSec in listOf(35, 40, 45, 50, 55)) {
            e.onStepsPerMinute(110.0, sampleTimeMs = sampleSec * 1000L, nowMs = 55_000L)
        }
        assertEquals(50L, e.snapshot.countedSeconds)
        assertEquals(100, e.snapshot.inZonePercent)
        assertTrue("spm=${e.snapshot.spm}", e.snapshot.spm!! in 110..112)
    }

    @Test
    fun `platform steps per minute ignores single zero blip, pauses on sustained zero, and skips paused backfill`() {
        val e = CadenceEngine()
        e.start(0L)
        for (sec in 1..15) {
            e.onStepsPerMinute(112.0, sampleTimeMs = sec * 1000L, nowMs = sec * 1000L)
            e.tick(sec * 1000L)
        }
        // Single 0-SPM glitch must not collapse rolling to ~34 SPM.
        e.onStepsPerMinute(0.0, sampleTimeMs = 16_000L, nowMs = 16_000L)
        assertEquals(CadenceStatus.LIVE, e.snapshot.status)
        assertEquals(112, e.snapshot.spm)

        // Sustained 0-SPM samples clamp at >=3s and pause at >5s.
        e.onStepsPerMinute(0.0, sampleTimeMs = 18_000L, nowMs = 18_000L)
        assertEquals(0, e.snapshot.spm)
        e.onStepsPerMinute(0.0, sampleTimeMs = 21_000L, nowMs = 21_000L)
        assertEquals(CadenceStatus.PAUSED, e.snapshot.status)
        val countedWhilePaused = e.snapshot.countedSeconds

        // Resume walking 60s later: immediate LIVE recovery without backfilling the 60s stop.
        e.onStepsPerMinute(114.0, sampleTimeMs = 81_000L, nowMs = 81_000L)
        assertEquals(CadenceStatus.LIVE, e.snapshot.status)
        assertEquals(114, e.snapshot.spm)
        assertEquals(countedWhilePaused, e.snapshot.countedSeconds)
    }
}
