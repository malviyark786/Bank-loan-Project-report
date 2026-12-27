package com.example.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.CmaRatioBenchmarks
import com.example.engine.FormatUtils
import com.example.engine.SensitivityAnalysisCalculator
import com.example.engine.SensitivityScenarioResult
import com.example.engine.TwoWaySensitivityMatrix
import com.example.ui.theme.AuditPassBg
import com.example.ui.theme.AuditPassFg
import com.example.ui.theme.AuditWarnBg
import com.example.ui.theme.AuditWarnFg
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

enum class SensitivityMetricMode(val label: String) {
    DSCR("DSCR (x)"),
    NET_PROFIT("Net Profit (₹)")
}

/**
 * Animated Base vs. Stressed bar comparison chart across all projection years,
 * toggling cleanly between Cash-Flow DSCR (with 1.25x & 1.50x banking threshold lines)
 * and Net Profit (PAT) with a ₹0 break-even baseline.
 */
@Composable
fun SensitivityComparisonBarChart(
    scenario: SensitivityScenarioResult,
    metricMode: SensitivityMetricMode,
    onChangeMetric: (SensitivityMetricMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val points = scenario.yearlyPoints
    if (points.isEmpty()) return

    val density = LocalDensity.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val errorColor = MaterialTheme.colorScheme.error
    val outlineColor = MaterialTheme.colorScheme.outlineVariant
    val mutedBarColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.42f)
    val labelTextArgb = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val valueTextArgb = MaterialTheme.colorScheme.onSurface.toArgb()
    val errorArgb = errorColor.toArgb()
    val secondaryArgb = secondaryColor.toArgb()

    val axisPaint = remember(density, labelTextArgb) {
        Paint().apply {
            isAntiAlias = true
            color = labelTextArgb
            textSize = with(density) { 10.dp.toPx() }
            textAlign = Paint.Align.RIGHT
        }
    }
    val xLabelPaint = remember(density, valueTextArgb) {
        Paint().apply {
            isAntiAlias = true
            color = valueTextArgb
            textSize = with(density) { 10.5.dp.toPx() }
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }
    val valueLabelPaint = remember(density, valueTextArgb) {
        Paint().apply {
            isAntiAlias = true
            color = valueTextArgb
            textSize = with(density) { 9.5.dp.toPx() }
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }
    val refTagPaint = remember(density) {
        Paint().apply {
            isAntiAlias = true
            textSize = with(density) { 9.dp.toPx() }
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }
    val dashedEffect = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f) }

    // Sanitize numeric values & compute dynamic Y-axis range
    val baseValues = remember(points, metricMode) {
        points.map { pt ->
            val raw = when (metricMode) {
                SensitivityMetricMode.DSCR -> pt.baseCashFlowDscr ?: 0.0
                SensitivityMetricMode.NET_PROFIT -> pt.basePat
            }
            if (raw.isFinite()) raw else 0.0
        }
    }
    val stressedValues = remember(points, metricMode) {
        points.map { pt ->
            val raw = when (metricMode) {
                SensitivityMetricMode.DSCR -> pt.cashFlowDscr ?: 0.0
                SensitivityMetricMode.NET_PROFIT -> pt.stressedPat
            }
            if (raw.isFinite()) raw else 0.0
        }
    }

    val yBounds = remember(baseValues, stressedValues, metricMode) {
        if (metricMode == SensitivityMetricMode.DSCR) {
            val maxVal = max(
                max(baseValues.maxOrNull() ?: 0.0, stressedValues.maxOrNull() ?: 0.0),
                CmaRatioBenchmarks.MIN_DSCR_IDEAL + 0.5
            )
            val top = (ceil((maxVal * 1.18) * 2.0) / 2.0).coerceIn(2.0, 25.0)
            0.0 to top
        } else {
            val all = baseValues + stressedValues
            val rawMax = max(all.maxOrNull() ?: 0.0, 10_000.0)
            val rawMin = min(all.minOrNull() ?: 0.0, 0.0)
            val top = rawMax * 1.18
            val bottom = if (rawMin < 0.0) rawMin * 1.2 else 0.0
            bottom to top
        }
    }
    val yMin = yBounds.first
    val yMax = yBounds.second
    val ySpan = (yMax - yMin).coerceAtLeast(1e-6)

    val animatedStressed = stressedValues.mapIndexed { idx, value ->
        val animated by animateFloatAsState(
            targetValue = value.toFloat(),
            animationSpec = spring(dampingRatio = 0.8f, stiffness = 360f),
            label = "sens_bar_$idx"
        )
        animated
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
        border = BorderStroke(1.dp, outlineColor),
        modifier = modifier
            .fillMaxWidth()
            .testTag("sensitivity_comparison_chart")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (metricMode == SensitivityMetricMode.DSCR) {
                            "Base vs. Stressed DSCR Trajectory"
                        } else {
                            "Base vs. Stressed Net Profit (PAT)"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (metricMode == SensitivityMetricMode.DSCR) {
                            "Bank floor 1.25x & target 1.50x dashed lines"
                        } else {
                            "Annual profit impact across all ${points.size} projection years"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SensitivityMetricMode.entries.forEach { mode ->
                    FilterChip(
                        selected = metricMode == mode,
                        onClick = { onChangeMetric(mode) },
                        label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = primaryColor,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.testTag("sensitivity_chart_mode_${mode.name.lowercase(Locale.US)}")
                    )
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
            ) {
                val leftPad = 46.dp.toPx()
                val rightPad = 10.dp.toPx()
                val topPad = 18.dp.toPx()
                val bottomPad = 26.dp.toPx()
                val chartW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

                fun yFor(v: Double): Float {
                    val norm = ((v - yMin) / ySpan).coerceIn(0.0, 1.0)
                    return topPad + chartH * (1f - norm.toFloat())
                }

                // Horizontal grid lines (4 ticks)
                val gridCount = 4
                for (i in 0..gridCount) {
                    val tickVal = yMin + (ySpan * i / gridCount)
                    val y = yFor(tickVal)
                    drawLine(
                        color = outlineColor.copy(alpha = 0.65f),
                        start = Offset(leftPad, y),
                        end = Offset(size.width - rightPad, y),
                        strokeWidth = 1.dp.toPx()
                    )
                    val tickLabel = if (metricMode == SensitivityMetricMode.DSCR) {
                        String.format(Locale.US, "%.1fx", tickVal)
                    } else {
                        compactAxisRupee(tickVal)
                    }
                    drawContext.canvas.nativeCanvas.drawText(
                        tickLabel,
                        leftPad - 6.dp.toPx(),
                        y + 3.5.dp.toPx(),
                        axisPaint
                    )
                }

                // Zero baseline
                val zeroY = yFor(0.0)
                drawLine(
                    color = outlineColor,
                    start = Offset(leftPad, zeroY),
                    end = Offset(size.width - rightPad, zeroY),
                    strokeWidth = 1.3.dp.toPx()
                )

                // DSCR Banking Eligibility Threshold lines (1.25x & 1.50x)
                if (metricMode == SensitivityMetricMode.DSCR) {
                    val floorY = yFor(CmaRatioBenchmarks.MIN_DSCR_FLOOR)
                    drawLine(
                        color = errorColor.copy(alpha = 0.78f),
                        start = Offset(leftPad, floorY),
                        end = Offset(size.width - rightPad, floorY),
                        strokeWidth = 1.4.dp.toPx(),
                        pathEffect = dashedEffect
                    )
                    refTagPaint.color = errorArgb
                    drawContext.canvas.nativeCanvas.drawText(
                        "1.25x Min",
                        size.width - rightPad - 2.dp.toPx(),
                        floorY - 3.dp.toPx(),
                        refTagPaint
                    )

                    val targetY = yFor(CmaRatioBenchmarks.MIN_DSCR_IDEAL)
                    drawLine(
                        color = secondaryColor.copy(alpha = 0.85f),
                        start = Offset(leftPad, targetY),
                        end = Offset(size.width - rightPad, targetY),
                        strokeWidth = 1.4.dp.toPx(),
                        pathEffect = dashedEffect
                    )
                    refTagPaint.color = secondaryArgb
                    drawContext.canvas.nativeCanvas.drawText(
                        "1.50x Target",
                        size.width - rightPad - 2.dp.toPx(),
                        targetY - 3.dp.toPx(),
                        refTagPaint
                    )
                }

                // Paired bars: Base (muted) vs Stressed (color-coded)
                val count = points.size
                val groupW = chartW / count.coerceAtLeast(1)
                val gapBetweenPairs = 3.dp.toPx()
                val barW = ((groupW * 0.64f) - gapBetweenPairs) / 2f
                val corner = CornerRadius(4.dp.toPx(), 4.dp.toPx())

                for (idx in 0 until count) {
                    val centerX = leftPad + groupW * (idx + 0.5f)
                    val baseX = centerX - gapBetweenPairs / 2f - barW
                    val stressX = centerX + gapBetweenPairs / 2f

                    // Base bar
                    val bVal = baseValues[idx]
                    val bY = yFor(bVal)
                    val bTop = min(bY, zeroY)
                    val bHeight = abs(zeroY - bY).coerceAtLeast(1.5.dp.toPx())
                    drawRoundRect(
                        color = mutedBarColor,
                        topLeft = Offset(baseX, bTop),
                        size = Size(barW, bHeight),
                        cornerRadius = corner
                    )

                    // Stressed bar
                    val sVal = animatedStressed[idx].toDouble()
                    val sY = yFor(sVal)
                    val sTop = min(sY, zeroY)
                    val sHeight = abs(zeroY - sY).coerceAtLeast(1.5.dp.toPx())
                    val barColor = when (metricMode) {
                        SensitivityMetricMode.DSCR -> when {
                            sVal >= CmaRatioBenchmarks.MIN_DSCR_IDEAL -> secondaryColor
                            sVal >= CmaRatioBenchmarks.MIN_DSCR_FLOOR -> tertiaryColor
                            else -> errorColor
                        }
                        SensitivityMetricMode.NET_PROFIT -> when {
                            sVal < 0.0 -> errorColor
                            sVal >= bVal * 0.98 -> secondaryColor
                            else -> primaryColor
                        }
                    }
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(stressX, sTop),
                        size = Size(barW, sHeight),
                        cornerRadius = corner
                    )

                    // Value label above stressed bar (when <= 7 years for clean spacing)
                    if (count <= 7) {
                        val valLabel = if (metricMode == SensitivityMetricMode.DSCR) {
                            String.format(Locale.US, "%.2fx", stressedValues[idx])
                        } else {
                            compactAxisRupee(stressedValues[idx])
                        }
                        val labelY = if (sVal >= 0.0) {
                            (sTop - 4.dp.toPx()).coerceAtLeast(10.dp.toPx())
                        } else {
                            (sTop + sHeight + 10.dp.toPx()).coerceAtMost(topPad + chartH + 8.dp.toPx())
                        }
                        drawContext.canvas.nativeCanvas.drawText(
                            valLabel,
                            stressX + barW / 2f,
                            labelY,
                            valueLabelPaint
                        )
                    }

                    // Year label
                    drawContext.canvas.nativeCanvas.drawText(
                        "Y${points[idx].year}",
                        centerX,
                        size.height - 6.dp.toPx(),
                        xLabelPaint
                    )
                }
            }

            HorizontalDivider(color = outlineColor.copy(alpha = 0.7f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ChartLegendItem(color = mutedBarColor, label = "Base Case")
                ChartLegendItem(color = secondaryColor, label = if (metricMode == SensitivityMetricMode.DSCR) "≥ 1.50x Target" else "Profitable")
                if (metricMode == SensitivityMetricMode.DSCR) {
                    ChartLegendItem(color = tertiaryColor, label = "1.25–1.49x")
                }
                ChartLegendItem(color = errorColor, label = if (metricMode == SensitivityMetricMode.DSCR) "< 1.25x Risk" else "Loss")
            }
        }
    }
}

/**
 * Interactive 5x5 Two-Way Sensitivity Heatmap Matrix (Sales Growth Delta x Interest Rate Delta).
 * Tapping any cell selects that exact combination and updates the sliders & charts immediately.
 */
@Composable
fun TwoWaySensitivityHeatmap(
    matrix: TwoWaySensitivityMatrix,
    metricMode: SensitivityMetricMode,
    activeGrowthDelta: Double,
    activeRateDelta: Double,
    onSelectCell: (growthDeltaPct: Double, rateDeltaPct: Double) -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val errorColor = MaterialTheme.colorScheme.error
    val errorBg = MaterialTheme.colorScheme.errorContainer

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("sensitivity_two_way_matrix")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (metricMode == SensitivityMetricMode.DSCR) {
                            "Two-Way Matrix: DSCR (Sales Growth × Interest Rate)"
                        } else {
                            "Two-Way Matrix: Total Net Profit (Sales Growth × Interest Rate)"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Tap any cell to test that exact Sales Growth & Interest Rate scenario",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Column Header Row (Interest Rate Deltas)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(74.dp)
                            .padding(vertical = 4.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = "Sales \\ Rate",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    matrix.rateDeltasPct.forEach { rDelta ->
                        val colLabel = formatSignedDeltaShort(rDelta, "Base")
                        val isBaseCol = abs(rDelta) < 0.001
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isBaseCol) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                            },
                            modifier = Modifier.width(66.dp)
                        ) {
                            Text(
                                text = colLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isBaseCol) primaryColor else MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp)
                            )
                        }
                    }
                }

                // Matrix Body Rows (Sales Growth Deltas)
                matrix.growthDeltasPct.forEachIndexed { rowIdx, gDelta ->
                    val isBaseRow = abs(gDelta) < 0.001
                    val rowLabel = formatSignedDeltaShort(gDelta, "Base")
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isBaseRow) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            },
                            modifier = Modifier
                                .width(74.dp)
                                .heightIn(min = 48.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier.padding(horizontal = 6.dp)
                            ) {
                                Text(
                                    text = if (isBaseRow) "Base (0%)" else "$rowLabel p.a.",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isBaseRow) primaryColor else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        matrix.cells[rowIdx].forEachIndexed { colIdx, cell ->
                            val rDelta = matrix.rateDeltasPct[colIdx]
                            val isSelected = abs(gDelta - activeGrowthDelta) < 0.25 && abs(rDelta - activeRateDelta) < 0.13
                            val dscr = cell.overallCashFlowDscr
                            val pat = cell.totalNetProfit

                            val (cellBg, cellFg) = if (metricMode == SensitivityMetricMode.DSCR) {
                                when {
                                    dscr == null -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurface
                                    dscr >= SensitivityAnalysisCalculator.BANKABLE_DSCR_TARGET -> AuditPassBg to AuditPassFg
                                    dscr >= SensitivityAnalysisCalculator.BANKABLE_DSCR_FLOOR -> AuditWarnBg to AuditWarnFg
                                    else -> errorBg to errorColor
                                }
                            } else {
                                when {
                                    pat <= 0.0 -> errorBg to errorColor
                                    pat >= cell.baseTotalNetProfit * 0.85 -> AuditPassBg to AuditPassFg
                                    else -> AuditWarnBg to AuditWarnFg
                                }
                            }

                            val displayText = if (metricMode == SensitivityMetricMode.DSCR) {
                                dscr?.let { String.format(Locale.US, "%.2fx", it) } ?: "N/A"
                            } else {
                                compactAxisRupee(pat)
                            }

                            val subText = if (metricMode == SensitivityMetricMode.DSCR) {
                                compactAxisRupee(pat)
                            } else {
                                dscr?.let { String.format(Locale.US, "%.2fx", it) } ?: "—"
                            }

                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = cellBg,
                                border = if (isSelected) {
                                    BorderStroke(2.dp, primaryColor)
                                } else if (cell.isBaseCase) {
                                    BorderStroke(1.2.dp, primaryColor.copy(alpha = 0.55f))
                                } else {
                                    BorderStroke(0.5.dp, cellFg.copy(alpha = 0.18f))
                                },
                                modifier = Modifier
                                    .width(66.dp)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onSelectCell(gDelta, rDelta) }
                                    .testTag("sensitivity_cell_${rowIdx}_${colIdx}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 5.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = displayText,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = cellFg,
                                        maxLines = 1,
                                        overflow = TextOverflow.Clip
                                    )
                                    Text(
                                        text = subText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cellFg.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Clip
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChartLegendItem(color: Color, label: String) {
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

private fun formatSignedDeltaShort(value: Double, zeroLabel: String): String {
    if (abs(value) < 0.001) return zeroLabel
    val sign = if (value > 0.0) "+" else ""
    val isWhole = abs(value - value.toInt()) < 0.01
    return if (isWhole) "$sign${value.toInt()}%" else String.format(Locale.US, "%s%.1f%%", sign, value)
}

private fun compactAxisRupee(amount: Double): String {
    if (!amount.isFinite()) return "₹0"
    val neg = amount < 0.0
    val absVal = abs(amount)
    val prefix = if (neg) "-₹" else "₹"
    return when {
        absVal >= 1_00_00_000.0 -> String.format(Locale.US, "%s%.1fCr", prefix, absVal / 1_00_00_000.0)
        absVal >= 1_00_000.0 -> String.format(Locale.US, "%s%.1fL", prefix, absVal / 1_00_000.0)
        absVal >= 1_000.0 -> String.format(Locale.US, "%s%.0fK", prefix, absVal / 1_000.0)
        else -> String.format(Locale.US, "%s%.0f", prefix, absVal)
    }
}
