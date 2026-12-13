package com.harpaz.pulsestride.tile

import com.harpaz.pulsestride.model.LiveWorkoutState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide latest workout state, read by [CadenceTileService]. The tile service runs in
 * the app process, so while a walk runs (kept alive by the health foreground service) the
 * tile sees live values; when the process is gone the tile shows its idle layout.
 */
object LiveWorkoutStore {
    private val _state = MutableStateFlow<LiveWorkoutState?>(null)
    val state: StateFlow<LiveWorkoutState?> = _state.asStateFlow()

    private val _tileVisible = MutableStateFlow(false)
    val tileVisible: StateFlow<Boolean> = _tileVisible.asStateFlow()

    fun publish(value: LiveWorkoutState) {
        _state.value = value
    }

    fun setTileVisible(visible: Boolean) {
        _tileVisible.value = visible
    }
}
