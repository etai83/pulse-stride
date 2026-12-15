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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import com.harpaz.pulsestride.cadence.CadenceHaptics
import com.harpaz.pulsestride.debug.DebugReplayHooks
import com.harpaz.pulsestride.health.WorkoutSessionAccumulator
import com.harpaz.pulsestride.tile.CadenceTileUpdater
import com.harpaz.pulsestride.tile.LiveWorkoutStore

/**
 * Manual dependency container for PulseStride. One per process ([get]) so the running
 * workout survives activity recreation and is shared with the cadence tile.
 */
class AppContainer(
    context: Context,
) {
    companion object {
        @Volatile private var instance: AppContainer? = null

        fun get(context: Context): AppContainer =
            instance ?: synchronized(this) {
                instance ?: AppContainer(context.applicationContext).also {
                    instance = it
                    it.startLiveBridges()
                }
            }
    }

    private val appContext: Context = context.applicationContext
    private val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val walkRepository: WalkRepository by lazy {
        RoomWalkRepository(PulseStrideDatabase.getInstance(appContext).walkSessionDao())
    }

    val settingsRepository: SettingsRepository by lazy {
        DataStoreSettingsRepository(appContext)
    }

    val workoutTracker: WorkoutTracker by lazy {
        val haptics = CadenceHaptics(appContext)
        DebugReplayHooks.wrapWorkoutTracker(
            scope = appScope,
            onCadenceEvent = haptics::onEvent,
        ) {
            try {
                HealthServicesWorkoutTracker(
                    context = appContext,
                    scope = appScope,
                )
            } catch (_: Throwable) {
                FakeWorkoutTracker()
            }
        }
    }

    /** Haptics, tile publishing and cadence-zone settings for the running workout. */
    private fun startLiveBridges() {
        val haptics = CadenceHaptics(appContext)
        when (val t = workoutTracker) {
            is HealthServicesWorkoutTracker -> t.setCadenceEventListener(haptics::onEvent)
            is FakeWorkoutTracker -> t.setCadenceEventListener(haptics::onEvent)
        }
        val tileUpdater = CadenceTileUpdater(appContext)
        appScope.launch {
            workoutTracker.state.collect { state ->
                LiveWorkoutStore.publish(state)
                tileUpdater.onState(state)
            }
        }
        appScope.launch {
            settingsRepository.cadenceZones.distinctUntilChanged().collect { zones ->
                workoutTracker.updateCadenceZones(zones)
            }
        }
    }

    /** Called when the app comes to the foreground: resume a walk orphaned by a process death. */
    fun resumeOrphanedWalk() {
        val t = DebugReplayHooks.asHealthServicesTracker(workoutTracker) ?: return
        appScope.launch {
            if (runCatching { t.reattachIfInProgress() }.getOrDefault(false)) {
                if (activeWalkStartedAtMs == null) markWalkStarted()
            }
        }
    }

    /** Flushes buffered Health Services metrics while a walk is active; no-op when idle. */
    fun flushActiveWalk() {
        val t = DebugReplayHooks.asHealthServicesTracker(workoutTracker) ?: return
        if (t.state.value.phase != com.harpaz.pulsestride.model.WorkoutPhase.ACTIVE) return
        appScope.launch { t.flushIfActive() }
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
