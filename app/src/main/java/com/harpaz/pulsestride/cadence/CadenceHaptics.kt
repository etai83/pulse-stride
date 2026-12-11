package com.harpaz.pulsestride.cadence

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log

/** Haptic feedback service (PRD 3.4). */
class CadenceHaptics(context: Context) {
    private val vibrator: Vibrator? = runCatching {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    }.getOrNull()

    fun onEvent(event: CadenceEvent) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching {
            when (event) {
                CadenceEvent.ENTERED_OPTIMAL ->
                    v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
                CadenceEvent.UNDER_PACE_WARNING ->
                    v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 40, 60, 40), -1))
            }
        }.onFailure { Log.w("CadenceHaptics", "vibrate failed", it) }
    }
}
