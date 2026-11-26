package com.harpaz.pulsestride.data

import com.harpaz.pulsestride.model.MetricRank
import com.harpaz.pulsestride.model.WalkComparison
import com.harpaz.pulsestride.model.WalkSession

object WalkRanking {
    fun compare(
        latest: WalkSession,
        allIncludingLatest: List<WalkSession>,
    ): WalkComparison {
        if (allIncludingLatest.isEmpty()) {
            val empty = MetricRank.NotApplicable
            return WalkComparison(
                recovery = empty,
                distance = empty,
                duration = empty,
                avgHr = empty,
                cadence = empty,
            )
        }

        return WalkComparison(
            // Recovery only exists for walks PulseStride recorded; imported Google walks are n/a.
            recovery = rankMetric(
                latest,
                allIncludingLatest,
                lowerIsBetter = true,
                include = { !it.isImported },
            ) {
                it.recoverySec.toDouble()
            },
            distance = rankMetric(latest, allIncludingLatest, lowerIsBetter = false) {
                it.distanceMiles
            },
            duration = rankMetric(latest, allIncludingLatest, lowerIsBetter = false) {
                it.activeDurationSec.toDouble()
            },
            // Imported walks may have no heart rate or steps (stored as 0): leave them out.
            avgHr = rankMetric(
                latest,
                allIncludingLatest,
                lowerIsBetter = true,
                include = { !it.isImported || it.avgHrBpm > 0 },
            ) {
                it.avgHrBpm.toDouble()
            },
            cadence = rankMetric(
                latest,
                allIncludingLatest,
                lowerIsBetter = false,
                include = { !it.isImported || it.avgCadenceSpm > 0 },
            ) {
                it.avgCadenceSpm.toDouble()
            },
        )
    }

    private fun rankMetric(
        latest: WalkSession,
        all: List<WalkSession>,
        lowerIsBetter: Boolean,
        include: (WalkSession) -> Boolean = { true },
        selector: (WalkSession) -> Double,
    ): MetricRank {
        if (!include(latest)) return MetricRank.NotApplicable
        val pool = all.filter(include)
        if (pool.isEmpty()) return MetricRank.NotApplicable
        val latestValue = selector(latest)
        val total = pool.size
        val betterCount = if (lowerIsBetter) {
            pool.count { selector(it) < latestValue }
        } else {
            pool.count { selector(it) > latestValue }
        }
        val mean = pool.sumOf(selector) / total.toDouble()
        return MetricRank(
            rank = betterCount + 1,
            total = total,
            deltaFromMean = latestValue - mean,
        )
    }
}
