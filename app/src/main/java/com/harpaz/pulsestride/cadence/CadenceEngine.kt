package com.harpaz.pulsestride.cadence

import kotlin.math.roundToInt

/** Cadence zones from the PRD (section 3.2). */
enum class CadenceZone { WARM_UP, OPTIMAL, FAST, PEAK }

/**
 * Configurable zone thresholds. Only the optimal window is user-adjustable
 * (90..135 SPM per the PRD); the fast/peak boundary follows it.
 */
data class CadenceZones(
    val optimalMin: Int = DEFAULT_OPTIMAL_MIN,
    val optimalMax: Int = DEFAULT_OPTIMAL_MAX,
) {
    /** Upper bound (inclusive) of the Fast zone; Peak starts above it. */
    val fastMax: Int get() = if (optimalMax < DEFAULT_FAST_MAX) DEFAULT_FAST_MAX else optimalMax + 10

    fun zoneFor(spm: Int): CadenceZone = when {
        spm < optimalMin -> CadenceZone.WARM_UP
        spm <= optimalMax -> CadenceZone.OPTIMAL
        spm <= fastMax -> CadenceZone.FAST
        else -> CadenceZone.PEAK
    }

    fun isInTarget(spm: Int): Boolean = spm in optimalMin..optimalMax

    companion object {
        const val DEFAULT_OPTIMAL_MIN = 100
        const val DEFAULT_OPTIMAL_MAX = 120
        const val DEFAULT_FAST_MAX = 135
        const val CONFIG_MIN = 90
        const val CONFIG_MAX = 135

        /** Builds a valid window, clamping to 90..135 and keeping min <= max. */
        fun of(min: Int, max: Int): CadenceZones {
            val lo = min.coerceIn(CONFIG_MIN, CONFIG_MAX)
            val hi = max.coerceIn(CONFIG_MIN, CONFIG_MAX)
            return if (lo <= hi) CadenceZones(lo, hi) else CadenceZones(hi, lo)
        }
    }
}

/** Display state of the cadence screen / tile. */
enum class CadenceStatus { IDLE, ACQUIRING, LIVE, PAUSED }

/** Events the haptic service reacts to (PRD 3.4). */
enum class CadenceEvent { ENTERED_OPTIMAL, UNDER_PACE_WARNING }

data class CadenceSnapshot(
    val status: CadenceStatus = CadenceStatus.IDLE,
    /** Rolling SPM, or null while acquiring / idle ("--"). */
    val spm: Int? = null,
    val zone: CadenceZone? = null,
    val zones: CadenceZones = CadenceZones(),
    /** 0..100, over counted (non-paused) seconds. */
    val inZonePercent: Int = 0,
    val countedSeconds: Long = 0L,
    val inZoneSeconds: Long = 0L,
    /** Live BPM, or null when no lock ("--" + broken heart). */
    val bpm: Int? = null,
    /** True once HR was seen and then lost (broken heart glyph). */
    val hrLost: Boolean = false,
)

/**
 * Sliding-window cadence engine (PRD 3.1, 3.3, 3.4, 5).
 *
 * - Window W = step timestamps in [t - 10s, t]; instantaneous = (n-1)/dt*60.
 * - Rolling = 0.7 * instantaneous + 0.3 * previous rolling, recomputed every [tick] (1s).
 * - Instantaneous readings > 220 SPM are discarded (rolling value kept).
 * - No steps for >= 3s: rolling clamps to 0.
 * - No steps for > 5s: auto-paused; those seconds are excluded from In Zone %.
 * - Haptic events: entering optimal; under target for > 10 consecutive live seconds.
 *
 * Health Services delivers cumulative step counts in batches, so [onSteps] synthesizes
 * evenly spaced step timestamps across the batch interval (the STEP_COUNT_DELTA fallback).
 * Pure Kotlin, no Android dependencies, so it is unit-testable.
 */
class CadenceEngine(zones: CadenceZones = CadenceZones()) {

    var zones: CadenceZones = zones
        private set

    private val stepTimes = ArrayDeque<Long>()
    private var rolling = 0.0
    private var lastStepMs: Long? = null
    /** Smoothed interval between step batches (Health Services batches when screen is off). */
    private var batchIntervalMs = 1_000.0
    private var lastTickMs: Long? = null
    private var lastCountedMs: Long? = null
    private var running = false
    private var manuallyPaused = false
    private var hadLiveCadence = false
    private var usingPlatformSpm = false
    private var lastPlatformDeliveryMs: Long? = null
    private var platformExplicitlyPaused = false
    private var countedMs = 0L
    private var inZoneMs = 0L
    private var underTargetMs = 0L
    private var underWarned = false
    private var lastZone: CadenceZone? = null
    private var bpm: Int? = null
    private var lastHrMs: Long? = null
    private var everHadHr = false

    var snapshot: CadenceSnapshot = CadenceSnapshot()
        private set

    fun start(nowMs: Long) {
        stepTimes.clear()
        rolling = 0.0
        lastStepMs = null
        batchIntervalMs = 1_000.0
        lastTickMs = nowMs
        lastCountedMs = nowMs
        running = true
        manuallyPaused = false
        hadLiveCadence = false
        usingPlatformSpm = false
        lastPlatformDeliveryMs = null
        platformExplicitlyPaused = false
        countedMs = 0L
        inZoneMs = 0L
        underTargetMs = 0L
        underWarned = false
        lastZone = null
        bpm = null
        lastHrMs = null
        everHadHr = false
        snapshot = build(nowMs)
    }

    fun setManualPause(paused: Boolean, nowMs: Long) {
        if (!running) return
        manuallyPaused = paused
        lastTickMs = nowMs
        lastCountedMs = nowMs
        if (!paused) {
            // Restart the window so the pause gap does not read as a slow cadence.
            stepTimes.clear()
            lastStepMs = null
            rolling = 0.0
            hadLiveCadence = false
            platformExplicitlyPaused = false
            underTargetMs = 0L
            underWarned = false
            lastZone = null
        }
        snapshot = build(nowMs)
    }

    fun stop(nowMs: Long) {
        running = false
        snapshot = build(nowMs).copy(status = CadenceStatus.IDLE)
    }

    fun updateZones(newZones: CadenceZones, nowMs: Long) {
        zones = newZones
        snapshot = build(nowMs)
    }

    /**
     * Ingests a hardware/Health Services [androidx.health.services.client.data.DataType.STEPS_PER_MINUTE]
     * sample with its monotonic [sampleTimeMs] and callback [nowMs].
     *
     * Because WHS computes cadence in the sensor hub even while the screen is off or the tile
     * is hidden, this avoids step-batch starvation and immediately refreshes [snapshot].
     */
    fun onStepsPerMinute(spm: Double, sampleTimeMs: Long, nowMs: Long = sampleTimeMs): List<CadenceEvent> {
        if (!running || manuallyPaused) return emptyList()
        if (spm < 0.0 || spm > MAX_VALID_SPM) return emptyList()
        usingPlatformSpm = true

        val sampleMs = minOf(sampleTimeMs, nowMs)
        val prevDelivery = lastPlatformDeliveryMs
        if (prevDelivery != null && nowMs > prevDelivery) {
            val deliveryGap = (nowMs - prevDelivery).coerceIn(0L, MAX_BATCH_INTERVAL_MS).toDouble()
            batchIntervalMs = if (spm >= MIN_BATCH_WALKING_SPM && deliveryGap > AUTO_PAUSE_MS) {
                maxOf(batchIntervalMs, deliveryGap)
            } else {
                0.5 * deliveryGap + 0.5 * batchIntervalMs
            }
        }
        lastPlatformDeliveryMs = maxOf(prevDelivery ?: nowMs, nowMs)

        val events = mutableListOf<CadenceEvent>()
        if (spm > 0.0) {
            val prevStepMs = lastStepMs
            val wasExplicitlyPaused = platformExplicitlyPaused
            platformExplicitlyPaused = false
            rolling = if (rolling <= 0.0) spm else SMOOTH_NEW * spm + SMOOTH_OLD * rolling
            hadLiveCadence = true

            if (prevStepMs != null && !wasExplicitlyPaused && sampleMs > prevStepMs) {
                val backfillStart = maxOf(prevStepMs, lastCountedMs ?: prevStepMs)
                val backfillDt = (sampleMs - backfillStart).coerceIn(0L, MAX_BATCH_INTERVAL_MS)
                if (backfillDt > 0L) {
                    recordLiveTime(rolling.roundToInt(), backfillDt, events)
                    lastCountedMs = maxOf(lastCountedMs ?: sampleMs, sampleMs)
                }
            } else {
                // First sample or resuming after an explicit 0-SPM pause: do not backfill the gap.
                lastCountedMs = maxOf(lastCountedMs ?: sampleMs, sampleMs)
            }
            lastStepMs = maxOf(prevStepMs ?: sampleMs, sampleMs)
        } else {
            val sincePositive = lastStepMs?.let { (sampleMs - it).coerceAtLeast(0L) }
            if (sincePositive != null && sincePositive >= ZERO_CLAMP_MS) {
                rolling = 0.0
            }
            if (sincePositive != null && sincePositive > AUTO_PAUSE_MS) {
                platformExplicitlyPaused = true
                underTargetMs = 0L
                underWarned = false
                lastZone = null
            }
        }
        snapshot = build(nowMs)
        return events
    }

    /** Registers [count] steps that happened in (fromMs, toMs]. */
    fun onSteps(count: Long, fromMs: Long, toMs: Long) {
        if (!running || manuallyPaused || count <= 0L) return
        if (usingPlatformSpm) return
        val n = count.coerceAtMost(MAX_STEPS_PER_BATCH).toInt()
        val start = minOf(fromMs, toMs)
        val span = (toMs - start).coerceAtLeast(0L)
        for (i in 1..n) {
            stepTimes.addLast(start + span * i / n)
        }
        val prevStepMs = lastStepMs
        val batchSpm = if (span > 0L) count.toDouble() / (span / 1000.0) * 60.0 else 0.0
        var recoveredFromGap = false
        if (prevStepMs != null) {
            val gap = (toMs - prevStepMs).coerceIn(0L, MAX_BATCH_INTERVAL_MS)
            val isContinuousBatch = gap > AUTO_PAUSE_MS &&
                batchSpm >= MIN_BATCH_WALKING_SPM &&
                batchSpm <= MAX_VALID_SPM
            batchIntervalMs = if (isContinuousBatch) {
                maxOf(batchIntervalMs, gap.toDouble())
            } else {
                0.5 * gap.toDouble() + 0.5 * batchIntervalMs
            }
            if (isContinuousBatch && hadLiveCadence && rolling <= 0.0) {
                // Continuous walking arrived in a slow screen-off batch after a false zero-clamp
                // or auto-pause: restore cadence immediately and credit the uncounted walk span.
                rolling = batchSpm
                val backfillStart = maxOf(prevStepMs, lastCountedMs ?: prevStepMs)
                val backfillDt = (toMs - backfillStart).coerceIn(0L, MAX_BATCH_INTERVAL_MS)
                if (backfillDt > 0L) {
                    val rounded = rolling.roundToInt()
                    countedMs += backfillDt
                    if (zones.isInTarget(rounded)) inZoneMs += backfillDt
                    lastCountedMs = maxOf(lastCountedMs ?: toMs, toMs)
                }
                recoveredFromGap = true
            }
        }
        lastStepMs = maxOf(prevStepMs ?: toMs, toMs)
        evict(toMs)
        if (recoveredFromGap || (hadLiveCadence && rolling > 0.0 && snapshot.status == CadenceStatus.PAUSED)) {
            snapshot = build(toMs)
        }
    }

    fun onHeartRate(value: Int, nowMs: Long) {
        if (value <= 0) return
        bpm = value
        lastHrMs = nowMs
        everHadHr = true
    }

    /** Called every second while a walk is running. Returns haptic events to emit. */
    fun tick(nowMs: Long): List<CadenceEvent> {
        if (!running) return emptyList()
        val prevTick = lastTickMs ?: nowMs
        lastTickMs = nowMs
        if (manuallyPaused) {
            snapshot = build(nowMs)
            return emptyList()
        }

        if (!usingPlatformSpm) {
            evict(nowMs)
            val instantaneous = instantaneousSpm()
            if (instantaneous != null && instantaneous <= MAX_VALID_SPM) {
                rolling = SMOOTH_NEW * instantaneous + SMOOTH_OLD * rolling
            }
        }
        val sinceStep = lastStepMs?.let { (nowMs - it).coerceAtLeast(0L) }
        val zeroClamped = sinceStep == null || sinceStep >= zeroClampMs()
        if (zeroClamped) rolling = 0.0

        val events = mutableListOf<CadenceEvent>()
        val live = isLive(nowMs)
        if (live) {
            hadLiveCadence = true
            val uncountedStart = maxOf(prevTick, lastCountedMs ?: prevTick)
            val uncountedDt = (nowMs - uncountedStart).coerceAtLeast(0L)
            // When zero-clamped (e.g. waking from CPU sleep before WHS flushes its buffer),
            // never charge a long sleep gap as 0 SPM out-of-zone time.
            val effectiveDt = if (zeroClamped) minOf(uncountedDt, MAX_ZERO_CLAMP_TICK_MS) else uncountedDt
            val spm = rolling.roundToInt()
            if (effectiveDt > 0L) {
                recordLiveTime(spm, effectiveDt, events)
                lastCountedMs = maxOf(lastCountedMs ?: nowMs, nowMs)
            } else {
                updateZoneEventsOnly(spm, events)
            }
        } else {
            underTargetMs = 0L
            underWarned = false
            if (lastStepMs != null) lastZone = null
        }
        snapshot = build(nowMs)
        return events
    }

    private fun recordLiveTime(spm: Int, dtMs: Long, events: MutableList<CadenceEvent>) {
        countedMs += dtMs
        if (zones.isInTarget(spm)) inZoneMs += dtMs
        updateZoneEventsOnly(spm, events)
        if (spm < zones.optimalMin) {
            underTargetMs += dtMs
            if (underTargetMs > UNDER_PACE_MS && !underWarned) {
                underWarned = true
                events += CadenceEvent.UNDER_PACE_WARNING
            }
        } else {
            underTargetMs = 0L
            underWarned = false
        }
    }

    private fun updateZoneEventsOnly(spm: Int, events: MutableList<CadenceEvent>) {
        val zone = zones.zoneFor(spm)
        if (zone == CadenceZone.OPTIMAL && lastZone != CadenceZone.OPTIMAL) {
            events += CadenceEvent.ENTERED_OPTIMAL
        }
        lastZone = zone
    }

    private fun isLive(nowMs: Long): Boolean {
        if (platformExplicitlyPaused) return false
        val last = lastStepMs ?: return false
        return (nowMs - last).coerceAtLeast(0L) <= autoPauseMs()
    }

    /**
     * The PRD thresholds (3s clamp, 5s auto-pause) assume per-second step data. When step
     * data arrives in slower batches (screen off / ambient), stretch them to the observed
     * batch interval so the walk is not falsely shown as stopped between batches.
     */
    private fun zeroClampMs(): Long = maxOf(ZERO_CLAMP_MS, (batchIntervalMs * 1.5).toLong())
    private fun autoPauseMs(): Long = maxOf(AUTO_PAUSE_MS, (batchIntervalMs * 2.0).toLong())

    /**
     * Returns instantaneous SPM over the active 10s step window, or `null` if fewer than 2 steps
     * remain in the window (for example while waiting for the next slow Health Services batch).
     * Returning `null` holds [rolling] steady until either a new batch arrives or [zeroClampMs]
     * expires, instead of decaying [rolling] toward 0 while still live.
     */
    private fun instantaneousSpm(): Double? {
        if (stepTimes.size < 2) return null
        val dt = stepTimes.last() - stepTimes.first()
        if (dt <= 0L) return Double.MAX_VALUE // burst at one instant: artifact, discarded
        return (stepTimes.size - 1).toDouble() / (dt / 1000.0) * 60.0
    }

    private fun evict(nowMs: Long) {
        while (stepTimes.isNotEmpty() && stepTimes.first() < nowMs - WINDOW_MS) {
            stepTimes.removeFirst()
        }
    }

    private fun build(nowMs: Long): CadenceSnapshot {
        val hrFresh = lastHrMs?.let { nowMs - it <= HR_LOSS_MS } ?: false
        val status = when {
            !running -> CadenceStatus.IDLE
            manuallyPaused -> CadenceStatus.PAUSED
            lastStepMs == null -> CadenceStatus.ACQUIRING
            isLive(nowMs) -> CadenceStatus.LIVE
            else -> CadenceStatus.PAUSED
        }
        val spm = when (status) {
            CadenceStatus.LIVE -> rolling.roundToInt()
            CadenceStatus.PAUSED -> 0
            else -> null
        }
        val countedSec = countedMs / 1000L
        return CadenceSnapshot(
            status = status,
            spm = spm,
            zone = spm?.let { zones.zoneFor(it) },
            zones = zones,
            inZonePercent = if (countedMs <= 0L) 0 else ((inZoneMs * 100.0) / countedMs).roundToInt(),
            countedSeconds = countedSec,
            inZoneSeconds = inZoneMs / 1000L,
            bpm = if (hrFresh) bpm else null,
            hrLost = everHadHr && !hrFresh,
        )
    }

    companion object {
        const val WINDOW_MS = 10_000L
        const val ZERO_CLAMP_MS = 3_000L
        const val AUTO_PAUSE_MS = 5_000L
        const val UNDER_PACE_MS = 10_000L
        const val HR_LOSS_MS = 10_000L
        const val MAX_VALID_SPM = 220.0
        const val SMOOTH_NEW = 0.7
        const val SMOOTH_OLD = 0.3
        private const val MAX_STEPS_PER_BATCH = 2_000L
        private const val MAX_BATCH_INTERVAL_MS = 60_000L
        private const val MIN_BATCH_WALKING_SPM = 40.0
        private const val MAX_ZERO_CLAMP_TICK_MS = 2_000L
    }
}
