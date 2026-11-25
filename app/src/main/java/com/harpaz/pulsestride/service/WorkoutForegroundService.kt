package com.harpaz.pulsestride.service

import android.app.Service
import android.content.Intent
import android.os.IBinder

/**
 * Stub foreground service for health workout tracking.
 * Full notification and ExerciseClient lifecycle wiring belongs to a later stage.
 */
class WorkoutForegroundService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_NOT_STICKY
    }
}
