package com.harpaz.pulsestride.debug

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.harpaz.pulsestride.cadence.CadenceEvent
import com.harpaz.pulsestride.cadence.CadenceStatus
import com.harpaz.pulsestride.cadence.CadenceZone
import com.harpaz.pulsestride.data.PulseStrideDatabase
import com.harpaz.pulsestride.data.RoomWalkRepository
import com.harpaz.pulsestride.model.LiveWorkoutState
import com.harpaz.pulsestride.model.WalkSession
import com.harpaz.pulsestride.model.WorkoutPhase
import com.harpaz.pulsestride.tile.CadenceTileModel
import com.harpaz.pulsestride.tile.LiveWorkoutStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReplayModeEndToEndTest {

    private lateinit var db: PulseStrideDatabase
    private lateinit var repository: RoomWalkRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, PulseStrideDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = RoomWalkRepository(db.walkSessionDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `steady optimal fixture is deterministic across runs with same seed`() = runTest {
        val firstStates = mutableListOf<LiveWorkoutState>()
        val secondStates = mutableListOf<LiveWorkoutState>()

        ReplayWorkoutTracker().playFixtureSync(ReplayFixtures.steadyOptimal(seed = 42L)) { _, s ->
            firstStates += s
        }
        ReplayWorkoutTracker().playFixtureSync(ReplayFixtures.steadyOptimal(seed = 42L)) { _, s ->
            secondStates += s
        }

        assertEquals(firstStates, secondStates)
        val lastActive = firstStates.last { it.phase == WorkoutPhase.ACTIVE }
        assertEquals(CadenceStatus.LIVE, lastActive.cadence.status)
        assertEquals(CadenceZone.OPTIMAL, lastActive.cadence.zone)
        assertTrue("Expected avgCadenceSpm in 100..120, got ${lastActive.avgCadenceSpm}", lastActive.avgCadenceSpm in 100..120)
        assertTrue("Expected inZonePercent >= 70, got ${lastActive.cadence.inZonePercent}", lastActive.cadence.inZonePercent >= 70)
    }

    @Test
    fun `pause_resume fixture exercises start, active, auto-pause, manual pause, resume, save, and tile states`() = runTest {
        val tracker = ReplayWorkoutTracker()
        val observedTileModes = mutableListOf<CadenceTileModel.Mode>()
        var sawAutoPause = false
        var sawManualPause = false
        var sawResumedAfterManualPause = false

        tracker.playFixtureSync(ReplayFixtures.pauseResume(seed = 1337L)) { frame, state ->
            LiveWorkoutStore.publish(state)
            val tileModel = CadenceTileModel.from(LiveWorkoutStore.state.value)
            observedTileModes += tileModel.mode

            if (frame.atSec in 15..17 && state.phase == WorkoutPhase.ACTIVE && state.cadence.status == CadenceStatus.PAUSED) {
                sawAutoPause = true
                assertEquals(CadenceTileModel.Mode.PAUSED, tileModel.mode)
            }
            if (frame.atSec == 25) {
                sawManualPause = state.phase == WorkoutPhase.PAUSED
                assertEquals(CadenceTileModel.Mode.PAUSED, tileModel.mode)
            }
            if (frame.atSec in 31..35 && state.phase == WorkoutPhase.ACTIVE && state.cadence.status == CadenceStatus.LIVE) {
                sawResumedAfterManualPause = true
                assertEquals(CadenceTileModel.Mode.LIVE, tileModel.mode)
            }
        }

        assertTrue("Expected auto-pause during 7s zero-step gap", sawAutoPause)
        assertTrue("Expected manual pause at sec 25", sawManualPause)
        assertTrue("Expected resumed LIVE cadence after manual pause", sawResumedAfterManualPause)

        val recoveryState = tracker.state.value
        assertEquals(WorkoutPhase.RECOVERING, recoveryState.phase)
        assertTrue("Expected recoveryMet to become true", recoveryState.recoveryMet)
        assertEquals(CadenceTileModel.Mode.RECOVERY, CadenceTileModel.from(recoveryState).mode)

        // Save walk to Room and finish workout -> tile returns to IDLE
        val session = WalkSession(
            id = "replay_pause_resume_1337",
            startedAtMs = 1_000L,
            endedAtMs = 41_000L,
            activeDurationSec = recoveryState.activeDurationSec,
            distanceMiles = recoveryState.distanceMiles,
            avgHrBpm = recoveryState.avgHrBpm,
            avgCadenceSpm = recoveryState.avgCadenceSpm,
            recoverySec = recoveryState.recoveryElapsedSec,
            targetRestBpm = recoveryState.targetRestBpm,
        )
        repository.save(session)
        tracker.finish()
        LiveWorkoutStore.publish(tracker.state.value)

        val saved = repository.observeAll().first()
        assertEquals(1, saved.size)
        assertEquals("replay_pause_resume_1337", saved.first().id)
        assertEquals(WorkoutPhase.COMPLETED, tracker.state.value.phase)
        assertEquals(CadenceTileModel.Mode.IDLE, CadenceTileModel.from(LiveWorkoutStore.state.value).mode)
        assertTrue(observedTileModes.contains(CadenceTileModel.Mode.LIVE))
        assertTrue(observedTileModes.contains(CadenceTileModel.Mode.PAUSED))
        assertTrue(observedTileModes.contains(CadenceTileModel.Mode.RECOVERY))
    }

    @Test
    fun `warmup_transition fixture triggers under-pace warning, optimal entry, and fast zone`() = runTest {
        val tracker = ReplayWorkoutTracker()
        val events = mutableListOf<CadenceEvent>()
        val zonesSeen = mutableSetOf<CadenceZone>()
        tracker.setCadenceEventListener { events += it }

        tracker.playFixtureSync(ReplayFixtures.warmupTransition(seed = 2026L)) { _, state ->
            state.cadence.zone?.let { zonesSeen += it }
        }

        assertTrue("Expected UNDER_PACE_WARNING during slow warm-up", events.contains(CadenceEvent.UNDER_PACE_WARNING))
        assertTrue("Expected ENTERED_OPTIMAL when ramping up", events.contains(CadenceEvent.ENTERED_OPTIMAL))
        assertTrue(zonesSeen.contains(CadenceZone.WARM_UP))
        assertTrue(zonesSeen.contains(CadenceZone.OPTIMAL))
        assertTrue(zonesSeen.contains(CadenceZone.FAST))
    }

    @Test
    fun `switchable tracker starts idle with replay inactive`() = runTest {
        val switchable = DebugSwitchableWorkoutTracker(
            scope = this,
            onCadenceEvent = {},
            realTrackerProvider = { error("Real tracker must not be initialized while idle") },
        )
        assertFalse(switchable.isReplayActive)
        assertEquals(WorkoutPhase.IDLE, switchable.state.value.phase)
        assertEquals(CadenceTileModel.Mode.IDLE, CadenceTileModel.from(switchable.state.value).mode)
    }
}
