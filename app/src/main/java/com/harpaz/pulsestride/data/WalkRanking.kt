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
            val empty = MetricRank(rank = 0, total = 0, deltaFromMean = 0.0)
            return WalkComparison(
                recovery = empty,
                distance = empty,
                duration = empty,
                avgHr = empty,
                cadence = empty,
            )
        }

        return WalkComparison(
            recovery = rankMetric(latest, allIncludingLatest, lowerIsBetter = true) {
                it.recoverySec.toDouble()
            },
            distance = rankMetric(latest, allIncludingLatest, lowerIsBetter = false) {
                it.distanceMiles
            },
            duration = rankMetric(latest, allIncludingLatest, lowerIsBetter = false) {
                it.activeDurationSec.toDouble()
            },
            avgHr = rankMetric(latest, allIncludingLatest, lowerIsBetter = true) {
                it.avgHrBpm.toDouble()
            },
            cadence = rankMetric(latest, allIncludingLatest, lowerIsBetter = false) {
                it.avgCadenceSpm.toDouble()
            },
        )
    }

    private fun rankMetric(
        latest: WalkSession,
        all: List<WalkSession>,
        lowerIsBetter: Boolean,
        selector: (WalkSession) -> Double,
    ): MetricRank {
        val latestValue = selector(latest)
        val total = all.size
        val betterCount = if (lowerIsBetter) {
            all.count { selector(it) < latestValue }
        } else {
            all.count { selector(it) > latestValue }
        }
        val mean = all.sumOf(selector) / total.toDouble()
        return MetricRank(
            rank = betterCount + 1,
            total = total,
            deltaFromMean = latestValue - mean,
        )
    }
}
