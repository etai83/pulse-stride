package com.harpaz.pulsestride.phone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncedWalkJsonTest {
    private val meta = SyncMeta(syncedAtMs = 1_000L, monthsBack = 6, morningOnly = false)

    @Test
    fun `encode then decode round trips walks and meta`() {
        val walks = listOf(
            PhoneWalk(2_000L, 3_602_000L, 3600, 2.5, 108, 112),
            PhoneWalk(1_000L, 1_801_000L, 1800, 1.25, 0, 0),
        )
        val back = SyncedWalkJson.decode(SyncedWalkJson.encode(walks, meta))
        assertEquals(walks.sortedBy { it.startMs }, back.walks)
        assertEquals(meta, back.meta)
    }

    @Test
    fun `decode skips invalid entries and tolerates a missing meta`() {
        val json = """{"version":1,"walks":[{"startMs":0,"endMs":5},{"startMs":10,"endMs":5},
            {"startMs":100,"endMs":400100,"distanceMiles":1.5}]}"""
        val back = SyncedWalkJson.decode(json)
        assertEquals(1, back.walks.size)
        assertEquals(400L, back.walks[0].activeSec)
        assertEquals(1.5, back.walks[0].distanceMiles, 1e-9)
        assertEquals(null, back.meta)
    }

    @Test
    fun `empty store encodes to an empty list`() {
        val back = SyncedWalkJson.decode(SyncedWalkJson.encode(emptyList(), meta))
        assertTrue(back.walks.isEmpty())
        assertNotNull(back.meta)
    }
}
