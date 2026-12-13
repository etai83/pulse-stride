package com.harpaz.pulsestride.phone

/**
 * KEEP IN SYNC with app/src/main/java/com/harpaz/pulsestride/sync/WalkTransferContract.kt
 */
object WalkTransferContract {
    const val PATH_PREFIX = "/pulsestride/walks"
    const val KEY_SYNC_ID = "syncId"
    const val KEY_WALKS = "walks"

    const val F_ID = "id"
    const val F_START_MS = "startMs"
    const val F_END_MS = "endMs"
    const val F_ACTIVE_SEC = "activeSec"
    const val F_DISTANCE_MILES = "distanceMiles"
    const val F_AVG_HR = "avgHr"
    const val F_AVG_SPM = "avgSpm"
    const val F_SOURCE = "source"

    const val SOURCE_HEALTH_CONNECT = "health_connect"
    const val MAX_WALKS_PER_BATCH = 100
}
