package com.harpaz.pulsestride.debug

import com.harpaz.pulsestride.model.SettingsRepository
import kotlin.random.Random

/** Discrete lifecycle actions that can be scripted inside a walk replay or triggered via adb. */
enum class ReplayAction {
    PAUSE,
    RESUME,
    END_TO_RECOVERY,
    SAVE_AND_FINISH,
}

/** One 1-second frame of a deterministic walk replay. */
data class ReplayFrame(
    val atSec: Int,
    val deltaSteps: Long = 0L,
    val deltaDistanceMeters: Double = 0.0,
    val hrBpm: Int = 0,
    val action: ReplayAction? = null,
)

/** A deterministic recorded walk fixture driven by a fixed random seed. */
data class WalkReplayFixture(
    val id: String,
    val name: String,
    val description: String,
    val seed: Long,
    val targetRestBpm: Int = SettingsRepository.DEFAULT_TARGET_BPM,
    val frames: List<ReplayFrame>,
)

/**
 * Built-in deterministic walk fixtures for DEBUG replay mode.
 *
 * Each fixture uses a fixed [Random] seed so repeated runs in unit tests or on `emulator-5554`
 * produce identical cadence, HR, In-Zone %, and Wear OS tile states.
 */
object ReplayFixtures {

    const val ID_STEADY_OPTIMAL = "steady_optimal"
    const val ID_PAUSE_RESUME = "pause_resume"
    const val ID_WARMUP_TRANSITION = "warmup_transition"

    fun steadyOptimal(seed: Long = 42L): WalkReplayFixture {
        val rng = Random(seed)
        val frames = buildList {
            for (sec in 1..40) {
                val steps = if (rng.nextDouble() < 0.867) 2L else 1L // ~112 SPM
                val dist = steps * (0.76 + rng.nextDouble(-0.02, 0.02))
                val hr = 120 + rng.nextInt(-3, 5)
                add(ReplayFrame(atSec = sec, deltaSteps = steps, deltaDistanceMeters = dist, hrBpm = hr))
            }
            add(ReplayFrame(atSec = 41, action = ReplayAction.END_TO_RECOVERY))
            for (sec in 42..46) {
                add(ReplayFrame(atSec = sec, hrBpm = 76 + rng.nextInt(0, 3)))
            }
        }
        return WalkReplayFixture(
            id = ID_STEADY_OPTIMAL,
            name = "Steady Optimal Walk",
            description = "40s steady ~112 SPM optimal-zone walk with HR 117-124 BPM and recovery.",
            seed = seed,
            frames = frames,
        )
    }

    fun pauseResume(seed: Long = 1337L): WalkReplayFixture {
        val rng = Random(seed)
        val frames = buildList {
            // 1..10s: active optimal walking (~110 SPM)
            for (sec in 1..10) {
                val steps = if (rng.nextDouble() < 0.833) 2L else 1L
                val dist = steps * (0.75 + rng.nextDouble(-0.02, 0.02))
                add(ReplayFrame(atSec = sec, deltaSteps = steps, deltaDistanceMeters = dist, hrBpm = 116 + rng.nextInt(-2, 4)))
            }
            // 11..17s: 7s zero-step gap -> triggers CadenceEngine auto-pause (>5s)
            for (sec in 11..17) {
                add(ReplayFrame(atSec = sec, deltaSteps = 0L, deltaDistanceMeters = 0.0, hrBpm = 104 - (sec - 11)))
            }
            // 18..24s: resumed walking (~114 SPM)
            for (sec in 18..24) {
                val steps = if (rng.nextDouble() < 0.90) 2L else 1L
                val dist = steps * (0.77 + rng.nextDouble(-0.02, 0.02))
                add(ReplayFrame(atSec = sec, deltaSteps = steps, deltaDistanceMeters = dist, hrBpm = 118 + rng.nextInt(-2, 3)))
            }
            // 25s: manual pause, 26..28s paused, 29s manual resume
            add(ReplayFrame(atSec = 25, action = ReplayAction.PAUSE))
            for (sec in 26..28) {
                add(ReplayFrame(atSec = sec))
            }
            add(ReplayFrame(atSec = 29, action = ReplayAction.RESUME))
            // 30..35s: resumed walking (~112 SPM)
            for (sec in 30..35) {
                val steps = if (rng.nextDouble() < 0.867) 2L else 1L
                val dist = steps * (0.76 + rng.nextDouble(-0.02, 0.02))
                add(ReplayFrame(atSec = sec, deltaSteps = steps, deltaDistanceMeters = dist, hrBpm = 120 + rng.nextInt(-2, 3)))
            }
            add(ReplayFrame(atSec = 36, action = ReplayAction.END_TO_RECOVERY))
            for (sec in 37..41) {
                add(ReplayFrame(atSec = sec, hrBpm = 74 + rng.nextInt(0, 3)))
            }
        }
        return WalkReplayFixture(
            id = ID_PAUSE_RESUME,
            name = "Pause / Auto-Pause / Resume Walk",
            description = "Walk with 7s auto-pause gap, manual pause/resume, and recovery.",
            seed = seed,
            frames = frames,
        )
    }

    fun warmupTransition(seed: Long = 2026L): WalkReplayFixture {
        val rng = Random(seed)
        val frames = buildList {
            // 1..14s: slow warm-up (~80 SPM -> triggers UNDER_PACE_WARNING after 10s)
            for (sec in 1..14) {
                val steps = if (rng.nextDouble() < 0.333) 2L else 1L
                val dist = steps * (0.68 + rng.nextDouble(-0.02, 0.02))
                add(ReplayFrame(atSec = sec, deltaSteps = steps, deltaDistanceMeters = dist, hrBpm = 96 + rng.nextInt(-2, 5)))
            }
            // 15..26s: ramp up to optimal (~112 SPM -> triggers ENTERED_OPTIMAL)
            for (sec in 15..26) {
                val steps = if (rng.nextDouble() < 0.867) 2L else 1L
                val dist = steps * (0.76 + rng.nextDouble(-0.02, 0.02))
                add(ReplayFrame(atSec = sec, deltaSteps = steps, deltaDistanceMeters = dist, hrBpm = 118 + rng.nextInt(-2, 4)))
            }
            // 27..36s: fast zone (~132 SPM)
            for (sec in 27..36) {
                val steps = if (rng.nextDouble() < 0.20) 3L else 2L
                val dist = steps * (0.82 + rng.nextDouble(-0.02, 0.02))
                add(ReplayFrame(atSec = sec, deltaSteps = steps, deltaDistanceMeters = dist, hrBpm = 130 + rng.nextInt(-2, 4)))
            }
            add(ReplayFrame(atSec = 37, action = ReplayAction.END_TO_RECOVERY))
            for (sec in 38..42) {
                add(ReplayFrame(atSec = sec, hrBpm = 76 + rng.nextInt(0, 3)))
            }
        }
        return WalkReplayFixture(
            id = ID_WARMUP_TRANSITION,
            name = "Warm-up to Optimal Transition",
            description = "Slow warm-up (~80 SPM), ramp to optimal (~112 SPM), brief fast (~128 SPM), and recovery.",
            seed = seed,
            frames = frames,
        )
    }

    fun byId(id: String, seedOverride: Long? = null): WalkReplayFixture? = when (id) {
        ID_STEADY_OPTIMAL -> seedOverride?.let { steadyOptimal(it) } ?: steadyOptimal()
        ID_PAUSE_RESUME -> seedOverride?.let { pauseResume(it) } ?: pauseResume()
        ID_WARMUP_TRANSITION -> seedOverride?.let { warmupTransition(it) } ?: warmupTransition()
        else -> null
    }

    val all: List<WalkReplayFixture>
        get() = listOf(steadyOptimal(), pauseResume(), warmupTransition())
}
