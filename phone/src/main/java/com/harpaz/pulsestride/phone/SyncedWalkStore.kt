package com.harpaz.pulsestride.phone

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** What the last Health Connect read looked like, saved next to the walks. */
data class SyncMeta(
    val syncedAtMs: Long,
    val monthsBack: Int,
    val morningOnly: Boolean,
)

data class StoredWalks(
    val walks: List<PhoneWalk>,
    val meta: SyncMeta?,
)

/** Pure JSON (de)serialisation, kept separate from Android so it is unit-testable. */
object SyncedWalkJson {
    private const val VERSION = 1

    fun encode(walks: List<PhoneWalk>, meta: SyncMeta): String {
        val arr = JSONArray()
        walks.sortedBy { it.startMs }.forEach { w ->
            arr.put(
                JSONObject()
                    .put("startMs", w.startMs)
                    .put("endMs", w.endMs)
                    .put("activeSec", w.activeSec)
                    .put("distanceMiles", w.distanceMiles)
                    .put("avgHr", w.avgHrBpm)
                    .put("avgSpm", w.avgCadenceSpm),
            )
        }
        return JSONObject()
            .put("version", VERSION)
            .put("syncedAtMs", meta.syncedAtMs)
            .put("monthsBack", meta.monthsBack)
            .put("morningOnly", meta.morningOnly)
            .put("walks", arr)
            .toString()
    }

    fun decode(text: String): StoredWalks {
        val root = JSONObject(text)
        val arr = root.optJSONArray("walks") ?: JSONArray()
        val walks = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val start = o.optLong("startMs", -1L)
            val end = o.optLong("endMs", -1L)
            if (start <= 0L || end < start) return@mapNotNull null
            PhoneWalk(
                startMs = start,
                endMs = end,
                activeSec = o.optLong("activeSec", (end - start) / 1000L),
                distanceMiles = o.optDouble("distanceMiles", 0.0).takeUnless { it.isNaN() } ?: 0.0,
                avgHrBpm = o.optInt("avgHr", 0),
                avgCadenceSpm = o.optInt("avgSpm", 0),
            )
        }
        val meta = if (root.has("syncedAtMs")) {
            SyncMeta(
                syncedAtMs = root.optLong("syncedAtMs", 0L),
                monthsBack = root.optInt("monthsBack", 0),
                morningOnly = root.optBoolean("morningOnly", true),
            )
        } else {
            null
        }
        return StoredWalks(walks, meta)
    }
}

/**
 * Keeps the walks from the last Health Connect read in a small JSON file in the app's private
 * storage, so the Analysis screen works offline and after restarts. Each sync replaces the file:
 * the analysis always reflects the last read.
 */
class SyncedWalkStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, "synced_walks.json")

    @Synchronized
    fun load(): StoredWalks =
        runCatching { SyncedWalkJson.decode(file.readText()) }
            .getOrDefault(StoredWalks(emptyList(), null))

    @Synchronized
    fun replace(walks: List<PhoneWalk>, meta: SyncMeta) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(SyncedWalkJson.encode(walks, meta))
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
    }
}
