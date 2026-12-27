package com.example.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.FinancialRatioAnalysisReport
import com.example.engine.FormatUtils
import com.example.engine.RatioCategory
import com.example.engine.RatioMetricEvaluation
import com.example.engine.RatioStatus
import com.example.model.ProjectReportOutput
import com.example.ui.theme.AuditPassBg
import com.example.ui.theme.AuditPassFg
import com.example.ui.theme.AuditWarnBg
import com.example.ui.theme.AuditWarnFg
import java.util.Locale
import kotlin.math.max

@Immutable
internal data class RatioSummaryTableData(
    val headers: List<String>,
    val rows: List<List<String>>,
    val rightAlignCols: Set<Int>,
    val boldRows: Set<Int>,
    val sectionHeaderRows: Set<Int>
)

internal fun buildFinancialRatioSummaryTableData(
    report: ProjectReportOutput,
    analysis: FinancialRatioAnalysisReport
): RatioSummaryTableData {
    val yrs = report.ratiosYears
    val n = yrs.size
    val yrPrefix = if (n > 6) "Yr " else "Year "
    val headers = listOf("Bank Appraisal Ratio") + yrs.map { "$yrPrefix${it.year}" } + listOf("${n}Y Avg")
    val dataCols = n + 1

    fun sectionRow(title: String): List<String> = listOf(title) + List(dataCols) { "" }
    fun ratio(v: Double): String = FormatUtils.formatRatio(v)
    fun ratioNullable(v: Double?): String = v?.let { FormatUtils.formatRatio(it) } ?: "N/A"
    fun pct(v: Double): String = FormatUtils.formatPercent(v, 1)

    val rows = mutableListOf<List<String>>()
    val boldRows = mutableSetOf<Int>()
    val sectionHeaderRows = mutableSetOf<Int>()

    fun addSection(title: String) {
        sectionHeaderRows.add(rows.size)
        rows.add(sectionRow(title))
    }

    fun addRow(label: String, values: List<String>, bold: Boolean = false) {
        if (bold) boldRows.add(rows.size)
        rows.add(listOf(label) + values)
    }

    // A. LIQUIDITY RATIOS
    addSection("A. LIQUIDITY RATIOS (SHORT-TERM SOLVENCY)")
    addRow(
        "Current Ratio (Norm 1.33x – 3.00x)",
        yrs.map { ratio(it.currentRatio) } + analysis.currentRatio.formattedAverage,
        bold = true
    )
    addRow(
        "Quick / Acid-Test Ratio (Norm ≥ 1.00x)",
        analysis.yearlyQuickRatios.map { ratio(it) } + analysis.quickRatio.formattedAverage,
        bold = true
    )
    addRow(
        "Net Working Capital (₹)",
        yrs.map { FormatUtils.formatInrCompact(it.netWorkingCapital) } +
            FormatUtils.formatInrCompact(yrs.map { it.netWorkingCapital }.average())
    )

    // B. SOLVENCY & LEVERAGE RATIOS
    addSection("B. SOLVENCY & CAPITAL STRUCTURE RATIOS")
    addRow(
        "Debt-Equity Ratio (Norm ≤ 2.00x)",
        yrs.map { ratio(it.debtEquityRatio) } + analysis.debtEquityRatio.formattedAverage,
        bold = true
    )
    addRow(
        "TOL / TNW Ratio (Norm ≤ 3.00x)",
        yrs.map { ratio(it.tolToTnwRatio) } + FormatUtils.formatRatio(report.averageTolTnw)
    )
    val facrNonNull = analysis.yearlyFacr.filterNotNull()
    val avgFacr = if (facrNonNull.isNotEmpty()) facrNonNull.average() else null
    addRow(
        "Fixed Assets Coverage — FACR (x)",
        analysis.yearlyFacr.map { ratioNullable(it) } + ratioNullable(avgFacr)
    )

    // C. RETURN ON INVESTMENT (ROI) & PROFITABILITY
    addSection("C. RETURN ON INVESTMENT (ROI) & PROFITABILITY")
    addRow(
        "Return on Investment — ROI (% of Cost)",
        analysis.yearlyRoiPct.map { pct(it) } + FormatUtils.formatPercent(analysis.averageAnnualRoiPct, 1),
        bold = true
    )
    addRow(
        "Return on Capital Employed — ROCE (%)",
        analysis.yearlyRocePct.map { pct(it) } + FormatUtils.formatPercent(analysis.averageRocePct, 1)
    )
    addRow(
        "Return on Equity — ROE / RONW (%)",
        analysis.yearlyRoePct.map { pct(it) } + FormatUtils.formatPercent(analysis.averageRoePct, 1)
    )
    addRow(
        "Net Profit Margin — PAT (%)",
        yrs.map { pct(it.netProfitMarginPct) } + FormatUtils.formatPercent(yrs.map { it.netProfitMarginPct }.average(), 1)
    )
    addRow(
        "EBITDA Margin (%)",
        yrs.map { pct(it.ebitdaMarginPct) } + FormatUtils.formatPercent(yrs.map { it.ebitdaMarginPct }.average(), 1)
    )

    // D. DEBT COVERAGE & MARGIN OF SAFETY
    addSection("D. DEBT COVERAGE & SAFETY")
    addRow(
        "Debt-Service Coverage — DSCR (≥ 1.50x)",
        yrs.map { ratioNullable(it.dscr) } + ratioNullable(report.averageDscr),
        bold = true
    )
    val icrNonNull = yrs.mapNotNull { it.interestCoverageRatio }
    val avgIcr = if (icrNonNull.isNotEmpty()) icrNonNull.average() else null
    addRow(
        "Interest Coverage — ICR (≥ 2.50x)",
        yrs.map { ratioNullable(it.interestCoverageRatio) } + ratioNullable(avgIcr)
    )
    addRow(
        "Break-Even Point — BEP (% of Sales)",
        yrs.map { pct(it.breakEvenPct) } + FormatUtils.formatPercent(yrs.map { it.breakEvenPct }.average(), 1)
    )

    return RatioSummaryTableData(
        headers = headers,
        rows = rows,
        rightAlignCols = (1..dataCols).toSet(),
        boldRows = boldRows,
        sectionHeaderRows = sectionHeaderRows
    )
}

/**
 * Comprehensive Financial Ratio Analysis Module for Bank Appraisal.
 *
 * Highlights Current Ratio, Quick Ratio, Debt-Equity Ratio, and Return on Investment (ROI)
 * summaries alongside interactive category filters, spark-bar benchmark visualizations,
 * expandable banker credit appraisal notes, and a full year-by-year ratio matrix.
 */
@Composable
fun FinancialRatioAnalysisCard(
    report: ProjectReportOutput,
    analysis: FinancialRatioAnalysisReport,
    modifier: Modifier = Modifier
) {
    var selectedCategory by remember { mutableStateOf<RatioCategory?>(null) }
    var expandedRatioId by remember { mutableStateOf<String?>(null) }

    val health = analysis.healthSummary
    val filteredMetrics = remember(health.evaluations, selectedCategory) {
        if (selectedCategory == null) {
            health.evaluations
        } else {
            health.evaluations.filter { it.category == selectedCategory }
        }
    }

    val tableData = remember(report, analysis) {
        buildFinancialRatioSummaryTableData(report, analysis)
    }
    val dataCols = (tableData.headers.size - 1).coerceAtLeast(1)
    val colWidths = remember(dataCols) { listOf(215.dp) + List(dataCols) { 96.dp } }

    val healthBg = if (health.allAcceptable) AuditPassBg else AuditWarnBg
    val healthFg = if (health.allAcceptable) AuditPassFg else AuditWarnFg

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("cma_financial_ratio_analysis_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header Row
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
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "RATIOS",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = "Bank Appraisal Ratio Analysis",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = healthBg
                ) {
                    Text(
                        text = "${health.acceptableCount}/${health.totalApplicableCount} PASS (${health.healthScorePct}%)",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = healthFg,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = "Comprehensive credit appraisal summary covering Current Ratio, Quick Ratio, Debt-Equity Ratio, Return on Investment (ROI), ROCE, ROE, and debt service benchmarks.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // 2x2 Headline Bank Appraisal Ratio Cards (Current, Quick, Debt-Equity, ROI)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CoreRatioSummaryTile(
                    metric = analysis.currentRatio,
                    subtitle = "Range: ${analysis.currentRatio.formattedRange}",
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ratio_tile_current_ratio")
                )
                CoreRatioSummaryTile(
                    metric = analysis.quickRatio,
                    subtitle = "Range: ${analysis.quickRatio.formattedRange}",
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ratio_tile_quick_ratio")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CoreRatioSummaryTile(
                    metric = analysis.debtEquityRatio,
                    subtitle = "Range: ${analysis.debtEquityRatio.formattedRange}",
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ratio_tile_debt_equity")
                )
                CoreRatioSummaryTile(
                    metric = analysis.roiMetric,
                    subtitle = "${report.projectionYears}Y Cumul: ${FormatUtils.formatPercent(analysis.cumulativeRoiPct, 0)}",
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ratio_tile_roi")
                )
            }

            // Return on Investment (ROI) & Capital Efficiency Strip
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ratio_roi_summary_strip")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AccountBalance,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Return on Investment (ROI) & Payback Summary",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RoiMiniStat(
                            label = "Project Outlay",
                            value = FormatUtils.formatInrCompact(analysis.totalProjectInvestment),
                            modifier = Modifier.weight(1f)
                        )
                        RoiMiniStat(
                            label = "${report.projectionYears}Y Total PAT",
                            value = FormatUtils.formatInrCompact(analysis.cumulativeNetProfit),
                            modifier = Modifier.weight(1f)
                        )
                        RoiMiniStat(
                            label = "Cash Payback",
                            value = analysis.paybackPeriodYears?.let { "${FormatUtils.formatDecimal(it)} Yrs" } ?: "N/A",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RoiMiniStat(
                            label = "Avg Annual ROI",
                            value = FormatUtils.formatPercent(analysis.averageAnnualRoiPct, 1),
                            modifier = Modifier.weight(1f)
                        )
                        RoiMiniStat(
                            label = "Avg ROCE",
                            value = FormatUtils.formatPercent(analysis.averageRocePct, 1),
                            modifier = Modifier.weight(1f)
                        )
                        RoiMiniStat(
                            label = "Avg ROE (RONW)",
                            value = FormatUtils.formatPercent(analysis.averageRoePct, 1),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Category Filter Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null },
                    label = { Text("All (${health.evaluations.size})", style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.testTag("ratio_filter_all")
                )
                RatioCategory.entries.forEach { cat ->
                    val count = health.evaluations.count { it.category == cat }
                    if (count > 0) {
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text("${cat.label} ($count)", style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.testTag("ratio_filter_${cat.name.lowercase(Locale.US)}")
                        )
                    }
                }
            }

            // Interactive Benchmark Ratio Cards with Yearly Spark-Bars & Expandable Appraisal Notes
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                filteredMetrics.forEach { metric ->
                    val isExpanded = expandedRatioId == metric.id
                    RatioBenchmarkDetailRow(
                        metric = metric,
                        expanded = isExpanded,
                        onToggle = {
                            expandedRatioId = if (isExpanded) null else metric.id
                        }
                    )
                }
            }

            // Comprehensive Year-by-Year Bank Appraisal Ratio Ledger Table
            Box(modifier = Modifier.testTag("ratio_yearly_summary_table")) {
                BankingLedgerTable(
                    headers = tableData.headers,
                    rows = tableData.rows,
                    colWidths = colWidths,
                    rightAlignCols = tableData.rightAlignCols,
                    boldRows = tableData.boldRows,
                    sectionHeaderRows = tableData.sectionHeaderRows
                )
            }

            // Bank Appraisal Verdict Callout
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = healthBg.copy(alpha = 0.6f),
                border = BorderStroke(1.dp, healthFg.copy(alpha = 0.3f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ratio_appraisal_verdict_callout")
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = if (health.allAcceptable) Icons.Default.CheckCircle else Icons.Default.Warning,
                        contentDescription = null,
                        tint = healthFg,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = analysis.appraisalHeadline,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = healthFg
                        )
                        Text(
                            text = analysis.appraisalSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CoreRatioSummaryTile(
    metric: RatioMetricEvaluation,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    val isPass = metric.status == RatioStatus.ACCEPTABLE
    val pillBg = if (isPass) AuditPassBg else AuditWarnBg
    val pillFg = if (isPass) AuditPassFg else AuditWarnFg

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
        border = BorderStroke(1.dp, if (isPass) pillFg.copy(alpha = 0.22f) else MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = metric.shortLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = pillBg
                ) {
                    Text(
                        text = if (isPass) "OK" else "CHECK",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = pillFg,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
            Text(
                text = metric.formattedAverage,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Norm: ${metric.benchmarkLabel}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RoiMiniStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RatioBenchmarkDetailRow(
    metric: RatioMetricEvaluation,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val isPass = metric.status == RatioStatus.ACCEPTABLE
    val badgeBg = if (isPass) AuditPassBg else AuditWarnBg
    val badgeFg = if (isPass) AuditPassFg else AuditWarnFg

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onToggle)
            .testTag("ratio_detail_row_${metric.id}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = metric.name,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Benchmark: ${metric.benchmarkLabel}  •  Range: ${metric.formattedRange}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = metric.formattedAverage,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = badgeBg
                        ) {
                            Text(
                                text = if (isPass) "ACCEPTABLE" else "REVIEW",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = badgeFg,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Collapse ratio explanation" else "Expand ratio explanation",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Inline Yearly Spark-Bars comparing each projection year against the banking benchmark
            RatioYearlySparkBarStrip(metric = metric)

            Text(
                text = metric.statusNote,
                style = MaterialTheme.typography.labelSmall,
                color = badgeFg
            )

            AnimatedVisibility(visible = expanded) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (metric.formula.isNotBlank()) {
                            Text(
                                text = "Formula: ${metric.formula}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (metric.meaning.isNotBlank()) {
                            Text(
                                text = metric.meaning,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (metric.whyItMatters.isNotBlank()) {
                            Text(
                                text = "Bank Appraisal View: ${metric.whyItMatters}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RatioYearlySparkBarStrip(metric: RatioMetricEvaluation) {
    val values = remember(metric.yearlyValues) {
        metric.yearlyValues.map { raw ->
            val v = raw ?: 0.0
            if (v.isFinite()) v else 0.0
        }
    }
    if (values.isEmpty()) return

    val density = LocalDensity.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val errorColor = MaterialTheme.colorScheme.error
    val outlineColor = MaterialTheme.colorScheme.outlineVariant
    val labelArgb = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val valArgb = MaterialTheme.colorScheme.onSurface.toArgb()

    val xPaint = remember(density, labelArgb) {
        Paint().apply {
            isAntiAlias = true
            color = labelArgb
            textSize = with(density) { 9.5.dp.toPx() }
            textAlign = Paint.Align.CENTER
        }
    }
    val valPaint = remember(density, valArgb) {
        Paint().apply {
            isAntiAlias = true
            color = valArgb
            textSize = with(density) { 9.dp.toPx() }
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }
    val dashedEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) }

    val maxScale = remember(values, metric.targetThreshold) {
        val peak = max(values.maxOrNull() ?: 0.0, metric.targetThreshold)
        (peak * 1.25).coerceAtLeast(1.0)
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(68.dp)
    ) {
        val topPad = 14.dp.toPx()
        val bottomPad = 16.dp.toPx()
        val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)
        val count = values.size
        val slotW = size.width / count.coerceAtLeast(1)
        val barW = (slotW * 0.46f).coerceIn(10.dp.toPx(), 34.dp.toPx())
        val corner = CornerRadius(3.dp.toPx(), 3.dp.toPx())

        // Baseline
        val baseY = topPad + chartH
        drawLine(
            color = outlineColor,
            start = Offset(0f, baseY),
            end = Offset(size.width, baseY),
            strokeWidth = 1.dp.toPx()
        )

        // Benchmark dashed line
        val targetNorm = (metric.targetThreshold / maxScale).coerceIn(0.0, 1.0).toFloat()
        val targetY = baseY - (chartH * targetNorm)
        drawLine(
            color = tertiaryColor.copy(alpha = 0.78f),
            start = Offset(0f, targetY),
            end = Offset(size.width, targetY),
            strokeWidth = 1.2.dp.toPx(),
            pathEffect = dashedEffect
        )

        for (i in 0 until count) {
            val v = values[i].coerceAtLeast(0.0)
            val norm = (v / maxScale).coerceIn(0.0, 1.0).toFloat()
            val barH = (chartH * norm).coerceAtLeast(2.dp.toPx())
            val cx = slotW * (i + 0.5f)
            val barTop = baseY - barH

            val barOk = if (metric.isHigherBetter) {
                v >= metric.targetThreshold
            } else {
                v <= metric.targetThreshold
            }
            val barColor = when {
                barOk -> secondaryColor
                metric.status == RatioStatus.ACCEPTABLE -> primaryColor
                else -> errorColor.copy(alpha = 0.85f)
            }

            drawRoundRect(
                color = barColor,
                topLeft = Offset(cx - barW / 2f, barTop),
                size = Size(barW, barH),
                cornerRadius = corner
            )

            if (count <= 7) {
                val lbl = if (metric.isRatioMultiplier) {
                    String.format(Locale.US, "%.2fx", values[i])
                } else {
                    String.format(Locale.US, "%.0f%%", values[i])
                }
                drawContext.canvas.nativeCanvas.drawText(
                    lbl,
                    cx,
                    (barTop - 3.dp.toPx()).coerceAtLeast(9.dp.toPx()),
                    valPaint
                )
            }
            drawContext.canvas.nativeCanvas.drawText(
                "Y${i + 1}",
                cx,
                size.height - 3.dp.toPx(),
                xPaint
            )
        }
    }
}
