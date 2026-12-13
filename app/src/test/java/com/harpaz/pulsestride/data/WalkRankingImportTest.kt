package com.harpaz.pulsestride.data

import com.harpaz.pulsestride.model.WalkSession
import com.harpaz.pulsestride.model.WalkSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WalkRankingImportTest {

    private fun session(
        id: String,
        recoverySec: Long,
        source: String = WalkSource.PULSESTRIDE,
        avgHrBpm: Int = 110,
        avgCadenceSpm: Int = 110,
    ) = WalkSession(
        id = id,
        startedAtMs = 1000L,
        endedAtMs = 2000L,
        activeDurationSec = 1800L,
        distanceMiles = 2.0,
        avgHrBpm = avgHrBpm,
        avgCadenceSpm = avgCadenceSpm,
        recoverySec = recoverySec,
        targetRestBpm = 75,
        source = source,
    )

    @Test
    fun `recovery ranking ignores imported walks`() {
        val latest = session("a", recoverySec = 60)
        val all = listOf(
            latest,
            session("b", recoverySec = 120),
            session("g", recoverySec = 0, source = WalkSource.HEALTH_CONNECT),
        )
        val result = WalkRanking.compare(latest, all)
        assertEquals(1, result.recovery.rank)
        assertEquals(2, result.recovery.total)
        assertEquals(3, result.distance.total)
    }

    @Test
    fun `recovery is not applicable when the latest walk is imported`() {
        val latest = session("g", recoverySec = 0, source = WalkSource.TAKEOUT)
        val result = WalkRanking.compare(latest, listOf(latest, session("a", 60)))
        assertTrue(result.recovery.isNotApplicable)
        assertEquals(2, result.duration.total)
    }

    @Test
    fun `imported walks without heart rate or cadence are left out of those ranks`() {
        val latest = session("a", recoverySec = 60, avgHrBpm = 120)
        val noHr = session("g", 0, WalkSource.HEALTH_CONNECT, avgHrBpm = 0, avgCadenceSpm = 0)
        val result = WalkRanking.compare(latest, listOf(latest, noHr))
        assertEquals(1, result.avgHr.total)
        assertEquals(1, result.cadence.total)
    }
}
