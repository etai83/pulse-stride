package com.harpaz.pulsestride.health

import com.harpaz.pulsestride.model.SettingsRepository

/**
 * Pure monotonic-clock state machine for heart-rate recovery detection.
 *
 * Recovery is met only when live HR stays <= [targetRestBpm] for at least
 * [REQUIRED_CONSECUTIVE_MS] (3.0 seconds) of monotonic clock time.
 * Any sample above [targetRestBpm] resets the consecutive streak to 0.
 */
class RecoveryStateMachine(
    initialTargetBpm: Int = SettingsRepository.DEFAULT_TARGET_BPM,
) {
    data class Snapshot(
        val recoveryElapsedSec: Long,
        val consecutiveAtTargetSec: Int,
        val targetRestBpm: Int,
        val recoveryMet: Boolean,
    )

    private var targetRestBpm: Int = clampTargetBpm(initialTargetBpm)
    private var accumulatedElapsedMs: Long = 0L
    private var activeSegmentStartMs: Long? = null
    private var paused: Boolean = false
    private var streakStartMs: Long? = null
    private var lastValidHrBpm: Int = 0
    private var recoveryMet: Boolean = false
    private var consecutiveAtTargetSec: Int = 0

    fun start(nowMs: Long) {
        accumulatedElapsedMs = 0L
        activeSegmentStartMs = nowMs
        paused = false
        streakStartMs = null
        lastValidHrBpm = 0
        recoveryMet = false
        consecutiveAtTargetSec = 0
    }

    /** Clears elapsed recovery progress and completion state while preserving [targetRestBpm]. */
    fun reset() {
        accumulatedElapsedMs = 0L
        activeSegmentStartMs = null
        paused = false
        streakStartMs = null
        lastValidHrBpm = 0
        recoveryMet = false
        consecutiveAtTargetSec = 0
    }

    fun pause(nowMs: Long) {
        if (paused) return
        val start = activeSegmentStartMs
        if (start != null) {
            accumulatedElapsedMs += (nowMs - start).coerceAtLeast(0L)
            activeSegmentStartMs = null
        }
        paused = true
        streakStartMs = null
        consecutiveAtTargetSec = 0
    }

    fun resume(nowMs: Long) {
        if (!paused) return
        paused = false
        activeSegmentStartMs = nowMs
        streakStartMs = null
        consecutiveAtTargetSec = 0
    }

    fun updateTargetBpm(bpm: Int): Snapshot {
        targetRestBpm = clampTargetBpm(bpm)
        if (!recoveryMet && lastValidHrBpm > 0 && lastValidHrBpm > targetRestBpm) {
            streakStartMs = null
            consecutiveAtTargetSec = 0
        }
        return snapshot()
    }

    fun onHeartRateSample(hrBpm: Int, timestampMs: Long): Snapshot {
        val segStart = activeSegmentStartMs
        if (segStart == null || paused) {
            return snapshot()
        }

        val effectiveTimeMs = maxOf(timestampMs, segStart)
        if (hrBpm <= 0) {
            return snapshot(nowMs = effectiveTimeMs)
        }

        lastValidHrBpm = hrBpm
        if (recoveryMet) {
            return snapshot(nowMs = effectiveTimeMs)
        }

        if (hrBpm <= targetRestBpm) {
            val currentStreakStart = streakStartMs ?: effectiveTimeMs.also { streakStartMs = it }
            val streakMs = (effectiveTimeMs - currentStreakStart).coerceAtLeast(0L)
            consecutiveAtTargetSec = (streakMs / 1000L).toInt()
            if (streakMs >= REQUIRED_CONSECUTIVE_MS) {
                recoveryMet = true
            }
        } else {
            streakStartMs = null
            consecutiveAtTargetSec = 0
        }

        return snapshot(nowMs = effectiveTimeMs)
    }

    fun onTick(timestampMs: Long): Snapshot {
        if (paused || activeSegmentStartMs == null) {
            return snapshot()
        }
        return snapshot(nowMs = timestampMs)
    }

    fun snapshot(nowMs: Long? = null): Snapshot {
        val segStart = activeSegmentStartMs
        val elapsedMs = if (segStart != null && nowMs != null && !paused) {
            accumulatedElapsedMs + (nowMs - segStart).coerceAtLeast(0L)
        } else {
            accumulatedElapsedMs
        }
        return Snapshot(
            recoveryElapsedSec = elapsedMs / 1000L,
            consecutiveAtTargetSec = consecutiveAtTargetSec,
            targetRestBpm = targetRestBpm,
            recoveryMet = recoveryMet,
        )
    }

    companion object {
        const val REQUIRED_CONSECUTIVE_MS = 3_000L

        fun clampTargetBpm(bpm: Int): Int =
            bpm.coerceIn(SettingsRepository.MIN_TARGET_BPM, SettingsRepository.MAX_TARGET_BPM)
    }
}
