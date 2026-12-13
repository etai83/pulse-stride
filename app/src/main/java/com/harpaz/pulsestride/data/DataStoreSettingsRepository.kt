package com.harpaz.pulsestride.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.harpaz.pulsestride.cadence.CadenceZones
import com.harpaz.pulsestride.model.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "pulse_stride_settings",
)

class DataStoreSettingsRepository(
    private val dataStore: DataStore<Preferences>,
) : SettingsRepository {

    constructor(context: Context) : this(context.settingsDataStore)

    override val targetRestBpm: Flow<Int> = dataStore.data.map { prefs ->
        (prefs[TARGET_REST_BPM_KEY] ?: SettingsRepository.DEFAULT_TARGET_BPM)
            .coerceIn(SettingsRepository.MIN_TARGET_BPM, SettingsRepository.MAX_TARGET_BPM)
    }

    override suspend fun setTargetRestBpm(bpm: Int) {
        val clamped = bpm.coerceIn(
            SettingsRepository.MIN_TARGET_BPM,
            SettingsRepository.MAX_TARGET_BPM,
        )
        dataStore.edit { prefs ->
            prefs[TARGET_REST_BPM_KEY] = clamped
        }
    }

    override val cadenceZones: Flow<CadenceZones> = dataStore.data.map { prefs ->
        CadenceZones.of(
            prefs[OPTIMAL_MIN_KEY] ?: CadenceZones.DEFAULT_OPTIMAL_MIN,
            prefs[OPTIMAL_MAX_KEY] ?: CadenceZones.DEFAULT_OPTIMAL_MAX,
        )
    }

    override suspend fun setCadenceZones(zones: CadenceZones) {
        val valid = CadenceZones.of(zones.optimalMin, zones.optimalMax)
        dataStore.edit { prefs ->
            prefs[OPTIMAL_MIN_KEY] = valid.optimalMin
            prefs[OPTIMAL_MAX_KEY] = valid.optimalMax
        }
    }

    private companion object {
        val TARGET_REST_BPM_KEY = intPreferencesKey("target_rest_bpm")
        val OPTIMAL_MIN_KEY = intPreferencesKey("cadence_optimal_min")
        val OPTIMAL_MAX_KEY = intPreferencesKey("cadence_optimal_max")
    }
}
