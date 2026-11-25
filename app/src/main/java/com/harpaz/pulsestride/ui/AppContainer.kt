package com.harpaz.pulsestride.ui

import android.content.Context
import com.harpaz.pulsestride.data.DataStoreSettingsRepository
import com.harpaz.pulsestride.data.PulseStrideDatabase
import com.harpaz.pulsestride.data.RoomWalkRepository
import com.harpaz.pulsestride.health.FakeWorkoutTracker
import com.harpaz.pulsestride.health.HealthServicesWorkoutTracker
import com.harpaz.pulsestride.model.LiveWorkoutState
import com.harpaz.pulsestride.model.SettingsRepository
import com.harpaz.pulsestride.model.WalkRepository
import com.harpaz.pulsestride.model.WalkSession
import com.harpaz.pulsestride.model.WorkoutTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Manual dependency container for PulseStride.
 */
class AppContainer(
    context: Context,
) {
    private val appContext: Context = context.applicationContext
    private val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val walkRepository: WalkRepository by lazy {
        RoomWalkRepository(PulseStrideDatabase.getInstance(appContext).walkSessionDao())
    }

    val settingsRepository: SettingsRepository by lazy {
        DataStoreSettingsRepository(appContext)
    }

    val workoutTracker: WorkoutTracker by lazy {
        try {
            HealthServicesWorkoutTracker(
                context = appContext,
                scope = appScope,
            )
        } catch (_: Throwable) {
            FakeWorkoutTracker()
        }
    }

    private var activeWalkStartedAtMs: Long? = null

    var pendingEndedSession: WalkSession? = null
        private set

    fun markWalkStarted(startedAtMs: Long = System.currentTimeMillis()) {
        activeWalkStartedAtMs = startedAtMs
        pendingEndedSession = null
    }

    fun captureEndedSession(
        state: LiveWorkoutState,
        endedAtMs: Long = System.currentTimeMillis(),
    ): WalkSession {
        val session = buildWalkSession(state = state, endedAtMs = endedAtMs)
        pendingEndedSession = session
        return session
    }

    fun buildWalkSession(
        state: LiveWorkoutState,
        endedAtMs: Long = System.currentTimeMillis(),
    ): WalkSession {
        val startedAtMs = activeWalkStartedAtMs ?: (endedAtMs - (state.activeDurationSec * 1_000L))
        return WalkSession(
            id = "walk_$startedAtMs",
            startedAtMs = startedAtMs,
            endedAtMs = endedAtMs,
            activeDurationSec = state.activeDurationSec,
            distanceMiles = state.distanceMiles,
            avgHrBpm = state.avgHrBpm,
            avgCadenceSpm = state.avgCadenceSpm,
            recoverySec = state.recoveryElapsedSec,
            targetRestBpm = state.targetRestBpm,
        )
    }

    fun clearPendingSession() {
        pendingEndedSession = null
        activeWalkStartedAtMs = null
    }
}
