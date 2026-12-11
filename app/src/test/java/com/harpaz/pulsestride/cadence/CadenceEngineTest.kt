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
}
