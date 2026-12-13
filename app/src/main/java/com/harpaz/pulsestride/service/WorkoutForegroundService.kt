package com.harpaz.pulsestride.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import com.harpaz.pulsestride.health.WorkoutPermissions

/**
 * Foreground service with type=health that keeps ExerciseClient callbacks alive
 * during active walks and recovery, including ambient mode.
 */
class WorkoutForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("PulseStride")
            .setContentText("Workout tracking active")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .build()

        // Starting a health-type foreground service throws a SecurityException when the
        // runtime permissions (ACTIVITY_RECOGNITION / BODY_SENSORS) were not granted.
        // Never crash the app for that: stop the service instead.
        // Health Services re-checks location access once the app leaves the foreground. With
        // only the "health" type the GPS-enabled walk loses ACCESS_FINE_LOCATION in the
        // background, so WHS stops tracking and the walk (and tile) freeze. Add the
        // "location" type whenever location is granted.
        var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
        if (WorkoutPermissions.hasLocation(this)) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        }
        try {
            startForeground(NOTIFICATION_ID, notification, type)
        } catch (e: SecurityException) {
            Log.w(TAG, "Cannot start health foreground service, permission missing", e)
            stopSelf()
            return START_NOT_STICKY
        }
        // Not sticky: a system restart after a process death has no exercise data (WHS stops
        // tracking when the client dies) and only left a misleading "tracking active"
        // notification. Opening the app resumes the walk instead (MainActivity.onResume).
        return START_NOT_STICKY
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Workout Tracking",
                NotificationManager.IMPORTANCE_LOW,
            )
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val TAG = "WorkoutFgService"
        private const val CHANNEL_ID = "pulsestride_workout"
        private const val NOTIFICATION_ID = 1001
        const val ACTION_START = "com.harpaz.pulsestride.action.START_WORKOUT"
        const val ACTION_STOP = "com.harpaz.pulsestride.action.STOP_WORKOUT"

        fun start(context: Context) {
            val intent = Intent(context, WorkoutForegroundService::class.java).apply {
                action = ACTION_START
            }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, WorkoutForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.stopService(intent)
        }
    }
}
