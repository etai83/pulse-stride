package com.harpaz.pulsestride.tile

import android.content.Context
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.DimensionBuilders.degrees
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.DimensionBuilders.wrap
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.LayoutElementBuilders.Arc
import androidx.wear.protolayout.LayoutElementBuilders.ArcLine
import androidx.wear.protolayout.LayoutElementBuilders.ArcSpacer
import androidx.wear.protolayout.LayoutElementBuilders.ArcText
import androidx.wear.protolayout.LayoutElementBuilders.Box
import androidx.wear.protolayout.LayoutElementBuilders.Column
import androidx.wear.protolayout.LayoutElementBuilders.FontStyle
import androidx.wear.protolayout.LayoutElementBuilders.Image
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.LayoutElementBuilders.Row
import androidx.wear.protolayout.LayoutElementBuilders.Spacer
import androidx.wear.protolayout.LayoutElementBuilders.SpanText
import androidx.wear.protolayout.LayoutElementBuilders.Spannable
import androidx.wear.protolayout.LayoutElementBuilders.Text
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.TypeBuilders
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicFloat
import androidx.wear.protolayout.expression.PlatformHealthSources
import com.harpaz.pulsestride.cadence.CadenceGauge
import com.harpaz.pulsestride.cadence.CadenceZone

/** ProtoLayout rendering of the PRD workout screen for the tile. Display-only: no clickables or launch actions (Itai, 2026-12-10). */
object CadenceTileLayout {

    private const val GAP_DP = 3f
    private const val STROKE_DP = 8f

    fun build(context: Context, model: CadenceTileModel, deviceParams: DeviceParameters): LayoutElement {
        val widthDp = deviceParams.screenWidthDp.toFloat().takeIf { it > 0f } ?: 192f
        val large = widthDp >= 210f // 45mm (456px) vs 41mm (384px)
        val inset = if (large) 8f else 6f
        // Smaller than the PRD's 44/50sp: the number overlapped the two-line "Optimal Walking" label (Itai, 2026-12-09).
        val spmSp = if (large) 42f else 36f
        val bpmSp = if (large) 32f else 28f
        val footerBottom = if (large) 30f else 26f // PRD 12/16dp clips the footer on the round bezel
        val radius = widthDp / 2f - inset - STROKE_DP / 2f

        val root = Box.Builder()
            .setWidth(expand())
            .setHeight(expand())
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setBackground(ModifiersBuilders.Background.Builder().setColor(argb(CadenceGauge.BLACK)).build())
                    .build(),
            )
            .addContent(gaugeArc(model, inset, radius))
            .addContent(needle(model, inset, radius))
            .addContent(zoneLabels(model, inset + STROKE_DP + 2f))
            .addContent(centerColumn(model, spmSp, bpmSp, large))
            .addContent(footer(model, footerBottom))
        return root.build()
    }

    private fun padAll(dpValue: Float) = ModifiersBuilders.Modifiers.Builder()
        .setPadding(ModifiersBuilders.Padding.Builder().setAll(dp(dpValue)).build())
        .build()

    private fun gaugeArc(model: CadenceTileModel, inset: Float, radius: Float): LayoutElement {
        val gapDeg = CadenceGauge.dpToDegrees(GAP_DP, radius)
        // Round caps extend half the stroke beyond each line end; trim lengths so the visible
        // gaps stay 3dp and the whole gauge stays inside the 210 degree sweep.
        val capDeg = CadenceGauge.dpToDegrees(STROKE_DP / 2f, radius)
        val arc = Arc.Builder()
            .setAnchorAngle(degrees(CadenceGauge.START_DEG))
            .setAnchorType(LayoutElementBuilders.ARC_ANCHOR_START)
            .setModifiers(padAll(inset))
        val segments = CadenceGauge.segments(model.zones).filter { it.sweepDeg > 0.5f }
        segments.forEachIndexed { i, seg ->
            val lead = capDeg + if (i > 0) gapDeg / 2f else 0f
            val trail = capDeg + if (i < segments.lastIndex) gapDeg / 2f else 0f
            arc.addContent(spacer(lead))
            val dim = model.mode == CadenceTileModel.Mode.PAUSED
            val color = CadenceGauge.zoneColor(seg.zone).let { if (dim) withAlpha(it, 0x99) else it }
            arc.addContent(
                ArcLine.Builder()
                    .setLength(degrees((seg.sweepDeg - lead - trail).coerceAtLeast(0.5f)))
                    .setThickness(dp(STROKE_DP))
                    .setColor(argb(color))
                    .setStrokeCap(LayoutElementBuilders.STROKE_CAP_ROUND)
                    .build(),
            )
            arc.addContent(spacer(trail))
        }
        return arc.build()
    }

    private fun spacer(deg: Float) = ArcSpacer.Builder()
        .setLength(degrees(deg))
        .setThickness(dp(STROKE_DP))
        .build()

    /** White pill marker (4dp x 14dp) at the current SPM; far-left when no reading. */
    private fun needle(model: CadenceTileModel, inset: Float, radius: Float): LayoutElement {
        val angle = CadenceGauge.angleFor(model.needleSpm ?: CadenceGauge.MIN_SPM)
        val needleDeg = CadenceGauge.dpToDegrees(4f, radius)
        val shadowDeg = CadenceGauge.dpToDegrees(6f, radius)
        val shadow = Arc.Builder()
            .setAnchorAngle(degrees(angle))
            .setAnchorType(LayoutElementBuilders.ARC_ANCHOR_CENTER)
            .setModifiers(padAll((inset - 4f).coerceAtLeast(0f)))
            .addContent(
                ArcLine.Builder().setLength(degrees(shadowDeg)).setThickness(dp(16f))
                    .setColor(argb(0x66000000))
                    .setStrokeCap(LayoutElementBuilders.STROKE_CAP_BUTT)
                    .build(),
            )
            .build()
        val pill = Arc.Builder()
            .setAnchorAngle(degrees(angle))
            .setAnchorType(LayoutElementBuilders.ARC_ANCHOR_CENTER)
            .setModifiers(padAll((inset - 3f).coerceAtLeast(0f)))
            .addContent(
                ArcLine.Builder().setLength(degrees(needleDeg)).setThickness(dp(14f))
                    .setColor(argb(CadenceGauge.WHITE))
                    .setStrokeCap(LayoutElementBuilders.STROKE_CAP_BUTT)
                    .build(),
            )
            .build()
        return Box.Builder().setWidth(expand()).setHeight(expand())
            .addContent(shadow).addContent(pill).build()
    }

    /** Curved zone labels on an inner concentric path (ArcText). */
    private fun zoneLabels(model: CadenceTileModel, innerPad: Float): LayoutElement {
        val box = Box.Builder().setWidth(expand()).setHeight(expand())
        CadenceGauge.segments(model.zones).filter { it.sweepDeg > 12f }.forEach { seg ->
            val color = CadenceGauge.labelColor(seg.zone)
            if (seg.zone == CadenceZone.OPTIMAL) {
                // Two-line stacked under the top of the green arc.
                box.addContent(arcLabel("Optimal", seg.centerDeg, innerPad, color))
                box.addContent(arcLabel("Walking", seg.centerDeg, innerPad + 11f, color))
            } else {
                box.addContent(arcLabel(CadenceGauge.shortLabel(seg.zone), seg.centerDeg, innerPad, color))
            }
        }
        return box.build()
    }

    private fun arcLabel(text: String, angle: Float, pad: Float, color: Int): LayoutElement =
        Arc.Builder()
            .setAnchorAngle(degrees(angle))
            .setAnchorType(LayoutElementBuilders.ARC_ANCHOR_CENTER)
            .setModifiers(padAll(pad))
            .addContent(
                ArcText.Builder()
                    .setText(text)
                    .setFontStyle(font(9f, color, LayoutElementBuilders.FONT_WEIGHT_MEDIUM))
                    .build(),
            )
            .build()

    private fun centerColumn(model: CadenceTileModel, spmSp: Float, bpmSp: Float, large: Boolean): LayoutElement {
        val spmRow = Row.Builder()
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_BOTTOM)
            .addContent(text(model.spmText, font(spmSp, CadenceGauge.WHITE, LayoutElementBuilders.FONT_WEIGHT_BOLD)))
            .addContent(Spacer.Builder().setWidth(dp(4f)).build())
            .addContent(
                Box.Builder()
                    .setModifiers(
                        ModifiersBuilders.Modifiers.Builder()
                            .setPadding(ModifiersBuilders.Padding.Builder().setBottom(dp(if (large) 9f else 8f)).build())
                            .build(),
                    )
                    .addContent(text("SPM", font(13f, CadenceGauge.UNIT_GRAY, LayoutElementBuilders.FONT_WEIGHT_MEDIUM)))
                    .build(),
            )
            .build()

        val bpmRow = Row.Builder()
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .addContent(
                Image.Builder()
                    .setResourceId(if (model.heartBroken) CadenceTileService.ID_HEART_BROKEN else CadenceTileService.ID_HEART)
                    .setWidth(dp(14f)).setHeight(dp(14f))
                    .setColorFilter(
                        LayoutElementBuilders.ColorFilter.Builder().setTint(argb(CadenceGauge.RED)).build(),
                    )
                    .build(),
            )
            .addContent(Spacer.Builder().setWidth(dp(4f)).build())
            .addContent(
                bpmText(
                    model,
                    font(bpmSp, CadenceGauge.WHITE, LayoutElementBuilders.FONT_WEIGHT_BOLD),
                ),
            )
            .addContent(Spacer.Builder().setWidth(dp(3f)).build())
            .addContent(text("BPM", font(11f, CadenceGauge.UNIT_GRAY, LayoutElementBuilders.FONT_WEIGHT_MEDIUM)))
            .build()

        val column = Column.Builder()
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(spmRow)
            .addContent(pill(model))
            .addContent(Spacer.Builder().setHeight(dp(4f)).build())
            .addContent(bpmRow)
            .build()
        // Nudge the block slightly above center so the footer has room (PRD: SPM ~32%, BPM ~68%).
        return Box.Builder().setWidth(expand()).setHeight(expand())
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setPadding(ModifiersBuilders.Padding.Builder().setBottom(dp(26f)).setTop(dp(30f)).build())
                    .build(),
            )
            .addContent(column)
            .build()
    }

    private fun pill(model: CadenceTileModel): LayoutElement {
        val filled = model.zone != null
        val bg = when {
            filled -> CadenceGauge.zoneColor(model.zone!!)
            model.mode == CadenceTileModel.Mode.PAUSED -> null
            else -> CadenceGauge.SLATE
        }
        val textColor = if (filled) CadenceGauge.PILL_TEXT else CadenceGauge.WHITE
        val mods = ModifiersBuilders.Modifiers.Builder()
            .setPadding(
                ModifiersBuilders.Padding.Builder().setStart(dp(14f)).setEnd(dp(14f)).build(),
            )
        val bgBuilder = ModifiersBuilders.Background.Builder()
            .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(16f)).build())
        if (bg != null) bgBuilder.setColor(argb(bg))
        mods.setBackground(bgBuilder.build())
        if (bg == null) {
            mods.setBorder(
                ModifiersBuilders.Border.Builder().setWidth(dp(1f)).setColor(argb(CadenceGauge.PAUSED_GRAY)).build(),
            )
        }
        val content = Column.Builder()
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(text(model.pillTitle, font(10f, textColor, LayoutElementBuilders.FONT_WEIGHT_BOLD)))
        model.pillSubtitle?.let {
            content.addContent(text(it, font(9f, textColor, LayoutElementBuilders.FONT_WEIGHT_MEDIUM)))
        }
        return Box.Builder()
            .setHeight(dp(32f))
            .setWidth(wrap())
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(mods.build())
            .addContent(content.build())
            .build()
    }

    private fun footer(model: CadenceTileModel, bottomDp: Float): LayoutElement {
        val label = font(10f, CadenceGauge.FOOTER_GRAY, LayoutElementBuilders.FONT_WEIGHT_NORMAL)
        val value = font(10f, CadenceGauge.FOOTER_VALUE, LayoutElementBuilders.FONT_WEIGHT_BOLD)
        val spannable = Spannable.Builder()
            .addSpan(SpanText.Builder().setText("Avg SPM: ").setFontStyle(label).build())
            .addSpan(SpanText.Builder().setText(model.avgSpmText).setFontStyle(value).build())
            .addSpan(SpanText.Builder().setText("  \u2022  In Zone: ").setFontStyle(label).build())
            .addSpan(SpanText.Builder().setText(model.inZoneText).setFontStyle(value).build())
            .build()
        return Box.Builder().setWidth(expand()).setHeight(expand())
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_BOTTOM)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setPadding(ModifiersBuilders.Padding.Builder().setBottom(dp(bottomDp)).build())
                    .build(),
            )
            .addContent(spannable)
            .build()
    }

    /**
     * Only bind the platform heart-rate source while a walk is active. A binding makes the
     * system keep the HR sensor sampling whenever the tile is on screen (or adjacent in the
     * carousel); doing that while idle drained the battery (issue: battery drain after 309b709).
     * Idle shows the static text and no sensor session is requested.
     */
    private fun bpmText(model: CadenceTileModel, style: FontStyle): LayoutElement =
        if (model.mode == CadenceTileModel.Mode.IDLE) {
            text(model.bpmText, style)
        } else {
            liveBpmText(model.bpmText, style)
        }

    /**
     * Heart rate bound to the platform HR source, so the renderer updates it in real time
     * without a tile rebuild (tile updates are throttled by the system). Falls back to the
     * app's last value (or "--") when platform data is unavailable.
     */
    private fun liveBpmText(fallback: String, style: FontStyle): LayoutElement {
        val liveHr = PlatformHealthSources.heartRateBpm()
            .format(DynamicFloat.FloatFormatter.Builder().setMaxFractionDigits(0).setGroupingUsed(false).build())
        return Text.Builder()
            .setText(TypeBuilders.StringProp.Builder(fallback).setDynamicValue(liveHr).build())
            .setLayoutConstraintsForDynamicText(TypeBuilders.StringLayoutConstraint.Builder("000").build())
            .setFontStyle(style)
            .setMaxLines(1)
            .build()
    }

    private fun text(value: String, style: FontStyle) = Text.Builder()
        .setText(value)
        .setFontStyle(style)
        .setMaxLines(1)
        .build()

    private fun font(sizeSp: Float, color: Int, weight: Int) = FontStyle.Builder()
        .setSize(sp(sizeSp))
        .setColor(argb(color))
        .setWeight(weight)
        .build()

    private fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha shl 24)
}
