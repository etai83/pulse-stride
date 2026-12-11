package com.harpaz.pulsestride.cadence

/**
 * Geometry for the ~210 degree top cadence arc, shared by the in-app screen and the tile.
 * Angles here are "clock" degrees: 0 = 12 o'clock, positive = clockwise.
 * The arc spans [-105, +105] (about 8 o'clock to 4 o'clock over the top).
 */
object CadenceGauge {
    const val SWEEP_DEG = 210f
    const val START_DEG = -SWEEP_DEG / 2f
    const val MIN_SPM = 60
    const val MAX_SPM = 160

    data class Segment(val zone: CadenceZone, val fromSpm: Int, val toSpm: Int) {
        val startDeg: Float get() = angleFor(fromSpm)
        val sweepDeg: Float get() = angleFor(toSpm) - angleFor(fromSpm)
        val centerDeg: Float get() = startDeg + sweepDeg / 2f
    }

    /** Clock angle for an SPM value, clamped to the arc. */
    fun angleFor(spm: Int): Float {
        val clamped = spm.coerceIn(MIN_SPM, MAX_SPM)
        return START_DEG + SWEEP_DEG * (clamped - MIN_SPM) / (MAX_SPM - MIN_SPM).toFloat()
    }

    /** Zone segments; sweeps recalculate when the optimal window changes (PRD 3.2). */
    fun segments(zones: CadenceZones): List<Segment> {
        val a = MIN_SPM
        val b = zones.optimalMin.coerceIn(MIN_SPM, MAX_SPM)
        val c = zones.optimalMax.coerceIn(b, MAX_SPM)
        val d = zones.fastMax.coerceIn(c, MAX_SPM)
        return listOf(
            Segment(CadenceZone.WARM_UP, a, b),
            Segment(CadenceZone.OPTIMAL, b, c),
            Segment(CadenceZone.FAST, c, d),
            Segment(CadenceZone.PEAK, d, MAX_SPM),
        )
    }

    /** Degrees subtended by [lengthDp] on a circle of [radiusDp]. */
    fun dpToDegrees(lengthDp: Float, radiusDp: Float): Float =
        if (radiusDp <= 0f) 0f else (lengthDp / radiusDp) * (180f / Math.PI.toFloat())

    fun zoneLabel(zone: CadenceZone): String = when (zone) {
        CadenceZone.WARM_UP -> "WARM-UP ZONE"
        CadenceZone.OPTIMAL -> "OPTIMAL ZONE"
        CadenceZone.FAST -> "FAST ZONE"
        CadenceZone.PEAK -> "PEAK ZONE"
    }

    fun zoneRange(zone: CadenceZone, zones: CadenceZones): String = when (zone) {
        CadenceZone.WARM_UP -> "< ${zones.optimalMin} SPM"
        CadenceZone.OPTIMAL -> "${zones.optimalMin}\u2013${zones.optimalMax} SPM"
        CadenceZone.FAST -> "${zones.optimalMax + 1}\u2013${zones.fastMax} SPM"
        CadenceZone.PEAK -> "> ${zones.fastMax} SPM"
    }

    // PRD colors (ARGB).
    const val BLACK = 0xFF000000.toInt()
    const val WHITE = 0xFFFFFFFF.toInt()
    const val CYAN = 0xFF38BDF8.toInt()
    const val GREEN = 0xFF34D399.toInt()
    const val AMBER = 0xFFFB923C.toInt()
    const val RED = 0xFFF87171.toInt()
    const val LABEL_WARM = 0xFF9CA3AF.toInt()
    const val LABEL_OPTIMAL = 0xFF6EE7B7.toInt()
    const val LABEL_FAST = 0xFFD1D5DB.toInt()
    const val LABEL_PEAK = 0xFFFCA5A5.toInt()
    const val UNIT_GRAY = 0xFFD1D5DB.toInt()
    const val PILL_TEXT = 0xFF06281E.toInt()
    const val SLATE = 0xFF64748B.toInt()
    const val FOOTER_GRAY = 0xFF9CA3AF.toInt()
    const val FOOTER_VALUE = 0xFFE2E8F0.toInt()
    const val AMBIENT_OUTLINE = 0xFF475569.toInt()
    const val PAUSED_GRAY = 0xFF4B5563.toInt()

    fun zoneColor(zone: CadenceZone): Int = when (zone) {
        CadenceZone.WARM_UP -> CYAN
        CadenceZone.OPTIMAL -> GREEN
        CadenceZone.FAST -> AMBER
        CadenceZone.PEAK -> RED
    }

    fun labelColor(zone: CadenceZone): Int = when (zone) {
        CadenceZone.WARM_UP -> LABEL_WARM
        CadenceZone.OPTIMAL -> LABEL_OPTIMAL
        CadenceZone.FAST -> LABEL_FAST
        CadenceZone.PEAK -> LABEL_PEAK
    }

    fun shortLabel(zone: CadenceZone): String = when (zone) {
        CadenceZone.WARM_UP -> "Warm-up"
        CadenceZone.OPTIMAL -> "Optimal Walking"
        CadenceZone.FAST -> "Fast"
        CadenceZone.PEAK -> "Peak"
    }
}
