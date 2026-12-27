package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.engine.CmaRatioBenchmarks
import com.example.engine.DscrCashFlowCalculator
import com.example.engine.FormatUtils
import com.example.model.ProjectReportOutput
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max

@Immutable
data class DscrYearBarPoint(
    val year: Int,
    val dscr: Double,
    val cashAvailable: Double,
    val debtService: Double,
    val isCashFlowFallback: Boolean
) {
    val tier: DscrEligibilityTier
        get() = when {
            dscr >= CmaRatioBenchmarks.MIN_DSCR_IDEAL -> DscrEligibilityTier.BANKABLE
            dscr >= CmaRatioBenchmarks.MIN_DSCR_FLOOR -> DscrEligibilityTier.BORDERLINE
            else -> DscrEligibilityTier.BELOW_NORM
        }
}

enum class DscrEligibilityTier(
    val shortLabel: String,
    val tooltipVerdict: String,
    val primaryColor: Color,
    val lightGradientColor: Color,
    val badgeBg: Color,
    val badgeText: Color
) {
    BANKABLE(
        shortLabel = "Bankable",
        tooltipVerdict = "Meets Bank Target (≥ 1.50x)",
        primaryColor = Color(0xFF059669),
        lightGradientColor = Color(0xFF34D399),
        badgeBg = Color(0xFFDCFCE7),
        badgeText = Color(0xFF166534)
    ),
    BORDERLINE(
        shortLabel = "Min Eligible",
        tooltipVerdict = "Above 1.25x Floor • Below 1.50x Target",
        primaryColor = Color(0xFFD97706),
        lightGradientColor = Color(0xFFFBBF24),
        badgeBg = Color(0xFFFEF3C7),
        badgeText = Color(0xFF92400E)
    ),
    BELOW_NORM(
        shortLabel = "Below Norm",
        tooltipVerdict = "Below 1.25x Minimum Bank Floor",
        primaryColor = Color(0xFFDC2626),
        lightGradientColor = Color(0xFFF87171),
        badgeBg = Color(0xFFFEE2E2),
        badgeText = Color(0xFF991B1B)
    )
}

/**
 * Interactive 5-Year DSCR Bar Graph for the Premium Report.
 *
 * Highlights Indian MSME bank eligibility thresholds (1.25x Minimum Floor & 1.50x Bank Target)
 * with dashed reference lines, threshold-colored animated bars, direct tap selection on bars
 * or year buttons, and an interactive tooltip displaying cash-flow coverage details.
 */
@Composable
fun DscrEligibilityBarChartCard(
    report: ProjectReportOutput,
    modifier: Modifier = Modifier
) {
    val points = remember(report) { buildFiveYearDscrPoints(report) }
    if (points.isEmpty()) return

    var selectedIdx by remember(points) { mutableIntStateOf(0) }
    val safeIndex = selectedIdx.coerceIn(0, points.lastIndex)
    val activePoint = points[safeIndex]

    val avgDscr = remember(points) { points.map { it.dscr }.average() }
    val minDscr = remember(points) { points.minOf { it.dscr } }
    val eligibleYears = remember(points) { points.count { it.dscr >= CmaRatioBenchmarks.MIN_DSCR_FLOOR } }
    val isCfFallback = points.first().isCashFlowFallback

    val overallTier = when {
        avgDscr >= CmaRatioBenchmarks.MIN_DSCR_IDEAL && minDscr >= CmaRatioBenchmarks.MIN_DSCR_FLOOR -> DscrEligibilityTier.BANKABLE
        avgDscr >= CmaRatioBenchmarks.MIN_DSCR_FLOOR -> DscrEligibilityTier.BORDERLINE
        else -> DscrEligibilityTier.BELOW_NORM
    }

    val yAxisMax = remember(points) {
        val rawMax = max(points.maxOf { it.dscr }, CmaRatioBenchmarks.MIN_DSCR_IDEAL + 0.5)
        (ceil((rawMax * 1.18) * 2.0) / 2.0).coerceAtLeast(2.0)
    }

    val animatedFractions = points.mapIndexed { idx, pt ->
        val target = (pt.dscr / yAxisMax).toFloat().coerceIn(0.02f, 1f)
        val animated by animateFloatAsState(
            targetValue = target,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 360f),
            label = "dscr_bar_height_$idx"
        )
        animated
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("premium_dscr_interactive_chart")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header + Overall Eligibility Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.BarChart,
                                contentDescription = "5-Year DSCR Eligibility Graph",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isCfFallback) "5-Year Cash-Flow DSCR Graph" else "5-Year DSCR Eligibility Graph",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Tap any bar to inspect yearly repayment cushion",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = overallTier.badgeBg
                ) {
                    Text(
                        text = "${overallTier.shortLabel.uppercase()} • ${FormatUtils.formatRatio(avgDscr)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = overallTier.badgeText,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Interactive Bar Graph Canvas with Dual Bank Eligibility Threshold Lines
            val gridLineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
            val axisTextColor = remember { android.graphics.Color.parseColor("#64748B") }
            val selectedTextColor = remember { android.graphics.Color.parseColor("#0F172A") }
            val targetLabelColor = remember { android.graphics.Color.parseColor("#047857") }
            val floorLabelColor = remember { android.graphics.Color.parseColor("#B45309") }
            val selectedStrokeColor = MaterialTheme.colorScheme.primary
            val density = LocalDensity.current

            val yLabelPaint = remember(density, axisTextColor) {
                android.graphics.Paint().apply {
                    isAntiAlias = true
                    color = axisTextColor
                    textSize = with(density) { 10.dp.toPx() }
                    textAlign = android.graphics.Paint.Align.RIGHT
                }
            }
            val xLabelPaint = remember(density) {
                android.graphics.Paint().apply {
                    isAntiAlias = true
                    textSize = with(density) { 10.5.dp.toPx() }
                    textAlign = android.graphics.Paint.Align.CENTER
                }
            }
            val valueLabelPaint = remember(density) {
                android.graphics.Paint().apply {
                    isAntiAlias = true
                    textSize = with(density) { 10.5.dp.toPx() }
                    textAlign = android.graphics.Paint.Align.CENTER
                    isFakeBoldText = true
                }
            }
            val refLabelPaint = remember(density) {
                android.graphics.Paint().apply {
                    isAntiAlias = true
                    textSize = with(density) { 9.2.dp.toPx() }
                    textAlign = android.graphics.Paint.Align.RIGHT
                    isFakeBoldText = true
                }
            }
            val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 7f), 0f) }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(196.dp)
                    .pointerInput(points) {
                        detectTapGestures { offset ->
                            val leftPadPx = 38.dp.toPx()
                            val rightPadPx = 10.dp.toPx()
                            val plotW = (size.width - leftPadPx - rightPadPx).coerceAtLeast(1f)
                            val relX = (offset.x - leftPadPx).coerceIn(0f, plotW - 0.1f)
                            val idx = ((relX / plotW) * points.size).toInt().coerceIn(0, points.lastIndex)
                            selectedIdx = idx
                        }
                    }
                    .testTag("dscr_bar_graph_canvas")
            ) {
                val leftPad = 38.dp.toPx()
                val rightPad = 10.dp.toPx()
                val topPad = 22.dp.toPx()
                val bottomPad = 24.dp.toPx()
                val plotW = (size.width - leftPad - rightPad).coerceAtLeast(40f)
                val plotH = (size.height - topPad - bottomPad).coerceAtLeast(40f)
                val plotBottom = topPad + plotH
                val plotRight = leftPad + plotW

                fun yFor(value: Double): Float {
                    val frac = (value / yAxisMax).toFloat().coerceIn(0f, 1f)
                    return plotBottom - (frac * plotH)
                }

                // Subtle Bank Eligibility Zone Shading
                val idealY = yFor(CmaRatioBenchmarks.MIN_DSCR_IDEAL)
                val floorY = yFor(CmaRatioBenchmarks.MIN_DSCR_FLOOR)

                drawRect(
                    color = Color(0xFF059669).copy(alpha = 0.055f),
                    topLeft = Offset(leftPad, topPad),
                    size = Size(plotW, (idealY - topPad).coerceAtLeast(0f))
                )
                drawRect(
                    color = Color(0xFFD97706).copy(alpha = 0.06f),
                    topLeft = Offset(leftPad, idealY),
                    size = Size(plotW, (floorY - idealY).coerceAtLeast(0f))
                )

                // Horizontal Gridlines & Y-Axis Labels
                val steps = 4
                for (i in 0..steps) {
                    val v = (yAxisMax / steps) * i
                    val y = yFor(v)
                    drawLine(
                        color = gridLineColor,
                        start = Offset(leftPad, y),
                        end = Offset(plotRight, y),
                        strokeWidth = if (i == 0) 1.2.dp.toPx() else 0.7.dp.toPx()
                    )
                    drawContext.canvas.nativeCanvas.drawText(
                        String.format(Locale.US, "%.1fx", v),
                        leftPad - 6.dp.toPx(),
                        y + 3.5.dp.toPx(),
                        yLabelPaint
                    )
                }

                // Bars + X-Axis Labels + Bar Value Labels
                val slotW = plotW / points.size.toFloat()
                val barW = (slotW * 0.54f).coerceIn(20.dp.toPx(), 42.dp.toPx())
                val cornerR = CornerRadius(6.dp.toPx(), 6.dp.toPx())

                points.forEachIndexed { idx, pt ->
                    val cx = leftPad + slotW * (idx + 0.5f)
                    val barH = (animatedFractions[idx] * plotH).coerceAtLeast(3.dp.toPx())
                    val barTop = plotBottom - barH
                    val barLeft = cx - barW / 2f
                    val isSelected = idx == safeIndex
                    val tier = pt.tier

                    // Soft column highlight behind selected bar (Recharts cursor bar effect)
                    if (isSelected) {
                        drawRoundRect(
                            color = selectedStrokeColor.copy(alpha = 0.08f),
                            topLeft = Offset(cx - slotW * 0.42f, topPad),
                            size = Size(slotW * 0.84f, plotH),
                            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                        )
                    }

                    // Bar fill with vertical gradient
                    val alpha = if (isSelected) 1f else 0.78f
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                tier.lightGradientColor.copy(alpha = alpha),
                                tier.primaryColor.copy(alpha = alpha)
                            ),
                            startY = barTop,
                            endY = plotBottom
                        ),
                        topLeft = Offset(barLeft, barTop),
                        size = Size(barW, barH),
                        cornerRadius = cornerR
                    )

                    // Crisp outline on selected bar
                    if (isSelected) {
                        drawRoundRect(
                            color = tier.primaryColor,
                            topLeft = Offset(barLeft, barTop),
                            size = Size(barW, barH),
                            cornerRadius = cornerR,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }

                    // Value label above bar
                    valueLabelPaint.color = if (isSelected) selectedTextColor else axisTextColor
                    drawContext.canvas.nativeCanvas.drawText(
                        String.format(Locale.US, "%.2fx", pt.dscr),
                        cx,
                        (barTop - 5.dp.toPx()).coerceAtLeast(11.dp.toPx()),
                        valueLabelPaint
                    )

                    // X-axis year label
                    xLabelPaint.color = if (isSelected) selectedTextColor else axisTextColor
                    xLabelPaint.isFakeBoldText = isSelected
                    drawContext.canvas.nativeCanvas.drawText(
                        "Yr ${pt.year}",
                        cx,
                        plotBottom + 16.dp.toPx(),
                        xLabelPaint
                    )
                }

                // Dashed Reference Line 1: 1.50x Bank Comfort Target
                drawLine(
                    color = Color(0xFF059669),
                    start = Offset(leftPad, idealY),
                    end = Offset(plotRight, idealY),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = dashEffect
                )

                // Dashed Reference Line 2: 1.25x Minimum Bankable Floor
                drawLine(
                    color = Color(0xFFD97706),
                    start = Offset(leftPad, floorY),
                    end = Offset(plotRight, floorY),
                    strokeWidth = 1.4.dp.toPx(),
                    pathEffect = dashEffect
                )

                // Threshold inline labels on right side
                refLabelPaint.color = targetLabelColor
                drawContext.canvas.nativeCanvas.drawText(
                    "Target 1.50x",
                    plotRight - 2.dp.toPx(),
                    (idealY - 3.dp.toPx()).coerceAtLeast(topPad + 9.dp.toPx()),
                    refLabelPaint
                )
                refLabelPaint.color = floorLabelColor
                drawContext.canvas.nativeCanvas.drawText(
                    "Min 1.25x",
                    plotRight - 2.dp.toPx(),
                    (floorY + 11.dp.toPx()).coerceAtMost(plotBottom - 3.dp.toPx()),
                    refLabelPaint
                )
            }

            // Accessible Year Selector Chips (48.dp minimum touch target)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                points.forEachIndexed { idx, pt ->
                    val selected = idx == safeIndex
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) pt.tier.badgeBg else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(
                            width = if (selected) 1.4.dp else 1.dp,
                            color = if (selected) pt.tier.primaryColor else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clickable { selectedIdx = idx }
                            .testTag("dscr_bar_year_${pt.year}")
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Yr ${pt.year}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) pt.tier.badgeText else MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = String.format(Locale.US, "%.2fx", pt.dscr),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) pt.tier.primaryColor else MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            // Interactive Tooltip Card for the Selected Year
            val deltaFromTarget = activePoint.dscr - CmaRatioBenchmarks.MIN_DSCR_IDEAL
            val deltaLabel = if (deltaFromTarget >= 0.0) {
                "+${String.format(Locale.US, "%.2fx", deltaFromTarget)} vs 1.50x target"
            } else {
                "${String.format(Locale.US, "%.2fx", deltaFromTarget)} vs 1.50x target"
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = activePoint.tier.badgeBg.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, activePoint.tier.primaryColor.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dscr_chart_tooltip")
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Year ${activePoint.year} DSCR: ${FormatUtils.formatRatio(activePoint.dscr)}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = activePoint.tier.badgeText
                        )
                        Text(
                            text = deltaLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = activePoint.tier.badgeText
                        )
                    }
                    Text(
                        text = activePoint.tier.tooltipVerdict,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        DscrTooltipMetric(
                            label = "Cash Available",
                            value = FormatUtils.formatInrCompact(activePoint.cashAvailable)
                        )
                        DscrTooltipMetric(
                            label = "Debt Service",
                            value = FormatUtils.formatInrCompact(activePoint.debtService)
                        )
                        DscrTooltipMetric(
                            label = "Eligible Yrs",
                            value = "$eligibleYears/${points.size} (≥1.25x)"
                        )
                    }
                }
            }

            // Compact Threshold Legend
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DscrLegendItem(color = DscrEligibilityTier.BANKABLE.primaryColor, label = "≥ 1.50x Target")
                DscrLegendItem(color = DscrEligibilityTier.BORDERLINE.primaryColor, label = "1.25–1.50x Floor")
                DscrLegendItem(color = DscrEligibilityTier.BELOW_NORM.primaryColor, label = "< 1.25x Risk")
            }
        }
    }
}

@Composable
private fun DscrTooltipMetric(
    label: String,
    value: String
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun DscrLegendItem(
    color: Color,
    label: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(color, CircleShape)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

internal fun buildFiveYearDscrPoints(report: ProjectReportOutput): List<DscrYearBarPoint> {
    val firstFiveRatios = report.ratiosYears.take(5)
    val hasAccrualDscr = firstFiveRatios.any { it.dscr != null }
    val cfDscrReport = if (!hasAccrualDscr) DscrCashFlowCalculator.calculate(report) else null

    return firstFiveRatios.mapIndexedNotNull { idx, ratio ->
        val pnl = report.pnlYears.getOrNull(idx)
        val loan = report.annualLoanSchedule.getOrNull(idx)
        if (hasAccrualDscr) {
            val rawDscr = ratio.dscr ?: return@mapIndexedNotNull null
            val safeDscr = rawDscr.takeIf { it.isFinite() }?.coerceIn(0.0, 25.0) ?: 0.0
            val cashAvail = (pnl?.profitAfterTax ?: 0.0) + (pnl?.depreciation ?: 0.0) + (loan?.totalTermLoanInterest ?: 0.0)
            val debtSvc = (loan?.totalTermLoanPrincipal ?: 0.0) + (loan?.totalTermLoanInterest ?: 0.0)
            DscrYearBarPoint(
                year = ratio.year,
                dscr = safeDscr,
                cashAvailable = cashAvail.takeIf { it.isFinite() } ?: 0.0,
                debtService = debtSvc.takeIf { it.isFinite() } ?: 0.0,
                isCashFlowFallback = false
            )
        } else {
            val cfRow = cfDscrReport?.yearlyBreakdown?.getOrNull(idx) ?: return@mapIndexedNotNull null
            val rawDscr = cfRow.cashFlowDscr ?: return@mapIndexedNotNull null
            val safeDscr = rawDscr.takeIf { it.isFinite() }?.coerceIn(0.0, 25.0) ?: 0.0
            DscrYearBarPoint(
                year = cfRow.year,
                dscr = safeDscr,
                cashAvailable = cfRow.cashFlowAvailableForDebtService.takeIf { it.isFinite() } ?: 0.0,
                debtService = cfRow.totalDebtService.takeIf { it.isFinite() } ?: 0.0,
                isCashFlowFallback = true
            )
        }
    }
}
