package com.harpaz.pulsestride.ui.active

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.CurvedDirection
import androidx.wear.compose.foundation.CurvedLayout
import androidx.wear.compose.foundation.CurvedTextStyle
import androidx.wear.compose.material.curvedText
import androidx.wear.compose.material.Text
import com.harpaz.pulsestride.cadence.CadenceGauge
import com.harpaz.pulsestride.cadence.CadenceStatus
import com.harpaz.pulsestride.cadence.CadenceZone
import com.harpaz.pulsestride.model.LiveWorkoutState
import com.harpaz.pulsestride.model.WorkoutPhase
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private val TNUM = TextStyle(fontFeatureSettings = "tnum")

/**
 * PRD cadence workout screen (true-black OLED, 210 degree zone gauge, live SPM, zone pill,
 * live BPM, Avg SPM / In Zone footer). Tap to show pause / end controls.
 */
@Composable
fun CadenceWorkoutScreen(
    liveState: LiveWorkoutState,
    isAmbient: Boolean,
    ambientTick: Int,
    onPauseResume: () -> Unit,
    onEnd: () -> Unit,
) {
    // Ambient: freeze values and refresh only on the once-a-minute ambient update (PRD 4.4).
    var frozen by remember { mutableStateOf(liveState) }
    var burnInShift by remember { mutableStateOf(IntOffset.Zero) }
    LaunchedEffect(isAmbient, ambientTick) {
        if (isAmbient) {
            frozen = liveState
            burnInShift = IntOffset(Random.nextInt(-2, 3), Random.nextInt(-2, 3))
        } else {
            burnInShift = IntOffset.Zero
        }
    }
    val state = if (isAmbient) frozen else liveState
    val c = state.cadence
    val zones = c.zones
    val manualPause = state.phase == WorkoutPhase.PAUSED
    val status = if (manualPause) CadenceStatus.PAUSED else c.status
    val spm = c.spm
    val zone = if (status == CadenceStatus.LIVE && spm != null) zones.zoneFor(spm) else null

    val large = LocalConfiguration.current.screenWidthDp >= 210
    val inset = if (large) 8.dp else 6.dp
    // Smaller than the PRD's 44/50sp: the number overlapped the two-line "Optimal Walking" label (Itai, 2026-12-09).
    val spmSize = if (large) 42.sp else 36.sp
    val bpmSize = if (large) 32.sp else 28.sp
    // PRD says 12/16dp, but the 10sp footer is wider than the bezel chord there; raise it to stay unclipped.
    val footerBottom = if (large) 30.dp else 26.dp

    // Needle: spring, no bounce (PRD 2.1).
    val needleAngle = remember { Animatable(CadenceGauge.START_DEG) }
    val target = CadenceGauge.angleFor(if (status == CadenceStatus.LIVE) spm ?: 0 else 0)
    LaunchedEffect(target) {
        needleAngle.animateTo(
            target,
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        )
    }

    var showControls by remember { mutableStateOf(false) }
    LaunchedEffect(showControls) {
        if (showControls) {
            delay(5_000L)
            showControls = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .offset { burnInShift }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = !isAmbient,
            ) { showControls = !showControls },
    ) {
        GaugeCanvas(
            zonesSegments = CadenceGauge.segments(zones),
            activeZone = zone,
            dimAll = status == CadenceStatus.PAUSED,
            needleClockDeg = if (isAmbient) null else needleAngle.value,
            inset = inset,
            ambient = isAmbient,
        )
        if (!isAmbient) ZoneLabels(zones = zones, inset = inset + 8.dp + 3.dp)

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(top = 30.dp, bottom = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = when (status) {
                        CadenceStatus.LIVE -> (spm ?: 0).toString()
                        CadenceStatus.PAUSED -> "0"
                        else -> "--"
                    },
                    style = TNUM.copy(fontSize = spmSize, fontWeight = FontWeight.Bold, color = Color.White),
                    maxLines = 1,
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "SPM",
                    style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(CadenceGauge.UNIT_GRAY)),
                    modifier = Modifier.padding(bottom = if (large) 10.dp else 9.dp),
                )
            }
            Spacer(Modifier.height(0.dp))
            ZonePill(status = status, zone = zone, rangeText = zone?.let { CadenceGauge.zoneRange(it, zones) }, ambient = isAmbient)
            Spacer(Modifier.height(4.dp))
            HeartRateRow(bpm = c.bpm, broken = c.hrLost, size = bpmSize, ambient = isAmbient)
        }

        val avg = if (state.avgCadenceSpm > 0) state.avgCadenceSpm.toString() else "--"
        val inZone = if (c.countedSeconds > 0) "${c.inZonePercent}%" else "--"
        Text(
            text = buildAnnotatedString {
                val label = SpanStyle(color = Color(CadenceGauge.FOOTER_GRAY), fontWeight = FontWeight.Normal)
                val value = SpanStyle(color = Color(CadenceGauge.FOOTER_VALUE), fontWeight = FontWeight.Bold)
                withStyle(label) { append("Avg SPM: ") }
                withStyle(value) { append(avg) }
                withStyle(label) { append("  \u2022  In Zone: ") }
                withStyle(value) { append(inZone) }
            },
            style = TextStyle(fontSize = 10.sp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = footerBottom),
            maxLines = 1,
        )

        if (showControls && !isAmbient) {
            ControlsOverlay(
                elapsedSec = state.activeDurationSec,
                paused = manualPause,
                onPauseResume = { onPauseResume(); showControls = false },
                onEnd = { onEnd(); showControls = false },
            )
        }
    }
}

@Composable
private fun GaugeCanvas(
    zonesSegments: List<CadenceGauge.Segment>,
    activeZone: CadenceZone?,
    dimAll: Boolean,
    needleClockDeg: Float?,
    inset: Dp,
    ambient: Boolean,
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val stroke = 8.dp.toPx()
        val insetPx = inset.toPx()
        val diameter = size.minDimension - stroke - 2 * insetPx
        val radius = diameter / 2f
        val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
        val arcSize = Size(diameter, diameter)
        if (ambient) {
            drawArc(
                color = Color(CadenceGauge.AMBIENT_OUTLINE),
                startAngle = CadenceGauge.START_DEG - 90f,
                sweepAngle = CadenceGauge.SWEEP_DEG,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = 1f),
            )
            return@Canvas
        }
        // 3dp gaps, round caps: shorten each side by gap/2 + cap radius.
        val gapDeg = CadenceGauge.dpToDegrees(3.dp.toPx() + stroke, radius) // in px units, ratio holds
        zonesSegments.filter { it.sweepDeg > 0.5f }.forEachIndexed { i, seg ->
            val first = i == 0
            val last = seg.toSpm == CadenceGauge.MAX_SPM
            val startTrim = if (first) stroke / 2f / radius * 57.2958f else gapDeg / 2f
            val endTrim = if (last) stroke / 2f / radius * 57.2958f else gapDeg / 2f
            val sweep = (seg.sweepDeg - startTrim - endTrim).coerceAtLeast(0.1f)
            val dim = dimAll
            drawArc(
                color = Color(CadenceGauge.zoneColor(seg.zone)).copy(alpha = if (dim) 0.55f else 1f),
                startAngle = seg.startDeg + startTrim - 90f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
        if (needleClockDeg != null) {
            val rad = Math.toRadians((needleClockDeg - 90f).toDouble())
            val cx = center.x + radius * cos(rad).toFloat()
            val cy = center.y + radius * sin(rad).toFloat()
            val w = 4.dp.toPx()
            val h = 14.dp.toPx()
            rotate(degrees = needleClockDeg, pivot = Offset(cx, cy)) {
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.4f),
                    topLeft = Offset(cx - w / 2f - 1.dp.toPx(), cy - h / 2f - 1.dp.toPx() + 1.dp.toPx()),
                    size = Size(w + 2.dp.toPx(), h + 2.dp.toPx()),
                    cornerRadius = CornerRadius(3.dp.toPx()),
                )
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(cx - w / 2f, cy - h / 2f),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(2.dp.toPx()),
                )
            }
        }
    }
}

@Composable
private fun ZoneLabels(zones: com.harpaz.pulsestride.cadence.CadenceZones, inset: Dp) {
    CadenceGauge.segments(zones).filter { it.sweepDeg > 12f }.forEach { seg ->
        val color = Color(CadenceGauge.labelColor(seg.zone))
        if (seg.zone == CadenceZone.OPTIMAL) {
            // Two-line stacked label under the top of the green arc.
            CurvedLabel("Optimal", seg.centerDeg, inset, color)
            CurvedLabel("Walking", seg.centerDeg, inset + 11.dp, color)
        } else {
            CurvedLabel(CadenceGauge.shortLabel(seg.zone), seg.centerDeg, inset, color)
        }
    }
}

@Composable
private fun CurvedLabel(text: String, clockDeg: Float, inset: Dp, color: Color) {
    CurvedLayout(
        modifier = Modifier.fillMaxSize().padding(inset),
        anchor = clockDeg - 90f,
        angularDirection = CurvedDirection.Angular.Clockwise,
    ) {
        curvedText(
            text = text,
            style = CurvedTextStyle(fontSize = 9.sp, color = color, fontWeight = FontWeight.Medium),
        )
    }
}

@Composable
private fun ZonePill(status: CadenceStatus, zone: CadenceZone?, rangeText: String?, ambient: Boolean) {
    val (title, sub) = when {
        zone != null -> CadenceGauge.zoneLabel(zone) to rangeText
        status == CadenceStatus.PAUSED -> "PAUSED" to null
        else -> "ACQUIRING..." to null
    }
    val fill: Color? = when {
        ambient -> null
        zone != null -> Color(CadenceGauge.zoneColor(zone))
        status == CadenceStatus.PAUSED -> null
        else -> Color(CadenceGauge.SLATE)
    }
    val textColor = if (fill != null && zone != null) Color(CadenceGauge.PILL_TEXT) else Color.White
    val borderColor = if (ambient) Color.White else Color(CadenceGauge.PAUSED_GRAY)
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier
            .height(32.dp)
            .clip(shape)
            .then(if (fill != null) Modifier.background(fill) else Modifier.border(1.dp, borderColor, shape))
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(text = title, style = TextStyle(fontSize = 10.sp, lineHeight = 11.sp, fontWeight = FontWeight.ExtraBold, color = textColor), maxLines = 1)
            if (sub != null) {
                Text(text = sub, style = TextStyle(fontSize = 9.sp, lineHeight = 10.sp, fontWeight = FontWeight.Medium, color = textColor), maxLines = 1)
            }
        }
    }
}

@Composable
private fun HeartRateRow(bpm: Int?, broken: Boolean, size: TextUnit, ambient: Boolean) {
    // Optional heartbeat pulse 1.0 -> 1.12 on each new BPM tick.
    val pulse = remember { Animatable(1f) }
    LaunchedEffect(bpm) {
        if (bpm != null && !ambient) {
            pulse.snapTo(1.12f)
            pulse.animateTo(1f, tween(300))
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        HeartGlyph(
            broken = bpm == null && broken,
            color = if (ambient) Color.White else Color(CadenceGauge.RED),
            modifier = Modifier.size(14.dp).scale(pulse.value),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = bpm?.toString() ?: "--",
            style = TNUM.copy(fontSize = size, fontWeight = FontWeight.Bold, color = Color.White),
            maxLines = 1,
        )
        Spacer(Modifier.width(3.dp))
        Text(
            text = "BPM",
            style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(CadenceGauge.UNIT_GRAY)),
        )
    }
}

@Composable
private fun HeartGlyph(broken: Boolean, color: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val heart = Path().apply {
            moveTo(w * 0.5f, h * 0.88f)
            cubicTo(w * 0.12f, h * 0.62f, 0f, h * 0.34f, w * 0.25f, h * 0.16f)
            cubicTo(w * 0.39f, h * 0.06f, w * 0.5f, h * 0.2f, w * 0.5f, h * 0.28f)
            cubicTo(w * 0.5f, h * 0.2f, w * 0.61f, h * 0.06f, w * 0.75f, h * 0.16f)
            cubicTo(w, h * 0.34f, w * 0.88f, h * 0.62f, w * 0.5f, h * 0.88f)
            close()
        }
        drawPath(heart, color)
        if (broken) {
            val crack = Path().apply {
                moveTo(w * 0.5f, h * 0.26f)
                lineTo(w * 0.42f, h * 0.45f)
                lineTo(w * 0.58f, h * 0.6f)
                lineTo(w * 0.5f, h * 0.9f)
            }
            drawPath(crack, Color.Black, style = Stroke(width = w * 0.12f))
        }
    }
}

@Composable
private fun ControlsOverlay(elapsedSec: Long, paused: Boolean, onPauseResume: () -> Unit, onEnd: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.85f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val m = elapsedSec.coerceAtLeast(0) / 60
            val s = elapsedSec.coerceAtLeast(0) % 60
            Text(String.format(Locale.US, "%02d:%02d", m, s), style = TNUM.copy(fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.White))
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier.clip(CircleShape).background(Color(0xFF1F2937)).clickable(onClick = onPauseResume)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) { Text(if (paused) "Resume" else "Pause", color = Color.White, fontSize = 13.sp) }
                Box(
                    modifier = Modifier.clip(CircleShape).background(Color(0xFF7F1D1D)).clickable(onClick = onEnd)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) { Text("End walk", color = Color.White, fontSize = 13.sp) }
            }
        }
    }
}
