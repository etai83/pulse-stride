package com.harpaz.pulsestride.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.harpaz.pulsestride.ui.AppContainer

/**
 * DEBUG ONLY. Triggers deterministic walk replays and screen navigation over `adb`.
 *
 * Example:
 * ```sh
 * adb -s emulator-5554 shell am broadcast -a com.harpaz.pulsestride.DEBUG_REPLAY \
 *     -n com.harpaz.pulsestride/.debug.DebugReplayReceiver \
 *     --es action start --es fixture steady_optimal --ei speed 4
 * ```
 */
class DebugReplayReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val appContainer = AppContainer.get(context.applicationContext)
        DebugReplayHooks.handleCommand(appContainer, intent)
    }
}
