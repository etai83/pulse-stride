package com.harpaz.pulsestride.sync

import android.util.Log
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.harpaz.pulsestride.data.PulseStrideDatabase
import com.harpaz.pulsestride.data.RoomWalkRepository
import com.harpaz.pulsestride.model.WalkSession
import com.harpaz.pulsestride.model.WalkSource
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await

/**
 * Receives Google walks (read from Health Connect on the phone) over the Wearable Data
 * Layer and upserts them into the local Room history with ids `hc_<startMs>`.
 */
class WalkDataLayerListenerService : WearableListenerService() {

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        val items = dataEvents
            .filter { it.type == DataEvent.TYPE_CHANGED }
            .map { it.dataItem.freeze() }
            .filter { it.uri.path?.startsWith(WalkTransferContract.PATH_PREFIX) == true }
        if (items.isEmpty()) return

        val repository = RoomWalkRepository(
            PulseStrideDatabase.getInstance(applicationContext).walkSessionDao(),
        )
        val dataClient = Wearable.getDataClient(applicationContext)

        // onDataChanged runs on a background binder thread, so blocking here is allowed.
        runBlocking {
            for (item in items) {
                val walks = DataMapItem.fromDataItem(item).dataMap
                    .getDataMapArrayList(WalkTransferContract.KEY_WALKS)
                    .orEmpty()
                    .mapNotNull { it.toWalkSession() }
                val result = repository.importWalks(walks)
                Log.i(TAG, "Imported ${walks.size} walks from ${item.uri.path}: $result")
                runCatching { dataClient.deleteDataItems(item.uri).await() }
                    .onFailure { Log.w(TAG, "Could not delete ${item.uri}", it) }
            }
        }
    }

    private fun DataMap.toWalkSession(): WalkSession? {
        val startMs = getLong(WalkTransferContract.F_START_MS, -1L)
        val endMs = getLong(WalkTransferContract.F_END_MS, -1L)
        if (startMs <= 0L || endMs < startMs) return null
        return WalkSession(
            id = getString(WalkTransferContract.F_ID) ?: "hc_$startMs",
            startedAtMs = startMs,
            endedAtMs = endMs,
            activeDurationSec = getLong(WalkTransferContract.F_ACTIVE_SEC, (endMs - startMs) / 1000L),
            distanceMiles = getDouble(WalkTransferContract.F_DISTANCE_MILES, 0.0),
            avgHrBpm = getInt(WalkTransferContract.F_AVG_HR, 0),
            avgCadenceSpm = getInt(WalkTransferContract.F_AVG_SPM, 0),
            recoverySec = 0L,
            targetRestBpm = 0,
            source = getString(WalkTransferContract.F_SOURCE) ?: WalkSource.HEALTH_CONNECT,
        )
    }

    private companion object {
        const val TAG = "PulseStrideSync"
    }
}
