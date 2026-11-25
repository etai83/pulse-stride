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
    private var recoveryStartMs: Long? = null
    private var lastTimestampMs: Long? = null
    private var streakStartMs: Long? = null
    private var lastValidHrBpm: Int = 0
    private var recoveryMet: Boolean = false
    private var consecutiveAtTargetSec: Int = 0

    fun start(nowMs: Long) {
        recoveryStartMs = nowMs
        lastTimestampMs = nowMs
        streakStartMs = null
        lastValidHrBpm = 0
        recoveryMet = false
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
        val start = recoveryStartMs ?: return snapshot()
        val effectiveTimeMs = maxOf(timestampMs, start)
        lastTimestampMs = maxOf(lastTimestampMs ?: effectiveTimeMs, effectiveTimeMs)

        if (hrBpm <= 0) {
            return snapshot()
        }

        lastValidHrBpm = hrBpm
        if (recoveryMet) {
            return snapshot()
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

        return snapshot()
    }

    fun onTick(timestampMs: Long): Snapshot {
        val start = recoveryStartMs ?: return snapshot()
        val effectiveTimeMs = maxOf(timestampMs, start)
        lastTimestampMs = maxOf(lastTimestampMs ?: effectiveTimeMs, effectiveTimeMs)
        return snapshot()
    }

    fun snapshot(): Snapshot {
        val start = recoveryStartMs
        val elapsedSec = if (start == null) {
            0L
        } else {
            val end = lastTimestampMs ?: start
            ((end - start).coerceAtLeast(0L)) / 1000L
        }
        return Snapshot(
            recoveryElapsedSec = elapsedSec,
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
