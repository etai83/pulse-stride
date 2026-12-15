package com.harpaz.pulsestride.debug

import android.content.Intent
import com.harpaz.pulsestride.cadence.CadenceEvent
import com.harpaz.pulsestride.health.HealthServicesWorkoutTracker
import com.harpaz.pulsestride.model.WorkoutTracker
import com.harpaz.pulsestride.ui.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Release no-op hooks: ensures release builds contain zero replay code,
 * zero debug receivers, and zero idle overhead.
 */
object DebugReplayHooks {
    val debugRoute: StateFlow<Pair<String, Int>?> = MutableStateFlow(null)

    fun wrapWorkoutTracker(
        scope: CoroutineScope,
        onCadenceEvent: (CadenceEvent) -> Unit,
        realTrackerProvider: () -> WorkoutTracker,
    ): WorkoutTracker = realTrackerProvider()

    fun asHealthServicesTracker(tracker: WorkoutTracker): HealthServicesWorkoutTracker? =
        tracker as? HealthServicesWorkoutTracker

    fun onMainActivityIntent(appContainer: AppContainer, intent: Intent?) = Unit
}
