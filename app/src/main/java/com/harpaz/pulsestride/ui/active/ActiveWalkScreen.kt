package com.harpaz.pulsestride.ui.active

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.harpaz.pulsestride.model.LiveWorkoutState
import com.harpaz.pulsestride.model.WorkoutPhase
import com.harpaz.pulsestride.ui.theme.PulseStrideColors
import com.harpaz.pulsestride.ui.theme.WatchSafeInset
import java.util.Locale

@Composable
fun ActiveWalkScreen(
    state: LiveWorkoutState,
    clock: String,
    onStart: () -> Unit,
    onPauseResume: () -> Unit,
    onEnd: () -> Unit,
    isAmbient: Boolean = false,
    ambientTick: Int = 0,
) {
    // Walking: show the PRD cadence display (gauge, SPM, zone pill, BPM, footer).
    if (state.phase == WorkoutPhase.ACTIVE || state.phase == WorkoutPhase.PAUSED) {
        CadenceWorkoutScreen(
            liveState = state,
            isAmbient = isAmbient,
            ambientTick = ambientTick,
            onPauseResume = onPauseResume,
            onEnd = onEnd,
        )
        return
    }
    val isPaused = state.phase == WorkoutPhase.PAUSED
    val isIdle = state.phase == WorkoutPhase.IDLE

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PulseStrideColors.surface)
            .padding(WatchSafeInset),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top status row: clock + Walking/Paused pill
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = clock,
                    color = PulseStrideColors.onSurfaceVariant,
                    style = MaterialTheme.typography.caption1,
                    maxLines = 1,
                )
                val pillText = when (state.phase) {
                    WorkoutPhase.IDLE -> "Ready"
                    WorkoutPhase.ACTIVE -> "Walking"
                    WorkoutPhase.PAUSED -> "Paused"
                    else -> "Walking"
                }
                val isActivePill = state.phase == WorkoutPhase.ACTIVE
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (isActivePill) PulseStrideColors.secondaryContainer
                            else PulseStrideColors.surfaceContainerHigh,
                        )
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = pillText,
                        color = if (isActivePill) PulseStrideColors.onSecondaryContainer
                        else PulseStrideColors.onSurfaceVariant,
                        style = MaterialTheme.typography.caption2,
                        maxLines = 1,
                    )
                }
            }

            // Hero elapsed time
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "ELAPSED TIME",
                    color = PulseStrideColors.onSurfaceVariant,
                    style = MaterialTheme.typography.caption2.copy(
                        fontSize = 10.sp,
                        letterSpacing = 0.5.sp,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = formatMmSs(state.activeDurationSec),
                    color = PulseStrideColors.onSurface,
                    style = MaterialTheme.typography.display2,
                    maxLines = 1,
                )
            }

            // 3-Metric telemetry row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                MetricTile(
                    label = "DIST",
                    value = String.format(Locale.US, "%.2f", state.distanceMiles),
                    unit = "mi",
                    labelColor = PulseStrideColors.onSurfaceVariant,
                    showHeart = false,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "AVG HR",
                    value = state.avgHrBpm.toString(),
                    unit = "bpm",
                    labelColor = PulseStrideColors.tertiary,
                    showHeart = true,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "CADENCE",
                    value = state.avgCadenceSpm.toString(),
                    unit = "spm",
                    labelColor = PulseStrideColors.secondary,
                    showHeart = false,
                    modifier = Modifier.weight(1f),
                )
            }

            // Bottom action controls
            if (isIdle) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(PulseStrideColors.primary)
                        .clickable(onClick = onStart)
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Start walk",
                        color = PulseStrideColors.onPrimary,
                        style = MaterialTheme.typography.button,
                        maxLines = 1,
                    )
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(PulseStrideColors.surfaceContainerHigh)
                            .clickable(onClick = onPauseResume),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isPaused) {
                            PlayIcon(color = PulseStrideColors.primary)
                        } else {
                            PauseIcon(color = PulseStrideColors.onSurface)
                        }
                    }

                    Row(
                        modifier = Modifier
                            .height(40.dp)
                            .clip(CircleShape)
                            .background(PulseStrideColors.errorContainer)
                            .clickable(onClick = onEnd)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        StopIcon(color = PulseStrideColors.onErrorContainer)
                        Text(
                            text = "End walk",
                            color = PulseStrideColors.onErrorContainer,
                            style = MaterialTheme.typography.button,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    unit: String,
    labelColor: Color,
    showHeart: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(PulseStrideColors.surfaceContainerLow)
            .padding(vertical = 6.dp, horizontal = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (showHeart) {
                HeartIcon(color = labelColor, modifier = Modifier.size(8.dp))
            }
            Text(
                text = label,
                color = labelColor,
                style = MaterialTheme.typography.caption2.copy(
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                ),
                maxLines = 1,
                overflow = TextOverflow.Clip,
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                color = PulseStrideColors.onSurface,
                style = MaterialTheme.typography.body2.copy(
                    fontSize = 13.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = unit,
                color = PulseStrideColors.onSurfaceVariant,
                style = MaterialTheme.typography.caption2.copy(
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                ),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun PauseIcon(color: Color) {
    Canvas(modifier = Modifier.size(14.dp)) {
        val barWidth = size.width * 0.28f
        val barHeight = size.height * 0.8f
        val top = (size.height - barHeight) / 2f
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width * 0.14f, top),
            size = Size(barWidth, barHeight),
            cornerRadius = CornerRadius(2f, 2f),
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width * 0.58f, top),
            size = Size(barWidth, barHeight),
            cornerRadius = CornerRadius(2f, 2f),
        )
    }
}

@Composable
private fun PlayIcon(color: Color) {
    Canvas(modifier = Modifier.size(14.dp)) {
        val path = Path().apply {
            moveTo(size.width * 0.22f, size.height * 0.12f)
            lineTo(size.width * 0.88f, size.height * 0.5f)
            lineTo(size.width * 0.22f, size.height * 0.88f)
            close()
        }
        drawPath(path = path, color = color)
    }
}

@Composable
private fun StopIcon(color: Color) {
    Canvas(modifier = Modifier.size(10.dp)) {
        drawRoundRect(
            color = color,
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = CornerRadius(2f, 2f),
        )
    }
}

@Composable
private fun HeartIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.5f, h * 0.88f)
            cubicTo(w * 0.12f, h * 0.62f, 0f, h * 0.34f, w * 0.25f, h * 0.16f)
            cubicTo(w * 0.39f, h * 0.06f, w * 0.5f, h * 0.2f, w * 0.5f, h * 0.28f)
            cubicTo(w * 0.5f, h * 0.2f, w * 0.61f, h * 0.06f, w * 0.75f, h * 0.16f)
            cubicTo(w, h * 0.34f, w * 0.88f, h * 0.62f, w * 0.5f, h * 0.88f)
            close()
        }
        drawPath(path = path, color = color)
    }
}

private fun formatMmSs(totalSeconds: Long): String {
    val clamped = totalSeconds.coerceAtLeast(0L)
    val mins = clamped / 60L
    val secs = clamped % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
