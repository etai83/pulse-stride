package com.harpaz.pulsestride.tile

import com.harpaz.pulsestride.cadence.CadenceStatus
import com.harpaz.pulsestride.cadence.CadenceZone
import com.harpaz.pulsestride.cadence.CadenceZones
import com.harpaz.pulsestride.model.LiveWorkoutState
import com.harpaz.pulsestride.model.WorkoutPhase

/** What the tile shows; pure so it can be unit tested. */
data class CadenceTileModel(
    val mode: Mode,
    val spmText: String,
    val needleSpm: Int?,
    val zone: CadenceZone?,
    val zones: CadenceZones,
    val pillTitle: String,
    val pillSubtitle: String?,
    val bpmText: String,
    val heartBroken: Boolean,
    val avgSpmText: String,
    val inZoneText: String,
) {
    enum class Mode { IDLE, ACQUIRING, LIVE, PAUSED, RECOVERY }

    companion object {
        fun from(state: LiveWorkoutState?): CadenceTileModel {
            val c = state?.cadence
            val zones = c?.zones ?: CadenceZones()
            val mode = when {
                state == null -> Mode.IDLE
                state.phase == WorkoutPhase.RECOVERING -> Mode.RECOVERY
                state.phase == WorkoutPhase.PAUSED -> Mode.PAUSED
                state.phase != WorkoutPhase.ACTIVE -> Mode.IDLE
                c?.status == CadenceStatus.LIVE -> Mode.LIVE
                c?.status == CadenceStatus.PAUSED -> Mode.PAUSED
                else -> Mode.ACQUIRING
            }
            val walking = mode == Mode.LIVE || mode == Mode.PAUSED || mode == Mode.ACQUIRING
            val spm = c?.spm
            val zone = if (mode == Mode.LIVE && spm != null) zones.zoneFor(spm) else null
            val (title, subtitle) = when (mode) {
                Mode.IDLE -> "TAP TO START" to "Ready"
                Mode.ACQUIRING -> "ACQUIRING..." to null
                Mode.PAUSED -> "PAUSED" to null
                Mode.RECOVERY -> "RECOVERY" to "Tap to open"
                Mode.LIVE -> com.harpaz.pulsestride.cadence.CadenceGauge.zoneLabel(zone!!) to
                    com.harpaz.pulsestride.cadence.CadenceGauge.zoneRange(zone, zones)
            }
            val bpm = if (walking || mode == Mode.RECOVERY) {
                c?.bpm ?: state?.currentHrBpm?.takeIf { mode == Mode.RECOVERY && it > 0 }
            } else null
            return CadenceTileModel(
                mode = mode,
                spmText = when (mode) {
                    Mode.LIVE -> (spm ?: 0).toString()
                    Mode.PAUSED -> "0"
                    else -> "--"
                },
                needleSpm = if (mode == Mode.LIVE) spm else null,
                zone = zone,
                zones = zones,
                pillTitle = title,
                pillSubtitle = subtitle,
                bpmText = bpm?.toString() ?: "--",
                heartBroken = walking && c?.hrLost == true,
                avgSpmText = if (state != null && mode != Mode.IDLE && state.avgCadenceSpm > 0) {
                    state.avgCadenceSpm.toString()
                } else "--",
                inZoneText = if (c != null && mode != Mode.IDLE && c.countedSeconds > 0) {
                    "${c.inZonePercent}%"
                } else "--",
            )
        }
    }
}
