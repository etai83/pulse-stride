package com.harpaz.pulsestride.tile

import android.content.Context
import android.os.SystemClock
import androidx.wear.tiles.TileService
import com.harpaz.pulsestride.model.LiveWorkoutState

/**
 * Asks the system to refresh the cadence tile. Requests on meaningful changes (phase,
 * status, zone) right away and otherwise at most every [MIN_INTERVAL_MS]. The system
 * throttles tile updates on its own, so the tile is a glance view, not a per-second one.
 */
class CadenceTileUpdater(private val context: Context) {
    private var lastKey: String? = null
    private var lastRequestMs = 0L

    fun onState(state: LiveWorkoutState) {
        val c = state.cadence
        val key = "${state.phase}|${c.status}|${c.zone}|${c.bpm == null}"
        val now = SystemClock.elapsedRealtime()
        val changed = key != lastKey
        if (changed || now - lastRequestMs >= MIN_INTERVAL_MS) {
            lastKey = key
            lastRequestMs = now
            runCatching {
                TileService.getUpdater(context).requestUpdate(CadenceTileService::class.java)
            }
        }
    }

    private companion object {
        const val MIN_INTERVAL_MS = 5_000L
    }
}
