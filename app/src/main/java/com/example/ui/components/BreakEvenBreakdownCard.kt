package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.engine.BreakEvenReport
import com.example.engine.BreakEvenSafetyBand
import com.example.engine.FormatUtils
import com.example.engine.YearlyBreakEven

@Immutable
internal data class BreakEvenTableData(
    val headers: List<String>,
    val rows: List<List<String>>,
    val rightAlignCols: Set<Int>,
    val boldRows: Set<Int>,
    val sectionHeaderRows: Set<Int>
)

/**
 * Builds the dedicated Break-Even Point (CVP) calculation and percentage breakdown table
 * across all projection years plus a cumulative/average summary column.
 */
internal fun buildBreakEvenTableData(report: BreakEvenReport): BreakEvenTableData {
    val yrs = report.yearlyBreakdown
    val n = yrs.size
    val yrPrefix = if (n > 6) "Yr " else "Year "
    val headers = listOf("CVP / Break-Even Component") + yrs.map { "$yrPrefix${it.year}" } + listOf("${n}Y Total / Avg")
    val dataCols = n + 1

    fun sectionRow(title: String): List<String> = listOf(title) + List(dataCols) { "" }
    fun inr(v: Double): String = FormatUtils.formatInr(v, false)
    fun pct(v: Double): String = FormatUtils.formatPercent(v, 1)

    val sumSales = yrs.sumOf { it.projectedSales }
    val sumVar = yrs.sumOf { it.variableCosts }
    val sumContrib = yrs.sumOf { it.contributionMargin }
    val sumOpFixed = yrs.sumOf { it.operatingFixedCosts }
    val sumDepInt = yrs.sumOf { it.depreciationAndInterest }
    val sumTotalFixed = yrs.sumOf { it.totalFixedCosts }
    val sumBepSales = yrs.sumOf { it.breakEvenSales }
    val sumMosSales = yrs.sumOf { it.marginOfSafetySales }
    val sumPbt = yrs.sumOf { it.projectedProfitBeforeTax }

    val avgVarPct = if (sumSales > 0.0) (sumVar / sumSales) * 100.0 else 0.0
    val avgFixedPct = if (sumSales > 0.0) (sumTotalFixed / sumSales) * 100.0 else 0.0
    val avgPbtPct = if (sumSales > 0.0) (sumPbt / sumSales) * 100.0 else 0.0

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

    // PART A: COST-VOLUME-PROFIT (CVP) & BREAK-EVEN CALCULATION (₹)
    addSection("PART A: BREAK-EVEN CALCULATION (COST-VOLUME-PROFIT, ₹)")
    addRow(
        "1. Projected Gross Sales (A)",
        yrs.map { inr(it.projectedSales) } + inr(sumSales),
        bold = true
    )
    addRow(
        "2. Less: Variable Costs (RM, Power, Selling)",
        yrs.map { inr(it.variableCosts) } + inr(sumVar)
    )
    addRow(
        "3. Contribution Margin (B = A − Var.)",
        yrs.map { inr(it.contributionMargin) } + inr(sumContrib),
        bold = true
    )
    addRow(
        "4(a). Operating Fixed Costs (Staff + Rent/Admin)",
        yrs.map { inr(it.operatingFixedCosts) } + inr(sumOpFixed)
    )
    addRow(
        "4(b). Depreciation (WDV) & Loan Interest",
        yrs.map { inr(it.depreciationAndInterest) } + inr(sumDepInt)
    )
    addRow(
        "4. Total Fixed Costs (C = 4a + 4b)",
        yrs.map { inr(it.totalFixedCosts) } + inr(sumTotalFixed),
        bold = true
    )
    addRow(
        "5. Break-Even Sales (₹) [C ÷ P/V Ratio]",
        yrs.map { inr(it.breakEvenSales) } + inr(sumBepSales),
        bold = true
    )
    addRow(
        "6. Margin of Safety Sales (₹) [A − BEP]",
        yrs.map { inr(it.marginOfSafetySales) } + inr(sumMosSales)
    )
    addRow(
        "7. Projected Profit Before Tax (B − C)",
        yrs.map { inr(it.projectedProfitBeforeTax) } + inr(sumPbt),
        bold = true
    )

    // PART B: PERCENTAGE BREAKDOWN (% OF PROJECTED SALES)
    addSection("PART B: PERCENTAGE BREAKDOWN (% OF PROJECTED SALES)")
    addRow(
        "Variable Cost % of Sales",
        yrs.map { pct(it.variableCostPct) } + "Avg ${pct(avgVarPct)}"
    )
    addRow(
        "Contribution Margin / P/V Ratio (%)",
        yrs.map { pct(it.contributionMarginPct) } + "Avg ${pct(report.averageContributionMarginPct)}",
        bold = true
    )
    addRow(
        "Total Fixed Cost % of Sales",
        yrs.map { pct(it.fixedCostPctOfSales) } + "Avg ${pct(avgFixedPct)}"
    )
    addRow(
        "Break-Even Point (% of Sales) [Norm ≤ 70%]",
        yrs.map { pct(it.breakEvenPctOfSales) } + "Avg ${pct(report.averageBreakEvenPct)}",
        bold = true
    )
    addRow(
        "Margin of Safety (% of Sales) [100% − BEP%]",
        yrs.map { pct(it.marginOfSafetyPct) } + "Avg ${pct(report.averageMarginOfSafetyPct)}",
        bold = true
    )
    addRow(
        "Profit Before Tax Margin (%)",
        yrs.map { pct(it.pbtMarginPct) } + "Avg ${pct(avgPbtPct)}"
    )

    return BreakEvenTableData(
        headers = headers,
        rows = rows,
        rightAlignCols = (1..dataCols).toSet(),
        boldRows = boldRows,
        sectionHeaderRows = sectionHeaderRows
    )
}

/**
 * Dedicated Break-Even Point (BEP) Calculation & Percentage Breakdown Card
 * for the Financial Projections (CMA & P&L) view.
 */
@Composable
fun BreakEvenBreakdownCard(
    bepReport: BreakEvenReport,
    modifier: Modifier = Modifier
) {
    val tableData = remember(bepReport) { buildBreakEvenTableData(bepReport) }
    val dataCols = (tableData.headers.size - 1).coerceAtLeast(1)
    val colWidths = remember(dataCols) { listOf(220.dp) + List(dataCols) { 102.dp } }

    val isHealthy = bepReport.safetyBand == BreakEvenSafetyBand.EXCELLENT ||
        bepReport.safetyBand == BreakEvenSafetyBand.HEALTHY ||
        bepReport.safetyBand == BreakEvenSafetyBand.MODERATE

    val badgeBg = if (isHealthy) Color(0xFFDCFCE7) else Color(0xFFFEF3C7)
    val badgeFg = if (isHealthy) Color(0xFF166534) else Color(0xFF92400E)

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("cma_bep_breakdown_card")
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
                            text = "BEP",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = "Break-Even Point (CVP) Analysis",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = badgeBg
                ) {
                    Text(
                        text = bepReport.safetyBand.label.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Text(
                text = "Year-by-year Cost-Volume-Profit calculation, fixed vs. variable cost structure, Break-Even sales threshold, and Margin of Safety percentage breakdown.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // 2x2 Summary KPI Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BepKpiTile(
                    label = "Avg Break-Even %",
                    value = FormatUtils.formatPercent(bepReport.averageBreakEvenPct, 1),
                    note = "Bank norm ≤ 70%",
                    highlighted = true,
                    modifier = Modifier.weight(1f)
                )
                BepKpiTile(
                    label = "Avg Margin of Safety",
                    value = FormatUtils.formatPercent(bepReport.averageMarginOfSafetyPct, 1),
                    note = "Revenue drop buffer",
                    highlighted = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BepKpiTile(
                    label = "Year 1 BEP Sales",
                    value = FormatUtils.formatInrCompact(bepReport.year1BreakEvenSales),
                    note = "Yr ${bepReport.yearlyBreakdown.lastOrNull()?.year ?: 5}: ${FormatUtils.formatInrCompact(bepReport.year5BreakEvenSales)}",
                    highlighted = false,
                    modifier = Modifier.weight(1f)
                )
                BepKpiTile(
                    label = "Avg P/V Ratio",
                    value = FormatUtils.formatPercent(bepReport.averageContributionMarginPct, 1),
                    note = "Peak BEP Yr ${bepReport.peakBreakEvenYear}: ${FormatUtils.formatPercent(bepReport.peakBreakEvenPct, 1)}",
                    highlighted = false,
                    modifier = Modifier.weight(1f)
                )
            }

            // Formula Reference Strip
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Functions,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "BEP Formula Basis",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "BEP Sales (₹) = Total Fixed Costs ÷ P/V Ratio  •  BEP % = (BEP Sales ÷ Projected Sales) × 100  •  Margin of Safety % = 100% − BEP %",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Visual Year-by-Year Percentage Breakdown Bars (BEP % vs Margin of Safety %)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bep_percentage_bars")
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
                        Text(
                            text = "Annual BEP % vs. Margin of Safety %",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Target ≤ 70%",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    bepReport.yearlyBreakdown.forEach { yr ->
                        YearlyBepPercentageBarRow(yr = yr)
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BepLegendDot(color = Color(0xFF1D4ED8), label = "Break-Even % (Cost Recovery)")
                        BepLegendDot(color = Color(0xFF059669), label = "Margin of Safety %")
                    }
                }
            }

            // Full Calculation & Percentage Breakdown Table
            Box(modifier = Modifier.testTag("bep_calculation_table")) {
                BankingLedgerTable(
                    headers = tableData.headers,
                    rows = tableData.rows,
                    colWidths = colWidths,
                    rightAlignCols = tableData.rightAlignCols,
                    boldRows = tableData.boldRows,
                    sectionHeaderRows = tableData.sectionHeaderRows
                )
            }

            // Lender Interpretation Callout
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = badgeBg.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, badgeFg.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = if (isHealthy) Icons.Default.CheckCircle else Icons.Default.Warning,
                        contentDescription = null,
                        tint = badgeFg,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = bepReport.headline,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = badgeFg
                        )
                        Text(
                            text = "${bepReport.interpretation} ${bepReport.bankerNote}",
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
private fun YearlyBepPercentageBarRow(yr: YearlyBreakEven) {
    val bepClamped = yr.breakEvenPctOfSales.coerceIn(0.0, 100.0).toFloat()
    val mosClamped = (100f - bepClamped).coerceIn(0f, 100f)
    val bepColor = when {
        yr.breakEvenPctOfSales <= 70.0 -> Color(0xFF1D4ED8)
        yr.breakEvenPctOfSales <= 85.0 -> Color(0xFFD97706)
        else -> Color(0xFFDC2626)
    }
    val mosColor = Color(0xFF059669)

    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Year ${yr.year}  •  BEP ${FormatUtils.formatInrCompact(yr.breakEvenSales)}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "BEP ${FormatUtils.formatPercent(yr.breakEvenPctOfSales, 1)}  |  MoS ${FormatUtils.formatPercent(yr.marginOfSafetyPct, 1)}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = bepColor,
                textAlign = TextAlign.End
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Row(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
                if (bepClamped > 0f) {
                    Box(
                        modifier = Modifier
                            .weight(bepClamped.coerceAtLeast(0.01f))
                            .fillMaxHeight()
                            .background(bepColor)
                    )
                }
                if (mosClamped > 0f) {
                    Box(
                        modifier = Modifier
                            .weight(mosClamped.coerceAtLeast(0.01f))
                            .fillMaxHeight()
                            .background(mosColor.copy(alpha = 0.85f))
                    )
                }
            }
        }
    }
}

@Composable
private fun BepKpiTile(
    label: String,
    value: String,
    note: String,
    highlighted: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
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
                color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = note,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun BepLegendDot(color: Color, label: String) {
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
