package com.harpaz.pulsestride.phone

import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSegment
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Duration
import java.time.Instant
import kotlin.math.roundToInt

/** Reads walking sessions (whatever app wrote them, e.g. Google Health / Fitbit) from Health Connect. */
class HealthConnectWalkReader(private val client: HealthConnectClient) {

    companion object {
        val REQUIRED_PERMISSIONS: Set<String> = setOf(
            HealthPermission.getReadPermission(ExerciseSessionRecord::class),
            HealthPermission.getReadPermission(StepsRecord::class),
            HealthPermission.getReadPermission(DistanceRecord::class),
            HealthPermission.getReadPermission(HeartRateRecord::class),
        )
        const val HISTORY_PERMISSION: String = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY
        val ALL_PERMISSIONS: Set<String> = REQUIRED_PERMISSIONS + HISTORY_PERMISSION

        private val PAUSE_SEGMENTS = setOf(
            ExerciseSegment.EXERCISE_SEGMENT_TYPE_PAUSE,
            ExerciseSegment.EXERCISE_SEGMENT_TYPE_REST,
        )
    }

    data class ReadResult(
        val walks: List<PhoneWalk>,
        val walkingSessionsFound: Int,
        val effectiveStart: Instant,
        val historyGranted: Boolean,
    )

    suspend fun grantedPermissions(): Set<String> =
        client.permissionController.getGrantedPermissions()

    suspend fun readWalks(monthsBack: Int, options: WalkFilterOptions): ReadResult {
        val granted = grantedPermissions()
        val historyGranted = HISTORY_PERMISSION in granted
        val end = Instant.now()
        var start = end.atZone(options.zone).minusMonths(monthsBack.toLong()).toInstant()
        if (!historyGranted) {
            // Without the history permission Health Connect only returns ~30 days before the
            // first grant. Clamp so the read does not fail.
            val floor = end.minus(Duration.ofDays(30))
            if (start.isBefore(floor)) start = floor
        }

        val sessions = mutableListOf<ExerciseSessionRecord>()
        var pageToken: String? = null
        do {
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = ExerciseSessionRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(start, end),
                    pageToken = pageToken,
                ),
            )
            sessions += response.records
            pageToken = response.pageToken
        } while (pageToken != null)

        val walking = sessions.filter { it.exerciseType == ExerciseSessionRecord.EXERCISE_TYPE_WALKING }
        val walks = walking
            .map { summarize(it) }
            .filter { WalkMath.passes(it, options) }
            .distinctBy { it.startMs }
            .sortedBy { it.startMs }

        return ReadResult(
            walks = walks,
            walkingSessionsFound = walking.size,
            effectiveStart = start,
            historyGranted = historyGranted,
        )
    }

    private suspend fun summarize(session: ExerciseSessionRecord): PhoneWalk {
        val range = TimeRangeFilter.between(session.startTime, session.endTime)
        val totalSec = Duration.between(session.startTime, session.endTime).seconds
        val pausedSec = session.segments
            .filter { it.segmentType in PAUSE_SEGMENTS }
            .sumOf { Duration.between(it.startTime, it.endTime).seconds }
        val activeSec = (totalSec - pausedSec).coerceAtLeast(0L)

        val steps = aggregateOrNull(StepsRecord.COUNT_TOTAL, range) ?: 0L
        val meters = aggregateOrNull(DistanceRecord.DISTANCE_TOTAL, range)?.inMeters ?: 0.0
        val avgHr = aggregateOrNull(HeartRateRecord.BPM_AVG, range) ?: 0L

        return PhoneWalk(
            startMs = session.startTime.toEpochMilli(),
            endMs = session.endTime.toEpochMilli(),
            activeSec = activeSec,
            distanceMiles = WalkMath.metersToMiles(meters),
            avgHrBpm = avgHr.toDouble().roundToInt(),
            avgCadenceSpm = WalkMath.cadenceSpm(steps, activeSec),
        )
    }

    /** One metric per request so a missing permission only blanks that metric. */
    private suspend fun <T : Any> aggregateOrNull(metric: AggregateMetric<T>, range: TimeRangeFilter): T? =
        runCatching {
            client.aggregate(AggregateRequest(metrics = setOf(metric), timeRangeFilter = range))[metric]
        }.getOrNull()
}
