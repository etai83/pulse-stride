package com.harpaz.pulsestride.phone

import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/** A walk summarised from Health Connect, ready to send to the watch. */
data class PhoneWalk(
    val startMs: Long,
    val endMs: Long,
    val activeSec: Long,
    val distanceMiles: Double,
    val avgHrBpm: Int,
    val avgCadenceSpm: Int,
) {
    val id: String get() = "hc_$startMs"
}

data class WalkFilterOptions(
    val morningOnly: Boolean = true,
    val morningStartHour: Int = 5,
    val morningEndHourExclusive: Int = 11,
    val minMinutes: Int = 10,
    val zone: ZoneId = ZoneId.of("Asia/Jerusalem"),
)

object WalkMath {
    private const val METERS_PER_MILE = 1609.344

    fun metersToMiles(meters: Double): Double = meters / METERS_PER_MILE

    /** Steps per minute over the active time; 0 when unknown. */
    fun cadenceSpm(steps: Long, activeSec: Long): Int {
        if (steps <= 0L || activeSec <= 0L) return 0
        return (steps * 60.0 / activeSec).roundToInt()
    }

    fun isMorning(startMs: Long, options: WalkFilterOptions): Boolean {
        val hour = Instant.ofEpochMilli(startMs).atZone(options.zone).hour
        return hour >= options.morningStartHour && hour < options.morningEndHourExclusive
    }

    fun passes(walk: PhoneWalk, options: WalkFilterOptions): Boolean {
        if (walk.activeSec < options.minMinutes * 60L) return false
        return !options.morningOnly || isMorning(walk.startMs, options)
    }
}
