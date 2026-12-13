package com.harpaz.pulsestride.tile

import android.content.Context
import android.os.SystemClock
import androidx.wear.tiles.TileService
import com.harpaz.pulsestride.model.LiveWorkoutState
import com.harpaz.pulsestride.model.WorkoutPhase

/**
 * Asks the system to refresh the cadence tile. Requests on meaningful changes (phase,
 * status, zone) right away, updates promptly while the tile is visible during an active
 * walk, and stays completely quiet while idle.
 */
class CadenceTileUpdater(
    private val requestUpdate: () -> Unit,
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val isTileVisible: () -> Boolean = { LiveWorkoutStore.tileVisible.value },
) {
    constructor(context: Context) : this(
        requestUpdate = {
            try {
                TileService.getUpdater(context).requestUpdate(CadenceTileService::class.java)
            } catch (_: Throwable) {
            }
        },
    )

    private var lastKey: String? = null
    private var lastValueSignature: String? = null
    private var lastRequestMs = 0L

    fun onState(state: LiveWorkoutState) {
        val c = state.cadence
        val key = "${state.phase}|${c.status}|${c.zone}|${c.bpm == null}"
        val valueSignature = "${c.spm}|${state.avgCadenceSpm}|${c.inZonePercent}"
        val active = state.phase != WorkoutPhase.IDLE && state.phase != WorkoutPhase.COMPLETED
        val now = clockMs()
        val keyChanged = key != lastKey
        val valuesChanged = valueSignature != lastValueSignature

        val shouldRequest = when {
            keyChanged -> true
            !active -> false
            !valuesChanged -> false
            else -> {
                val minInterval = if (isTileVisible()) VISIBLE_MIN_INTERVAL_MS else BACKGROUND_MIN_INTERVAL_MS
                now - lastRequestMs >= minInterval
            }
        }
        if (shouldRequest) {
            lastKey = key
            lastValueSignature = valueSignature
            lastRequestMs = now
            requestUpdate()
        }
    }

    companion object {
        const val VISIBLE_MIN_INTERVAL_MS = 2_000L
        const val BACKGROUND_MIN_INTERVAL_MS = 10_000L
    }
}
