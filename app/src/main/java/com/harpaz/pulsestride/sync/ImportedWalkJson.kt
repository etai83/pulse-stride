package com.harpaz.pulsestride.sync

import com.harpaz.pulsestride.model.WalkSession
import com.harpaz.pulsestride.model.WalkSource
import org.json.JSONArray
import org.json.JSONObject

/**
 * Parses the JSON written by `tools/takeout_import.py`:
 *
 * ```
 * {"format": "pulsestride-walks", "version": 1, "walks": [
 *   {"id": "tk_1732600000000", "startedAtMs": 1732600000000, "endedAtMs": ...,
 *    "activeDurationSec": 1800, "distanceMiles": 1.9, "avgHrBpm": 104,
 *    "avgCadenceSpm": 112, "source": "takeout"}, ...]}
 * ```
 * A bare array of walk objects is accepted too.
 */
object ImportedWalkJson {
    const val FORMAT = "pulsestride-walks"

    fun parse(text: String): List<WalkSession> {
        val trimmed = text.trim()
        val array: JSONArray = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            val root = JSONObject(trimmed)
            val format = root.optString("format", FORMAT)
            require(format == FORMAT) { "Unexpected format '$format'" }
            root.getJSONArray("walks")
        }
        return (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.toWalk()
        }
    }

    private fun JSONObject.toWalk(): WalkSession? {
        val start = optLong("startedAtMs", -1L)
        val end = optLong("endedAtMs", -1L)
        if (start <= 0L || end < start) return null
        val source = optString("source", WalkSource.TAKEOUT).ifBlank { WalkSource.TAKEOUT }
        if (source == WalkSource.PULSESTRIDE) return null // imports may never claim to be native
        val prefix = if (source == WalkSource.HEALTH_CONNECT) "hc_" else "tk_"
        return WalkSession(
            id = optString("id", "").ifBlank { "$prefix$start" },
            startedAtMs = start,
            endedAtMs = end,
            activeDurationSec = optLong("activeDurationSec", (end - start) / 1000L),
            distanceMiles = optDouble("distanceMiles", 0.0).takeUnless { it.isNaN() } ?: 0.0,
            avgHrBpm = optInt("avgHrBpm", 0),
            avgCadenceSpm = optInt("avgCadenceSpm", 0),
            recoverySec = 0L,
            targetRestBpm = 0,
            source = source,
        )
    }
}
