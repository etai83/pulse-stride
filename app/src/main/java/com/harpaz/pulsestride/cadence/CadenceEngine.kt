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
    private var running = false
    private var manuallyPaused = false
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
        running = true
        manuallyPaused = false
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
        if (!paused) {
            // Restart the window so the pause gap does not read as a slow cadence.
            stepTimes.clear()
            lastStepMs = null
            rolling = 0.0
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

    /** Registers [count] steps that happened in (fromMs, toMs]. */
    fun onSteps(count: Long, fromMs: Long, toMs: Long) {
        if (!running || manuallyPaused || count <= 0L) return
        val n = count.coerceAtMost(MAX_STEPS_PER_BATCH).toInt()
        val start = minOf(fromMs, toMs)
        val span = (toMs - start).coerceAtLeast(0L)
        for (i in 1..n) {
            stepTimes.addLast(start + span * i / n)
        }
        lastStepMs?.let { prev ->
            val gap = (toMs - prev).coerceIn(0L, 120_000L).toDouble()
            batchIntervalMs = 0.5 * gap + 0.5 * batchIntervalMs
        }
        lastStepMs = toMs
        evict(toMs)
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
        val dtMs = (nowMs - (lastTickMs ?: nowMs)).coerceAtLeast(0L)
        lastTickMs = nowMs
        if (manuallyPaused) {
            snapshot = build(nowMs)
            return emptyList()
        }
        evict(nowMs)

        val instantaneous = instantaneousSpm()
        if (instantaneous <= MAX_VALID_SPM) {
            rolling = SMOOTH_NEW * instantaneous + SMOOTH_OLD * rolling
        }
        val sinceStep = lastStepMs?.let { nowMs - it }
        if (sinceStep == null || sinceStep >= zeroClampMs()) rolling = 0.0

        val events = mutableListOf<CadenceEvent>()
        val live = isLive(nowMs)
        if (live) {
            val spm = rolling.roundToInt()
            countedMs += dtMs
            if (zones.isInTarget(spm)) inZoneMs += dtMs
            val zone = zones.zoneFor(spm)
            if (zone == CadenceZone.OPTIMAL && lastZone != CadenceZone.OPTIMAL) {
                events += CadenceEvent.ENTERED_OPTIMAL
            }
            lastZone = zone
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
        } else {
            underTargetMs = 0L
            underWarned = false
            if (lastStepMs != null) lastZone = null
        }
        snapshot = build(nowMs)
        return events
    }

    private fun isLive(nowMs: Long): Boolean {
        val last = lastStepMs ?: return false
        return nowMs - last <= autoPauseMs()
    }

    /**
     * The PRD thresholds (3s clamp, 5s auto-pause) assume per-second step data. When step
     * data arrives in slower batches (screen off / ambient), stretch them to the observed
     * batch interval so the walk is not falsely shown as stopped between batches.
     */
    private fun zeroClampMs(): Long = maxOf(ZERO_CLAMP_MS, (batchIntervalMs * 1.5).toLong())
    private fun autoPauseMs(): Long = maxOf(AUTO_PAUSE_MS, (batchIntervalMs * 2.0).toLong())

    private fun instantaneousSpm(): Double {
        if (stepTimes.size < 2) return 0.0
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
    }
}
