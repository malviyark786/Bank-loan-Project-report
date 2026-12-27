package com.example.engine

import androidx.compose.runtime.Immutable
import com.example.model.ProjectReportOutput
import kotlin.math.max

@Immutable
enum class RatioStatus {
    ACCEPTABLE,
    REVIEW
}

@Immutable
enum class RatioCategory(val label: String) {
    LIQUIDITY("Liquidity"),
    SOLVENCY("Solvency"),
    RETURNS_ROI("Returns & ROI"),
    COVERAGE("Debt Coverage")
}

/**
 * Evaluation summary for a single Credit Monitoring Arrangement (CMA) / Bank Appraisal ratio
 * across the projection horizon against standard Indian MSME banking benchmarks.
 */
@Immutable
data class RatioMetricEvaluation(
    val id: String,
    val name: String,
    val shortLabel: String,
    val formattedAverage: String,
    val formattedRange: String,
    val averageValue: Double,
    val minValue: Double,
    val maxValue: Double,
    val benchmarkLabel: String,
    val targetThreshold: Double,
    val isHigherBetter: Boolean,
    val isRatioMultiplier: Boolean, // true => "1.85x", false => "12.4%"
    val status: RatioStatus,
    val statusNote: String,
    val yearlyValues: List<Double?>,
    val formula: String = "",
    val meaning: String = "",
    val whyItMatters: String = "",
    val category: RatioCategory = RatioCategory.COVERAGE
)

@Immutable
data class CmaHealthSummary(
    val evaluations: List<RatioMetricEvaluation>,
    val acceptableCount: Int,
    val totalApplicableCount: Int,
    val allAcceptable: Boolean
) {
    val healthScorePct: Int
        get() = if (totalApplicableCount > 0) {
            ((acceptableCount.toDouble() / totalApplicableCount) * 100.0).toInt()
        } else 100
}

/**
 * Comprehensive Bank Appraisal Ratio Analysis Summary packaging the four headline
 * bank-appraisal ratios (Current Ratio, Quick Ratio, Debt-Equity Ratio, ROI) together
 * with full yearly schedules, ROCE, ROE/RONW, Payback Period, and credit verdict.
 */
@Immutable
data class FinancialRatioAnalysisReport(
    val healthSummary: CmaHealthSummary,
    val currentRatio: RatioMetricEvaluation,
    val quickRatio: RatioMetricEvaluation,
    val debtEquityRatio: RatioMetricEvaluation,
    val roiMetric: RatioMetricEvaluation,
    val totalProjectInvestment: Double,
    val cumulativeNetProfit: Double,
    val cumulativeRoiPct: Double,
    val averageAnnualRoiPct: Double,
    val averageRocePct: Double,
    val averageRoePct: Double,
    val paybackPeriodYears: Double?,
    val yearlyQuickRatios: List<Double>,
    val yearlyRoiPct: List<Double>,
    val yearlyRocePct: List<Double>,
    val yearlyRoePct: List<Double>,
    val yearlyFacr: List<Double?>,
    val appraisalHeadline: String,
    val appraisalSummary: String
)

/**
 * Indian MSME banking benchmark norms & deterministic evaluator for CMA financial ratios.
 */
object CmaRatioBenchmarks {

    const val MIN_DSCR_IDEAL = 1.50
    const val MIN_DSCR_FLOOR = 1.25
    const val MIN_CURRENT_RATIO_FLOOR = 1.30
    const val MIN_CURRENT_RATIO = 1.33
    const val MAX_CURRENT_RATIO = 3.00
    const val MIN_QUICK_RATIO = 1.00
    const val MIN_QUICK_RATIO_FLOOR = 0.85
    const val MAX_DEBT_EQUITY_AVG = 2.00
    const val MAX_DEBT_EQUITY_PEAK = 2.50
    const val MAX_TOL_TNW_AVG = 3.00
    const val MAX_TOL_TNW_PEAK = 3.50
    const val MIN_ICR = 2.50
    const val MIN_NET_PROFIT_MARGIN_PCT = 5.0
    const val MIN_ROI_PCT = 15.0
    const val MAX_BREAK_EVEN_PCT = 70.0

    fun evaluate(report: ProjectReportOutput): CmaHealthSummary {
        val ratios = report.ratiosYears
        val bs = report.balanceSheetYears
        val pnl = report.pnlYears
        val metrics = mutableListOf<RatioMetricEvaluation>()

        // 1. DSCR (only applicable when Term Loan debt service exists)
        val avgDscr = report.averageDscr
        val dscrValues = ratios.map { it.dscr }
        val nonNullDscr = dscrValues.filterNotNull()
        if (avgDscr != null && nonNullDscr.isNotEmpty()) {
            val minDscr = nonNullDscr.min()
            val maxDscr = nonNullDscr.max()
            val ok = avgDscr >= MIN_DSCR_IDEAL && minDscr >= MIN_DSCR_FLOOR
            metrics.add(
                RatioMetricEvaluation(
                    id = "dscr",
                    name = "Debt-Service Coverage Ratio (DSCR)",
                    shortLabel = "DSCR",
                    formattedAverage = FormatUtils.formatRatio(avgDscr),
                    formattedRange = "${FormatUtils.formatRatio(minDscr)} – ${FormatUtils.formatRatio(maxDscr)}",
                    averageValue = avgDscr,
                    minValue = minDscr,
                    maxValue = maxDscr,
                    benchmarkLabel = "≥ 1.50x (Min 1.25x)",
                    targetThreshold = MIN_DSCR_IDEAL,
                    isHigherBetter = true,
                    isRatioMultiplier = true,
                    status = if (ok) RatioStatus.ACCEPTABLE else RatioStatus.REVIEW,
                    statusNote = if (ok) "Comfortable Term Loan repayment cushion" else "Below 1.50x banking comfort threshold",
                    yearlyValues = dscrValues,
                    formula = "(PAT + Depreciation + Term Loan Interest) ÷ (Term Loan Principal + Interest)",
                    meaning = "Measures how many times your business's annual cash earnings can cover its scheduled term loan principal and interest payments.",
                    whyItMatters = "Banks treat DSCR as the primary repayment safety check. An average DSCR of 1.50x or higher shows you generate at least 50% more cash than needed for EMIs, protecting repayment even if revenue temporarily dips.",
                    category = RatioCategory.COVERAGE
                )
            )
        }

        // 2. Current Ratio (strictly above 1.30x and below 3.00x; ideal MSME norm 1.33x – 3.00x)
        val crValues = ratios.map { it.currentRatio }
        val minCr = crValues.minOrNull() ?: 0.0
        val maxCr = crValues.maxOrNull() ?: 0.0
        val avgCr = report.averageCurrentRatio
        val crOk = minCr > MIN_CURRENT_RATIO_FLOOR && maxCr < MAX_CURRENT_RATIO && avgCr >= MIN_CURRENT_RATIO
        val crNote = when {
            crOk -> "Optimal liquidity band (> 1.30x and < 3.00x)"
            minCr <= MIN_CURRENT_RATIO_FLOOR -> "Year-level liquidity dips to or below 1.30x floor"
            maxCr >= MAX_CURRENT_RATIO -> "Idle current assets push ratio to 3.00x or above"
            else -> "Average liquidity dips below 1.33x MSME norm"
        }
        metrics.add(
            RatioMetricEvaluation(
                id = "current_ratio",
                name = "Current Ratio (Liquidity)",
                shortLabel = "Current Ratio",
                formattedAverage = FormatUtils.formatRatio(avgCr),
                formattedRange = "${FormatUtils.formatRatio(minCr)} – ${FormatUtils.formatRatio(maxCr)}",
                averageValue = avgCr,
                minValue = minCr,
                maxValue = maxCr,
                benchmarkLabel = "1.33x – 3.00x (MSME Norm)",
                targetThreshold = MIN_CURRENT_RATIO,
                isHigherBetter = true,
                isRatioMultiplier = true,
                status = if (crOk) RatioStatus.ACCEPTABLE else RatioStatus.REVIEW,
                statusNote = crNote,
                yearlyValues = crValues,
                formula = "Total Current Assets ÷ Total Current Liabilities",
                meaning = "Shows whether short-term assets (cash, stock, receivables) comfortably cover short-term obligations (creditors, OD/CC, dues) without trapping excess idle capital.",
                whyItMatters = "Indian MSME banking norms prefer Current Ratio strictly above 1.30x (typically ≥ 1.33x) for liquidity safety and below 3.00x to confirm working capital is efficiently deployed rather than sitting idle.",
                category = RatioCategory.LIQUIDITY
            )
        )

        // 3. Quick Ratio / Acid-Test Ratio ((Current Assets - Inventory) / Current Liabilities)
        val qrValues = bs.map { yrBs ->
            if (yrBs.totalCurrentLiabilities > 0.0) {
                max(0.0, yrBs.totalCurrentAssets - yrBs.inventory) / yrBs.totalCurrentLiabilities
            } else 0.0
        }
        val avgQr = if (qrValues.isNotEmpty()) qrValues.average() else 0.0
        val minQr = qrValues.minOrNull() ?: 0.0
        val maxQr = qrValues.maxOrNull() ?: 0.0
        val qrOk = avgQr >= MIN_QUICK_RATIO && minQr >= MIN_QUICK_RATIO_FLOOR
        metrics.add(
            RatioMetricEvaluation(
                id = "quick_ratio",
                name = "Quick / Acid-Test Ratio",
                shortLabel = "Quick Ratio",
                formattedAverage = FormatUtils.formatRatio(avgQr),
                formattedRange = "${FormatUtils.formatRatio(minQr)} – ${FormatUtils.formatRatio(maxQr)}",
                averageValue = avgQr,
                minValue = minQr,
                maxValue = maxQr,
                benchmarkLabel = "≥ 1.00x (Acid-Test Norm)",
                targetThreshold = MIN_QUICK_RATIO,
                isHigherBetter = true,
                isRatioMultiplier = true,
                status = if (qrOk) RatioStatus.ACCEPTABLE else RatioStatus.REVIEW,
                statusNote = if (qrOk) "Strong immediate liquidity without relying on stock sale" else "Tight immediate liquidity (below 1.00x acid-test norm)",
                yearlyValues = qrValues,
                formula = "(Total Current Assets − Inventory) ÷ Total Current Liabilities",
                meaning = "Tests whether the enterprise can pay off all near-term liabilities using only liquid assets (cash, bank balance, and receivables) without liquidating inventory.",
                whyItMatters = "Credit officers check Quick Ratio alongside Current Ratio to ensure working capital is not overly locked up in slow-moving stock. A ratio of 1.00x or higher confirms resilient short-term cash coverage.",
                category = RatioCategory.LIQUIDITY
            )
        )

        // 4. Debt-Equity Ratio (Term Debt / TNW)
        val deValues = ratios.map { it.debtEquityRatio }
        val minDe = deValues.minOrNull() ?: 0.0
        val maxDe = deValues.maxOrNull() ?: 0.0
        val avgDe = report.averageDebtEquity
        val deOk = avgDe <= MAX_DEBT_EQUITY_AVG && maxDe <= MAX_DEBT_EQUITY_PEAK
        metrics.add(
            RatioMetricEvaluation(
                id = "debt_equity",
                name = "Debt-Equity Ratio (Term Debt / TNW)",
                shortLabel = "Debt / Equity",
                formattedAverage = FormatUtils.formatRatio(avgDe),
                formattedRange = "${FormatUtils.formatRatio(minDe)} – ${FormatUtils.formatRatio(maxDe)}",
                averageValue = avgDe,
                minValue = minDe,
                maxValue = maxDe,
                benchmarkLabel = "≤ 2.00x (Peak ≤ 2.50x)",
                targetThreshold = MAX_DEBT_EQUITY_AVG,
                isHigherBetter = false,
                isRatioMultiplier = true,
                status = if (deOk) RatioStatus.ACCEPTABLE else RatioStatus.REVIEW,
                statusNote = if (deOk) "Balanced capital structure & steady deleveraging" else "Elevated term debt relative to promoter equity",
                yearlyValues = deValues,
                formula = "Long-Term Debt ÷ Tangible Net Worth (TNW)",
                meaning = "Compares long-term borrowed funds against the promoter's own invested capital and accumulated reserves in the business.",
                whyItMatters = "Lenders prefer a ratio of 2.00x or lower to confirm the promoter has meaningful financial stake in the venture and that fixed long-term debt is proportionate to equity.",
                category = RatioCategory.SOLVENCY
            )
        )

        // 5. TOL / TNW Ratio
        val tolValues = ratios.map { it.tolToTnwRatio }
        val minTol = tolValues.minOrNull() ?: 0.0
        val maxTol = tolValues.maxOrNull() ?: 0.0
        val avgTol = report.averageTolTnw
        val tolOk = avgTol <= MAX_TOL_TNW_AVG && maxTol <= MAX_TOL_TNW_PEAK
        metrics.add(
            RatioMetricEvaluation(
                id = "tol_tnw",
                name = "TOL / TNW (Total Leverage)",
                shortLabel = "TOL / TNW",
                formattedAverage = FormatUtils.formatRatio(avgTol),
                formattedRange = "${FormatUtils.formatRatio(minTol)} – ${FormatUtils.formatRatio(maxTol)}",
                averageValue = avgTol,
                minValue = minTol,
                maxValue = maxTol,
                benchmarkLabel = "≤ 3.00x (Peak ≤ 3.50x)",
                targetThreshold = MAX_TOL_TNW_AVG,
                isHigherBetter = false,
                isRatioMultiplier = true,
                status = if (tolOk) RatioStatus.ACCEPTABLE else RatioStatus.REVIEW,
                statusNote = if (tolOk) "Total outside liabilities well within banking ceiling" else "Total leverage exceeds 3.00x banking norm",
                yearlyValues = tolValues,
                formula = "Total Outside Liabilities ÷ Tangible Net Worth (TNW)",
                meaning = "Measures all external liabilities—including term loans, working capital limits, and trade creditors—against the business's net worth.",
                whyItMatters = "Credit appraisal teams track TOL/TNW (generally capped at 3.00x) to assess overall solvency risk and ensure the business is not overly reliant on external creditors.",
                category = RatioCategory.SOLVENCY
            )
        )

        // 6. Return on Investment (ROI % of Total Project Cost)
        val totalProjectCost = report.projectCost.totalProjectCost
            .takeIf { it > 0.0 }
            ?: report.openingBalanceSheet.totalAssets.coerceAtLeast(1.0)
        val roiValues = pnl.map { yrPnl ->
            (yrPnl.profitAfterTax / totalProjectCost) * 100.0
        }
        val avgRoi = if (roiValues.isNotEmpty()) roiValues.average() else 0.0
        val minRoi = roiValues.minOrNull() ?: 0.0
        val maxRoi = roiValues.maxOrNull() ?: 0.0
        val roiOk = avgRoi >= MIN_ROI_PCT && minRoi > 0.0
        metrics.add(
            RatioMetricEvaluation(
                id = "roi",
                name = "Return on Investment (ROI %)",
                shortLabel = "ROI (%)",
                formattedAverage = FormatUtils.formatPercent(avgRoi, 1),
                formattedRange = "${FormatUtils.formatPercent(minRoi, 1)} – ${FormatUtils.formatPercent(maxRoi, 1)}",
                averageValue = avgRoi,
                minValue = minRoi,
                maxValue = maxRoi,
                benchmarkLabel = "≥ 15.0% p.a. (Viability)",
                targetThreshold = MIN_ROI_PCT,
                isHigherBetter = true,
                isRatioMultiplier = false,
                status = if (roiOk) RatioStatus.ACCEPTABLE else RatioStatus.REVIEW,
                statusNote = if (roiOk) "Strong capital productivity & project payback" else "Modest return on total project outlay (< 15% p.a.)",
                yearlyValues = roiValues,
                formula = "(Annual Profit After Tax ÷ Total Project Cost) × 100",
                meaning = "Measures the annual net profit generated for every ₹100 of total project capital invested (fixed assets + working capital outlay).",
                whyItMatters = "Banks verify ROI exceeds borrowing cost with comfortable headroom (typically ≥ 15% p.a.) to confirm the venture creates real economic value and recovers capital well inside the loan tenure.",
                category = RatioCategory.RETURNS_ROI
            )
        )

        // 7. Interest Coverage Ratio (ICR)
        val icrValues = ratios.map { it.interestCoverageRatio }
        val nonNullIcr = icrValues.filterNotNull()
        if (nonNullIcr.isNotEmpty()) {
            val avgIcr = nonNullIcr.average()
            val minIcr = nonNullIcr.min()
            val maxIcr = nonNullIcr.max()
            val icrOk = minIcr >= MIN_ICR
            metrics.add(
                RatioMetricEvaluation(
                    id = "icr",
                    name = "Interest Coverage Ratio (ICR)",
                    shortLabel = "ICR",
                    formattedAverage = FormatUtils.formatRatio(avgIcr),
                    formattedRange = "${FormatUtils.formatRatio(minIcr)} – ${FormatUtils.formatRatio(maxIcr)}",
                    averageValue = avgIcr,
                    minValue = minIcr,
                    maxValue = maxIcr,
                    benchmarkLabel = "≥ 2.50x (EBIT / Int)",
                    targetThreshold = MIN_ICR,
                    isHigherBetter = true,
                    isRatioMultiplier = true,
                    status = if (icrOk) RatioStatus.ACCEPTABLE else RatioStatus.REVIEW,
                    statusNote = if (icrOk) "Operating profit comfortably services interest" else "Interest servicing headroom is tight",
                    yearlyValues = icrValues,
                    formula = "Operating Profit (EBIT) ÷ Total Annual Interest",
                    meaning = "Indicates how many times your operating profit before interest and tax can pay the yearly interest cost across all loan facilities.",
                    whyItMatters = "Especially vital for OD/CC and working capital limits, banks look for an ICR of at least 2.50x to verify core earnings easily absorb interest charges without straining cash flow.",
                    category = RatioCategory.COVERAGE
                )
            )
        }

        // 8. Net Profit Margin (PAT %)
        val npmValues = ratios.map { it.netProfitMarginPct }
        val avgNpm = if (npmValues.isNotEmpty()) npmValues.average() else 0.0
        val minNpm = npmValues.minOrNull() ?: 0.0
        val maxNpm = npmValues.maxOrNull() ?: 0.0
        val npmOk = minNpm >= MIN_NET_PROFIT_MARGIN_PCT
        metrics.add(
            RatioMetricEvaluation(
                id = "net_profit_margin",
                name = "Net Profit Margin (PAT %)",
                shortLabel = "Net Margin",
                formattedAverage = FormatUtils.formatPercent(avgNpm),
                formattedRange = "${FormatUtils.formatPercent(minNpm)} – ${FormatUtils.formatPercent(maxNpm)}",
                averageValue = avgNpm,
                minValue = minNpm,
                maxValue = maxNpm,
                benchmarkLabel = "≥ 5.0% (Sustainable)",
                targetThreshold = MIN_NET_PROFIT_MARGIN_PCT,
                isHigherBetter = true,
                isRatioMultiplier = false,
                status = if (npmOk) RatioStatus.ACCEPTABLE else RatioStatus.REVIEW,
                statusNote = if (npmOk) "Healthy bottom-line profitability across years" else "Thin net profit margin (< 5.0%)",
                yearlyValues = npmValues,
                formula = "(Profit After Tax ÷ Gross Sales) × 100",
                meaning = "Shows what percentage of total revenue remains as net bottom-line profit after paying all operating expenses, depreciation, interest, and income tax.",
                whyItMatters = "A steady net margin of 5% or higher proves commercial viability and cost control, enabling retained profits to grow your net worth and steadily reduce leverage over the loan tenure.",
                category = RatioCategory.RETURNS_ROI
            )
        )

        // 9. Break-Even Point (BEP %)
        val bepValues = ratios.map { it.breakEvenPct }
        val avgBep = if (bepValues.isNotEmpty()) bepValues.average() else 0.0
        val minBep = bepValues.minOrNull() ?: 0.0
        val maxBep = bepValues.maxOrNull() ?: 0.0
        val bepOk = maxBep <= MAX_BREAK_EVEN_PCT && minBep > 0.0
        metrics.add(
            RatioMetricEvaluation(
                id = "break_even",
                name = "Break-Even Point (BEP %)",
                shortLabel = "Break-Even",
                formattedAverage = FormatUtils.formatPercent(avgBep),
                formattedRange = "${FormatUtils.formatPercent(minBep)} – ${FormatUtils.formatPercent(maxBep)}",
                averageValue = avgBep,
                minValue = minBep,
                maxValue = maxBep,
                benchmarkLabel = "≤ 70.0% of Sales",
                targetThreshold = MAX_BREAK_EVEN_PCT,
                isHigherBetter = false,
                isRatioMultiplier = false,
                status = if (bepOk) RatioStatus.ACCEPTABLE else RatioStatus.REVIEW,
                statusNote = if (bepOk) "Ample margin of safety above break-even" else "High fixed-cost break-even threshold (> 70%)",
                yearlyValues = bepValues,
                formula = "(Fixed Costs ÷ Contribution Margin) × 100",
                meaning = "Shows the minimum percentage of projected sales needed to cover all fixed and variable costs so the business neither makes a profit nor incurs a loss.",
                whyItMatters = "A break-even level at or below 70% leaves a healthy margin of safety, reassuring banks that the business stays profitable and meets EMIs even if sales fall short of projections.",
                category = RatioCategory.COVERAGE
            )
        )

        val acceptableCount = metrics.count { it.status == RatioStatus.ACCEPTABLE }
        return CmaHealthSummary(
            evaluations = metrics,
            acceptableCount = acceptableCount,
            totalApplicableCount = metrics.size,
            allAcceptable = acceptableCount == metrics.size
        )
    }

    /**
     * Builds the full Bank Appraisal Financial Ratio Analysis Report featuring
     * Current Ratio, Quick Ratio, Debt-Equity Ratio, ROI, ROCE, ROE, FACR, and Payback Period.
     */
    fun buildComprehensiveAnalysis(
        report: ProjectReportOutput,
        precomputedHealth: CmaHealthSummary? = null
    ): FinancialRatioAnalysisReport {
        val health = precomputedHealth ?: evaluate(report)
        val byId = health.evaluations.associateBy { it.id }

        val bs = report.balanceSheetYears
        val pnl = report.pnlYears
        val totalInvestment = report.projectCost.totalProjectCost
            .takeIf { it > 0.0 }
            ?: report.openingBalanceSheet.totalAssets.coerceAtLeast(1.0)

        val yearlyQuick = bs.map { yr ->
            if (yr.totalCurrentLiabilities > 0.0) {
                max(0.0, yr.totalCurrentAssets - yr.inventory) / yr.totalCurrentLiabilities
            } else 0.0
        }
        val yearlyRoi = pnl.map { yr ->
            (yr.profitAfterTax / totalInvestment) * 100.0
        }
        val yearlyRoce = bs.indices.map { i ->
            val capEmp = bs[i].netWorth + bs[i].totalTermLiabilities
            if (capEmp > 0.0) (pnl[i].ebit / capEmp) * 100.0 else 0.0
        }
        val yearlyRoe = bs.indices.map { i ->
            val tnw = bs[i].netWorth
            if (tnw > 0.0) (pnl[i].profitAfterTax / tnw) * 100.0 else 0.0
        }
        val yearlyFacr = bs.map { yr ->
            if (yr.totalTermLiabilities > 0.0) yr.netFixedAssets / yr.totalTermLiabilities else null
        }

        val cumulativePat = pnl.sumOf { it.profitAfterTax }
        val cumulativeRoiPct = (cumulativePat / totalInvestment) * 100.0
        val avgAnnualRoi = if (yearlyRoi.isNotEmpty()) yearlyRoi.average() else 0.0
        val avgRoce = if (yearlyRoce.isNotEmpty()) yearlyRoce.average() else 0.0
        val avgRoe = if (yearlyRoe.isNotEmpty()) yearlyRoe.average() else 0.0

        // Simple Payback Period using annual cash accruals (PAT + Depreciation)
        val avgAnnualCashAccrual = if (pnl.isNotEmpty()) {
            pnl.sumOf { it.profitAfterTax + it.depreciation } / pnl.size
        } else 0.0
        val paybackYears = if (avgAnnualCashAccrual > 0.0) {
            (totalInvestment / avgAnnualCashAccrual).coerceIn(0.1, 25.0)
        } else null

        val crEval = byId.getValue("current_ratio")
        val qrEval = byId.getValue("quick_ratio")
        val deEval = byId.getValue("debt_equity")
        val roiEval = byId.getValue("roi")

        val corePassing = listOf(crEval, qrEval, deEval, roiEval).count { it.status == RatioStatus.ACCEPTABLE }
        val headline = when {
            health.allAcceptable -> "Bank-Ready Ratio Profile (${health.acceptableCount}/${health.totalApplicableCount} Norms Met • ${health.healthScorePct}%)"
            corePassing == 4 -> "Core Liquidity, Leverage & ROI Healthy (${health.acceptableCount}/${health.totalApplicableCount} Overall)"
            corePassing >= 3 -> "Broadly Viable — Review Flagged Credit Norms (${health.acceptableCount}/${health.totalApplicableCount})"
            else -> "Ratio Strengthening Advised Prior to Bank Appraisal (${health.acceptableCount}/${health.totalApplicableCount})"
        }

        val paybackStr = paybackYears?.let { "${FormatUtils.formatDecimal(it)} years" } ?: "N/A"
        val summary = buildString {
            append("Liquidity stands at ${crEval.formattedAverage} Current Ratio and ${qrEval.formattedAverage} Quick Ratio; ")
            append("capital leverage averages ${deEval.formattedAverage} Debt-Equity; ")
            append("and Return on Investment (ROI) averages ${roiEval.formattedAverage} p.a. ")
            append("(${FormatUtils.formatPercent(cumulativeRoiPct, 1)} cumulative over ${report.projectionYears} years, ")
            append("estimated cash payback in $paybackStr).")
        }

        return FinancialRatioAnalysisReport(
            healthSummary = health,
            currentRatio = crEval,
            quickRatio = qrEval,
            debtEquityRatio = deEval,
            roiMetric = roiEval,
            totalProjectInvestment = totalInvestment,
            cumulativeNetProfit = cumulativePat,
            cumulativeRoiPct = cumulativeRoiPct,
            averageAnnualRoiPct = avgAnnualRoi,
            averageRocePct = avgRoce,
            averageRoePct = avgRoe,
            paybackPeriodYears = paybackYears,
            yearlyQuickRatios = yearlyQuick,
            yearlyRoiPct = yearlyRoi,
            yearlyRocePct = yearlyRoce,
            yearlyRoePct = yearlyRoe,
            yearlyFacr = yearlyFacr,
            appraisalHeadline = headline,
            appraisalSummary = summary
        )
    }
}
