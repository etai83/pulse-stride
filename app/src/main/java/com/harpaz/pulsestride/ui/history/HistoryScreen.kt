package com.harpaz.pulsestride.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.harpaz.pulsestride.model.MetricRank
import com.harpaz.pulsestride.model.WalkComparison
import com.harpaz.pulsestride.model.WalkSession
import com.harpaz.pulsestride.ui.theme.PulseStrideColors
import com.harpaz.pulsestride.ui.theme.WatchSafeInset
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToLong

private enum class HistoryTab {
    Compare,
    AllWalks,
}

@Composable
fun HistoryScreen(
    latest: WalkSession?,
    comparison: WalkComparison?,
    walks: List<WalkSession>,
) {
    var activeTab by remember { mutableStateOf(HistoryTab.Compare) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PulseStrideColors.surface)
            .padding(WatchSafeInset),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        TabSwitcher(
            activeTab = activeTab,
            walkCount = walks.size,
            onSelectTab = { activeTab = it },
        )

        when (activeTab) {
            HistoryTab.Compare -> {
                if (latest == null || comparison == null) {
                    EmptyHistoryState(
                        message = "No walks logged yet",
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                } else {
                    CompareContent(
                        latest = latest,
                        comparison = comparison,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                }
            }

            HistoryTab.AllWalks -> {
                if (walks.isEmpty()) {
                    EmptyHistoryState(
                        message = "No walks logged yet",
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                } else {
                    AllWalksList(
                        walks = walks,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun TabSwitcher(
    activeTab: HistoryTab,
    walkCount: Int,
    onSelectTab: (HistoryTab) -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(PulseStrideColors.surfaceContainerLow)
            .border(1.dp, PulseStrideColors.outlineVariant, CircleShape)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TabPill(
            label = "Compare",
            selected = activeTab == HistoryTab.Compare,
            onClick = { onSelectTab(HistoryTab.Compare) },
        )
        TabPill(
            label = "All walks ($walkCount)",
            selected = activeTab == HistoryTab.AllWalks,
            onClick = { onSelectTab(HistoryTab.AllWalks) },
        )
    }
}

@Composable
private fun TabPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) PulseStrideColors.primary else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) PulseStrideColors.onPrimary else PulseStrideColors.onSurfaceVariant,
            style = MaterialTheme.typography.caption2.copy(
                fontSize = 9.5.sp,
                lineHeight = 11.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun CompareContent(
    latest: WalkSession,
    comparison: WalkComparison,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        RecoveryCompareCard(
            recoverySec = latest.recoverySec,
            rank = comparison.recovery,
            imported = latest.isImported,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            CategoryRankCard(
                label = "Dist",
                labelColor = PulseStrideColors.primary,
                value = String.format(Locale.US, "%.2f mi", latest.distanceMiles),
                rank = comparison.distance,
                highlightRank = true,
                modifier = Modifier.weight(1f),
            )
            CategoryRankCard(
                label = "Time",
                labelColor = PulseStrideColors.onSurfaceVariant,
                value = formatMmSs(latest.activeDurationSec),
                rank = comparison.duration,
                highlightRank = false,
                modifier = Modifier.weight(1f),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            CategoryRankCard(
                label = "Avg HR",
                labelColor = PulseStrideColors.tertiary,
                value = if (latest.avgHrBpm > 0) "${latest.avgHrBpm} bpm" else "-- bpm",
                rank = comparison.avgHr,
                highlightRank = false,
                modifier = Modifier.weight(1f),
            )
            CategoryRankCard(
                label = "Cadence",
                labelColor = PulseStrideColors.secondary,
                value = if (latest.avgCadenceSpm > 0) "${latest.avgCadenceSpm} spm" else "-- spm",
                rank = comparison.cadence,
                highlightRank = true,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun RecoveryCompareCard(
    recoverySec: Long,
    rank: MetricRank,
    imported: Boolean = false,
) {
    val notApplicable = imported || rank.isNotApplicable
    val deltaSec = rank.deltaFromMean.roundToLong()
    val deltaText = when {
        imported -> "Google walk"
        notApplicable -> "no data"
        deltaSec >= 0L -> "+${deltaSec}s vs avg"
        else -> "${deltaSec}s vs avg"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(PulseStrideColors.surfaceContainerLow)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "HR recovery",
                color = PulseStrideColors.tertiary,
                style = MaterialTheme.typography.caption2.copy(
                    fontSize = 9.sp,
                    lineHeight = 10.sp,
                    letterSpacing = 0.sp,
                ),
                maxLines = 1,
                softWrap = false,
            )
            RankBadge(
                text = if (notApplicable) "n/a" else "#${rank.rank} / ${rank.total}",
                highlighted = !notApplicable,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = if (notApplicable) "--:--" else formatMmSs(recoverySec),
                color = PulseStrideColors.onSurface,
                style = MaterialTheme.typography.body2.copy(
                    fontFamily = FontFamily.Monospace,
                    fontFeatureSettings = "tnum",
                    fontSize = 12.sp,
                    lineHeight = 14.sp,
                ),
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = deltaText,
                color = PulseStrideColors.onSurfaceVariant,
                style = MaterialTheme.typography.caption1.copy(
                    fontFamily = FontFamily.Monospace,
                    fontFeatureSettings = "tnum",
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                ),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun CategoryRankCard(
    label: String,
    labelColor: Color,
    value: String,
    rank: MetricRank,
    highlightRank: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(PulseStrideColors.surfaceContainerLow)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                color = labelColor,
                style = MaterialTheme.typography.caption2.copy(
                    fontSize = 9.sp,
                    lineHeight = 10.sp,
                    letterSpacing = 0.sp,
                ),
                maxLines = 1,
                softWrap = false,
            )
            RankBadge(
                text = if (rank.isNotApplicable) "n/a" else "#${rank.rank}",
                highlighted = highlightRank && !rank.isNotApplicable,
            )
        }
        Text(
            text = value,
            color = PulseStrideColors.onSurface,
            style = MaterialTheme.typography.caption1.copy(
                fontFamily = FontFamily.Monospace,
                fontFeatureSettings = "tnum",
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.5.sp,
                lineHeight = 13.sp,
            ),
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun RankBadge(
    text: String,
    highlighted: Boolean,
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(
                if (highlighted) {
                    PulseStrideColors.secondaryContainer
                } else {
                    PulseStrideColors.surfaceContainerHigh
                },
            )
            .padding(horizontal = 5.dp, vertical = 1.dp),
    ) {
        Text(
            text = text,
            color = if (highlighted) {
                PulseStrideColors.onSecondaryContainer
            } else {
                PulseStrideColors.onSurface
            },
            style = MaterialTheme.typography.caption2.copy(
                fontSize = 9.sp,
                lineHeight = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontFeatureSettings = "tnum",
                letterSpacing = 0.sp,
            ),
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun AllWalksList(
    walks: List<WalkSession>,
    modifier: Modifier = Modifier,
) {
    val sortedWalks = remember(walks) {
        walks.sortedByDescending { it.startedAtMs }
    }
    LazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(bottom = 8.dp),
    ) {
        items(sortedWalks, key = { it.id }) { walk ->
            WalkHistoryRow(walk = walk)
        }
    }
}

@Composable
private fun WalkHistoryRow(walk: WalkSession) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(PulseStrideColors.surfaceContainerLow)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatDate(walk.startedAtMs),
                color = PulseStrideColors.primary,
                style = MaterialTheme.typography.caption2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (walk.isImported) {
                GoogleTag()
            } else Text(
                text = "Rec ${formatMmSs(walk.recoverySec)}",
                color = PulseStrideColors.tertiary,
                style = MaterialTheme.typography.caption1.copy(
                    fontFamily = FontFamily.Monospace,
                    fontFeatureSettings = "tnum",
                    fontSize = 11.sp,
                ),
                maxLines = 1,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${String.format(Locale.US, "%.2f", walk.distanceMiles)} mi • ${formatMmSs(walk.activeDurationSec)}",
                color = PulseStrideColors.onSurface,
                style = MaterialTheme.typography.caption1.copy(
                    fontFamily = FontFamily.Monospace,
                    fontFeatureSettings = "tnum",
                    fontSize = 11.sp,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${if (walk.avgHrBpm > 0) walk.avgHrBpm.toString() else "--"} bpm • " +
                    "${if (walk.avgCadenceSpm > 0) walk.avgCadenceSpm.toString() else "--"} spm",
                color = PulseStrideColors.onSurfaceVariant,
                style = MaterialTheme.typography.caption1.copy(
                    fontFamily = FontFamily.Monospace,
                    fontFeatureSettings = "tnum",
                    fontSize = 11.sp,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Marks a walk imported from Google (Health Connect or Takeout) in the All walks list. */
@Composable
private fun GoogleTag() {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(PulseStrideColors.surfaceContainerHigh)
            .padding(horizontal = 6.dp, vertical = 1.dp),
    ) {
        Text(
            text = "Google",
            color = PulseStrideColors.onSurfaceVariant,
            style = MaterialTheme.typography.caption2.copy(
                fontSize = 9.sp,
                lineHeight = 10.sp,
                letterSpacing = 0.sp,
            ),
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun EmptyHistoryState(
    message: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            color = PulseStrideColors.onSurfaceVariant,
            style = MaterialTheme.typography.body1,
            textAlign = TextAlign.Center,
        )
    }
}

private fun formatMmSs(totalSec: Long): String {
    val safeSec = totalSec.coerceAtLeast(0L)
    val mins = safeSec / 60L
    val secs = safeSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

private fun formatDate(epochMs: Long): String {
    val formatter = SimpleDateFormat("MMM d", Locale.getDefault())
    return formatter.format(Date(epochMs))
}
