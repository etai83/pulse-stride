package com.harpaz.pulsestride.data

import com.harpaz.pulsestride.model.WalkSession
import com.harpaz.pulsestride.model.WalkSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WalkImportMergerTest {

    private fun walk(id: String, start: Long, source: String) = WalkSession(
        id = id,
        startedAtMs = start,
        endedAtMs = start + 30 * 60_000L,
        activeDurationSec = 1800L,
        distanceMiles = 1.5,
        avgHrBpm = 100,
        avgCadenceSpm = 110,
        recoverySec = if (source == WalkSource.PULSESTRIDE) 90L else 0L,
        targetRestBpm = 75,
        source = source,
    )

    private val t0 = 1_732_600_000_000L

    @Test
    fun `new imported walks are inserted`() {
        val plan = WalkImportMerger.plan(
            existing = emptyList(),
            incoming = listOf(walk("hc_$t0", t0, WalkSource.HEALTH_CONNECT)),
        )
        assertEquals(1, plan.upserts.size)
        assertEquals(1, plan.result.inserted)
        assertTrue(plan.deleteIds.isEmpty())
    }

    @Test
    fun `pulsestride walk wins over a google walk within two minutes`() {
        val native = walk("walk_$t0", t0, WalkSource.PULSESTRIDE)
        val plan = WalkImportMerger.plan(
            existing = listOf(native),
            incoming = listOf(walk("hc_${t0 + 90_000}", t0 + 90_000, WalkSource.HEALTH_CONNECT)),
        )
        assertTrue(plan.upserts.isEmpty())
        assertTrue(plan.deleteIds.isEmpty())
        assertEquals(1, plan.result.skippedDuplicates)
    }

    @Test
    fun `health connect walk replaces an existing takeout walk`() {
        val takeout = walk("tk_$t0", t0, WalkSource.TAKEOUT)
        val hc = walk("hc_${t0 + 60_000}", t0 + 60_000, WalkSource.HEALTH_CONNECT)
        val plan = WalkImportMerger.plan(existing = listOf(takeout), incoming = listOf(hc))
        assertEquals(listOf(hc), plan.upserts)
        assertEquals(listOf(takeout.id), plan.deleteIds)
        assertEquals(1, plan.result.replaced)
    }

    @Test
    fun `takeout walk is skipped when health connect already has it`() {
        val hc = walk("hc_$t0", t0, WalkSource.HEALTH_CONNECT)
        val plan = WalkImportMerger.plan(
            existing = listOf(hc),
            incoming = listOf(walk("tk_${t0 - 100_000}", t0 - 100_000, WalkSource.TAKEOUT)),
        )
        assertTrue(plan.upserts.isEmpty())
        assertEquals(1, plan.result.skippedDuplicates)
    }

    @Test
    fun `walks more than two minutes apart are both kept`() {
        val hc = walk("hc_$t0", t0, WalkSource.HEALTH_CONNECT)
        val plan = WalkImportMerger.plan(
            existing = listOf(hc),
            incoming = listOf(walk("tk_${t0 + 121_000}", t0 + 121_000, WalkSource.TAKEOUT)),
        )
        assertEquals(1, plan.result.inserted)
    }

    @Test
    fun `re-sending the same id updates it and never touches native walks`() {
        val hc = walk("hc_$t0", t0, WalkSource.HEALTH_CONNECT)
        val native = walk("walk_x", t0 + 86_400_000L, WalkSource.PULSESTRIDE)
        val impostor = walk("walk_x", t0 + 86_400_000L, WalkSource.TAKEOUT)
        val plan = WalkImportMerger.plan(
            existing = listOf(hc, native),
            incoming = listOf(hc.copy(distanceMiles = 2.0), impostor),
        )
        assertEquals(1, plan.result.updated)
        assertEquals(1, plan.result.skippedDuplicates)
        assertEquals(listOf(hc.copy(distanceMiles = 2.0)), plan.upserts)
    }
}
