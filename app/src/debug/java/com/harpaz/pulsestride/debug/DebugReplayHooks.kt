package com.harpaz.pulsestride.debug

import android.content.Intent
import android.util.Log
import com.harpaz.pulsestride.cadence.CadenceEvent
import com.harpaz.pulsestride.health.HealthServicesWorkoutTracker
import com.harpaz.pulsestride.model.WorkoutTracker
import com.harpaz.pulsestride.ui.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * DEBUG-ONLY replay controller and hook bridge.
 * Allows unit tests and `adb` commands on `emulator-5554` to drive deterministic walk
 * replays and screen navigation without touching physical sensors.
 */
object DebugReplayHooks {
    private const val TAG = "PulseStrideReplay"

    const val EXTRA_ACTION = "action"
    const val EXTRA_FIXTURE = "fixture"
    const val EXTRA_SEED = "seed"
    const val EXTRA_SPEED = "speed"
    const val EXTRA_STOP_BEFORE_RECOVERY = "stop_before_recovery"
    const val EXTRA_ROUTE = "route"
    const val EXTRA_MAIN_REPLAY = "debug_replay"
    const val EXTRA_MAIN_ROUTE = "debug_route"

    private val replayScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var replayJob: Job? = null
    private var routeCounter = 0

    private val _debugRoute = MutableStateFlow<Pair<String, Int>?>(null)
    val debugRoute: StateFlow<Pair<String, Int>?> = _debugRoute.asStateFlow()

    fun wrapWorkoutTracker(
        scope: CoroutineScope,
        onCadenceEvent: (CadenceEvent) -> Unit,
        realTrackerProvider: () -> WorkoutTracker,
    ): WorkoutTracker = DebugSwitchableWorkoutTracker(
        scope = scope,
        onCadenceEvent = onCadenceEvent,
        realTrackerProvider = realTrackerProvider,
    )

    fun asHealthServicesTracker(tracker: WorkoutTracker): HealthServicesWorkoutTracker? =
        (tracker as? DebugSwitchableWorkoutTracker)?.currentHealthServicesTracker()
            ?: (tracker as? HealthServicesWorkoutTracker)

    fun onMainActivityIntent(appContainer: AppContainer, intent: Intent?) {
        if (intent == null) return
        val fixtureId = intent.getStringExtra(EXTRA_MAIN_REPLAY)
        val route = intent.getStringExtra(EXTRA_MAIN_ROUTE)
        if (!fixtureId.isNullOrBlank()) {
            intent.removeExtra(EXTRA_MAIN_REPLAY)
            val seed = if (intent.hasExtra(EXTRA_SEED)) intent.getLongExtra(EXTRA_SEED, 42L) else null
            val speed = intent.getIntExtra(EXTRA_SPEED, 2)
            val stopBeforeRecovery = intent.getBooleanExtra(EXTRA_STOP_BEFORE_RECOVERY, false)
            startReplay(
                appContainer = appContainer,
                fixtureId = fixtureId,
                seedOverride = seed,
                speed = speed,
                stopBeforeRecovery = stopBeforeRecovery,
            )
        }
        if (!route.isNullOrBlank()) {
            intent.removeExtra(EXTRA_MAIN_ROUTE)
            requestRoute(route)
        }
    }

    fun handleCommand(appContainer: AppContainer, intent: Intent) {
        val route = intent.getStringExtra(EXTRA_ROUTE)
        if (!route.isNullOrBlank()) {
            requestRoute(route)
        }

        val fixtureExtra = intent.getStringExtra(EXTRA_FIXTURE)
        val action = intent.getStringExtra(EXTRA_ACTION)
            ?: if (!fixtureExtra.isNullOrBlank()) "start" else null

        when (action) {
            "start" -> {
                val fixtureId = fixtureExtra ?: ReplayFixtures.ID_STEADY_OPTIMAL
                val seed = if (intent.hasExtra(EXTRA_SEED)) intent.getLongExtra(EXTRA_SEED, 42L) else null
                val speed = intent.getIntExtra(EXTRA_SPEED, 2)
                val stopBeforeRecovery = intent.getBooleanExtra(EXTRA_STOP_BEFORE_RECOVERY, false)
                startReplay(appContainer, fixtureId, seed, speed, stopBeforeRecovery)
            }
            "pause" -> replayScope.launch {
                val tracker = switchable(appContainer)?.activeReplayTracker()
                if (tracker == null) {
                    Log.w(TAG, "pause ignored: no active replay")
                    return@launch
                }
                tracker.pause()
                Log.i(TAG, "Replay paused: phase=${tracker.state.value.phase}")
            }
            "resume" -> replayScope.launch {
                val tracker = switchable(appContainer)?.activeReplayTracker()
                if (tracker == null) {
                    Log.w(TAG, "resume ignored: no active replay")
                    return@launch
                }
                tracker.resume()
                Log.i(TAG, "Replay resumed: phase=${tracker.state.value.phase}")
            }
            "auto_pause" -> replayScope.launch {
                val tracker = switchable(appContainer)?.activeReplayTracker()
                if (tracker == null) {
                    Log.w(TAG, "auto_pause ignored: no active replay")
                    return@launch
                }
                tracker.triggerAutoPause()
                Log.i(TAG, "Replay auto-paused: cadenceStatus=${tracker.state.value.cadence.status}")
            }
            "end" -> replayScope.launch {
                replayJob?.cancel()
                val tracker = switchable(appContainer)?.activeReplayTracker()
                if (tracker == null) {
                    Log.w(TAG, "end ignored: no active replay")
                    return@launch
                }
                tracker.endWalkToRecovery()
                requestRoute("Recovery")
                Log.i(TAG, "Replay ended to recovery: phase=${tracker.state.value.phase}")
            }
            "complete_recovery" -> replayScope.launch {
                val tracker = switchable(appContainer)?.activeReplayTracker()
                if (tracker == null) {
                    Log.w(TAG, "complete_recovery ignored: no active replay")
                    return@launch
                }
                tracker.completeRecovery()
                Log.i(TAG, "Replay recovery completed: recoveryMet=${tracker.state.value.recoveryMet}")
            }
            "save" -> replayScope.launch {
                val sw = switchable(appContainer)
                val tracker = sw?.activeReplayTracker()
                if (tracker == null) {
                    Log.w(TAG, "save ignored: no active replay")
                    return@launch
                }
                val session = appContainer.pendingEndedSession
                    ?: appContainer.captureEndedSession(tracker.state.value)
                appContainer.walkRepository.save(session)
                tracker.finish()
                appContainer.clearPendingSession()
                requestRoute("History")
                Log.i(TAG, "Replay walk saved: id=${session.id} duration=${session.activeDurationSec}s avgSpm=${session.avgCadenceSpm}")
            }
            "reset" -> replayScope.launch {
                replayJob?.cancel()
                replayJob = null
                switchable(appContainer)?.exitReplayMode()
                appContainer.clearPendingSession()
                requestRoute("ActiveWalk")
                Log.i(TAG, "Replay reset to IDLE")
            }
            null -> Unit
            else -> Log.w(TAG, "Unknown replay action: $action")
        }
    }

    private fun startReplay(
        appContainer: AppContainer,
        fixtureId: String,
        seedOverride: Long?,
        speed: Int,
        stopBeforeRecovery: Boolean,
    ) {
        val fixture = ReplayFixtures.byId(fixtureId, seedOverride)
        if (fixture == null) {
            Log.e(TAG, "Unknown fixture '$fixtureId'. Available: ${ReplayFixtures.all.map { it.id }}")
            return
        }
        val sw = switchable(appContainer) ?: return
        replayJob?.cancel()
        replayJob = replayScope.launch {
            appContainer.markWalkStarted()
            val tracker = sw.enterReplayMode()
            Log.i(TAG, "Starting replay '${fixture.id}' (seed=${fixture.seed}, speed=${speed}x, stopBeforeRecovery=$stopBeforeRecovery)")
            tracker.playFixtureAsync(
                fixture = fixture,
                speedMultiplier = speed,
                stopBeforeRecovery = stopBeforeRecovery,
                onSaveRequested = { state ->
                    val session = appContainer.captureEndedSession(state)
                    appContainer.walkRepository.save(session)
                    appContainer.clearPendingSession()
                },
            )
            val finalState = tracker.state.value
            Log.i(
                TAG,
                "Replay '${fixture.id}' finished playback: phase=${finalState.phase} spm=${finalState.cadence.spm} avgSpm=${finalState.avgCadenceSpm} inZone=${finalState.cadence.inZonePercent}% recoveryMet=${finalState.recoveryMet}",
            )
        }
    }

    private fun requestRoute(route: String) {
        routeCounter++
        _debugRoute.value = route to routeCounter
    }

    private fun switchable(appContainer: AppContainer): DebugSwitchableWorkoutTracker? =
        appContainer.workoutTracker as? DebugSwitchableWorkoutTracker
}
