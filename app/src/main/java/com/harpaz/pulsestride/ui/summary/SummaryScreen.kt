package com.harpaz.pulsestride.ui.summary

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.harpaz.pulsestride.model.WalkSession
import com.harpaz.pulsestride.ui.theme.PulseStrideColors
import com.harpaz.pulsestride.ui.theme.WatchSafeInset
import java.util.Locale

@Composable
fun SummaryScreen(
    session: WalkSession,
    whenLabel: String,
    onSave: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PulseStrideColors.surface)
            .padding(WatchSafeInset),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "Walk logged",
                color = PulseStrideColors.primary,
                style = MaterialTheme.typography.title3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = whenLabel,
                color = PulseStrideColors.onSurfaceVariant,
                style = MaterialTheme.typography.caption2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        RecoverySummaryPill(
            targetRestBpm = session.targetRestBpm,
            recoverySec = session.recoverySec,
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                MetricTile(
                    label = "DISTANCE",
                    value = String.format(Locale.US, "%.2f", session.distanceMiles),
                    unit = "mi",
                    valueColor = PulseStrideColors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "TIME",
                    value = formatMmSs(session.activeDurationSec),
                    unit = null,
                    valueColor = PulseStrideColors.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                MetricTile(
                    label = "AVG HR",
                    value = session.avgHrBpm.toString(),
                    unit = "bpm",
                    valueColor = PulseStrideColors.tertiary,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "AVG CADENCE",
                    value = session.avgCadenceSpm.toString(),
                    unit = "spm",
                    valueColor = PulseStrideColors.secondary,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(PulseStrideColors.primary)
                .clickable(onClick = onSave)
                .padding(horizontal = 20.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "Save walk",
                color = PulseStrideColors.onPrimary,
                style = MaterialTheme.typography.button,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun RecoverySummaryPill(
    targetRestBpm: Int,
    recoverySec: Long,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(PulseStrideColors.surfaceContainer)
            .border(1.dp, PulseStrideColors.outlineVariant, CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = "Recovery to $targetRestBpm bpm",
                color = PulseStrideColors.onSurfaceVariant,
                style = MaterialTheme.typography.caption2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = formatMmSs(recoverySec),
                color = PulseStrideColors.onSurface,
                style = MaterialTheme.typography.body2.copy(
                    fontFamily = FontFamily.Monospace,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
            )
        }
        if (recoverySec > 0L) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(PulseStrideColors.secondaryContainer)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "Met",
                    color = PulseStrideColors.onSecondaryContainer,
                    style = MaterialTheme.typography.caption2.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    unit: String?,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(PulseStrideColors.surfaceContainerLow)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Text(
            text = label,
            color = PulseStrideColors.onSurfaceVariant,
            style = MaterialTheme.typography.caption2.copy(fontSize = 10.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = value,
                color = valueColor,
                style = MaterialTheme.typography.body2.copy(
                    fontFamily = FontFamily.Monospace,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
            )
            if (unit != null) {
                Text(
                    text = unit,
                    color = PulseStrideColors.onSurfaceVariant,
                    style = MaterialTheme.typography.caption2.copy(fontSize = 10.sp),
                    maxLines = 1,
                )
            }
        }
    }
}

private fun formatMmSs(totalSec: Long): String {
    val safeSec = totalSec.coerceAtLeast(0L)
    val mins = safeSec / 60L
    val secs = safeSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
