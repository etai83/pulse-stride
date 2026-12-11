package com.harpaz.pulsestride.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.harpaz.pulsestride.data.PulseStrideDatabase
import com.harpaz.pulsestride.data.RoomWalkRepository
import com.harpaz.pulsestride.sync.ImportedWalkJson
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * DEBUG ONLY. Imports `files/takeout_walks.json` (written by tools/takeout_import.py and
 * copied in with `adb exec-in run-as ...`) into the walk history, then renames it to
 * `takeout_walks.imported.json`. Result is logged under the `PulseStrideImport` tag.
 *
 * adb shell am broadcast -a com.harpaz.pulsestride.DEBUG_IMPORT_TAKEOUT \
 *     -n com.harpaz.pulsestride/.debug.DebugTakeoutImportReceiver
 */
class DebugTakeoutImportReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val file = File(appContext.filesDir, FILE_NAME)
                if (!file.exists()) {
                    Log.w(TAG, "No ${file.absolutePath}; push it first")
                    return@launch
                }
                val walks = ImportedWalkJson.parse(file.readText())
                val repository = RoomWalkRepository(
                    PulseStrideDatabase.getInstance(appContext).walkSessionDao(),
                )
                val result = repository.importWalks(walks)
                file.renameTo(File(appContext.filesDir, "takeout_walks.imported.json"))
                Log.i(TAG, "Takeout import: parsed=${walks.size} $result")
            } catch (t: Throwable) {
                Log.e(TAG, "Takeout import failed", t)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "PulseStrideImport"
        const val FILE_NAME = "takeout_walks.json"
    }
}
