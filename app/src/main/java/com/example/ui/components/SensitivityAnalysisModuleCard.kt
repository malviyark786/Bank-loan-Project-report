package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.engine.FormatUtils
import com.example.engine.SensitivityAnalysisCalculator
import com.example.engine.SensitivityAnalysisReport
import com.example.engine.SensitivityScenarioResult
import com.example.engine.SensitivityStatusBand
import com.example.model.LoanType
import com.example.model.ProjectReportOutput
import com.example.ui.theme.AuditPassBg
import com.example.ui.theme.AuditPassFg
import com.example.ui.theme.AuditWarnBg
import com.example.ui.theme.AuditWarnFg
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Immutable
private data class StressPreset(
    val id: String,
    val label: String,
    val growthDeltaPct: Float,
    val rateDeltaPct: Float
)

private val StressPresets = listOf(
    StressPreset("base", "Base Case", 0f, 0f),
    StressPreset("rate_hike", "Rate +2%", 0f, 2f),
    StressPreset("sales_drop", "Sales -10%", -10f, 0f),
    StressPreset("combined_stress", "Severe (-10%, +2%)", -10f, 2f),
    StressPreset("rate_cut", "Rate -1.5%", 0f, -1.5f),
    StressPreset("upside", "Upside (+10%, -1%)", 10f, -1f)
)

@Immutable
internal data class SensitivityYearlyTableData(
    val headers: List<String>,
    val rows: List<List<String>>,
    val rightAlignCols: Set<Int>,
    val boldRows: Set<Int>,
    val sectionHeaderRows: Set<Int>
)

internal fun buildSensitivityYearlyTableData(scenario: SensitivityScenarioResult): SensitivityYearlyTableData {
    val pts = scenario.yearlyPoints
    val n = pts.size
    val yrPrefix = if (n > 6) "Yr " else "Year "
    val headers = listOf("Sensitivity Metric") + pts.map { "$yrPrefix${it.year}" } + listOf("${n}Y Total / Avg")
    val dataCols = n + 1

    fun sectionRow(title: String): List<String> = listOf(title) + List(dataCols) { "" }
    fun inr(v: Double): String = FormatUtils.formatInr(v, false)
    fun signedInr(v: Double): String = (if (v > 0.5) "+" else "") + FormatUtils.formatInr(v, false)
    fun dscrTxt(v: Double?): String = v?.let { FormatUtils.formatRatio(it) } ?: "N/A"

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

    val sumBaseSales = pts.sumOf { it.baseSales }
    val sumStressSales = pts.sumOf { it.stressedSales }
    val sumBaseInt = pts.sumOf { it.baseInterest }
    val sumStressInt = pts.sumOf { it.stressedInterest }
    val sumBasePat = pts.sumOf { it.basePat }
    val sumStressPat = pts.sumOf { it.stressedPat }
    val sumDeltaPat = sumStressPat - sumBasePat
    val sumCfads = pts.sumOf { it.stressedCfads }
    val sumDebt = pts.sumOf { it.totalDebtService }
    val baseOverallDscr = if (pts.sumOf { it.totalDebtService } > 0.01) {
        val baseCf = pts.mapNotNull { it.baseCashFlowDscr }
        if (baseCf.isNotEmpty()) baseCf.average() else null
    } else null

    addSection("PART A: REVENUE & INTEREST IMPACT (₹)")
    addRow("Base Case Sales", pts.map { inr(it.baseSales) } + inr(sumBaseSales))
    addRow("Stressed Sales", pts.map { inr(it.stressedSales) } + inr(sumStressSales), bold = true)
    addRow("Base Total Interest", pts.map { inr(it.baseInterest) } + inr(sumBaseInt))
    addRow("Stressed Total Interest", pts.map { inr(it.stressedInterest) } + inr(sumStressInt), bold = true)

    addSection("PART B: NET PROFIT (PAT) IMPACT (₹)")
    addRow("Base Net Profit (PAT)", pts.map { inr(it.basePat) } + inr(sumBasePat))
    addRow("Stressed Net Profit (PAT)", pts.map { inr(it.stressedPat) } + inr(sumStressPat), bold = true)
    addRow("Net Profit Variance (Δ ₹)", pts.map { signedInr(it.stressedPat - it.basePat) } + signedInr(sumDeltaPat), bold = true)

    addSection("PART C: DEBT COVERAGE (DSCR) & BREAK-EVEN")
    addRow("Stressed CFADS (₹)", pts.map { inr(it.stressedCfads) } + inr(sumCfads))
    addRow("Stressed Debt Service (₹)", pts.map { inr(it.totalDebtService) } + inr(sumDebt))
    addRow("Base Cash-Flow DSCR (x)", pts.map { dscrTxt(it.baseCashFlowDscr) } + dscrTxt(baseOverallDscr))
    addRow("Stressed Cash-Flow DSCR (x)", pts.map { dscrTxt(it.cashFlowDscr) } + dscrTxt(scenario.overallCashFlowDscr), bold = true)
    addRow("Stressed Break-Even %", pts.map { FormatUtils.formatPercent(it.breakEvenPctOfSales, 1) } + "Avg ${FormatUtils.formatPercent(scenario.averageBreakEvenPct, 1)}")

    return SensitivityYearlyTableData(
        headers = headers,
        rows = rows,
        rightAlignCols = (1..dataCols).toSet(),
        boldRows = boldRows,
        sectionHeaderRows = sectionHeaderRows
    )
}

/**
 * Interactive Two-Factor Sensitivity Analysis Module (Sales Growth × Interest Rate).
 *
 * Allows borrowers and credit analysts to test how shifts in annual sales growth (-15% to +15% p.a.)
 * and borrowing interest rates (-3% to +5% p.a.) impact Cash-Flow DSCR and Net Profit (PAT),
 * complete with live sliders, quick stress presets, a paired bar comparison chart, an interactive
 * 5x5 two-way heatmap matrix, and a full year-by-year impact table.
 */
@Composable
fun SensitivityAnalysisModuleCard(
    report: ProjectReportOutput,
    sensitivityReport: SensitivityAnalysisReport,
    modifier: Modifier = Modifier
) {
    var growthDeltaPct by rememberSaveable { mutableFloatStateOf(0f) }
    var rateDeltaPct by rememberSaveable { mutableFloatStateOf(0f) }
    var metricMode by remember { mutableStateOf(SensitivityMetricMode.DSCR) }

    val twoWayMatrix = remember(report, sensitivityReport) {
        SensitivityAnalysisCalculator.buildTwoWayMatrix(
            report = report,
            baseReport = sensitivityReport
        )
    }

    val activeScenario = remember(report, sensitivityReport, growthDeltaPct, rateDeltaPct) {
        SensitivityAnalysisCalculator.evaluateCombinedScenario(
            report = report,
            growthDeltaPct = growthDeltaPct.toDouble(),
            interestRateDeltaPct = rateDeltaPct.toDouble(),
            baseReport = sensitivityReport
        )
    }

    val yearlyTable = remember(activeScenario) { buildSensitivityYearlyTableData(activeScenario) }
    val dataCols = (yearlyTable.headers.size - 1).coerceAtLeast(1)
    val colWidths = remember(dataCols) { listOf(210.dp) + List(dataCols) { 102.dp } }

    val isModified = abs(growthDeltaPct) > 0.01f || abs(rateDeltaPct) > 0.01f
    val (statusBg, statusFg) = when (activeScenario.statusBand) {
        SensitivityStatusBand.RESILIENT, SensitivityStatusBand.BANKABLE -> AuditPassBg to AuditPassFg
        SensitivityStatusBand.WATCHLIST -> AuditWarnBg to AuditWarnFg
        SensitivityStatusBand.STRESSED -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.error
    }

    val baseRateShown = if (report.input.loanType == LoanType.OD_CC) {
        sensitivityReport.baseOdRatePct
    } else {
        sensitivityReport.baseTermLoanRatePct
    }
    val effectiveRateShown = if (report.input.loanType == LoanType.OD_CC) {
        activeScenario.effectiveOdRatePct
    } else {
        activeScenario.effectiveTermLoanRatePct
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("cma_sensitivity_module_card")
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
                            text = "SENSITIVITY",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = "Sales Growth & Interest Rate Stress Test",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = statusBg
                ) {
                    Text(
                        text = activeScenario.statusBand.label.uppercase(Locale.US),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = statusFg,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = "Test how shifts in annual sales growth and loan interest rates impact Cash-Flow DSCR and Net Profit (PAT) across all ${report.projectionYears} years.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Quick Stress Presets Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StressPresets.forEach { preset ->
                    val isSelected = abs(growthDeltaPct - preset.growthDeltaPct) < 0.25f &&
                        abs(rateDeltaPct - preset.rateDeltaPct) < 0.13f
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            growthDeltaPct = preset.growthDeltaPct
                            rateDeltaPct = preset.rateDeltaPct
                        },
                        label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.testTag("sensitivity_preset_${preset.id}")
                    )
                }
            }

            // Interactive Dual-Factor What-If Sliders Panel
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sensitivity_sliders_panel")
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
                        Text(
                            text = "What-If Shock Controls",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (isModified) {
                            TextButton(
                                onClick = {
                                    growthDeltaPct = 0f
                                    rateDeltaPct = 0f
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("sensitivity_reset_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Reset stress test to base case",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Reset to Base", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    // Slider 1: Sales Growth Rate Delta (-15% to +15% p.a.)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.TrendingUp,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Sales Growth Shift",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = "${formatSignedPercent(growthDeltaPct.toDouble(), 1)} p.a. (${FormatUtils.formatPercent(sensitivityReport.baseAnnualGrowthPct, 1)} → ${FormatUtils.formatPercent(activeScenario.effectiveAnnualGrowthPct, 1)})",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = when {
                                    growthDeltaPct < -0.1f -> MaterialTheme.colorScheme.error
                                    growthDeltaPct > 0.1f -> MaterialTheme.colorScheme.secondary
                                    else -> MaterialTheme.colorScheme.primary
                                }
                            )
                        }
                        Slider(
                            value = growthDeltaPct,
                            onValueChange = { raw ->
                                // Snap to clean 0.5% increments
                                growthDeltaPct = (raw * 2f).roundToInt() / 2f
                            },
                            valueRange = -15f..15f,
                            steps = 59,
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sensitivity_sales_growth_slider")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("-15% Stress", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Base (0%)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("+15% Upside", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    // Slider 2: Interest Rate Delta (-3.0% to +5.0% p.a.)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Percent,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Interest Rate Shift",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = "${formatSignedPercent(rateDeltaPct.toDouble(), 2)} (${FormatUtils.formatPercent(baseRateShown, 2)} → ${FormatUtils.formatPercent(effectiveRateShown, 2)})",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = when {
                                    rateDeltaPct > 0.05f -> MaterialTheme.colorScheme.error
                                    rateDeltaPct < -0.05f -> MaterialTheme.colorScheme.secondary
                                    else -> MaterialTheme.colorScheme.primary
                                }
                            )
                        }
                        Slider(
                            value = rateDeltaPct,
                            onValueChange = { raw ->
                                // Snap to clean 0.25% (25 bps) increments
                                rateDeltaPct = (raw * 4f).roundToInt() / 4f
                            },
                            valueRange = -3f..5f,
                            steps = 31,
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.tertiary,
                                activeTrackColor = MaterialTheme.colorScheme.tertiary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sensitivity_interest_rate_slider")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("-3.0% (-300 bps)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Base (0%)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("+5.0% (+500 bps)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            // Live 2x2 Impact Summary Tiles (DSCR & Net Profit Focus)
            val dscrText = activeScenario.overallCashFlowDscr?.let { FormatUtils.formatRatio(it) } ?: "N/A"
            val dscrDeltaText = activeScenario.deltaDscrVsBase?.let { delta ->
                if (abs(delta) < 0.005) "Base Case"
                else String.format(Locale.US, "%s%.2fx vs Base", if (delta > 0) "+" else "", delta)
            } ?: "No Term Debt"
            val dscrPositive = (activeScenario.overallCashFlowDscr ?: 2.0) >= SensitivityAnalysisCalculator.BANKABLE_DSCR_FLOOR

            val patDeltaSign = if (activeScenario.deltaNetProfitVsBase > 0.5) "+" else ""
            val patDeltaText = if (abs(activeScenario.deltaNetProfitVsBase) < 1.0) {
                "Base Case"
            } else {
                "$patDeltaSign${FormatUtils.formatInrCompact(activeScenario.deltaNetProfitVsBase)} ($patDeltaSign${FormatUtils.formatPercent(activeScenario.deltaNetProfitPct, 1)})"
            }

            val interestDeltaSign = if (activeScenario.deltaInterestVsBase > 0.5) "+" else ""
            val interestNote = if (abs(activeScenario.deltaInterestVsBase) < 1.0) {
                "Base Interest: ${FormatUtils.formatInrCompact(activeScenario.totalInterestOutflow)}"
            } else {
                "Total Int: ${FormatUtils.formatInrCompact(activeScenario.totalInterestOutflow)}"
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SensitivityKpiTile(
                    label = "Cash-Flow DSCR",
                    value = dscrText,
                    deltaNote = dscrDeltaText,
                    accentColor = if (dscrPositive) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                    highlighted = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sensitivity_kpi_dscr")
                )
                SensitivityKpiTile(
                    label = "${report.projectionYears}-Yr Net Profit (PAT)",
                    value = FormatUtils.formatInrCompact(activeScenario.totalNetProfit),
                    deltaNote = patDeltaText,
                    accentColor = if (activeScenario.totalNetProfit > 0.0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    highlighted = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sensitivity_kpi_net_profit")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SensitivityKpiTile(
                    label = "Year 1 Net Profit",
                    value = FormatUtils.formatInrCompact(activeScenario.year1NetProfit),
                    deltaNote = "Min DSCR: ${activeScenario.minCashFlowDscr?.let { FormatUtils.formatRatio(it) } ?: "N/A"}",
                    accentColor = MaterialTheme.colorScheme.onSurface,
                    highlighted = false,
                    modifier = Modifier.weight(1f)
                )
                SensitivityKpiTile(
                    label = "Interest Outflow Δ",
                    value = if (abs(activeScenario.deltaInterestVsBase) < 1.0) "₹0" else "$interestDeltaSign${FormatUtils.formatInrCompact(activeScenario.deltaInterestVsBase)}",
                    deltaNote = "$interestNote • BEP ${FormatUtils.formatPercent(activeScenario.averageBreakEvenPct, 1)}",
                    accentColor = if (activeScenario.deltaInterestVsBase > 1.0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                    highlighted = false,
                    modifier = Modifier.weight(1f)
                )
            }

            // Paired Bar Trajectory Chart (DSCR vs Net Profit)
            SensitivityComparisonBarChart(
                scenario = activeScenario,
                metricMode = metricMode,
                onChangeMetric = { metricMode = it }
            )

            // Interactive 5x5 Two-Way Heatmap Matrix (Sales Growth x Interest Rate)
            TwoWaySensitivityHeatmap(
                matrix = twoWayMatrix,
                metricMode = metricMode,
                activeGrowthDelta = growthDeltaPct.toDouble(),
                activeRateDelta = rateDeltaPct.toDouble(),
                onSelectCell = { gDelta, rDelta ->
                    growthDeltaPct = gDelta.toFloat()
                    rateDeltaPct = rDelta.toFloat()
                }
            )

            // Year-by-Year Detailed Sensitivity Table
            Box(modifier = Modifier.testTag("sensitivity_yearly_table")) {
                BankingLedgerTable(
                    headers = yearlyTable.headers,
                    rows = yearlyTable.rows,
                    colWidths = colWidths,
                    rightAlignCols = yearlyTable.rightAlignCols,
                    boldRows = yearlyTable.boldRows,
                    sectionHeaderRows = yearlyTable.sectionHeaderRows
                )
            }

            // Credit Appraisal Cushion & Banker Stress Verdict
            val isCushionHealthy = sensitivityReport.downsideTolerancePct >= 5.0 &&
                sensitivityReport.maxSafeRateHikePct >= 2.0
            val verdictBg = if (isCushionHealthy) AuditPassBg else AuditWarnBg
            val verdictFg = if (isCushionHealthy) AuditPassFg else AuditWarnFg

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = verdictBg.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, verdictFg.copy(alpha = 0.3f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sensitivity_verdict_callout")
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = if (isCushionHealthy) Icons.Default.CheckCircle else Icons.Default.Warning,
                        contentDescription = null,
                        tint = verdictFg,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = sensitivityReport.summaryHeadline,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = verdictFg
                        )
                        Text(
                            text = "Max Safe Sales Drop: -${FormatUtils.formatPercent(sensitivityReport.downsideTolerancePct, 1)} p.a.  •  Max Safe Rate Hike: +${FormatUtils.formatPercent(sensitivityReport.maxSafeRateHikePct, 2)} (+${(sensitivityReport.maxSafeRateHikePct * 100).roundToInt()} bps)",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = sensitivityReport.bankerVerdict,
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
private fun SensitivityKpiTile(
    label: String,
    value: String,
    deltaNote: String,
    accentColor: Color,
    highlighted: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        },
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = accentColor
            )
            Text(
                text = deltaNote,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun formatSignedPercent(value: Double, decimals: Int): String {
    if (abs(value) < 0.001) return "0%"
    val sign = if (value > 0.0) "+" else ""
    return "$sign${FormatUtils.formatPercent(value, decimals)}"
}
