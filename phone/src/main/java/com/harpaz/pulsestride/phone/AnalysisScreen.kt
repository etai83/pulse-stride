package com.harpaz.pulsestride.phone

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val ZONE: ZoneId = WalkAnalysis.DEFAULT_ZONE
private val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)
private val DAY_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM yyyy HH:mm", Locale.US)
private val WEEK: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.US)

private fun day(ms: Long) = DAY.format(Instant.ofEpochMilli(ms).atZone(ZONE))
private fun dayTime(ms: Long) = DAY_TIME.format(Instant.ofEpochMilli(ms).atZone(ZONE))
private fun week(ms: Long) = WEEK.format(Instant.ofEpochMilli(ms).atZone(ZONE))
private fun dash(v: Int) = if (v > 0) v.toString() else "--"
private fun mmss(sec: Long): String = String.format(Locale.US, "%d:%02d", sec / 60, sec % 60)

@Composable
fun AnalysisScreen(store: SyncedWalkStore, onBack: () -> Unit) {
    var loaded by remember { mutableStateOf<StoredWalks?>(null) }
    LaunchedEffect(Unit) { loaded = withContext(Dispatchers.IO) { store.load() } }

    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = onBack) { Text("Back") }
                Spacer(Modifier.padding(horizontal = 8.dp))
                Text("Walk analysis", style = MaterialTheme.typography.headlineSmall)
            }
            Spacer(Modifier.height(8.dp))
            val data = loaded
            when {
                data == null -> Text("Loading...")
                data.walks.isEmpty() -> EmptyState()
                else -> AnalysisContent(data)
            }
        }
    }
}

@Composable
private fun EmptyState() {
    Column(Modifier.fillMaxWidth().padding(top = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Nothing synced yet", style = MaterialTheme.typography.titleMedium)
        Text(
            "Go back, grant Health Connect access and tap Sync walks to watch. " +
                "The walks that are read are saved on this phone and analysed here, even offline.",
        )
    }
}

@Composable
private fun AnalysisContent(data: StoredWalks) {
    val walks = data.walks
    val summary = remember(walks) { WalkAnalysis.summarize(walks) } ?: return
    val weekly = remember(walks) { WalkAnalysis.weekly(walks) }
    val topDistance = remember(walks) { WalkAnalysis.topByDistance(walks) }
    val topCadence = remember(walks) { WalkAnalysis.topByCadence(walks) }
    val allWalks = remember(walks) { walks.sortedByDescending { it.startMs } }

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            data.meta?.let { m ->
                Text(
                    "Last read ${dayTime(m.syncedAtMs)}: ${m.monthsBack} month(s) back, " +
                        if (m.morningOnly) "morning walks only" else "all walks",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        item { SummaryCard(summary) }
        item {
            SectionTitle("Weekly trends")
            Spacer(Modifier.height(4.dp))
            TrendChart("Avg heart rate (bpm)", weekly, { it.avgHrBpm }, MaterialTheme.colorScheme.error, 0)
            Spacer(Modifier.height(8.dp))
            TrendChart("Cadence (steps/min)", weekly, { it.avgCadenceSpm }, MaterialTheme.colorScheme.primary, 0)
            Spacer(Modifier.height(8.dp))
            TrendChart("Distance per week (mi)", weekly, { it.miles }, MaterialTheme.colorScheme.tertiary, 1)
        }
        item { TopList("Top 5 by distance", topDistance) }
        item { TopList("Top 5 by cadence", topCadence) }
        item { SectionTitle("All walks (${allWalks.size})") }
        items(allWalks, key = { it.id }) { WalkRow(it) }
    }
}

@Composable
private fun SectionTitle(text: String) =
    Text(text, style = MaterialTheme.typography.titleMedium)

@Composable
private fun SummaryCard(s: AnalysisSummary) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionTitle("Summary")
            Text("${s.count} walks, ${day(s.firstStartMs)} to ${day(s.lastStartMs)}")
            Text(String.format(Locale.US, "Total distance: %.1f mi", s.totalMiles))
            Text("Median duration: ${mmss(s.medianDurationSec)} min")
            Text(
                "Heart rate: avg ${dash(s.avgHrBpm)} bpm, median ${dash(s.medianHrBpm)} " +
                    "(${s.walksWithHr} of ${s.count} walks)",
            )
            Text(
                "Cadence: avg ${dash(s.avgCadenceSpm)} spm, median ${dash(s.medianCadenceSpm)} " +
                    "(${s.walksWithCadence} of ${s.count} walks)",
            )
        }
    }
}

@Composable
private fun TrendChart(
    title: String,
    weekly: List<WeeklyPoint>,
    value: (WeeklyPoint) -> Double?,
    color: Color,
    decimals: Int,
) {
    val points = weekly.mapNotNull { w -> value(w)?.let { w.weekStartMs to it } }
    val axis = MaterialTheme.colorScheme.outlineVariant
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            if (points.isEmpty()) {
                Text("No data", style = MaterialTheme.typography.bodySmall)
                return@Column
            }
            val lo = points.minOf { it.second }
            val hi = points.maxOf { it.second }
            val fmt = "%.${decimals}f"
            Text(
                String.format(Locale.US, "min $fmt   max $fmt   latest $fmt", lo, hi, points.last().second),
                style = MaterialTheme.typography.bodySmall,
            )
            Canvas(Modifier.fillMaxWidth().height(110.dp).padding(vertical = 6.dp)) {
                val pad = 6.dp.toPx()
                val w = size.width - 2 * pad
                val h = size.height - 2 * pad
                val t0 = points.first().first
                val t1 = points.last().first
                val span = (hi - lo).takeIf { it > 1e-9 } ?: 1.0
                fun x(t: Long) = if (t1 == t0) pad + w / 2 else pad + w * ((t - t0).toFloat() / (t1 - t0).toFloat())
                fun y(v: Double) = pad + h * (1f - ((v - lo) / span).toFloat())
                drawRect(axis, topLeft = Offset(pad, pad), size = Size(w, h), style = Stroke(1.dp.toPx()))
                val path = Path()
                points.forEachIndexed { i, (t, v) ->
                    if (i == 0) path.moveTo(x(t), y(v)) else path.lineTo(x(t), y(v))
                }
                drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                points.forEach { (t, v) -> drawCircle(color, 3.dp.toPx(), Offset(x(t), y(v))) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("wk ${week(points.first().first)}", style = MaterialTheme.typography.labelSmall)
                Text("wk ${week(points.last().first)}", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun TopList(title: String, walks: List<PhoneWalk>) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionTitle(title)
            if (walks.isEmpty()) Text("No data", style = MaterialTheme.typography.bodySmall)
            walks.forEachIndexed { i, w ->
                Text("${i + 1}. ${walkLine(w)}", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun WalkRow(w: PhoneWalk) {
    Text(walkLine(w), style = MaterialTheme.typography.bodySmall)
}

private fun walkLine(w: PhoneWalk): String = String.format(
    Locale.US, "%s  %d min  %.2f mi  %s bpm  %s spm",
    dayTime(w.startMs), w.activeSec / 60, w.distanceMiles, dash(w.avgHrBpm), dash(w.avgCadenceSpm),
)
