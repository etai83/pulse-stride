package com.harpaz.pulsestride.health

import android.Manifest
import android.app.Application
import androidx.concurrent.futures.ResolvableFuture
import androidx.health.services.client.ExerciseClient
import androidx.health.services.client.ExerciseUpdateCallback
import androidx.health.services.client.data.BatchingMode
import androidx.health.services.client.data.ExerciseCapabilities
import androidx.health.services.client.data.ExerciseConfig
import androidx.health.services.client.data.ExerciseGoal
import androidx.health.services.client.data.ExerciseInfo
import androidx.health.services.client.data.ExerciseTrackedStatus
import androidx.health.services.client.data.ExerciseType
import androidx.health.services.client.data.ExerciseTypeConfig
import androidx.health.services.client.data.WarmUpConfig
import androidx.test.core.app.ApplicationProvider
import com.google.common.util.concurrent.ListenableFuture
import com.harpaz.pulsestride.model.WorkoutPhase
import com.harpaz.pulsestride.service.WorkoutForegroundService
import com.harpaz.pulsestride.tile.CadenceTileModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.Executor

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HealthServicesWorkoutTrackerTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        shadowOf(app).grantPermissions(
            Manifest.permission.ACTIVITY_RECOGNITION,
            Manifest.permission.BODY_SENSORS,
        )
    }

    @Test
    fun `startWalk failure rolls back foreground service and clears update callback`() = runTest {
        val fakeClient = FakeExerciseClient(
            startFailuresRemaining = 1,
        )
        val tracker = createTracker(fakeClient)

        var threw = false
        try {
            tracker.startWalk()
        } catch (_: IllegalStateException) {
            threw = true
        }

        assertTrue("startWalk should propagate startExercise failure", threw)
        assertEquals(WorkoutPhase.IDLE, tracker.state.value.phase)
        assertEquals(1, fakeClient.clearCallbackCount)
        val stoppedIntent = shadowOf(app).nextStoppedService
        assertEquals(WorkoutForegroundService::class.java.name, stoppedIntent?.component?.className)
    }

    @Test
    fun `startWalk ends stale owned exercise before starting a fresh walk`() = runTest {
        val fakeClient = FakeExerciseClient(
            currentExerciseInfo = ExerciseInfo(
                ExerciseTrackedStatus.OWNED_EXERCISE_IN_PROGRESS,
                ExerciseType.WALKING,
            ),
        )
        val tracker = createTracker(fakeClient)

        tracker.startWalk()
        assertEquals(1, fakeClient.endExerciseCount)
        assertEquals(1, fakeClient.startExerciseCount)
        assertEquals(WorkoutPhase.ACTIVE, tracker.state.value.phase)

        tracker.finish()
        assertEquals(WorkoutPhase.COMPLETED, tracker.state.value.phase)
        assertFalse(tracker.state.value.recoveryMet)
        assertEquals(CadenceTileModel.Mode.IDLE, CadenceTileModel.from(tracker.state.value).mode)
    }

    @Test
    fun `pause and resume do not crash when Health Services rejects state transition`() = runTest {
        val fakeClient = FakeExerciseClient(
            failPause = true,
            failResume = true,
        )
        val tracker = createTracker(fakeClient)

        tracker.startWalk()
        assertEquals(WorkoutPhase.ACTIVE, tracker.state.value.phase)

        tracker.pause()
        assertEquals(WorkoutPhase.PAUSED, tracker.state.value.phase)

        tracker.resume()
        assertEquals(WorkoutPhase.ACTIVE, tracker.state.value.phase)

        tracker.finish()
    }

    @Test
    fun `reattachIfInProgress works from COMPLETED and rolls back FGS if startExercise keeps failing`() = runTest {
        val fakeClient = FakeExerciseClient()
        val tracker = createTracker(fakeClient)

        // Complete a first walk so phase == COMPLETED
        tracker.startWalk()
        tracker.finish()
        assertEquals(WorkoutPhase.COMPLETED, tracker.state.value.phase)

        // Simulate WHS still reporting an owned exercise, and startExercise failing both attempts
        fakeClient.currentExerciseInfo = ExerciseInfo(
            ExerciseTrackedStatus.OWNED_EXERCISE_IN_PROGRESS,
            ExerciseType.WALKING,
        )
        fakeClient.startFailuresRemaining = 2
        // Drain previous stopService intent from finish()
        shadowOf(app).nextStoppedService

        val reattached = tracker.reattachIfInProgress()
        assertFalse(reattached)
        assertEquals(WorkoutPhase.COMPLETED, tracker.state.value.phase)
        val rolledBackStop = shadowOf(app).nextStoppedService
        assertEquals(WorkoutForegroundService::class.java.name, rolledBackStop?.component?.className)
    }

    private fun TestScope.createTracker(client: ExerciseClient): HealthServicesWorkoutTracker =
        HealthServicesWorkoutTracker(
            context = app,
            scope = backgroundScope,
            exerciseClient = client,
            clock = MonotonicClock { 1_000L },
        )

    private class FakeExerciseClient(
        var currentExerciseInfo: ExerciseInfo = ExerciseInfo(
            ExerciseTrackedStatus.NO_EXERCISE_IN_PROGRESS,
            ExerciseType.UNKNOWN,
        ),
        var startFailuresRemaining: Int = 0,
        var failPause: Boolean = false,
        var failResume: Boolean = false,
    ) : ExerciseClient {
        var startExerciseCount = 0
        var endExerciseCount = 0
        var clearCallbackCount = 0

        override fun startExerciseAsync(configuration: ExerciseConfig): ListenableFuture<Void> {
            startExerciseCount++
            if (startFailuresRemaining > 0) {
                startFailuresRemaining--
                return failedFuture(IllegalStateException("simulated startExercise failure"))
            }
            return voidFuture()
        }

        override fun pauseExerciseAsync(): ListenableFuture<Void> =
            if (failPause) failedFuture(IllegalStateException("simulated pause failure")) else voidFuture()

        override fun resumeExerciseAsync(): ListenableFuture<Void> =
            if (failResume) failedFuture(IllegalStateException("simulated resume failure")) else voidFuture()

        override fun endExerciseAsync(): ListenableFuture<Void> {
            endExerciseCount++
            return voidFuture()
        }

        override fun getCurrentExerciseInfoAsync(): ListenableFuture<ExerciseInfo> =
            ResolvableFuture.create<ExerciseInfo>().apply { set(currentExerciseInfo) }

        override fun setUpdateCallback(callback: ExerciseUpdateCallback) = Unit

        override fun setUpdateCallback(executor: Executor, callback: ExerciseUpdateCallback) = Unit

        override fun clearUpdateCallbackAsync(callback: ExerciseUpdateCallback): ListenableFuture<Void> {
            clearCallbackCount++
            return voidFuture()
        }

        override fun getCapabilitiesAsync(): ListenableFuture<ExerciseCapabilities> =
            ResolvableFuture.create<ExerciseCapabilities>().apply {
                set(ExerciseCapabilities(emptyMap()))
            }

        override fun prepareExerciseAsync(configuration: WarmUpConfig): ListenableFuture<Void> = voidFuture()
        override fun flushAsync(): ListenableFuture<Void> = voidFuture()
        override fun markLapAsync(): ListenableFuture<Void> = voidFuture()
        override fun addGoalToActiveExerciseAsync(exerciseGoal: ExerciseGoal<*>): ListenableFuture<Void> = voidFuture()
        override fun removeGoalFromActiveExerciseAsync(exerciseGoal: ExerciseGoal<*>): ListenableFuture<Void> = voidFuture()
        override fun overrideAutoPauseAndResumeForActiveExerciseAsync(enabled: Boolean): ListenableFuture<Void> = voidFuture()
        override fun overrideBatchingModesForActiveExerciseAsync(batchingModes: Set<BatchingMode>): ListenableFuture<Void> = voidFuture()
        override fun updateExerciseTypeConfigAsync(exerciseTypeConfig: ExerciseTypeConfig): ListenableFuture<Void> = voidFuture()

        private fun voidFuture(): ListenableFuture<Void> =
            ResolvableFuture.create<Void>().apply { set(null) }

        private fun <T> failedFuture(t: Throwable): ListenableFuture<T> =
            ResolvableFuture.create<T>().apply { setException(t) }
    }
}
