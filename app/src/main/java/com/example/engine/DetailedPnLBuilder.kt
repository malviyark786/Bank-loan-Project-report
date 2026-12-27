package com.example.engine

import com.example.model.ProjectReportOutput
import java.util.Locale
import kotlin.math.round

/**
 * Single source of truth for the Detailed Trading, Manufacturing & Profit and Loss Account.
 *
 * Reconciles 100% (exact ₹0 variance) with [ProjectReportOutput.pnlYears],
 * [ProjectReportOutput.balanceSheetYears], and [DetailedCmaBuilder] Form II, while expanding
 * each major expense bucket into bank-standard sub-heads, adding a Cumulative N-Year Total column,
 * YoY revenue growth, profit appropriation, cumulative retained reserves, and Cost Structure %
 * of Net Sales with zero duplicate or filler rows.
 */
data class DetailedPnLSummaryMetrics(
    val cumulativeSales: Double,
    val cumulativeGrossProfit: Double,
    val cumulativeEbitda: Double,
    val cumulativePat: Double,
    val cumulativeCashAccrual: Double,
    val averageGrossMarginPct: Double,
    val averageEbitdaMarginPct: Double,
    val averageNetMarginPct: Double
)

data class DetailedPnLStatement(
    val title: String,
    val subtitle: String,
    val headers: List<String>,
    val rows: List<CmaTableRow>,
    val rightAlignCols: Set<Int>,
    val summary: DetailedPnLSummaryMetrics
) {
    fun toStringRows(): List<List<String>> = rows.map { row -> listOf(row.label) + row.values }

    fun boldRowIndices(): Set<Int> = rows.mapIndexedNotNull { idx, row ->
        if (row.kind == CmaRowKind.SUBTOTAL || row.kind == CmaRowKind.TOTAL) idx else null
    }.toSet()

    fun sectionHeaderIndices(): Set<Int> = rows.mapIndexedNotNull { idx, row ->
        if (row.kind == CmaRowKind.SECTION_HEADER) idx else null
    }.toSet()
}

object DetailedPnLBuilder {

    fun build(
        report: ProjectReportOutput,
        compactYearLabels: Boolean = false
    ): DetailedPnLStatement {
        val hist = report.historicalYears
        val projPnl = report.pnlYears
        val projBs = report.balanceSheetYears
        val pnl = hist.map { it.pnl } + projPnl
        val bs = hist.map { it.balanceSheet } + projBs
        val histCount = hist.size
        val nProj = projPnl.size.coerceAtLeast(1)
        val nAll = pnl.size.coerceAtLeast(1)

        val yrPrefix = if (compactYearLabels && nAll > 5) "Yr " else "Year "
        val totalColLabel = when {
            histCount > 0 -> "Proj. Total"
            compactYearLabels && nProj > 5 -> "Total"
            else -> "Total (${nProj} Yrs)"
        }
        val yrLabels = hist.map { it.label } + projPnl.map { "$yrPrefix${it.year}" }
        val headers = listOf("Profit & Loss Particulars (₹)") + yrLabels + listOf(totalColLabel)
        val totalCols = nAll + 1 // Historical + Projected + Cumulative Projected Total column

        // Opening Stock, Purchases & Closing Stock reconciled 100% with Balance Sheet Closing Stock
        val openingStocks = pnl.indices.map { i ->
            when {
                i < histCount -> if (i == 0) roundRupee(bs[0].inventory * 0.88) else bs[i - 1].inventory
                i == histCount -> report.openingBalanceSheet.inventory
                else -> bs.getOrNull(i - 1)?.inventory ?: 0.0
            }
        }
        val closingStocks = pnl.indices.map { i -> bs.getOrNull(i)?.inventory ?: 0.0 }
        val purchases = pnl.indices.map { i -> pnl[i].rawMaterialCost + closingStocks[i] - openingStocks[i] }
        val stockLabel = DetailedCmaBuilder.closingStockLabel(report.template)

        // Exact integer-rupee sub-head splits (each group sums with ₹0 variance to its parent YearlyPnL bucket)
        val directWages = pnl.map { roundRupee(it.staffSalaries * 0.65) }
        val supervisorySalaries = pnl.mapIndexed { i, it -> it.staffSalaries - directWages[i] }

        val electricityPower = pnl.map { roundRupee(it.powerAndUtilities * 0.65) }
        val fuelWaterUtilities = pnl.mapIndexed { i, it -> it.powerAndUtilities - electricityPower[i] }

        val premisesRent = pnl.map { roundRupee(it.rentAndAdmin * 0.50) }
        val repairsMaintenance = pnl.map { roundRupee(it.rentAndAdmin * 0.25) }
        val officeAdminInsurance = pnl.mapIndexed { i, it ->
            it.rentAndAdmin - premisesRent[i] - repairsMaintenance[i]
        }

        val marketingCommission = pnl.map { roundRupee(it.sellingAndMisc * 0.55) }
        val freightPackingMisc = pnl.mapIndexed { i, it -> it.sellingAndMisc - marketingCommission[i] }

        // Derived totals & series
        val directCosts = pnl.map { it.rawMaterialCost + it.staffSalaries + it.powerAndUtilities }
        val indirectSgaCosts = pnl.map { it.rentAndAdmin + it.sellingAndMisc }
        val yoyGrowth = pnl.mapIndexed { i, yr ->
            if (i == 0) null
            else {
                val prev = pnl[i - 1].grossSales
                if (prev > 0.0) ((yr.grossSales - prev) / prev) * 100.0 else 0.0
            }
        }

        // Running cumulative reserves transferred from P&L (projected cumulative)
        var runningReserves = 0.0
        val cumulativeReserves = pnl.mapIndexed { idx, yr ->
            if (idx < histCount) {
                yr.retainedProfit
            } else {
                runningReserves += yr.retainedProfit
                runningReserves
            }
        }

        // Yearly margins & coverage ratios
        val grossMarginPct = pnl.map { safePct(it.grossProfit, it.grossSales) }
        val ebitdaMarginPct = pnl.map { safePct(it.ebitda, it.grossSales) }
        val ebitMarginPct = pnl.map { safePct(it.ebit, it.grossSales) }
        val effTaxRatePct = pnl.map {
            if (it.profitBeforeTax > 0.0) (it.incomeTax / it.profitBeforeTax) * 100.0 else 0.0
        }
        val netMarginPct = pnl.map { safePct(it.profitAfterTax, it.grossSales) }
        val icrSeries = pnl.map {
            if (it.totalInterest > 0.0) it.ebit / it.totalInterest else null
        }

        // Cost structure breakdown (% of Net Sales) — strictly unique cost shares
        val rmPctSales = pnl.map { safePct(it.rawMaterialCost, it.grossSales) }
        val staffPctSales = pnl.map { safePct(it.staffSalaries, it.grossSales) }
        val powerPctSales = pnl.map { safePct(it.powerAndUtilities, it.grossSales) }
        val sgaPctSales = pnl.mapIndexed { i, it -> safePct(indirectSgaCosts[i], it.grossSales) }
        val depIntPctSales = pnl.map { safePct(it.depreciation + it.totalInterest, it.grossSales) }
        val taxPctSales = pnl.map { safePct(it.incomeTax, it.grossSales) }

        // Cumulative Projected N-Year Totals (always based on projected horizon)
        val sumSales = projPnl.sumOf { it.grossSales }
        val sumGrossProfit = projPnl.sumOf { it.grossProfit }
        val sumEbitda = projPnl.sumOf { it.ebitda }
        val sumEbit = projPnl.sumOf { it.ebit }
        val sumInterest = projPnl.sumOf { it.totalInterest }
        val sumPbt = projPnl.sumOf { it.profitBeforeTax }
        val sumTax = projPnl.sumOf { it.incomeTax }
        val sumPat = projPnl.sumOf { it.profitAfterTax }
        val sumCashAccrual = projPnl.sumOf { it.cashAccrual }
        val sumRm = projPnl.sumOf { it.rawMaterialCost }
        val sumStaff = projPnl.sumOf { it.staffSalaries }
        val sumPower = projPnl.sumOf { it.powerAndUtilities }
        val sumSga = indirectSgaCosts.drop(histCount).sum()
        val sumDepInt = projPnl.sumOf { it.depreciation + it.totalInterest }

        val overallIcr = if (sumInterest > 0.0) sumEbit / sumInterest else null
        val overallGrossMargin = safePct(sumGrossProfit, sumSales)
        val overallEbitdaMargin = safePct(sumEbitda, sumSales)
        val overallNetMargin = safePct(sumPat, sumSales)

        val depRateLabel = if (report.input.customFixedAssets.isNotEmpty()) {
            "Asset-Wise WDV"
        } else {
            "WDV @ ${FormatUtils.formatPercent(report.input.depreciationRatePct, 0)}"
        }
        val taxRateLabel = FormatUtils.formatPercent(report.input.taxRatePct, 0)

        fun sumProj(values: List<Double>): Double = values.drop(histCount).sum()

        fun projInrRow(
            label: String,
            values: List<Double>,
            kind: CmaRowKind = CmaRowKind.NORMAL
        ): CmaTableRow {
            val all = values + sumProj(values)
            return CmaTableRow(
                label = label,
                values = all.map { inr(it) },
                rawNumbers = all,
                kind = kind
            )
        }

        val rows = listOf(
            // PART A: REVENUE
            sectionRow("PART A: REVENUE PROFILE", totalCols),
            projInrRow("1. Net Sales / Revenue from Operations (A)", pnl.map { it.grossSales }, CmaRowKind.TOTAL),
            CmaTableRow(
                label = "   YoY Revenue Growth (%)",
                values = yoyGrowth.map { it?.let { v -> pct(v) } ?: "Base Yr" } + listOf("—"),
                rawNumbers = yoyGrowth + listOf(null),
                kind = CmaRowKind.NORMAL,
                isDecimal = true
            ),

            // PART B: DIRECT OPERATING COSTS (TRADING / MANUFACTURING ACCOUNT)
            sectionRow("PART B: DIRECT COSTS & COST OF GOODS SOLD (TRADING ACCOUNT)", totalCols),
            inrPeriodEdgeRow("2(a). Opening Stock", openingStocks, openingStocks.getOrElse(histCount) { 0.0 }),
            projInrRow("2(b). Add: Purchases / Direct Material Additions", purchases),
            inrPeriodEdgeRow("2(c). Less: $stockLabel", closingStocks, closingStocks.lastOrNull() ?: 0.0),
            projInrRow("   Sub-Total: Cost of Material / Goods Consumed", pnl.map { it.rawMaterialCost }, CmaRowKind.SUBTOTAL),
            projInrRow("2(d). Direct Production / Operational Wages", directWages),
            projInrRow("2(e). Supervisory & Core Staff Salaries", supervisorySalaries),
            projInrRow("   Sub-Total: Staff Salaries & Wages (2d + 2e)", pnl.map { it.staffSalaries }, CmaRowKind.SUBTOTAL),
            projInrRow("2(f). Electricity & Industrial Power", electricityPower),
            projInrRow("2(g). Fuel, Water & Site Utilities", fuelWaterUtilities),
            projInrRow("   Sub-Total: Power, Fuel & Utilities (2f + 2g)", pnl.map { it.powerAndUtilities }, CmaRowKind.SUBTOTAL),
            projInrRow("3. TOTAL DIRECT OPERATING COST / COGS (B)", directCosts, CmaRowKind.SUBTOTAL),
            projInrRow("4. GROSS PROFIT (A - B)", pnl.map { it.grossProfit }, CmaRowKind.TOTAL),
            pctRow("   Gross Profit Margin (% of Net Sales)", grossMarginPct, overallGrossMargin),

            // PART C: INDIRECT OPERATING EXPENSES (SG&A)
            sectionRow("PART C: INDIRECT OVERHEADS (ADMIN, SELLING & DISTRIBUTION)", totalCols),
            projInrRow("5(a). Premises Rent / Lease & Municipal Charges", premisesRent),
            projInrRow("5(b). Repairs, Maintenance & AMC", repairsMaintenance),
            projInrRow("5(c). Office Administration, Insurance & Telecom", officeAdminInsurance),
            projInrRow("   Sub-Total: Rent, Repairs & Admin Overheads", pnl.map { it.rentAndAdmin }, CmaRowKind.SUBTOTAL),
            projInrRow("5(d). Marketing, Sales Promotion & Commission", marketingCommission),
            projInrRow("5(e). Freight, Packing, Delivery & Misc. Expenses", freightPackingMisc),
            projInrRow("   Sub-Total: Selling, Distribution & Misc.", pnl.map { it.sellingAndMisc }, CmaRowKind.SUBTOTAL),
            projInrRow("6. TOTAL INDIRECT / SG&A EXPENSES (C)", indirectSgaCosts, CmaRowKind.SUBTOTAL),
            projInrRow("7. TOTAL OPERATING EXPENSES (B + C)", pnl.map { it.totalOperatingExpenses }, CmaRowKind.TOTAL),

            // PART D: OPERATING PROFIT (EBITDA & EBIT)
            sectionRow("PART D: OPERATING PROFITABILITY (EBITDA & EBIT)", totalCols),
            projInrRow("8. EBITDA / PBDIT (Operating Profit Before Dep. & Int.)", pnl.map { it.ebitda }, CmaRowKind.TOTAL),
            pctRow("   EBITDA Margin (% of Net Sales)", ebitdaMarginPct, overallEbitdaMargin),
            projInrRow("9. Less: Depreciation on Fixed Assets ($depRateLabel)", pnl.map { it.depreciation }),
            projInrRow("10. EBIT / Operating Profit Before Interest & Tax", pnl.map { it.ebit }, CmaRowKind.TOTAL),
            pctRow("   EBIT Margin (% of Net Sales)", ebitMarginPct, safePct(sumEbit, sumSales)),

            // PART E: FINANCE CHARGES
            sectionRow("PART E: FINANCE & BORROWING CHARGES (FULL CAPACITY)", totalCols),
            projInrRow("11(a). Interest on Term Loan (Proposed & Existing)", pnl.map { it.interestOnTermLoan }),
            projInrRow("11(b). Interest on Working Capital Limit (OD / CC)", pnl.map { it.interestOnOdCc }),
            projInrRow("12. TOTAL FINANCE & INTEREST CHARGES (E)", pnl.map { it.totalInterest }, CmaRowKind.SUBTOTAL),
            CmaTableRow(
                label = "   Interest Coverage Ratio (EBIT / Interest)",
                values = icrSeries.map { it?.let { v -> ratioX(v) } ?: "N/A" } +
                    listOf(overallIcr?.let { ratioX(it) } ?: "N/A"),
                rawNumbers = icrSeries + listOf(overallIcr),
                kind = CmaRowKind.NORMAL,
                isDecimal = true
            ),

            // PART F: PBT, TAXATION & PROFIT APPROPRIATION
            sectionRow("PART F: TAXATION, NET PROFIT & PROFIT APPROPRIATION", totalCols),
            projInrRow("13. PROFIT BEFORE TAX (PBT = EBIT - Finance Charges)", pnl.map { it.profitBeforeTax }, CmaRowKind.TOTAL),
            projInrRow("14. Less: Provision for Income Tax ($taxRateLabel)", pnl.map { it.incomeTax }),
            pctRow(
                label = "   Effective Tax Rate (% of PBT)",
                values = effTaxRatePct,
                totalPct = if (sumPbt > 0.0) (sumTax / sumPbt) * 100.0 else 0.0
            ),
            projInrRow("15. NET PROFIT AFTER TAX (PAT)", pnl.map { it.profitAfterTax }, CmaRowKind.TOTAL),
            pctRow("   Net Profit Margin (PAT % of Net Sales)", netMarginPct, overallNetMargin),
            projInrRow("16. Less: Proprietor Drawings / Dividend Withdrawal", pnl.map { it.proprietorDrawings }),
            projInrRow("17. RETAINED PROFIT TRANSFERRED TO RESERVES", pnl.map { it.retainedProfit }, CmaRowKind.SUBTOTAL),
            CmaTableRow(
                label = "   Cumulative Reserves & Surplus Added (Running)",
                values = cumulativeReserves.map { inr(it) } + listOf(inr(cumulativeReserves.lastOrNull() ?: 0.0)),
                rawNumbers = cumulativeReserves + listOf(cumulativeReserves.lastOrNull() ?: 0.0),
                kind = CmaRowKind.NORMAL
            ),
            projInrRow("18. GROSS CASH ACCRUALS (PAT + Depreciation)", pnl.map { it.cashAccrual }, CmaRowKind.TOTAL),

            // PART G: COST STRUCTURE BREAKDOWN (% OF NET SALES)
            sectionRow("PART G: COST STRUCTURE BREAKDOWN (% OF NET SALES)", totalCols),
            pctRow("   Raw Material / Purchases (% of Sales)", rmPctSales, safePct(sumRm, sumSales)),
            pctRow("   Staff Salaries & Wages (% of Sales)", staffPctSales, safePct(sumStaff, sumSales)),
            pctRow("   Power, Fuel & Utilities (% of Sales)", powerPctSales, safePct(sumPower, sumSales)),
            pctRow("   Indirect SG&A Overheads (% of Sales)", sgaPctSales, safePct(sumSga, sumSales)),
            pctRow("   Depreciation & Finance Cost (% of Sales)", depIntPctSales, safePct(sumDepInt, sumSales)),
            pctRow("   Income Tax (% of Sales)", taxPctSales, safePct(sumTax, sumSales))
        )

        val histSubtitlePrefix = if (histCount > 0) "Includes ${histCount}-Year Historical (Actual/Provisional) + " else ""
        return DetailedPnLStatement(
            title = if (histCount > 0) {
                "Detailed Profit & Loss Statement (${histCount}Y Historical + ${nProj}Y Projected)"
            } else {
                "Detailed Projected Profit & Loss Statement (${nProj}-Year Horizon)"
            },
            subtitle = "${histSubtitlePrefix}Itemized Trading, Direct Cost, SG&A Overheads, Finance Charges, Tax, Profit Appropriation, Cash Accruals & Cost Structure % with ${nProj}-Year Projected Totals.",
            headers = headers,
            rows = rows,
            rightAlignCols = (1..totalCols).toSet(),
            summary = DetailedPnLSummaryMetrics(
                cumulativeSales = sumSales,
                cumulativeGrossProfit = sumGrossProfit,
                cumulativeEbitda = sumEbitda,
                cumulativePat = sumPat,
                cumulativeCashAccrual = sumCashAccrual,
                averageGrossMarginPct = overallGrossMargin,
                averageEbitdaMarginPct = overallEbitdaMargin,
                averageNetMarginPct = overallNetMargin
            )
        )
    }

    private fun sectionRow(title: String, dataCols: Int): CmaTableRow = CmaTableRow(
        label = title,
        values = List(dataCols) { "" },
        rawNumbers = List(dataCols) { null },
        kind = CmaRowKind.SECTION_HEADER
    )

    private fun inrSumRow(
        label: String,
        values: List<Double>,
        kind: CmaRowKind = CmaRowKind.NORMAL
    ): CmaTableRow {
        val total = values.sum()
        val all = values + total
        return CmaTableRow(
            label = label,
            values = all.map { inr(it) },
            rawNumbers = all,
            kind = kind
        )
    }

    private fun inrPeriodEdgeRow(
        label: String,
        values: List<Double>,
        periodEdgeValue: Double
    ): CmaTableRow {
        val all = values + periodEdgeValue
        return CmaTableRow(
            label = label,
            values = all.map { inr(it) },
            rawNumbers = all,
            kind = CmaRowKind.NORMAL
        )
    }

    private fun pctRow(
        label: String,
        values: List<Double>,
        totalPct: Double,
        kind: CmaRowKind = CmaRowKind.NORMAL,
        totalPrefix: String = ""
    ): CmaTableRow {
        val all = values + totalPct
        return CmaTableRow(
            label = label,
            values = values.map { pct(it) } + listOf("$totalPrefix${pct(totalPct)}"),
            rawNumbers = all,
            kind = kind,
            isDecimal = true
        )
    }

    private fun safePct(numerator: Double, denominator: Double): Double =
        if (denominator > 0.0) (numerator / denominator) * 100.0 else 0.0

    private fun roundRupee(value: Double): Double = round(value)

    private fun inr(v: Double): String = FormatUtils.formatInr(v, false)

    private fun pct(v: Double): String = String.format(Locale.US, "%.1f%%", v)

    private fun ratioX(v: Double): String = String.format(Locale.US, "%.2fx", v)
}
