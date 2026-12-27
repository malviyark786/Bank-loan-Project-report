package com.example.engine

import com.example.model.IndustryTemplate
import com.example.model.ProjectReportOutput
import java.util.Locale

/**
 * Row visual/structural role inside a Full-Form Detailed CMA statement.
 */
enum class CmaRowKind {
    NORMAL,
    SUBTOTAL,
    TOTAL,
    SECTION_HEADER
}

/**
 * Single row inside a Full-Form Detailed CMA table.
 * Carries both pre-formatted display strings (for PDF/Compose) and optional raw numeric values (for Excel/CSV).
 */
data class CmaTableRow(
    val label: String,
    val values: List<String>,
    val rawNumbers: List<Double?> = emptyList(),
    val kind: CmaRowKind = CmaRowKind.NORMAL,
    val isDecimal: Boolean = false
) {
    val isBold: Boolean
        get() = kind == CmaRowKind.SUBTOTAL || kind == CmaRowKind.TOTAL || kind == CmaRowKind.SECTION_HEADER
}

/**
 * Complete canonical CMA Form table (Form I through Form VII).
 */
data class CmaFormTable(
    val formCode: String,
    val shortTabLabel: String,
    val title: String,
    val subtitle: String,
    val headers: List<String>,
    val rows: List<CmaTableRow>,
    val rightAlignCols: Set<Int>
) {
    fun toStringRows(): List<List<String>> = rows.map { row -> listOf(row.label) + row.values }

    fun boldRowIndices(): Set<Int> = rows.mapIndexedNotNull { idx, row ->
        if (row.kind == CmaRowKind.SUBTOTAL || row.kind == CmaRowKind.TOTAL) idx else null
    }.toSet()

    fun sectionHeaderIndices(): Set<Int> = rows.mapIndexedNotNull { idx, row ->
        if (row.kind == CmaRowKind.SECTION_HEADER) idx else null
    }.toSet()
}

/**
 * Complete Full-Form Detailed Credit Monitoring Arrangement (CMA) bundle
 * compliant with Indian Banking / RBI Credit Appraisal Norms (Forms I – VII).
 */
data class FullDetailedCmaBundle(
    val form1BankingArrangement: CmaFormTable,
    val form2OperatingStatement: CmaFormTable,
    val form3BalanceSheetAnalysis: CmaFormTable,
    val form4CurrentAssetsLiabilities: CmaFormTable,
    val form5MpbfAssessment: CmaFormTable,
    val form6FundFlowStatement: CmaFormTable,
    val form7FinancialIndicators: CmaFormTable
) {
    val allForms: List<CmaFormTable>
        get() = listOf(
            form1BankingArrangement,
            form2OperatingStatement,
            form3BalanceSheetAnalysis,
            form4CurrentAssetsLiabilities,
            form5MpbfAssessment,
            form6FundFlowStatement,
            form7FinancialIndicators
        )
}

/**
 * Single source of truth for building Full-Form Detailed CMA (Credit Monitoring Arrangement)
 * statements (Forms I through VII) across PDF exports, Excel workbooks, CSV schedules, and UI screens.
 */
object DetailedCmaBuilder {

    fun isManufacturing(template: IndustryTemplate): Boolean =
        template.id.equals("manufacturing", ignoreCase = true) ||
            template.name.contains("manufacturing", ignoreCase = true)

    fun closingStockLabel(template: IndustryTemplate): String = when {
        isManufacturing(template) -> "Closing Stock (Raw Material, WIP & Finished Goods)"
        template.id in setOf("trading", "retail", "electrical_shop") ->
            "Closing Stock (Traded Goods / Stock-in-Trade)"
        template.id in setOf("service", "beauty_parlour", "mobile_repairing", "computer_centre") ->
            "Closing Stock (Consumables & Supplies)"
        else -> "Closing Stock (Raw Material & Finished Stock)"
    }

    fun stockHoldingNote(template: IndustryTemplate): String = when {
        isManufacturing(template) -> "Raw material, WIP & finished goods"
        template.id in setOf("trading", "retail", "electrical_shop") -> "Traded goods & merchandise stock"
        template.id in setOf("service", "beauty_parlour", "mobile_repairing", "computer_centre") ->
            "Consumables & operating supplies"
        else -> "Raw material & finished stock"
    }

    fun buildForm3Only(
        report: ProjectReportOutput,
        compactYearLabels: Boolean = false
    ): CmaFormTable {
        val histLabels = report.historicalYears.map { it.label }
        val totalBsCols = histLabels.size + 1 + report.balanceSheetYears.size
        val yrPrefix = if (compactYearLabels && totalBsCols > 6) "Yr " else "Year "
        val openLabel = if (compactYearLabels && totalBsCols > 6) "Open" else "Opening"
        val bsYrLabels = histLabels + listOf(openLabel) + report.balanceSheetYears.map { "$yrPrefix${it.year}" }
        return buildForm3(report, bsYrLabels)
    }

    fun build(
        report: ProjectReportOutput,
        compactYearLabels: Boolean = false,
        precomputedCfDscr: DscrCashFlowReport? = null
    ): FullDetailedCmaBundle {
        val histLabels = report.historicalYears.map { it.label }
        val n = report.pnlYears.size.coerceAtLeast(1)
        val totalPnlCols = histLabels.size + n
        val yrPrefix = if (compactYearLabels && totalPnlCols > 6) "Yr " else "Year "
        val openLabel = if (compactYearLabels && (totalPnlCols + 1) > 6) "Open" else "Opening"
        val yrLabels = report.pnlYears.map { "$yrPrefix${it.year}" }
        val form2YrLabels = histLabels + yrLabels
        val bsYrLabels = histLabels + listOf(openLabel) + report.balanceSheetYears.map { "$yrPrefix${it.year}" }

        return FullDetailedCmaBundle(
            form1BankingArrangement = buildForm1(report),
            form2OperatingStatement = buildForm2(report, form2YrLabels),
            form3BalanceSheetAnalysis = buildForm3(report, bsYrLabels),
            form4CurrentAssetsLiabilities = buildForm4(report, yrLabels),
            form5MpbfAssessment = buildForm5(report, yrLabels),
            form6FundFlowStatement = buildForm6(report, yrLabels),
            form7FinancialIndicators = buildForm7(report, yrLabels, precomputedCfDscr)
        )
    }

    private fun buildForm1(report: ProjectReportOutput): CmaFormTable {
        val facilities = report.cma.cma1Facilities
        val totalExisting = facilities.sumOf { it.existingLimit }
        val totalProposed = facilities.sumOf { it.proposedLimit }
        val totalSanctioned = facilities.sumOf { it.totalLimit }

        val rows = buildList {
            add(
                sectionRow(
                    "A. FUND-BASED CREDIT FACILITIES (TERM FINANCE & WORKING CAPITAL)",
                    6
                )
            )
            facilities.forEachIndexed { idx, row ->
                val utilLabel = row.assumedUtilizationPct?.let {
                    " | Util: ${FormatUtils.formatPercent(it, 0)}"
                } ?: ""
                val marginLabel = "Margin ${FormatUtils.formatPercent(row.marginPct, 0)}$utilLabel"
                add(
                    CmaTableRow(
                        label = "${idx + 1}. ${row.facilityName}",
                        values = listOf(
                            row.institution,
                            inr(row.existingLimit),
                            inr(row.proposedLimit),
                            inr(row.totalLimit),
                            FormatUtils.formatPercent(row.interestRatePct, 2),
                            "$marginLabel • ${row.repaymentTerms}"
                        ),
                        rawNumbers = listOf(
                            null,
                            row.existingLimit,
                            row.proposedLimit,
                            row.totalLimit,
                            row.interestRatePct,
                            null
                        ),
                        kind = CmaRowKind.NORMAL
                    )
                )
            }
            add(
                CmaTableRow(
                    label = "TOTAL BANKING EXPOSURE (FUND-BASED; NON-FUND: NIL)",
                    values = listOf(
                        report.input.submittedToBank.ifBlank { "Proposed Lending Bank" },
                        inr(totalExisting),
                        inr(totalProposed),
                        inr(totalSanctioned),
                        "—",
                        "Margin: ${FormatUtils.formatInr(report.meansOfFinance.promoterContribution, false)} (${FormatUtils.formatPercent(report.meansOfFinance.promoterContributionPct, 1)}) • ${report.input.loanSchemeName.ifBlank { "MSME General" }}"
                    ),
                    rawNumbers = listOf(null, totalExisting, totalProposed, totalSanctioned, null, null),
                    kind = CmaRowKind.TOTAL
                )
            )
        }

        return CmaFormTable(
            formCode = "CMA FORM I",
            shortTabLabel = "Form I",
            title = "Particulars of Existing & Proposed Limits from the Banking System",
            subtitle = "Full-form schedule of fund-based & non-fund-based banking limits, rates, margins, full-capacity utilization & repayment terms.",
            headers = listOf(
                "Sl. / Credit Facility",
                "Bank / FI",
                "Existing (₹)",
                "Proposed (₹)",
                "Total Limit (₹)",
                "ROI",
                "Margin, Utilization & Terms"
            ),
            rows = rows,
            rightAlignCols = setOf(2, 3, 4, 5)
        )
    }

    private fun buildForm2(
        report: ProjectReportOutput,
        yrLabels: List<String>
    ): CmaFormTable {
        val hist = report.historicalYears
        val histCount = hist.size
        val ops = hist.map { it.pnl } + report.cma.cma2OperatingStatement
        val bs = hist.map { it.balanceSheet } + report.balanceSheetYears
        val n = ops.size

        val openingStocks = ops.indices.map { i ->
            when {
                i < histCount -> if (i == 0) kotlin.math.round(bs[0].inventory * 0.88) else bs[i - 1].inventory
                i == histCount -> report.openingBalanceSheet.inventory
                else -> bs.getOrNull(i - 1)?.inventory ?: 0.0
            }
        }
        val closingStocks = ops.indices.map { i -> bs.getOrNull(i)?.inventory ?: 0.0 }
        val purchases = ops.indices.map { i -> ops[i].rawMaterialCost + closingStocks[i] - openingStocks[i] }

        val yoyGrowth = ops.mapIndexed { idx, yr ->
            if (idx == 0) 0.0
            else {
                val prev = ops[idx - 1].grossSales
                if (prev > 0.0) ((yr.grossSales - prev) / prev) * 100.0 else 0.0
            }
        }
        val costOfProduction = ops.map {
            it.rawMaterialCost + it.staffSalaries + it.powerAndUtilities + it.depreciation
        }
        val directOperatingCost = ops.map {
            it.rawMaterialCost + it.staffSalaries + it.powerAndUtilities
        }
        val sgaTotal = ops.map { it.rentAndAdmin + it.sellingAndMisc }
        val grossMarginPct = ops.map { if (it.grossSales > 0.0) (it.grossProfit / it.grossSales) * 100.0 else 0.0 }
        val ebitdaMarginPct = ops.map { if (it.grossSales > 0.0) (it.ebitda / it.grossSales) * 100.0 else 0.0 }
        val netMarginPct = ops.map { if (it.grossSales > 0.0) (it.profitAfterTax / it.grossSales) * 100.0 else 0.0 }
        val stockLabel = closingStockLabel(report.template)

        val rows = listOf(
            sectionRow("A. REVENUE PROFILE", n),
            inrRow("1. Net Sales / Operational Turnover", ops.map { it.grossSales }, CmaRowKind.TOTAL),
            CmaTableRow(
                label = "2. % Rise / (Fall) in Net Sales (YoY)",
                values = yoyGrowth.mapIndexed { i, v -> if (i == 0) "Base Yr" else pct(v) },
                rawNumbers = yoyGrowth.mapIndexed { i, v -> if (i == 0) null else v },
                kind = CmaRowKind.NORMAL,
                isDecimal = true
            ),
            sectionRow("B. COST OF PRODUCTION & DIRECT OPERATING COSTS", n),
            inrRow("3(a). Opening Stock", openingStocks),
            inrRow("3(b). Add: Purchases / Direct Material Additions", purchases),
            inrRow("3(c). Less: $stockLabel", closingStocks),
            inrRow("3(i). Cost of Material / Goods Consumed (3a+3b-3c)", ops.map { it.rawMaterialCost }, CmaRowKind.SUBTOTAL),
            inrRow("3(ii). Direct Staff Salaries & Wages", ops.map { it.staffSalaries }),
            inrRow("3(iii). Power, Fuel & Utilities", ops.map { it.powerAndUtilities }),
            inrRow("3(iv). Sub-Total Direct Operating Costs", directOperatingCost, CmaRowKind.SUBTOTAL),
            inrRow("3(v). Depreciation on Fixed Assets (WDV)", ops.map { it.depreciation }),
            inrRow("3(vi). Cost of Production (Incl. Dep.)", costOfProduction, CmaRowKind.SUBTOTAL),
            inrRow("4. Gross Profit (Before SG&A & Dep.)", ops.map { it.grossProfit }, CmaRowKind.SUBTOTAL),
            sectionRow("C. SELLING, GENERAL & ADMINISTRATIVE (SG&A) EXPENSES", n),
            inrRow("5(i). Rent, Repairs & Admin Overheads", ops.map { it.rentAndAdmin }),
            inrRow("5(ii). Selling, Distribution & Misc.", ops.map { it.sellingAndMisc }),
            inrRow("5(iii). Total SG&A Expenses", sgaTotal, CmaRowKind.SUBTOTAL),
            inrRow("6. Total Operating Expenses (3(iv) + 5(iii))", ops.map { it.totalOperatingExpenses }, CmaRowKind.SUBTOTAL),
            sectionRow("D. OPERATING PROFIT, FINANCE CHARGES & NET PROFIT", n),
            inrRow("7. Operating Profit Before Dep., Int. & Tax (EBITDA)", ops.map { it.ebitda }, CmaRowKind.TOTAL),
            inrRow("8. Operating Profit Before Interest & Tax (EBIT)", ops.map { it.ebit }, CmaRowKind.SUBTOTAL),
            inrRow("9(i). Less: Interest on Term Loan", ops.map { it.interestOnTermLoan }),
            inrRow("9(ii). Less: Interest on Working Capital (OD/CC)", ops.map { it.interestOnOdCc }),
            inrRow("9(iii). Total Finance & Interest Charges", ops.map { it.totalInterest }, CmaRowKind.SUBTOTAL),
            inrRow("10. Operating Profit / Profit Before Tax (PBT)", ops.map { it.profitBeforeTax }, CmaRowKind.TOTAL),
            inrRow("11. Less: Provision for Income Tax", ops.map { it.incomeTax }),
            inrRow("12. Net Profit After Tax (PAT)", ops.map { it.profitAfterTax }, CmaRowKind.TOTAL),
            inrRow("13. Less: Proprietor Drawings / Dividend", ops.map { it.proprietorDrawings }),
            inrRow("14. Retained Profit Transferred to Reserves", ops.map { it.retainedProfit }, CmaRowKind.SUBTOTAL),
            inrRow("15. Gross Cash Accruals (PAT + Depreciation)", ops.map { it.cashAccrual }, CmaRowKind.TOTAL),
            sectionRow("E. PROFITABILITY INDICATORS (% OF NET SALES)", n),
            pctRow("16(i). Gross Profit Margin (%)", grossMarginPct),
            pctRow("16(ii). EBITDA Margin (%)", ebitdaMarginPct),
            pctRow("16(iii). Net Profit Margin (PAT %)", netMarginPct)
        )

        return CmaFormTable(
            formCode = "CMA FORM II",
            shortTabLabel = "Form II",
            title = "Operating Statement (${n}-Year Detailed Projected P&L)",
            subtitle = "RBI standard Form II operating statement: Net Sales, Direct Cost of Production, SG&A, EBITDA, EBIT, Finance Charges, Tax, PAT, Retained Profit & Cash Accruals.",
            headers = listOf("Operating Statement Particulars (₹)") + yrLabels,
            rows = rows,
            rightAlignCols = (1..n).toSet()
        )
    }

    private fun buildForm3(
        report: ProjectReportOutput,
        bsYrLabels: List<String>
    ): CmaFormTable {
        val allBs = report.historicalYears.map { it.balanceSheet } +
            listOf(report.openingBalanceSheet) +
            report.balanceSheetYears
        val colCount = allBs.size

        val nwcSeries = allBs.map { it.totalCurrentAssets - it.totalCurrentLiabilities }
        val crSeries = allBs.map {
            if (it.totalCurrentLiabilities > 0.0) it.totalCurrentAssets / it.totalCurrentLiabilities else 0.0
        }
        val tolTnwSeries = allBs.map {
            if (it.netWorth > 0.0) it.totalOutsideLiabilities / it.netWorth else 0.0
        }

        val rows = listOf(
            sectionRow("A. CURRENT LIABILITIES", colCount),
            inrRow("1. Short-Term Bank Borrowings (OD / CC)", allBs.map { it.shortTermBankBorrowings }),
            inrRow("2. Sundry Creditors (Trade Payables)", allBs.map { it.sundryCreditors }),
            inrRow("3. Other Current Liabilities & Provisions", allBs.map { it.otherCurrentLiabilities }),
            inrRow("4. Sub-Total: Other CL (Excl. Bank)", allBs.map { it.otherCurrentLiabilitiesExclBank }, CmaRowKind.SUBTOTAL),
            inrRow("5. TOTAL CURRENT LIABILITIES (1 + 4)", allBs.map { it.totalCurrentLiabilities }, CmaRowKind.TOTAL),
            sectionRow("B. TERM LIABILITIES (LONG-TERM DEBT)", colCount),
            inrRow("6. Proposed Term Loan (Bank / FI)", allBs.map { it.proposedTermLoanBalance }),
            inrRow("7. Existing Term Loan (Continuing)", allBs.map { it.existingTermLoanBalance }),
            inrRow("8. TOTAL TERM LIABILITIES (6 + 7)", allBs.map { it.totalTermLiabilities }, CmaRowKind.TOTAL),
            inrRow("9. TOTAL OUTSIDE LIABILITIES (TOL = 5 + 8)", allBs.map { it.totalOutsideLiabilities }, CmaRowKind.TOTAL),
            sectionRow("C. NET WORTH (EQUITY & RESERVES)", colCount),
            inrRow("10. Opening / Paid-up Promoter Capital", allBs.map { it.openingCapital }),
            inrRow("11. Add: Retained Earnings / Surplus Added", allBs.map { it.retainedEarningsAdded }),
            inrRow("12. TANGIBLE NET WORTH (TNW = 10 + 11)", allBs.map { it.netWorth }, CmaRowKind.TOTAL),
            inrRow("13. TOTAL LIABILITIES & NET WORTH (9 + 12)", allBs.map { it.totalLiabilitiesAndEquity }, CmaRowKind.TOTAL),
            sectionRow("D. CURRENT ASSETS", colCount),
            inrRow("14. Cash and Bank Balances", allBs.map { it.cashAndBankBalance }),
            inrRow("15. Trade Receivables (Sundry Debtors)", allBs.map { it.receivables }),
            inrRow("16. ${closingStockLabel(report.template)}", allBs.map { it.inventory }),
            inrRow("17. Other Current Assets (Advances & Deposits)", allBs.map { it.otherCurrentAssets }),
            inrRow("18. TOTAL CURRENT ASSETS (14 to 17)", allBs.map { it.totalCurrentAssets }, CmaRowKind.TOTAL),
            sectionRow("E. FIXED ASSETS (NON-CURRENT)", colCount),
            inrRow("19. Gross Block (Fixed Assets at Cost)", allBs.map { it.grossFixedAssets }),
            inrRow("20. Less: Accumulated Depreciation (WDV)", allBs.map { it.accumulatedDepreciation }),
            inrRow("21. NET FIXED ASSETS / NET BLOCK (19 - 20)", allBs.map { it.netFixedAssets }, CmaRowKind.TOTAL),
            inrRow("22. TOTAL ASSETS (18 + 21)", allBs.map { it.totalAssets }, CmaRowKind.TOTAL),
            sectionRow("F. BALANCE SHEET SUMMARY & RECONCILIATION", colCount),
            inrRow("23. Net Working Capital (NWC = 18 - 5)", nwcSeries, CmaRowKind.SUBTOTAL),
            ratioRow("24. Current Ratio (Item 18 / Item 5)", crSeries),
            ratioRow("25. Leverage: TOL / TNW (Item 9 / Item 12)", tolTnwSeries),
            inrRow("26. Balance Check (Total Assets - Total Liab.)", allBs.map { it.balanceDifference }, CmaRowKind.SUBTOTAL)
        )

        return CmaFormTable(
            formCode = "CMA FORM III",
            shortTabLabel = "Form III",
            title = "Analysis of Balance Sheet (Opening & ${report.balanceSheetYears.size}-Year Projected)",
            subtitle = "RBI standard Form III classification of Current Liabilities, Term Liabilities, TOL, Tangible Net Worth (TNW), Current Assets, Gross/Net Block & Reconciliation.",
            headers = listOf("Balance Sheet Particulars (₹)") + bsYrLabels,
            rows = rows,
            rightAlignCols = (1..colCount).toSet()
        )
    }

    private fun buildForm4(
        report: ProjectReportOutput,
        yrLabels: List<String>
    ): CmaFormTable {
        val bs = report.cma.cma4CurrentAssetsLiabilities
        val ops = report.pnlYears
        val n = bs.size

        val invDays = bs.indices.map { i ->
            val base = ops.getOrNull(i)?.rawMaterialCost?.takeIf { it > 0.0 }
                ?: ops.getOrNull(i)?.grossSales?.takeIf { it > 0.0 } ?: 1.0
            (bs[i].inventory / base) * 365.0
        }
        val recDays = bs.indices.map { i ->
            val sales = ops.getOrNull(i)?.grossSales?.takeIf { it > 0.0 } ?: 1.0
            (bs[i].receivables / sales) * 365.0
        }
        val payDays = bs.indices.map { i ->
            val purchases = ops.getOrNull(i)?.rawMaterialCost?.takeIf { it > 0.0 }
                ?: ops.getOrNull(i)?.totalOperatingExpenses?.takeIf { it > 0.0 } ?: 1.0
            (bs[i].sundryCreditors / purchases) * 365.0
        }
        val wcg = bs.map { it.totalCurrentAssets - it.otherCurrentLiabilitiesExclBank }
        val nwc = bs.map { it.totalCurrentAssets - it.totalCurrentLiabilities }
        val cccDays = bs.indices.map { i -> invDays[i] + recDays[i] - payDays[i] }

        val rows = listOf(
            sectionRow("A. CURRENT ASSETS & HOLDING LEVELS (DAYS / MONTHS)", n),
            inrRow("1. ${closingStockLabel(report.template)}", bs.map { it.inventory }),
            holdingRow("   ↳ Closing Stock Holding Level (Days / Mos)", invDays),
            inrRow("2. Trade Receivables (Sundry Debtors)", bs.map { it.receivables }),
            holdingRow("   ↳ Receivables Collection Period (Days / Mos)", recDays),
            inrRow("3. Cash & Bank Balances", bs.map { it.cashAndBankBalance }),
            inrRow("4. Other Current Assets (Advances/Deposits)", bs.map { it.otherCurrentAssets }),
            inrRow("5. TOTAL CURRENT ASSETS (TCA)", bs.map { it.totalCurrentAssets }, CmaRowKind.TOTAL),
            sectionRow("B. CURRENT LIABILITIES (OTHER THAN BANK) & CREDIT NORMS", n),
            inrRow("6. Sundry Creditors (Trade Payables)", bs.map { it.sundryCreditors }),
            holdingRow("   ↳ Creditors Payment Period (Days / Mos)", payDays),
            inrRow("7. Other Current Liabilities & Provisions", bs.map { it.otherCurrentLiabilities }),
            inrRow("8. Sub-Total: Other CL (Excl. Bank Borrowings)", bs.map { it.otherCurrentLiabilitiesExclBank }, CmaRowKind.SUBTOTAL),
            sectionRow("C. SHORT-TERM BANK BORROWINGS & WORKING CAPITAL CYCLE", n),
            inrRow("9. Short-Term Bank Borrowings (OD / CC)", bs.map { it.shortTermBankBorrowings }),
            inrRow("10. TOTAL CURRENT LIABILITIES (8 + 9)", bs.map { it.totalCurrentLiabilities }, CmaRowKind.TOTAL),
            inrRow("11. Working Capital Gap (WCG = Item 5 - Item 8)", wcg, CmaRowKind.TOTAL),
            inrRow("12. Actual Net Working Capital (NWC = 5 - 10)", nwc, CmaRowKind.SUBTOTAL),
            CmaTableRow(
                label = "13. Net Cash Conversion Cycle (Days)",
                values = cccDays.map { String.format(Locale.US, "%.0f d", it) },
                rawNumbers = cccDays,
                kind = CmaRowKind.SUBTOTAL,
                isDecimal = true
            )
        )

        return CmaFormTable(
            formCode = "CMA FORM IV",
            shortTabLabel = "Form IV",
            title = "Comparative Statement of Current Assets & Current Liabilities",
            subtitle = "Holding norms — Inventory: ${report.input.inventoryDays.toInt()}d | Receivables: ${report.input.receivableDays.toInt()}d | Payables: ${report.input.payableDays.toInt()}d with implied holding days & months.",
            headers = listOf("Current Assets / Liabilities (₹)") + yrLabels,
            rows = rows,
            rightAlignCols = (1..n).toSet()
        )
    }

    private fun buildForm5(
        report: ProjectReportOutput,
        yrLabels: List<String>
    ): CmaFormTable {
        val mpbf = report.cma.cma5MpbfAssessment
        val n = mpbf.size
        val stockAdvPct = (100.0 - report.input.stockMarginPct).toInt()
        val debtorAdvPct = (100.0 - report.input.debtorMarginPct).toInt()

        val wcgMinusActualNwc = mpbf.map { (it.workingCapitalGap - it.actualNetWorkingCapital).coerceAtLeast(0.0) }
        val wcgMinus25Wcg = mpbf.map { (it.workingCapitalGap - it.tandon1MinNwc).coerceAtLeast(0.0) }
        val wcgMinus25Tca = mpbf.map { (it.workingCapitalGap - it.tandon2MinNwc).coerceAtLeast(0.0) }

        val rows = listOf(
            sectionRow("A. WORKING CAPITAL GAP COMPUTATION", n),
            inrRow("1. Total Current Assets (TCA)", mpbf.map { it.totalCurrentAssets }),
            inrRow("2. Less: Other Current Liabilities (Excl. Bank)", mpbf.map { it.otherCurrentLiabilities }),
            inrRow("3. Working Capital Gap (WCG = 1 - 2)", mpbf.map { it.workingCapitalGap }, CmaRowKind.TOTAL),
            inrRow("4. Actual / Projected Net Working Capital (NWC)", mpbf.map { it.actualNetWorkingCapital }, CmaRowKind.SUBTOTAL),
            inrRow("5. WCG minus Actual NWC (Item 3 - Item 4)", wcgMinusActualNwc),
            sectionRow("B. TURNOVER METHOD (NAYAK COMMITTEE — MSME)", n),
            inrRow("6. Projected Annual Gross Turnover / Sales", mpbf.map { it.projectedSales }),
            inrRow("7. Estimated WC Requirement (25% of Sales)", mpbf.map { it.turnoverWcRequirement25Pct }),
            inrRow("8. Less: Min. Promoter Contribution (5% of Sales)", mpbf.map { it.turnoverBorrowerMargin5Pct }),
            inrRow("9. Eligible Bank Finance — Nayak (20% of Sales)", mpbf.map { it.turnoverEligibleBankFinance20Pct }, CmaRowKind.SUBTOTAL),
            sectionRow("C. TANDON COMMITTEE — METHOD I (25% OF WCG)", n),
            inrRow("10. Minimum Stipulated NWC (25% of WCG)", mpbf.map { it.tandon1MinNwc }),
            inrRow("11. Item 3 minus Item 10 (75% of WCG)", wcgMinus25Wcg),
            inrRow("12. MPBF — Tandon Method I (Lower of 5 & 11)", mpbf.map { it.tandon1Mpbf }, CmaRowKind.SUBTOTAL),
            sectionRow("D. TANDON COMMITTEE — METHOD II (25% OF TCA)", n),
            inrRow("13. Minimum Stipulated NWC (25% of TCA)", mpbf.map { it.tandon2MinNwc }),
            inrRow("14. Item 3 minus Item 13 (WCG - 25% of TCA)", wcgMinus25Tca),
            inrRow("15. MPBF — Tandon Method II (Lower of 5 & 14)", mpbf.map { it.tandon2Mpbf }, CmaRowKind.SUBTOTAL),
            sectionRow("E. ASSESSED LIMIT & DRAWING POWER (DP) VERIFICATION", n),
            inrRow("16. Selected MPBF (${report.input.mpbfMethod.displayName})", mpbf.map { it.selectedMethodMpbf }, CmaRowKind.TOTAL),
            inrRow("17. Proposed / Assessed Bank Finance (OD/CC)", mpbf.map { it.proposedBankFinance }),
            inrRow("18. Excess Borrowing (if any)", mpbf.map { it.excessBorrowingIfAny }),
            inrRow("19. Paid Stock (Inventory minus Creditors)", mpbf.map { it.paidStock }),
            inrRow("20. DP on Paid Stock ($stockAdvPct% Advance)", mpbf.map { it.dpOnStock }),
            inrRow("21. DP on Receivables ($debtorAdvPct% Advance)", mpbf.map { it.dpOnReceivables }),
            inrRow("22. Total Drawing Power (DP = 20 + 21)", mpbf.map { it.totalDrawingPower }, CmaRowKind.TOTAL),
            inrRow("23. Effective Drawing Limit (Min of Limit & DP)", mpbf.map { it.effectiveDrawingLimit }, CmaRowKind.SUBTOTAL)
        )

        return CmaFormTable(
            formCode = "CMA FORM V",
            shortTabLabel = "Form V (MPBF)",
            title = "Computation of Maximum Permissible Bank Finance (MPBF) & Drawing Power",
            subtitle = "Full RBI Form V assessment under Nayak Turnover Method, Tandon Method I & Method II, plus Paid-Stock & Receivables Drawing Power.",
            headers = listOf("MPBF & Drawing Power Line Item (₹)") + yrLabels,
            rows = rows,
            rightAlignCols = (1..n).toSet()
        )
    }

    private fun buildForm6(
        report: ProjectReportOutput,
        yrLabels: List<String>
    ): CmaFormTable {
        val ff = report.cma.cma6FundFlowStatement
        val n = ff.size

        val grossInternalAccruals = ff.map { it.netProfitAfterTax + it.depreciation }
        val changeInWcg = ff.map { it.increaseInCurrentAssets - it.increaseInCurrentLiabilitiesExclBank }
        val variance = ff.map { it.longTermSurplusDeficit - it.netChangeInWorkingCapital }

        val rows = listOf(
            sectionRow("A. LONG-TERM SOURCES OF FUNDS", n),
            inrRow("1. Net Profit After Tax (PAT)", ff.map { it.netProfitAfterTax }),
            inrRow("2. Add: Depreciation (Non-Cash Charge)", ff.map { it.depreciation }),
            inrRow("3. Gross Internal Cash Accruals (1 + 2)", grossInternalAccruals, CmaRowKind.SUBTOTAL),
            inrRow("4. Increase in Term Loan / Long-Term Debt", ff.map { it.increaseInTermLoan }),
            inrRow("5. TOTAL LONG-TERM SOURCES (A)", ff.map { it.totalLongTermSources }, CmaRowKind.TOTAL),
            sectionRow("B. LONG-TERM USES OF FUNDS", n),
            inrRow("6. Additions to Fixed Assets (Capex)", ff.map { it.fixedAssetAdditions }),
            inrRow("7. Repayment of Term Loan Principal", ff.map { it.repaymentOfTermLoan }),
            inrRow("8. Proprietor Drawings / Equity Outflow", ff.map { it.proprietorDrawings }),
            inrRow("9. TOTAL LONG-TERM USES (B)", ff.map { it.totalLongTermUses }, CmaRowKind.TOTAL),
            inrRow("10. LONG-TERM SURPLUS / (DEFICIT) (A - B)", ff.map { it.longTermSurplusDeficit }, CmaRowKind.TOTAL),
            sectionRow("C. MOVEMENT IN WORKING CAPITAL (SHORT-TERM)", n),
            inrRow("11. Increase / (Decrease) in Current Assets", ff.map { it.increaseInCurrentAssets }),
            inrRow("12. Less: Inc. / (Dec.) in OCL (Excl. Bank)", ff.map { it.increaseInCurrentLiabilitiesExclBank }),
            inrRow("13. Change in Working Capital Gap (11 - 12)", changeInWcg, CmaRowKind.SUBTOTAL),
            inrRow("14. Less: Inc. / (Dec.) in Short-Term Bank (OD/CC)", ff.map { it.increaseInShortTermBankBorrowing }),
            inrRow("15. NET CHANGE IN WORKING CAPITAL (13 - 14)", ff.map { it.netChangeInWorkingCapital }, CmaRowKind.TOTAL),
            inrRow("16. Fund Flow Reconciliation Variance (10 - 15)", variance, CmaRowKind.SUBTOTAL)
        )

        return CmaFormTable(
            formCode = "CMA FORM VI",
            shortTabLabel = "Form VI",
            title = "Funds Flow Statement (${n}-Year Long-Term vs. Working Capital)",
            subtitle = "RBI standard Form VI showing Long-Term Sources, Long-Term Uses, Long-Term Surplus/(Deficit) & exact reconciliation with Net Change in Working Capital.",
            headers = listOf("Funds Flow Particulars (₹)") + yrLabels,
            rows = rows,
            rightAlignCols = (1..n).toSet()
        )
    }

    private fun buildForm7(
        report: ProjectReportOutput,
        yrLabels: List<String>,
        precomputedCfDscr: DscrCashFlowReport? = null
    ): CmaFormTable {
        val ratios = report.ratiosYears
        val pnl = report.pnlYears
        val bs = report.balanceSheetYears
        val cfDscr = precomputedCfDscr ?: DscrCashFlowCalculator.calculate(report)
        val n = ratios.size

        val quickRatio = bs.map {
            if (it.totalCurrentLiabilities > 0.0) {
                (it.totalCurrentAssets - it.inventory) / it.totalCurrentLiabilities
            } else 0.0
        }
        val facr = bs.map {
            if (it.totalTermLiabilities > 0.0) it.netFixedAssets / it.totalTermLiabilities else null
        }
        val ronw = bs.indices.map { i ->
            val tnw = bs[i].netWorth
            if (tnw > 0.0) (pnl[i].profitAfterTax / tnw) * 100.0 else 0.0
        }
        val roce = bs.indices.map { i ->
            val capEmployed = bs[i].netWorth + bs[i].totalTermLiabilities
            if (capEmployed > 0.0) (pnl[i].ebit / capEmployed) * 100.0 else 0.0
        }
        val totalProjectCost = report.projectCost.totalProjectCost
            .takeIf { it > 0.0 }
            ?: report.openingBalanceSheet.totalAssets.coerceAtLeast(1.0)
        val roiPct = pnl.map { (it.profitAfterTax / totalProjectCost) * 100.0 }
        val assetTurnover = bs.indices.map { i ->
            if (bs[i].totalAssets > 0.0) pnl[i].grossSales / bs[i].totalAssets else 0.0
        }
        val marginOfSafetyPct = ratios.map { (100.0 - it.breakEvenPct).coerceAtLeast(0.0) }

        val rows = listOf(
            sectionRow("A. LIQUIDITY & WORKING CAPITAL RATIOS", n),
            ratioRow("1. Current Ratio (Bank Norm ≥ 1.33x)", ratios.map { it.currentRatio }, CmaRowKind.SUBTOTAL),
            ratioRow("2. Quick / Acid-Test Ratio (Norm ≥ 1.00x)", quickRatio),
            inrRow("3. Working Capital Gap (₹)", ratios.map { it.workingCapitalGap }),
            inrRow("4. Net Working Capital (₹)", ratios.map { it.netWorkingCapital }),
            nullableInrRow("5. Drawing Power (₹)", ratios.map { it.drawingPower }),
            sectionRow("B. SOLVENCY & LEVERAGE RATIOS", n),
            ratioRow("6. Debt-Equity Ratio (Term Debt / TNW)", ratios.map { it.debtEquityRatio }),
            ratioRow("7. TOL / TNW Ratio (Bank Norm ≤ 3.00x)", ratios.map { it.tolToTnwRatio }, CmaRowKind.SUBTOTAL),
            nullableRatioRow("8. Fixed Assets Coverage Ratio (FACR)", facr),
            sectionRow("C. DEBT SERVICEABILITY & COVERAGE RATIOS", n),
            nullableRatioRow("9. Accrual DSCR (Bank Norm ≥ 1.50x)", ratios.map { it.dscr }, CmaRowKind.TOTAL),
            nullableRatioRow("10. Cash-Flow DSCR (CFADS / Debt Service)", cfDscr.yearlyBreakdown.map { it.cashFlowDscr }, CmaRowKind.SUBTOTAL),
            nullableRatioRow("11. Interest Coverage Ratio (ICR)", ratios.map { it.interestCoverageRatio }),
            sectionRow("D. PROFITABILITY, RETURN (ROI) & EFFICIENCY INDICATORS", n),
            pctRow("12. Gross Profit Margin (%)", ratios.map { it.grossProfitMarginPct }),
            pctRow("13. EBITDA Margin (%)", ratios.map { it.ebitdaMarginPct }),
            pctRow("14. Net Profit Margin (PAT %)", ratios.map { it.netProfitMarginPct }, CmaRowKind.SUBTOTAL),
            pctRow("15. Return on Investment — ROI (% of Project Cost)", roiPct, CmaRowKind.SUBTOTAL),
            pctRow("16. Return on Net Worth — RONW / ROE (%)", ronw),
            pctRow("17. Return on Capital Employed — ROCE (%)", roce),
            ratioRow("18. Total Asset Turnover Ratio (x)", assetTurnover),
            sectionRow("E. BREAK-EVEN & MARGIN OF SAFETY", n),
            inrRow("19. Break-Even Sales (₹)", ratios.map { it.breakEvenSales }),
            pctRow("20. Break-Even Point (% of Sales)", ratios.map { it.breakEvenPct }, CmaRowKind.SUBTOTAL),
            pctRow("21. Margin of Safety (%)", marginOfSafetyPct)
        )

        return CmaFormTable(
            formCode = "CMA FORM VII",
            shortTabLabel = "Form VII (Ratios)",
            title = "Key Financial Indicators & Credit Appraisal Ratios (${n}-Year)",
            subtitle = "Complete banking ratio matrix covering Liquidity, Leverage, FACR, Accrual & Cash-Flow DSCR, ICR, RONW, ROCE, Asset Turnover & Break-Even.",
            headers = listOf("Financial Indicator / Ratio") + yrLabels,
            rows = rows,
            rightAlignCols = (1..n).toSet()
        )
    }

    private fun sectionRow(title: String, valueCols: Int) = CmaTableRow(
        label = title,
        values = List(valueCols) { "" },
        rawNumbers = List(valueCols) { null },
        kind = CmaRowKind.SECTION_HEADER
    )

    private fun inrRow(
        label: String,
        nums: List<Double>,
        kind: CmaRowKind = CmaRowKind.NORMAL
    ) = CmaTableRow(
        label = label,
        values = nums.map { inr(it) },
        rawNumbers = nums,
        kind = kind,
        isDecimal = false
    )

    private fun nullableInrRow(
        label: String,
        nums: List<Double?>,
        kind: CmaRowKind = CmaRowKind.NORMAL
    ) = CmaTableRow(
        label = label,
        values = nums.map { it?.let(::inr) ?: "N/A" },
        rawNumbers = nums,
        kind = kind,
        isDecimal = false
    )

    private fun pctRow(
        label: String,
        nums: List<Double>,
        kind: CmaRowKind = CmaRowKind.NORMAL
    ) = CmaTableRow(
        label = label,
        values = nums.map { pct(it) },
        rawNumbers = nums,
        kind = kind,
        isDecimal = true
    )

    private fun ratioRow(
        label: String,
        nums: List<Double>,
        kind: CmaRowKind = CmaRowKind.NORMAL
    ) = CmaTableRow(
        label = label,
        values = nums.map { FormatUtils.formatRatio(it) },
        rawNumbers = nums,
        kind = kind,
        isDecimal = true
    )

    private fun nullableRatioRow(
        label: String,
        nums: List<Double?>,
        kind: CmaRowKind = CmaRowKind.NORMAL
    ) = CmaTableRow(
        label = label,
        values = nums.map { it?.let(FormatUtils::formatRatio) ?: "N/A" },
        rawNumbers = nums,
        kind = kind,
        isDecimal = true
    )

    private fun holdingRow(label: String, days: List<Double>) = CmaTableRow(
        label = label,
        values = days.map { d ->
            val mos = d / 30.4
            String.format(Locale.US, "%.0fd / %.1fm", d, mos)
        },
        rawNumbers = days,
        kind = CmaRowKind.NORMAL,
        isDecimal = true
    )

    private fun inr(v: Double): String = FormatUtils.formatInr(v, false)
    private fun pct(v: Double): String = FormatUtils.formatPercent(v, 1)
}
