package com.harpaz.pulsestride.debug

import com.harpaz.pulsestride.cadence.CadenceEvent
import com.harpaz.pulsestride.cadence.CadenceSnapshot
import com.harpaz.pulsestride.cadence.CadenceZones
import com.harpaz.pulsestride.health.FakeWorkoutTracker
import com.harpaz.pulsestride.health.HealthServicesWorkoutTracker
import com.harpaz.pulsestride.model.LiveWorkoutState
import com.harpaz.pulsestride.model.SettingsRepository
import com.harpaz.pulsestride.model.WorkoutPhase
import com.harpaz.pulsestride.model.WorkoutTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * DEBUG-ONLY [WorkoutTracker] wrapper that delegates to the real tracker by default
 * (preserving PR #3 idle battery-drain guardrails) and can hot-swap to a [ReplayWorkoutTracker]
 * when triggered via adb broadcast or activity intent extras.
 */
class DebugSwitchableWorkoutTracker(
    private val scope: CoroutineScope,
    private val onCadenceEvent: (CadenceEvent) -> Unit,
    private val realTrackerProvider: () -> WorkoutTracker,
) : WorkoutTracker {

    private val realTracker: WorkoutTracker by lazy {
        realTrackerProvider().also { tracker ->
            when (tracker) {
                is HealthServicesWorkoutTracker -> tracker.setCadenceEventListener(onCadenceEvent)
                is FakeWorkoutTracker -> tracker.setCadenceEventListener(onCadenceEvent)
            }
        }
    }

    private var replayTracker: ReplayWorkoutTracker? = null
    private var collectorJob: Job? = null
    private var latestZones: CadenceZones = CadenceZones()
    private var latestTargetBpm: Int = SettingsRepository.DEFAULT_TARGET_BPM

    private val _state = MutableStateFlow(idleState())
    override val state: StateFlow<LiveWorkoutState> = _state.asStateFlow()

    val isReplayActive: Boolean
        get() = replayTracker != null

    fun currentHealthServicesTracker(): HealthServicesWorkoutTracker? {
        if (isReplayActive) return null
        return realTracker as? HealthServicesWorkoutTracker
    }

    suspend fun enterReplayMode(): ReplayWorkoutTracker {
        val tracker = ReplayWorkoutTracker(initialTargetBpm = latestTargetBpm).apply {
            setCadenceEventListener(onCadenceEvent)
            updateCadenceZones(latestZones)
        }
        replayTracker = tracker
        attachCollector(tracker)
        return tracker
    }

    fun exitReplayMode() {
        replayTracker = null
        collectorJob?.cancel()
        collectorJob = null
        _state.value = idleState()
    }

    private fun idleState(): LiveWorkoutState = LiveWorkoutState(
        phase = WorkoutPhase.IDLE,
        activeDurationSec = 0L,
        distanceMiles = 0.0,
        currentHrBpm = 0,
        avgHrBpm = 0,
        avgCadenceSpm = 0,
        recoveryElapsedSec = 0L,
        consecutiveAtTargetSec = 0,
        targetRestBpm = latestTargetBpm,
        recoveryMet = false,
        cadence = CadenceSnapshot(zones = latestZones),
    )

    fun activeReplayTracker(): ReplayWorkoutTracker? = replayTracker

    private fun activeDelegate(): WorkoutTracker {
        val currentReplay = replayTracker
        if (currentReplay != null) return currentReplay
        val real = realTracker
        if (collectorJob == null) {
            attachCollector(real)
        }
        return real
    }

    private fun attachCollector(delegate: WorkoutTracker) {
        collectorJob?.cancel()
        _state.value = delegate.state.value
        collectorJob = scope.launch {
            delegate.state.collect { _state.value = it }
        }
    }

    override suspend fun startWalk() {
        activeDelegate().startWalk()
    }

    override suspend fun pause() {
        activeDelegate().pause()
    }

    override suspend fun resume() {
        activeDelegate().resume()
    }

    override suspend fun endWalkToRecovery() {
        activeDelegate().endWalkToRecovery()
    }

    override suspend fun updateCadenceZones(zones: CadenceZones) {
        latestZones = zones
        (replayTracker ?: if (collectorJob != null) realTracker else null)?.updateCadenceZones(zones)
    }

    override suspend fun updateTargetBpm(bpm: Int) {
        latestTargetBpm = bpm
        (replayTracker ?: if (collectorJob != null) realTracker else null)?.updateTargetBpm(bpm)
    }

    override suspend fun finish() {
        activeDelegate().finish()
    }
}
