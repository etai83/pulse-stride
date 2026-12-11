package com.harpaz.pulsestride.health

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

/**
 * Runtime permissions needed before the health-type workout foreground service and
 * ExerciseClient can start on Wear OS 4+ (targetSdk 34).
 */
object WorkoutPermissions {
    /** Must all be granted to start a walk. */
    val required: Array<String> = arrayOf(
        Manifest.permission.ACTIVITY_RECOGNITION,
        Manifest.permission.BODY_SENSORS,
    )

    /** Requested together with the required ones; a walk can run without them. */
    val optional: Array<String> = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.POST_NOTIFICATIONS,
    )

    val all: Array<String> = required + optional

    fun isGranted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun hasRequired(context: Context): Boolean = required.all { isGranted(context, it) }

    fun hasLocation(context: Context): Boolean =
        isGranted(context, Manifest.permission.ACCESS_FINE_LOCATION)
}
