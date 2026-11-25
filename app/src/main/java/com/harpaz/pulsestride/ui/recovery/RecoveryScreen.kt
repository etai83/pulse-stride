package com.harpaz.pulsestride.ui.recovery

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.harpaz.pulsestride.model.LiveWorkoutState
import com.harpaz.pulsestride.model.SettingsRepository
import com.harpaz.pulsestride.model.WorkoutPhase
import com.harpaz.pulsestride.ui.theme.PulseStrideColors
import com.harpaz.pulsestride.ui.theme.WatchSafeInset
import java.util.Locale

@Composable
fun RecoveryScreen(
    state: LiveWorkoutState,
    clock: String,
    onReplay: () -> Unit,
    onPauseStart: () -> Unit,
    onTargetDraft: (Int) -> Unit,
    onConfirmTarget: () -> Unit,
) {
    var showStepper by remember { mutableStateOf(false) }
    var draftBpm by remember(state.targetRestBpm) {
        mutableIntStateOf(
            state.targetRestBpm.coerceIn(
                SettingsRepository.MIN_TARGET_BPM,
                SettingsRepository.MAX_TARGET_BPM,
            ),
        )
    }

    val targetReached = state.recoveryMet ||
        (state.currentHrBpm in 1..state.targetRestBpm)
    val arcProgress = computeRecoveryProgress(state)
    val isRunning = state.phase == WorkoutPhase.RECOVERING && !state.recoveryPaused

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PulseStrideColors.surface),
    ) {
        // Outer radial progress ring
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 5.dp.toPx()
            val inset = strokePx / 2f + 4.dp.toPx()
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val topLeft = Offset(inset, inset)

            drawArc(
                color = PulseStrideColors.surfaceContainerHigh,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
            drawArc(
                color = if (targetReached) PulseStrideColors.primary else PulseStrideColors.tertiary,
                startAngle = -90f,
                sweepAngle = 360f * arcProgress,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
        }

        // Main recovery content inside 20dp circular safe inset
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(WatchSafeInset),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top Header: Clock + Auto recovery pill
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
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(PulseStrideColors.surfaceContainerHigh)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "Auto recovery",
                        color = PulseStrideColors.onSurfaceVariant,
                        style = MaterialTheme.typography.caption2,
                        maxLines = 1,
                    )
                }
            }

            // Center Recovery Telemetry
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "RECOVERY TIME",
                    color = PulseStrideColors.onSurfaceVariant,
                    style = MaterialTheme.typography.caption2.copy(
                        fontSize = 10.sp,
                        letterSpacing = 0.5.sp,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = formatMmSs(state.recoveryElapsedSec),
                    color = PulseStrideColors.onSurface,
                    style = MaterialTheme.typography.display2,
                    maxLines = 1,
                )
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    HeartIcon(
                        color = if (targetReached) PulseStrideColors.primary else PulseStrideColors.tertiary,
                        modifier = Modifier
                            .padding(bottom = 4.dp)
                            .size(12.dp),
                    )
                    Text(
                        text = state.currentHrBpm.toString(),
                        color = if (targetReached) PulseStrideColors.primary else PulseStrideColors.tertiary,
                        style = MaterialTheme.typography.display3.copy(fontSize = 24.sp, lineHeight = 28.sp),
                        maxLines = 1,
                    )
                    Text(
                        text = "BPM",
                        color = PulseStrideColors.onSurfaceVariant,
                        style = MaterialTheme.typography.caption2,
                        modifier = Modifier.padding(bottom = 3.dp),
                        maxLines = 1,
                    )
                }

                // Target chip
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(PulseStrideColors.tertiaryContainer)
                        .clickable {
                            draftBpm = state.targetRestBpm.coerceIn(
                                SettingsRepository.MIN_TARGET_BPM,
                                SettingsRepository.MAX_TARGET_BPM,
                            )
                            onTargetDraft(draftBpm)
                            showStepper = true
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TuneIcon(
                        color = PulseStrideColors.onTertiaryContainer,
                        modifier = Modifier.size(11.dp),
                    )
                    Text(
                        text = "Target: ${state.targetRestBpm} bpm",
                        color = PulseStrideColors.onTertiaryContainer,
                        style = MaterialTheme.typography.caption2,
                        maxLines = 1,
                    )
                }
            }

            // Bottom controls: Replay + Pause/Start pill
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(PulseStrideColors.surfaceContainerHigh)
                        .clickable(onClick = onReplay),
                    contentAlignment = Alignment.Center,
                ) {
                    ReplayIcon(
                        color = PulseStrideColors.onSurface,
                        modifier = Modifier.size(16.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .height(38.dp)
                        .clip(CircleShape)
                        .background(PulseStrideColors.primary)
                        .clickable(onClick = onPauseStart)
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isRunning) "Pause" else "Start",
                        color = PulseStrideColors.onPrimary,
                        style = MaterialTheme.typography.button,
                        maxLines = 1,
                    )
                }
            }
        }

        // Full-circle BPM target stepper overlay
        if (showStepper) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(PulseStrideColors.surface)
                    .padding(WatchSafeInset),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly,
            ) {
                Text(
                    text = "RESTING TARGET",
                    color = PulseStrideColors.onSurfaceVariant,
                    style = MaterialTheme.typography.caption2,
                    maxLines = 1,
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(PulseStrideColors.surfaceContainerHigh)
                            .clickable {
                                draftBpm = (draftBpm - 1).coerceIn(
                                    SettingsRepository.MIN_TARGET_BPM,
                                    SettingsRepository.MAX_TARGET_BPM,
                                )
                                onTargetDraft(draftBpm)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        MinusIcon(color = PulseStrideColors.onSurface)
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = draftBpm.toString(),
                            color = PulseStrideColors.tertiary,
                            style = MaterialTheme.typography.display2,
                            maxLines = 1,
                        )
                        Text(
                            text = "BPM",
                            color = PulseStrideColors.onSurfaceVariant,
                            style = MaterialTheme.typography.caption2,
                            maxLines = 1,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(PulseStrideColors.surfaceContainerHigh)
                            .clickable {
                                draftBpm = (draftBpm + 1).coerceIn(
                                    SettingsRepository.MIN_TARGET_BPM,
                                    SettingsRepository.MAX_TARGET_BPM,
                                )
                                onTargetDraft(draftBpm)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        PlusIcon(color = PulseStrideColors.onSurface)
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(PulseStrideColors.primary)
                        .clickable {
                            onConfirmTarget()
                            showStepper = false
                        }
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Set target",
                        color = PulseStrideColors.onPrimary,
                        style = MaterialTheme.typography.button,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private fun computeRecoveryProgress(state: LiveWorkoutState): Float {
    val target = state.targetRestBpm
    val current = state.currentHrBpm
    if (current <= 0) return 0f
    if (state.recoveryMet || current <= target) return 1f
    val ceiling = maxOf(state.avgHrBpm, target + 45)
    val span = (ceiling - target).coerceAtLeast(1)
    return ((ceiling - current).toFloat() / span.toFloat()).coerceIn(0.08f, 1f)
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

@Composable
private fun TuneIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = 1.4.dp.toPx()
        drawLine(color, Offset(0f, size.height * 0.28f), Offset(size.width, size.height * 0.28f), stroke)
        drawLine(color, Offset(0f, size.height * 0.72f), Offset(size.width, size.height * 0.72f), stroke)
        drawCircle(color, radius = size.height * 0.14f, center = Offset(size.width * 0.32f, size.height * 0.28f))
        drawCircle(color, radius = size.height * 0.14f, center = Offset(size.width * 0.68f, size.height * 0.72f))
    }
}

@Composable
private fun ReplayIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = 1.8.dp.toPx()
        drawArc(
            color = color,
            startAngle = -140f,
            sweepAngle = 290f,
            useCenter = false,
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        val arrow = Path().apply {
            moveTo(size.width * 0.22f, size.height * 0.08f)
            lineTo(size.width * 0.22f, size.height * 0.42f)
            lineTo(size.width * 0.52f, size.height * 0.32f)
            close()
        }
        drawPath(arrow, color = color)
    }
}

@Composable
private fun MinusIcon(color: Color) {
    Canvas(modifier = Modifier.size(14.dp)) {
        drawLine(
            color = color,
            start = Offset(0f, size.height / 2f),
            end = Offset(size.width, size.height / 2f),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun PlusIcon(color: Color) {
    Canvas(modifier = Modifier.size(14.dp)) {
        val stroke = 2.dp.toPx()
        drawLine(
            color = color,
            start = Offset(0f, size.height / 2f),
            end = Offset(size.width, size.height / 2f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(size.width / 2f, 0f),
            end = Offset(size.width / 2f, size.height),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

private fun formatMmSs(totalSeconds: Long): String {
    val clamped = totalSeconds.coerceAtLeast(0L)
    val mins = clamped / 60L
    val secs = clamped % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
