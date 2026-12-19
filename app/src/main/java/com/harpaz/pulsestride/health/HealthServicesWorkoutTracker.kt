package com.harpaz.pulsestride.health

import android.content.Context
import android.os.SystemClock
import androidx.health.services.client.ExerciseClient
import androidx.health.services.client.ExerciseUpdateCallback
import androidx.health.services.client.HealthServices
import androidx.health.services.client.clearUpdateCallback
import androidx.health.services.client.data.Availability
import androidx.health.services.client.data.DataType
import androidx.health.services.client.data.ExerciseConfig
import androidx.health.services.client.data.ExerciseLapSummary
import androidx.health.services.client.data.ExerciseType
import androidx.health.services.client.data.ExerciseUpdate
import androidx.health.services.client.endExercise
import androidx.health.services.client.flush
import androidx.health.services.client.getCapabilities
import androidx.health.services.client.getCurrentExerciseInfo
import androidx.health.services.client.data.ExerciseTrackedStatus
import androidx.health.services.client.pauseExercise
import androidx.health.services.client.resumeExercise
import androidx.health.services.client.startExercise
import com.harpaz.pulsestride.cadence.CadenceEvent
import com.harpaz.pulsestride.cadence.CadenceZones
import com.harpaz.pulsestride.model.LiveWorkoutState
import com.harpaz.pulsestride.model.SettingsRepository
import com.harpaz.pulsestride.model.WorkoutPhase
import com.harpaz.pulsestride.model.WorkoutTracker
import com.harpaz.pulsestride.service.WorkoutForegroundService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToInt

fun interface MonotonicClock {
    fun elapsedRealtimeMs(): Long
}

object SystemMonotonicClock : MonotonicClock {
    override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()
}

data class CumulativeDeltaResult<T>(
    val nextBaseline: T,
    val delta: T,
)

/**
 * Computes a non-negative delta from a cumulative Health Services counter.
 * The first sample only establishes the baseline and yields a 0 delta.
 */
fun computeCumulativeDelta(
    previousBaseline: Double?,
    currentTotal: Double,
): CumulativeDeltaResult<Double> {
    if (previousBaseline == null) {
        return CumulativeDeltaResult(nextBaseline = currentTotal, delta = 0.0)
    }
    return CumulativeDeltaResult(
        nextBaseline = currentTotal,
        delta = (currentTotal - previousBaseline).coerceAtLeast(0.0),
    )
}

/**
 * Computes a non-negative delta from a cumulative Health Services step counter.
 * The first sample only establishes the baseline and yields a 0 delta.
 */
fun computeCumulativeDelta(
    previousBaseline: Long?,
    currentTotal: Long,
): CumulativeDeltaResult<Long> {
    if (previousBaseline == null) {
        return CumulativeDeltaResult(nextBaseline = currentTotal, delta = 0L)
    }
    return CumulativeDeltaResult(
        nextBaseline = currentTotal,
        delta = (currentTotal - previousBaseline).coerceAtLeast(0L),
    )
}

/**
 * [WorkoutTracker] backed by Wear OS Health Services [ExerciseClient] using
 * [ExerciseType.WALKING] and a health foreground service.
 */
class HealthServicesWorkoutTracker(
    private val context: Context,
    private val scope: CoroutineScope,
    private val exerciseClient: ExerciseClient = HealthServices.getClient(context).exerciseClient,
    private val clock: MonotonicClock = SystemMonotonicClock,
    initialTargetBpm: Int = SettingsRepository.DEFAULT_TARGET_BPM,
) : WorkoutTracker {

    private val accumulator = WorkoutSessionAccumulator(initialTargetBpm)
    override val state: StateFlow<LiveWorkoutState> = accumulator.state

    private val lifecycleMutex = Mutex()
    private var tickerJob: Job? = null
    private var lastCumulativeDistanceMeters: Double? = null
    private var lastCumulativeSteps: Long? = null

    private val updateCallback = object : ExerciseUpdateCallback {
        override fun onRegistered() = Unit

        override fun onRegistrationFailed(throwable: Throwable) = Unit

        override fun onExerciseUpdateReceived(update: ExerciseUpdate) {
            val nowMs = clock.elapsedRealtimeMs()
            val metrics = update.latestMetrics

            val hrPoints = metrics.getData(DataType.HEART_RATE_BPM)
            for (point in hrPoints) {
                val bpm = point.value.roundToInt()
                accumulator.onHeartRate(bpm, nowMs)
            }

            val distanceTotal = metrics.getData(DataType.DISTANCE_TOTAL)?.total
            val deltaDistance = if (distanceTotal != null) {
                val result = computeCumulativeDelta(lastCumulativeDistanceMeters, distanceTotal)
                lastCumulativeDistanceMeters = result.nextBaseline
                result.delta
            } else {
                0.0
            }

            val spmPoints = metrics.getData(DataType.STEPS_PER_MINUTE)
                .sortedBy { it.timeDurationFromBoot }
            for (point in spmPoints) {
                val sampleMs = point.timeDurationFromBoot.toMillis()
                accumulator.onStepsPerMinute(point.value.toDouble(), sampleMs, nowMs)
            }

            val stepIntervals = if (spmPoints.isEmpty()) {
                metrics.getData(DataType.STEPS).sortedBy { it.endDurationFromBoot }
            } else {
                emptyList()
            }
            var fedStepInterval = false
            for (point in stepIntervals) {
                if (point.value > 0L) {
                    accumulator.onStepInterval(
                        steps = point.value,
                        startMs = point.startDurationFromBoot.toMillis(),
                        endMs = point.endDurationFromBoot.toMillis(),
                        nowMs = nowMs,
                    )
                    fedStepInterval = true
                }
            }

            val stepsTotal = metrics.getData(DataType.STEPS_TOTAL)?.total
            val deltaSteps = if (stepsTotal != null) {
                val result = computeCumulativeDelta(lastCumulativeSteps, stepsTotal)
                lastCumulativeSteps = result.nextBaseline
                result.delta
            } else {
                0L
            }

            if (stepsTotal != null && deltaSteps == 0L && !fedStepInterval) {
                accumulator.onStepBaselineObserved(nowMs)
            }

            if (deltaSteps > 0L && android.util.Log.isLoggable(TAG, android.util.Log.DEBUG)) {
                android.util.Log.d(TAG, "steps batch +$deltaSteps at $nowMs")
            }
            if (deltaDistance > 0.0 || deltaSteps > 0L) {
                accumulator.onActiveDelta(
                    deltaDistanceMeters = deltaDistance,
                    deltaSteps = deltaSteps,
                    nowMs = nowMs,
                    feedCadenceSteps = spmPoints.isEmpty() && !fedStepInterval,
                )
            }
        }

        override fun onLapSummaryReceived(lapSummary: ExerciseLapSummary) = Unit

        override fun onAvailabilityChanged(
            dataType: DataType<*, *>,
            availability: Availability,
        ) = Unit
    }

    override suspend fun startWalk() = lifecycleMutex.withLock {
        if (!WorkoutPermissions.hasRequired(context)) {
            throw SecurityException(
                "Missing runtime permission for workout (ACTIVITY_RECOGNITION / BODY_SENSORS)",
            )
        }
        if (state.value.phase == WorkoutPhase.ACTIVE || state.value.phase == WorkoutPhase.PAUSED) {
            return@withLock
        }

        // End any stale owned exercise left behind in WHS (e.g. after a previous error or crash)
        // so startExercise() does not throw or stall on an orphaned session.
        val existing = runCatching { exerciseClient.getCurrentExerciseInfo() }.getOrNull()
        if (existing?.exerciseTrackedStatus == ExerciseTrackedStatus.OWNED_EXERCISE_IN_PROGRESS) {
            android.util.Log.w(TAG, "ending stale owned exercise before startWalk")
            runCatching { exerciseClient.endExercise() }
        }

        lastCumulativeDistanceMeters = null
        lastCumulativeSteps = null

        WorkoutForegroundService.start(context)
        try {
            exerciseClient.setUpdateCallback(updateCallback)
            exerciseClient.startExercise(walkingConfig())
        } catch (t: Throwable) {
            android.util.Log.e(TAG, "startExercise failed; rolling back foreground service", t)
            runCatching { exerciseClient.clearUpdateCallback(updateCallback) }
            runCatching { WorkoutForegroundService.stop(context) }
            throw t
        }
        accumulator.startWalk(clock.elapsedRealtimeMs())
        startTickerLocked()
    }

    private fun startTickerLocked() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                delay(TICK_INTERVAL_MS)
                accumulator.onTick(clock.elapsedRealtimeMs())
            }
        }
    }

    private suspend fun walkingConfig(): ExerciseConfig {
        val dataTypes = mutableSetOf<DataType<*, *>>(
            DataType.HEART_RATE_BPM,
            DataType.DISTANCE_TOTAL,
            DataType.STEPS_TOTAL,
        )
        val supported = runCatching {
            exerciseClient.getCapabilities()
                .getExerciseTypeCapabilities(ExerciseType.WALKING)
                .supportedDataTypes
        }.getOrNull()
        if (supported != null) {
            if (DataType.STEPS_PER_MINUTE in supported) {
                dataTypes += DataType.STEPS_PER_MINUTE
            }
            if (DataType.STEPS in supported) {
                dataTypes += DataType.STEPS
            }
        }
        android.util.Log.i(TAG, "starting WALKING with dataTypes=${dataTypes.map { it.name }}")
        return ExerciseConfig.Builder(ExerciseType.WALKING)
            .setDataTypes(dataTypes)
            .setIsAutoPauseAndResumeEnabled(false)
            .setIsGpsEnabled(WorkoutPermissions.hasLocation(context))
            .build()
    }

    /**
     * Flushes buffered Health Services metrics while a walk is active (e.g. when the user opens
     * the cadence tile after the screen was off). No-op when idle so no sensors are woken.
     */
    suspend fun flushIfActive() {
        if (state.value.phase != WorkoutPhase.ACTIVE) return
        runCatching { exerciseClient.flush() }
    }

    /**
     * Health Services keeps an exercise running when our process dies (e.g. a low-memory
     * kill mid-walk). On the next start (app, sticky foreground service or tile binding) the
     * in-memory state was IDLE, so the tile showed "READY / -- SPM / -- BPM" while the walk
     * was still being tracked. When the process died WHS also logged "Client lacking
     * permissions" and stopped tracking, so re-attaching alone gets no data: call this from
     * the foreground (while-in-use permissions available) and restart the exercise.
     */
    suspend fun reattachIfInProgress(): Boolean = lifecycleMutex.withLock {
        val currentPhase = state.value.phase
        if (currentPhase != WorkoutPhase.IDLE && currentPhase != WorkoutPhase.COMPLETED) return@withLock false
        val info = runCatching { exerciseClient.getCurrentExerciseInfo() }.getOrNull() ?: return@withLock false
        android.util.Log.i(TAG, "reattach check: trackedStatus=${info.exerciseTrackedStatus} type=${info.exerciseType}")
        if (info.exerciseTrackedStatus != ExerciseTrackedStatus.OWNED_EXERCISE_IN_PROGRESS) return@withLock false
        lastCumulativeDistanceMeters = null
        lastCumulativeSteps = null
        if (!WorkoutPermissions.hasRequired(context)) return@withLock false
        WorkoutForegroundService.start(context)
        try {
            exerciseClient.setUpdateCallback(updateCallback)
            val config = walkingConfig()
            val started = runCatching { exerciseClient.startExercise(config) }
            if (started.isFailure) {
                android.util.Log.w(TAG, "reattach startExercise failed; ending stale exercise and retrying", started.exceptionOrNull())
                runCatching { exerciseClient.endExercise() }
                exerciseClient.startExercise(config)
            }
        } catch (t: Throwable) {
            android.util.Log.e(TAG, "reattachIfInProgress failed; rolling back foreground service", t)
            runCatching { exerciseClient.clearUpdateCallback(updateCallback) }
            runCatching { WorkoutForegroundService.stop(context) }
            return@withLock false
        }
        accumulator.startWalk(clock.elapsedRealtimeMs())
        startTickerLocked()
        true
    }

    override suspend fun pause() = lifecycleMutex.withLock {
        if (state.value.phase == WorkoutPhase.ACTIVE) {
            runCatching { exerciseClient.pauseExercise() }
                .onFailure { android.util.Log.w(TAG, "pauseExercise failed", it) }
        }
        accumulator.pause(clock.elapsedRealtimeMs())
    }

    override suspend fun resume() = lifecycleMutex.withLock {
        if (state.value.phase == WorkoutPhase.PAUSED) {
            runCatching { exerciseClient.resumeExercise() }
                .onFailure { android.util.Log.w(TAG, "resumeExercise failed", it) }
        }
        accumulator.resume(clock.elapsedRealtimeMs())
    }

    override suspend fun endWalkToRecovery() {
        // Keep ExerciseClient running so the live heart-rate stream continues
        // without switching to a different client.
        accumulator.endWalkToRecovery(clock.elapsedRealtimeMs())
    }

    fun setCadenceEventListener(listener: ((CadenceEvent) -> Unit)?) {
        accumulator.cadenceEventListener = listener
    }

    override suspend fun updateCadenceZones(zones: CadenceZones) {
        accumulator.updateCadenceZones(zones, clock.elapsedRealtimeMs())
    }

    override suspend fun updateTargetBpm(bpm: Int) {
        accumulator.updateTargetBpm(bpm)
    }

    override suspend fun finish() = lifecycleMutex.withLock {
        tickerJob?.cancel()
        tickerJob = null
        runCatching { exerciseClient.clearUpdateCallback(updateCallback) }
        runCatching { exerciseClient.endExercise() }
        runCatching { WorkoutForegroundService.stop(context) }
        accumulator.finish(clock.elapsedRealtimeMs())
    }

    private companion object {
        const val TICK_INTERVAL_MS = 1_000L
        const val TAG = "PulseStrideCadence"
    }
}
