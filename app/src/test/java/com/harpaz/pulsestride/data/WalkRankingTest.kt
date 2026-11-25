package com.harpaz.pulsestride.data

import com.harpaz.pulsestride.model.WalkSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WalkRankingTest {

    private fun session(
        id: String,
        recoverySec: Long = 60L,
        distanceMiles: Double = 2.0,
        activeDurationSec: Long = 1800L,
        avgHrBpm: Int = 120,
        avgCadenceSpm: Int = 110,
    ): WalkSession = WalkSession(
        id = id,
        startedAtMs = 1000L,
        endedAtMs = 2000L,
        activeDurationSec = activeDurationSec,
        distanceMiles = distanceMiles,
        avgHrBpm = avgHrBpm,
        avgCadenceSpm = avgCadenceSpm,
        recoverySec = recoverySec,
        targetRestBpm = 75,
    )

    @Test
    fun `empty list returns zero total without crashing`() {
        val latest = session("latest")
        val result = WalkRanking.compare(latest, emptyList())

        listOf(
            result.recovery,
            result.distance,
            result.duration,
            result.avgHr,
            result.cadence,
        ).forEach { metric ->
            assertEquals(0, metric.total)
            assertEquals(0, metric.rank)
            assertEquals(0.0, metric.deltaFromMean, 1e-9)
        }
    }

    @Test
    fun `single session is rank 1 of 1 with zero delta`() {
        val latest = session("only")
        val result = WalkRanking.compare(latest, listOf(latest))

        listOf(
            result.recovery,
            result.distance,
            result.duration,
            result.avgHr,
            result.cadence,
        ).forEach { metric ->
            assertEquals(1, metric.rank)
            assertEquals(1, metric.total)
            assertEquals(0.0, metric.deltaFromMean, 1e-9)
        }
    }

    @Test
    fun `lower is better for recovery and avgHr and higher is better for distance duration cadence`() {
        val best = session(
            id = "best",
            recoverySec = 30L,
            avgHrBpm = 100,
            distanceMiles = 4.0,
            activeDurationSec = 3600L,
            avgCadenceSpm = 130,
        )
        val mid = session(
            id = "mid",
            recoverySec = 60L,
            avgHrBpm = 120,
            distanceMiles = 2.0,
            activeDurationSec = 1800L,
            avgCadenceSpm = 110,
        )
        val worst = session(
            id = "worst",
            recoverySec = 90L,
            avgHrBpm = 140,
            distanceMiles = 1.0,
            activeDurationSec = 900L,
            avgCadenceSpm = 90,
        )
        val all = listOf(best, mid, worst)

        val bestCmp = WalkRanking.compare(best, all)
        assertEquals(1, bestCmp.recovery.rank)
        assertEquals(1, bestCmp.avgHr.rank)
        assertEquals(1, bestCmp.distance.rank)
        assertEquals(1, bestCmp.duration.rank)
        assertEquals(1, bestCmp.cadence.rank)
        assertEquals(3, bestCmp.recovery.total)

        val worstCmp = WalkRanking.compare(worst, all)
        assertEquals(3, worstCmp.recovery.rank)
        assertEquals(3, worstCmp.avgHr.rank)
        assertEquals(3, worstCmp.distance.rank)
        assertEquals(3, worstCmp.duration.rank)
        assertEquals(3, worstCmp.cadence.rank)
    }

    @Test
    fun `ties use competition ranking 1 2 2 4`() {
        val s1 = session(id = "1", recoverySec = 30L, distanceMiles = 4.0)
        val s2 = session(id = "2", recoverySec = 60L, distanceMiles = 3.0)
        val s3 = session(id = "3", recoverySec = 60L, distanceMiles = 3.0)
        val s4 = session(id = "4", recoverySec = 90L, distanceMiles = 1.0)
        val all = listOf(s1, s2, s3, s4)

        assertEquals(1, WalkRanking.compare(s1, all).recovery.rank)
        assertEquals(2, WalkRanking.compare(s2, all).recovery.rank)
        assertEquals(2, WalkRanking.compare(s3, all).recovery.rank)
        assertEquals(4, WalkRanking.compare(s4, all).recovery.rank)

        assertEquals(1, WalkRanking.compare(s1, all).distance.rank)
        assertEquals(2, WalkRanking.compare(s2, all).distance.rank)
        assertEquals(2, WalkRanking.compare(s3, all).distance.rank)
        assertEquals(4, WalkRanking.compare(s4, all).distance.rank)
    }

    @Test
    fun `deltaFromMean is latestValue minus mean`() {
        // recovery: 30, 60, 90 -> mean = 60.0
        // distance: 1.0, 2.0, 6.0 -> mean = 3.0
        // duration: 1000, 2000, 3000 -> mean = 2000.0
        // avgHr: 100, 120, 140 -> mean = 120.0
        // cadence: 100, 110, 120 -> mean = 110.0
        val latest = session(
            id = "latest",
            recoverySec = 30L,
            distanceMiles = 6.0,
            activeDurationSec = 1000L,
            avgHrBpm = 140,
            avgCadenceSpm = 120,
        )
        val other1 = session(
            id = "o1",
            recoverySec = 60L,
            distanceMiles = 1.0,
            activeDurationSec = 2000L,
            avgHrBpm = 100,
            avgCadenceSpm = 100,
        )
        val other2 = session(
            id = "o2",
            recoverySec = 90L,
            distanceMiles = 2.0,
            activeDurationSec = 3000L,
            avgHrBpm = 120,
            avgCadenceSpm = 110,
        )

        val cmp = WalkRanking.compare(latest, listOf(latest, other1, other2))

        // latest < mean -> negative delta even when lower is better
        assertEquals(-30.0, cmp.recovery.deltaFromMean, 1e-9)
        assertTrue(cmp.recovery.deltaFromMean < 0.0)

        // latest > mean -> positive delta even when lower is better
        assertEquals(20.0, cmp.avgHr.deltaFromMean, 1e-9)
        assertTrue(cmp.avgHr.deltaFromMean > 0.0)

        // higher is better: latest > mean -> positive
        assertEquals(3.0, cmp.distance.deltaFromMean, 1e-9)
        assertEquals(10.0, cmp.cadence.deltaFromMean, 1e-9)

        // higher is better: latest < mean -> negative
        assertEquals(-1000.0, cmp.duration.deltaFromMean, 1e-9)
    }
}
