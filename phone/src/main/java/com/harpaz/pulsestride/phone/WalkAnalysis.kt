package com.harpaz.pulsestride.phone

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** Read-only statistics over the walks last synced from Health Connect. */
data class AnalysisSummary(
    val count: Int,
    val firstStartMs: Long,
    val lastStartMs: Long,
    val totalMiles: Double,
    val medianDurationSec: Long,
    /** Mean of the per-walk average HR over walks that have HR; 0 when none do. */
    val avgHrBpm: Int,
    val medianHrBpm: Int,
    /** Mean of the per-walk cadence over walks that have steps; 0 when none do. */
    val avgCadenceSpm: Int,
    val medianCadenceSpm: Int,
    val walksWithHr: Int,
    val walksWithCadence: Int,
)

/** One calendar week (Monday start, in the analysis zone) that contains at least one walk. */
data class WeeklyPoint(
    val weekStartMs: Long,
    val walks: Int,
    val miles: Double,
    /** Null when no walk that week had heart rate. */
    val avgHrBpm: Double?,
    /** Null when no walk that week had steps. */
    val avgCadenceSpm: Double?,
)

object WalkAnalysis {
    val DEFAULT_ZONE: ZoneId = ZoneId.of("Asia/Jerusalem")

    fun summarize(walks: List<PhoneWalk>): AnalysisSummary? {
        if (walks.isEmpty()) return null
        val hr = walks.map { it.avgHrBpm }.filter { it > 0 }
        val spm = walks.map { it.avgCadenceSpm }.filter { it > 0 }
        return AnalysisSummary(
            count = walks.size,
            firstStartMs = walks.minOf { it.startMs },
            lastStartMs = walks.maxOf { it.startMs },
            totalMiles = walks.sumOf { it.distanceMiles },
            medianDurationSec = median(walks.map { it.activeSec.toDouble() }).toLong(),
            avgHrBpm = mean(hr),
            medianHrBpm = if (hr.isEmpty()) 0 else median(hr.map { it.toDouble() }).toInt(),
            avgCadenceSpm = mean(spm),
            medianCadenceSpm = if (spm.isEmpty()) 0 else median(spm.map { it.toDouble() }).toInt(),
            walksWithHr = hr.size,
            walksWithCadence = spm.size,
        )
    }

    /** Weeks with walks only, oldest first. A walk's week is the Monday-start week of its start time. */
    fun weekly(walks: List<PhoneWalk>, zone: ZoneId = DEFAULT_ZONE): List<WeeklyPoint> =
        walks.groupBy { weekStartMs(it.startMs, zone) }
            .toSortedMap()
            .map { (weekStart, group) ->
                val hr = group.map { it.avgHrBpm }.filter { it > 0 }
                val spm = group.map { it.avgCadenceSpm }.filter { it > 0 }
                WeeklyPoint(
                    weekStartMs = weekStart,
                    walks = group.size,
                    miles = group.sumOf { it.distanceMiles },
                    avgHrBpm = if (hr.isEmpty()) null else hr.average(),
                    avgCadenceSpm = if (spm.isEmpty()) null else spm.average(),
                )
            }

    fun weekStartMs(startMs: Long, zone: ZoneId = DEFAULT_ZONE): Long =
        Instant.ofEpochMilli(startMs).atZone(zone)
            .toLocalDate()
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli()

    /** Longest walks first; ties broken by newest. */
    fun topByDistance(walks: List<PhoneWalk>, n: Int = 5): List<PhoneWalk> =
        walks.sortedWith(compareByDescending<PhoneWalk> { it.distanceMiles }.thenByDescending { it.startMs }).take(n)

    /** Highest cadence first; walks without cadence are excluded. */
    fun topByCadence(walks: List<PhoneWalk>, n: Int = 5): List<PhoneWalk> =
        walks.filter { it.avgCadenceSpm > 0 }
            .sortedWith(compareByDescending<PhoneWalk> { it.avgCadenceSpm }.thenByDescending { it.startMs })
            .take(n)

    fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val s = values.sorted()
        val mid = s.size / 2
        return if (s.size % 2 == 1) s[mid] else (s[mid - 1] + s[mid]) / 2.0
    }

    private fun mean(values: List<Int>): Int =
        if (values.isEmpty()) 0 else Math.round(values.average()).toInt()
}
