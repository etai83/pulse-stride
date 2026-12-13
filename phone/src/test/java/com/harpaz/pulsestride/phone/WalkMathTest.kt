package com.harpaz.pulsestride.phone

import java.time.ZonedDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WalkMathTest {
    private val zone = ZoneId.of("Asia/Jerusalem")
    private val options = WalkFilterOptions(zone = zone)

    private fun at(hour: Int, minute: Int = 0): Long =
        ZonedDateTime.of(2026, 11, 20, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private fun walk(startMs: Long, minutes: Long) = PhoneWalk(
        startMs = startMs,
        endMs = startMs + minutes * 60_000L,
        activeSec = minutes * 60L,
        distanceMiles = 1.0,
        avgHrBpm = 100,
        avgCadenceSpm = 110,
    )

    @Test
    fun `meters convert to miles`() {
        assertEquals(1.0, WalkMath.metersToMiles(1609.344), 1e-9)
    }

    @Test
    fun `cadence is steps per active minute`() {
        assertEquals(110, WalkMath.cadenceSpm(steps = 3300, activeSec = 1800))
        assertEquals(0, WalkMath.cadenceSpm(steps = 0, activeSec = 1800))
        assertEquals(0, WalkMath.cadenceSpm(steps = 100, activeSec = 0))
    }

    @Test
    fun `morning window is 05_00 inclusive to 11_00 exclusive in Jerusalem time`() {
        assertTrue(WalkMath.isMorning(at(5, 0), options))
        assertTrue(WalkMath.isMorning(at(10, 59), options))
        assertFalse(WalkMath.isMorning(at(11, 0), options))
        assertFalse(WalkMath.isMorning(at(4, 59), options))
    }

    @Test
    fun `filter requires ten minutes and morning unless toggled off`() {
        assertTrue(WalkMath.passes(walk(at(7), 30), options))
        assertFalse(WalkMath.passes(walk(at(7), 9), options))
        assertFalse(WalkMath.passes(walk(at(18), 30), options))
        assertTrue(WalkMath.passes(walk(at(18), 30), options.copy(morningOnly = false)))
    }

    @Test
    fun `health connect ids use the hc prefix`() {
        assertEquals("hc_123", walk(123L, 10).id)
    }
}
