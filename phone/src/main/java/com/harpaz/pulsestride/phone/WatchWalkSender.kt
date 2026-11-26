package com.harpaz.pulsestride.phone

import android.content.Context
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.tasks.await

/** Sends walks to the PulseStride watch app over the Wearable Data Layer. */
class WatchWalkSender(context: Context) {
    private val appContext = context.applicationContext

    suspend fun connectedWatchNames(): List<String> =
        Wearable.getNodeClient(appContext).connectedNodes.await().map { it.displayName }

    /** Returns the number of DataItems (batches) written. */
    suspend fun send(walks: List<PhoneWalk>): Int {
        if (walks.isEmpty()) return 0
        val dataClient = Wearable.getDataClient(appContext)
        val syncId = System.currentTimeMillis()
        val batches = walks.chunked(WalkTransferContract.MAX_WALKS_PER_BATCH)
        batches.forEachIndexed { index, batch ->
            val request = PutDataMapRequest.create("${WalkTransferContract.PATH_PREFIX}/$syncId/$index").apply {
                dataMap.putLong(WalkTransferContract.KEY_SYNC_ID, syncId)
                dataMap.putDataMapArrayList(
                    WalkTransferContract.KEY_WALKS,
                    ArrayList(batch.map { it.toDataMap() }),
                )
            }
            dataClient.putDataItem(request.asPutDataRequest().setUrgent()).await()
        }
        return batches.size
    }

    private fun PhoneWalk.toDataMap(): DataMap = DataMap().apply {
        putString(WalkTransferContract.F_ID, id)
        putLong(WalkTransferContract.F_START_MS, startMs)
        putLong(WalkTransferContract.F_END_MS, endMs)
        putLong(WalkTransferContract.F_ACTIVE_SEC, activeSec)
        putDouble(WalkTransferContract.F_DISTANCE_MILES, distanceMiles)
        putInt(WalkTransferContract.F_AVG_HR, avgHrBpm)
        putInt(WalkTransferContract.F_AVG_SPM, avgCadenceSpm)
        putString(WalkTransferContract.F_SOURCE, WalkTransferContract.SOURCE_HEALTH_CONNECT)
    }
}
