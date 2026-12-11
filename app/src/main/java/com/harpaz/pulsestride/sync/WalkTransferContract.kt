package com.harpaz.pulsestride.sync

/**
 * Wire contract between the phone companion (`:phone`) and the watch app (`:app`).
 *
 * The phone writes one DataItem per batch at
 * `/pulsestride/walks/<syncId>/<batchIndex>` whose DataMap holds [KEY_WALKS], an
 * ArrayList<DataMap> with one entry per walk using the field keys below.
 * The watch upserts them and then deletes the DataItem.
 *
 * KEEP IN SYNC with phone/src/main/java/com/harpaz/pulsestride/phone/WalkTransferContract.kt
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

    /** DataItems are limited to ~100 KB; 100 walks per batch stays far below that. */
    const val MAX_WALKS_PER_BATCH = 100
}
