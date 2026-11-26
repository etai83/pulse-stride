package com.harpaz.pulsestride.sync

import com.harpaz.pulsestride.model.WalkSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ImportedWalkJsonTest {
    @Test
    fun `parses the takeout importer output`() {
        val json = """
            {"format": "pulsestride-walks", "version": 1, "walks": [
              {"id": "tk_1732600000000", "startedAtMs": 1732600000000,
               "endedAtMs": 1732601800000, "activeDurationSec": 1750,
               "distanceMiles": 1.91, "avgHrBpm": 104, "avgCadenceSpm": 112,
               "source": "takeout"},
              {"startedAtMs": 5, "endedAtMs": 1, "source": "takeout"},
              {"id": "walk_1", "startedAtMs": 10, "endedAtMs": 20, "source": "pulsestride"}
            ]}
        """.trimIndent()
        val walks = ImportedWalkJson.parse(json)
        assertEquals(1, walks.size)
        val w = walks.single()
        assertEquals("tk_1732600000000", w.id)
        assertEquals(1750L, w.activeDurationSec)
        assertEquals(1.91, w.distanceMiles, 1e-9)
        assertEquals(WalkSource.TAKEOUT, w.source)
        assertTrue(w.isImported)
        assertEquals(0L, w.recoverySec)
    }
}
