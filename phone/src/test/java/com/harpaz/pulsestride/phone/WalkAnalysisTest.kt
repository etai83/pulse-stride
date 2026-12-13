package com.harpaz.pulsestride.phone

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WalkAnalysisTest {
    private val zone = ZoneId.of("Asia/Jerusalem")

    private fun ms(y: Int, m: Int, d: Int, h: Int = 7) =
        ZonedDateTime.of(y, m, d, h, 0, 0, 0, zone).toInstant().toEpochMilli()

    private fun walk(start: Long, minutes: Long = 30, miles: Double = 1.0, hr: Int = 100, spm: Int = 110) =
        PhoneWalk(start, start + minutes * 60_000, minutes * 60, miles, hr, spm)

    @Test
    fun `empty list has no summary`() {
        assertNull(WalkAnalysis.summarize(emptyList()))
        assertTrue(WalkAnalysis.weekly(emptyList()).isEmpty())
        assertTrue(WalkAnalysis.topByDistance(emptyList()).isEmpty())
    }

    @Test
    fun `median handles odd even and empty`() {
        assertEquals(3.0, WalkAnalysis.median(listOf(5.0, 1.0, 3.0)), 1e-9)
        assertEquals(2.5, WalkAnalysis.median(listOf(4.0, 1.0, 2.0, 3.0)), 1e-9)
        assertEquals(0.0, WalkAnalysis.median(emptyList()), 1e-9)
    }

    @Test
    fun `summary computes totals ranges and medians`() {
        val walks = listOf(
            walk(ms(2026, 11, 2), minutes = 20, miles = 1.0, hr = 100, spm = 100),
            walk(ms(2026, 11, 3), minutes = 40, miles = 2.0, hr = 110, spm = 110),
            walk(ms(2026, 11, 5), minutes = 60, miles = 3.5, hr = 130, spm = 120),
        )
        val s = WalkAnalysis.summarize(walks)!!
        assertEquals(3, s.count)
        assertEquals(ms(2026, 11, 2), s.firstStartMs)
        assertEquals(ms(2026, 11, 5), s.lastStartMs)
        assertEquals(6.5, s.totalMiles, 1e-9)
        assertEquals(40 * 60L, s.medianDurationSec)
        assertEquals(113, s.avgHrBpm)       // (100+110+130)/3 = 113.33
        assertEquals(110, s.medianHrBpm)
        assertEquals(110, s.avgCadenceSpm)
        assertEquals(110, s.medianCadenceSpm)
    }

    @Test
    fun `walks without hr or cadence are left out of those averages`() {
        val walks = listOf(
            walk(ms(2026, 11, 2), hr = 100, spm = 100),
            walk(ms(2026, 11, 3), hr = 0, spm = 0),
        )
        val s = WalkAnalysis.summarize(walks)!!
        assertEquals(100, s.avgHrBpm)
        assertEquals(1, s.walksWithHr)
        assertEquals(1, s.walksWithCadence)
        assertEquals(2, s.count)
    }

    @Test
    fun `no hr at all gives zero not a crash`() {
        val s = WalkAnalysis.summarize(listOf(walk(ms(2026, 11, 2), hr = 0, spm = 0)))!!
        assertEquals(0, s.avgHrBpm)
        assertEquals(0, s.medianCadenceSpm)
    }

    @Test
    fun `weeks start on Monday in Jerusalem time`() {
        // 2026-11-23 is a Monday, 2026-11-29 a Sunday.
        val monday = ms(2026, 11, 23, 0)
        assertEquals(monday, WalkAnalysis.weekStartMs(ms(2026, 11, 29, 23), zone))
        assertEquals(monday, WalkAnalysis.weekStartMs(ms(2026, 11, 23, 0), zone))
        assertEquals(ms(2026, 11, 30, 0), WalkAnalysis.weekStartMs(ms(2026, 11, 30, 1), zone))
    }

    @Test
    fun `weekly groups sums distance and averages hr and cadence`() {
        val walks = listOf(
            walk(ms(2026, 11, 23), miles = 1.0, hr = 100, spm = 100),
            walk(ms(2026, 11, 25), miles = 2.0, hr = 120, spm = 110),
            walk(ms(2026, 12, 7), miles = 4.0, hr = 0, spm = 0),   // skips a week
        )
        val w = WalkAnalysis.weekly(walks, zone)
        assertEquals(2, w.size)
        assertEquals(2, w[0].walks)
        assertEquals(3.0, w[0].miles, 1e-9)
        assertEquals(110.0, w[0].avgHrBpm!!, 1e-9)
        assertEquals(105.0, w[0].avgCadenceSpm!!, 1e-9)
        assertEquals(ms(2026, 12, 7, 0), w[1].weekStartMs)
        assertNull(w[1].avgHrBpm)
        assertNull(w[1].avgCadenceSpm)
        assertTrue(w[0].weekStartMs < w[1].weekStartMs)
    }

    @Test
    fun `top lists are ordered limited and exclude missing cadence`() {
        val walks = (1..7).map { walk(ms(2026, 11, it), miles = it.toDouble(), spm = if (it == 7) 0 else 100 + it) }
        val byDistance = WalkAnalysis.topByDistance(walks)
        assertEquals(5, byDistance.size)
        assertEquals(listOf(7.0, 6.0, 5.0, 4.0, 3.0), byDistance.map { it.distanceMiles })
        val byCadence = WalkAnalysis.topByCadence(walks)
        assertEquals(listOf(106, 105, 104, 103, 102), byCadence.map { it.avgCadenceSpm })
        assertTrue(byCadence.none { it.avgCadenceSpm == 0 })
    }

    @Test
    fun `ties are broken by newest walk`() {
        val a = walk(ms(2026, 11, 1), miles = 2.0)
        val b = walk(ms(2026, 11, 9), miles = 2.0)
        assertEquals(listOf(b, a), WalkAnalysis.topByDistance(listOf(a, b)))
    }
}
