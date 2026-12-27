package com.example.engine

import androidx.compose.runtime.Immutable
import com.example.model.ProjectReportOutput
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round

@Immutable
enum class SensitivityStatusBand(
    val label: String,
    val isBankable: Boolean
) {
    RESILIENT("Highly Resilient", true),
    BANKABLE("Bankable", true),
    WATCHLIST("Borderline", false),
    STRESSED("High Risk", false)
}

@Immutable
data class YearlySensitivityPoint(
    val year: Int,
    val baseSales: Double,
    val stressedSales: Double,
    val breakEvenSales: Double,
    val breakEvenPctOfSales: Double,
    val marginOfSafetyPct: Double,
    val stressedPat: Double,
    val stressedCfads: Double,
    val totalDebtService: Double,
    val cashFlowDscr: Double?,
    val accrualDscr: Double?,
    val basePat: Double = stressedPat,
    val baseInterest: Double = 0.0,
    val stressedInterest: Double = baseInterest,
    val baseCashFlowDscr: Double? = cashFlowDscr
)

@Immutable
data class SensitivityScenarioResult(
    val label: String,
    val growthDeltaPct: Double,
    val effectiveAnnualGrowthPct: Double,
    val isBaseCase: Boolean,
    val year1Sales: Double,
    val year5Sales: Double,
    val fiveYearTotalSales: Double,
    val averageBreakEvenPct: Double,
    val year1BreakEvenPct: Double,
    val averageMarginOfSafetyPct: Double,
    val overallCashFlowDscr: Double?,
    val minCashFlowDscr: Double?,
    val averageAccrualDscr: Double?,
    val deltaBreakEvenVsBasePct: Double,
    val deltaDscrVsBase: Double?,
    val statusBand: SensitivityStatusBand,
    val yearlyPoints: List<YearlySensitivityPoint>,
    val interestRateDeltaPct: Double = 0.0,
    val effectiveTermLoanRatePct: Double = 0.0,
    val effectiveOdRatePct: Double = 0.0,
    val year1NetProfit: Double = yearlyPoints.firstOrNull()?.stressedPat ?: 0.0,
    val lastYearNetProfit: Double = yearlyPoints.lastOrNull()?.stressedPat ?: 0.0,
    val totalNetProfit: Double = yearlyPoints.sumOf { it.stressedPat },
    val baseTotalNetProfit: Double = yearlyPoints.sumOf { it.basePat },
    val deltaNetProfitVsBase: Double = totalNetProfit - baseTotalNetProfit,
    val deltaNetProfitPct: Double = if (abs(baseTotalNetProfit) > 1.0) {
        ((totalNetProfit - baseTotalNetProfit) / abs(baseTotalNetProfit)) * 100.0
    } else 0.0,
    val totalInterestOutflow: Double = yearlyPoints.sumOf { it.stressedInterest },
    val deltaInterestVsBase: Double = totalInterestOutflow - yearlyPoints.sumOf { it.baseInterest }
)

@Immutable
data class TwoWaySensitivityMatrix(
    val growthDeltasPct: List<Double>,
    val rateDeltasPct: List<Double>,
    val cells: List<List<SensitivityScenarioResult>>,
    val maxSafeRateHikePct: Double
)

@Immutable
data class SensitivityAnalysisReport(
    val baseAnnualGrowthPct: Double,
    val baseScenario: SensitivityScenarioResult,
    val standardScenarios: List<SensitivityScenarioResult>,
    val downsideTolerancePct: Double,
    val summaryHeadline: String,
    val bankerVerdict: String,
    val isOdCcOnly: Boolean,
    val baseTermLoanRatePct: Double = 0.0,
    val baseOdRatePct: Double = 0.0,
    val maxSafeRateHikePct: Double = 0.0,
    internal val cachedBaseBep: BreakEvenReport? = null,
    internal val cachedBaseDscr: DscrCashFlowReport? = null
)

/**
 * Deterministic Two-Factor Sensitivity Analysis Engine (Sales Growth x Interest Rate).
 *
 * Tests how shifts in annual sales growth (e.g., -15% to +15% p.a.) and borrowing interest rates
 * (e.g., -3.0% to +5.0% p.a. / -300 bps to +500 bps) impact:
 * - Cash-Flow DSCR & Accrual DSCR
 * - Annual & Cumulative Net Profit (PAT)
 * - Interest Outflow & Tax Shield
 * - Break-Even Point (%) & Margin of Safety (%)
 *
 * Uses the exact same Term Loan amortization schedule (including moratorium and PMEGP/CMEGP
 * subsidy lock-in offsets) and OD/CC utilization math as [FinancialProjectionCalculator].
 */
object SensitivityAnalysisCalculator {

    const val BANKABLE_DSCR_FLOOR = 1.25
    const val BANKABLE_DSCR_TARGET = 1.50
    const val SAFE_BEP_CEILING_PCT = 85.0

    val STANDARD_DELTAS: List<Pair<String, Double>> = listOf(
        "Severe Stress" to -15.0,
        "Downside" to -10.0,
        "Mild Slowdown" to -5.0,
        "Base Case" to 0.0,
        "Moderate Upside" to 5.0,
        "High Growth" to 10.0,
        "Strong Upside" to 15.0
    )

    val MATRIX_GROWTH_DELTAS: List<Double> = listOf(-10.0, -5.0, 0.0, 5.0, 10.0)
    val MATRIX_RATE_DELTAS: List<Double> = listOf(-2.0, -1.0, 0.0, 1.0, 2.0)

    fun analyze(
        report: ProjectReportOutput,
        precomputedBep: BreakEvenReport? = null,
        precomputedDscr: DscrCashFlowReport? = null
    ): SensitivityAnalysisReport {
        val baseBep = precomputedBep ?: BreakEvenCalculator.calculate(report)
        val baseDscr = precomputedDscr ?: DscrCashFlowCalculator.calculate(report)
        val baseGrowth = report.input.annualSalesPriceGrowthPct

        val baseScenario = evaluateInternal(
            report = report,
            baseBep = baseBep,
            baseDscr = baseDscr,
            label = "Base Case",
            growthDeltaPct = 0.0,
            interestRateDeltaPct = 0.0,
            baseRef = null
        )

        val scenarios = STANDARD_DELTAS.map { (label, delta) ->
            if (delta == 0.0) {
                baseScenario
            } else {
                evaluateInternal(
                    report = report,
                    baseBep = baseBep,
                    baseDscr = baseDscr,
                    label = label,
                    growthDeltaPct = delta,
                    interestRateDeltaPct = 0.0,
                    baseRef = baseScenario
                )
            }
        }

        // 1. Downside sales growth tolerance via binary search over 0.5%..25.0%
        var lo = 1
        var hi = 50
        var bestStep = 0
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val probe = mid * 0.5
            val tested = evaluateInternal(
                report = report,
                baseBep = baseBep,
                baseDscr = baseDscr,
                label = "Probe",
                growthDeltaPct = -probe,
                interestRateDeltaPct = 0.0,
                baseRef = baseScenario
            )
            val dscrOk = (tested.overallCashFlowDscr ?: Double.MAX_VALUE) >= BANKABLE_DSCR_FLOOR
            val bepOk = tested.averageBreakEvenPct <= SAFE_BEP_CEILING_PCT
            if (dscrOk && bepOk) {
                bestStep = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        val maxSafeDrop = bestStep * 0.5

        // 2. Max safe interest rate hike via binary search over +0.25%..+10.0% (40 steps -> <= 6 probes)
        val maxSafeRateHike = computeMaxSafeRateHikePct(
            report = report,
            baseBep = baseBep,
            baseDscr = baseDscr,
            baseRef = baseScenario
        )

        val downside10 = scenarios.firstOrNull { it.growthDeltaPct == -10.0 } ?: baseScenario
        val rateHike200 = evaluateInternal(
            report = report,
            baseBep = baseBep,
            baseDscr = baseDscr,
            label = "Rate +2%",
            growthDeltaPct = 0.0,
            interestRateDeltaPct = 2.0,
            baseRef = baseScenario
        )

        val headline = when {
            maxSafeDrop >= 10.0 && maxSafeRateHike >= 3.0 ->
                "Strong Cushion (Survives -${FormatUtils.formatPercent(maxSafeDrop, 1)} sales & +${FormatUtils.formatPercent(maxSafeRateHike, 1)} rate)"
            maxSafeDrop >= 5.0 ->
                "Moderate Cushion (Bankable to -${FormatUtils.formatPercent(maxSafeDrop, 1)} sales / +${FormatUtils.formatPercent(maxSafeRateHike, 1)} rate)"
            maxSafeDrop > 0.0 ->
                "Tight Sensitivity Buffer (Cushion: -${FormatUtils.formatPercent(maxSafeDrop, 1)} sales, +${FormatUtils.formatPercent(maxSafeRateHike, 1)} rate)"
            else ->
                "Vulnerable Under Base Case — Strengthen Margin or Reduce Debt"
        }

        val dscrDown10Text = downside10.overallCashFlowDscr?.let { FormatUtils.formatRatio(it) } ?: "N/A"
        val dscrRate2Text = rateHike200.overallCashFlowDscr?.let { FormatUtils.formatRatio(it) } ?: "N/A"
        val patRate2DeltaText = FormatUtils.formatInrCompact(rateHike200.deltaNetProfitVsBase)

        val verdict = buildString {
            append("Under a -10% p.a. sales growth slowdown, Cash-Flow DSCR moves to ")
            append(dscrDown10Text)
            append(" (Avg BEP ")
            append(FormatUtils.formatPercent(downside10.averageBreakEvenPct, 1))
            append("). Under a +2.0% (+200 bps) interest rate hike, DSCR moves to ")
            append(dscrRate2Text)
            append(" and cumulative Net Profit changes by ")
            append(patRate2DeltaText)
            append(". ")
            if (maxSafeDrop >= 5.0 && maxSafeRateHike >= 2.0) {
                append("Operating leverage and debt coverage remain comfortably within MSME bank stress norms.")
            } else {
                append("Consider extending loan tenure, lowering fixed overheads, or increasing promoter margin to widen the credit safety cushion.")
            }
        }

        return SensitivityAnalysisReport(
            baseAnnualGrowthPct = baseGrowth,
            baseScenario = baseScenario,
            standardScenarios = scenarios,
            downsideTolerancePct = maxSafeDrop,
            summaryHeadline = headline,
            bankerVerdict = verdict,
            isOdCcOnly = baseDscr.isOdCcOnlyFacility,
            baseTermLoanRatePct = report.effectiveTermLoanRate,
            baseOdRatePct = report.effectiveOdRate,
            maxSafeRateHikePct = maxSafeRateHike,
            cachedBaseBep = baseBep,
            cachedBaseDscr = baseDscr
        )
    }

    /**
     * Evaluates an arbitrary interactive revenue growth delta (backward-compatible single-factor helper).
     */
    fun evaluateCustomDelta(
        report: ProjectReportOutput,
        growthDeltaPct: Double,
        baseReport: SensitivityAnalysisReport? = null
    ): SensitivityScenarioResult = evaluateCombinedScenario(
        report = report,
        growthDeltaPct = growthDeltaPct,
        interestRateDeltaPct = 0.0,
        baseReport = baseReport
    )

    /**
     * Evaluates any interactive combination of Sales Growth shift (-25%..+25% p.a.)
     * and Interest Rate shift (-5%..+8% p.a.) in real time.
     */
    fun evaluateCombinedScenario(
        report: ProjectReportOutput,
        growthDeltaPct: Double,
        interestRateDeltaPct: Double,
        baseReport: SensitivityAnalysisReport? = null,
        customLabel: String? = null
    ): SensitivityScenarioResult {
        val clampedGrowth = growthDeltaPct.coerceIn(-25.0, 25.0)
        val clampedRate = interestRateDeltaPct.coerceIn(-5.0, 8.0)
        val isZeroShift = abs(clampedGrowth) < 0.001 && abs(clampedRate) < 0.001
        if (isZeroShift && baseReport != null) return baseReport.baseScenario

        val baseBep = baseReport?.cachedBaseBep ?: BreakEvenCalculator.calculate(report)
        val baseDscr = baseReport?.cachedBaseDscr ?: DscrCashFlowCalculator.calculate(report)
        val baseRef = baseReport?.baseScenario ?: evaluateInternal(
            report = report,
            baseBep = baseBep,
            baseDscr = baseDscr,
            label = "Base Case",
            growthDeltaPct = 0.0,
            interestRateDeltaPct = 0.0,
            baseRef = null
        )
        if (isZeroShift) return baseRef

        val label = customLabel ?: buildScenarioLabel(clampedGrowth, clampedRate)
        return evaluateInternal(
            report = report,
            baseBep = baseBep,
            baseDscr = baseDscr,
            label = label,
            growthDeltaPct = clampedGrowth,
            interestRateDeltaPct = clampedRate,
            baseRef = baseRef
        )
    }

    /**
     * Builds the 5x5 Two-Way Sensitivity Matrix (Sales Growth Delta x Interest Rate Delta)
     * evaluating DSCR and Net Profit across all 25 combinations.
     */
    fun buildTwoWayMatrix(
        report: ProjectReportOutput,
        baseReport: SensitivityAnalysisReport? = null,
        growthDeltas: List<Double> = MATRIX_GROWTH_DELTAS,
        rateDeltas: List<Double> = MATRIX_RATE_DELTAS
    ): TwoWaySensitivityMatrix {
        val resolvedBase = baseReport ?: analyze(report)
        val baseBep = resolvedBase.cachedBaseBep ?: BreakEvenCalculator.calculate(report)
        val baseDscr = resolvedBase.cachedBaseDscr ?: DscrCashFlowCalculator.calculate(report)

        val cells = growthDeltas.map { gDelta ->
            rateDeltas.map { rDelta ->
                if (abs(gDelta) < 0.001 && abs(rDelta) < 0.001) {
                    resolvedBase.baseScenario
                } else {
                    evaluateInternal(
                        report = report,
                        baseBep = baseBep,
                        baseDscr = baseDscr,
                        label = buildScenarioLabel(gDelta, rDelta),
                        growthDeltaPct = gDelta,
                        interestRateDeltaPct = rDelta,
                        baseRef = resolvedBase.baseScenario
                    )
                }
            }
        }

        return TwoWaySensitivityMatrix(
            growthDeltasPct = growthDeltas,
            rateDeltasPct = rateDeltas,
            cells = cells,
            maxSafeRateHikePct = resolvedBase.maxSafeRateHikePct
        )
    }

    private fun buildScenarioLabel(growthDeltaPct: Double, interestRateDeltaPct: Double): String {
        val parts = mutableListOf<String>()
        if (abs(growthDeltaPct) >= 0.001) {
            val gSign = if (growthDeltaPct > 0.0) "+" else ""
            parts.add("Sales $gSign${FormatUtils.formatPercent(growthDeltaPct, 1)}")
        }
        if (abs(interestRateDeltaPct) >= 0.001) {
            val rSign = if (interestRateDeltaPct > 0.0) "+" else ""
            parts.add("Rate $rSign${FormatUtils.formatPercent(interestRateDeltaPct, 2)}")
        }
        return if (parts.isEmpty()) "Base Case" else parts.joinToString(" • ")
    }

    private fun computeMaxSafeRateHikePct(
        report: ProjectReportOutput,
        baseBep: BreakEvenReport,
        baseDscr: DscrCashFlowReport,
        baseRef: SensitivityScenarioResult
    ): Double {
        // Check if base case itself is already below threshold
        val baseOk = (baseRef.overallCashFlowDscr ?: Double.MAX_VALUE) >= BANKABLE_DSCR_FLOOR &&
            baseRef.totalNetProfit > 0.0
        if (!baseOk) return 0.0

        var lo = 1
        var hi = 40 // 0.25% steps up to +10.00% (+1000 bps)
        var bestStep = 0
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val rateHike = mid * 0.25
            val tested = evaluateInternal(
                report = report,
                baseBep = baseBep,
                baseDscr = baseDscr,
                label = "RateProbe",
                growthDeltaPct = 0.0,
                interestRateDeltaPct = rateHike,
                baseRef = baseRef
            )
            val dscrOk = (tested.overallCashFlowDscr ?: Double.MAX_VALUE) >= BANKABLE_DSCR_FLOOR
            val patOk = tested.totalNetProfit > 0.0
            if (dscrOk && patOk) {
                bestStep = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return bestStep * 0.25
    }

    private fun computeStressedProposedTermLoanInterestByYear(
        report: ProjectReportOutput,
        stressedTlRatePct: Double,
        projectionYears: Int
    ): DoubleArray {
        val result = DoubleArray(projectionYears)
        val proposedTl = report.meansOfFinance.proposedTermLoan
        if (proposedTl <= 0.0) return result

        val input = report.input
        val tenureMonths = input.loanTenureYears.coerceIn(1, 10) * 12
        val moratoriumMonths = input.moratoriumMonths.coerceIn(0, max(0, tenureMonths - 12))
        val subsidy = report.subsidyBreakdown
        val subsidyOffset = if (subsidy != null && subsidy.subsidyAmount > 0.0) {
            min(subsidy.subsidyAmount, proposedTl)
        } else 0.0
        val subsidyLockInMonths = if (subsidy != null && subsidyOffset > 0.0) {
            subsidy.lockInYears.coerceIn(1, 5) * 12
        } else 0

        val monthlyRows = FinancialProjectionCalculator.computeMonthlyTermLoanSchedule(
            principal = proposedTl,
            annualRatePct = stressedTlRatePct,
            tenureMonths = tenureMonths,
            moratoriumMonths = moratoriumMonths,
            subsidyInterestOffset = subsidyOffset,
            subsidyLockInMonths = subsidyLockInMonths
        )
        for (row in monthlyRows) {
            val yrIdx = row.yearNumber - 1
            if (yrIdx in 0 until projectionYears) {
                result[yrIdx] += row.interestCharged
            }
        }
        for (i in result.indices) {
            result[i] = round(result[i])
        }
        return result
    }

    private fun evaluateInternal(
        report: ProjectReportOutput,
        baseBep: BreakEvenReport,
        baseDscr: DscrCashFlowReport,
        label: String,
        growthDeltaPct: Double,
        interestRateDeltaPct: Double,
        baseRef: SensitivityScenarioResult?
    ): SensitivityScenarioResult {
        val taxRate = report.input.taxRatePct.coerceIn(0.0, 40.0) / 100.0
        val isGrowthZero = abs(growthDeltaPct) < 0.001
        val isRateZero = abs(interestRateDeltaPct) < 0.001
        val isBase = isGrowthZero && isRateZero

        val effectiveGrowth = (report.input.annualSalesPriceGrowthPct + growthDeltaPct).coerceIn(-25.0, 45.0)
        val stressedTlRate = (report.effectiveTermLoanRate + interestRateDeltaPct).coerceIn(1.0, 36.0)
        val stressedOdRate = (report.effectiveOdRate + interestRateDeltaPct).coerceIn(1.0, 36.0)
        val projectionYears = report.pnlYears.size

        val stressedProposedTlInterestByYr = if (isRateZero) {
            null
        } else {
            computeStressedProposedTermLoanInterestByYear(
                report = report,
                stressedTlRatePct = stressedTlRate,
                projectionYears = projectionYears
            )
        }

        val proposedOdUtilized = report.meansOfFinance.assumedOdCcUtilized.coerceAtLeast(0.0)
        val stressedAnnualProposedOdInterest = if (isRateZero) {
            0.0
        } else {
            round(proposedOdUtilized * (stressedOdRate / 100.0))
        }

        val isOdCcOnly = baseDscr.isOdCcOnlyFacility

        var sumCfads = 0.0
        var sumDebtService = 0.0
        val accrualDscrs = mutableListOf<Double>()

        val yearlyPoints = report.pnlYears.indices.map { idx ->
            val pnl = report.pnlYears[idx]
            val loan = report.annualLoanSchedule[idx]
            val bepYr = baseBep.yearlyBreakdown[idx]
            val dscrYr = baseDscr.yearlyBreakdown[idx]
            val ratioYr = report.ratiosYears[idx]
            val yrNum = pnl.year

            // 1. Compounding annual revenue growth shock across Years 1..N
            val growthMultiplier = if (isGrowthZero) {
                1.0
            } else {
                (1.0 + (growthDeltaPct / 100.0)).coerceAtLeast(0.40).pow(yrNum)
            }
            val stressedSales = if (isGrowthZero) pnl.grossSales else round(pnl.grossSales * growthMultiplier)

            // 2. Variable costs scale proportionally with revenue; committed fixed costs stay anchored
            //    with modest 15% semi-variable flex on upside expansion
            val varCostRatio = if (pnl.grossSales > 0.0) {
                (bepYr.variableCosts / pnl.grossSales).coerceIn(0.0, 0.98)
            } else 0.0
            val stressedVarCosts = if (isGrowthZero) bepYr.variableCosts else round(stressedSales * varCostRatio)

            val upsideFlex = if (growthMultiplier > 1.0) 1.0 + (growthMultiplier - 1.0) * 0.15 else 1.0
            val stressedOpFixed = if (isGrowthZero) bepYr.operatingFixedCosts else round(bepYr.operatingFixedCosts * upsideFlex)

            // 3. Recompute Term Loan & OD/CC interest under stressed borrowing rate
            val stressedProposedTlInt = stressedProposedTlInterestByYr?.get(idx) ?: loan.termLoanInterest
            val stressedTotalTlInt = stressedProposedTlInt + loan.existingTlInterest
            val stressedTotalOdInt = if (isRateZero) {
                loan.totalOdInterest
            } else {
                stressedAnnualProposedOdInterest + loan.existingOdInterest
            }
            val stressedTotalInterest = stressedTotalTlInt + stressedTotalOdInt
            val deltaTlInterest = stressedTotalTlInt - loan.totalTermLoanInterest
            val deltaTotalInterest = stressedTotalInterest - pnl.totalInterest

            val stressedFixedCosts = stressedOpFixed + pnl.depreciation + stressedTotalInterest

            // 4. CVP Break-Even & Margin of Safety
            val contribution = stressedSales - stressedVarCosts
            val pvRatio = if (stressedSales > 0.0) contribution / stressedSales else 0.0
            val breakEvenSales = if (isBase) {
                bepYr.breakEvenSales
            } else if (pvRatio > 0.001) {
                round(stressedFixedCosts / pvRatio)
            } else {
                stressedSales * 2.0
            }
            val bepPct = if (isBase) {
                bepYr.breakEvenPctOfSales
            } else if (stressedSales > 0.0) {
                ((breakEvenSales / stressedSales) * 100.0).coerceIn(0.0, 200.0)
            } else {
                200.0
            }
            val marginOfSafetyPct = if (isBase) bepYr.marginOfSafetyPct else (100.0 - bepPct)

            // 5. Net Profit (PAT) with interest tax-shield discipline
            val stressedPbt = contribution - stressedFixedCosts
            val stressedTax = if (stressedPbt > 0.0) round(stressedPbt * taxRate) else 0.0
            val stressedPat = if (isBase) pnl.profitAfterTax else (stressedPbt - stressedTax)
            val deltaPat = stressedPat - pnl.profitAfterTax

            // 6. Cash Flow Available for Debt Service (CFADS) & Debt Service under stressed rate
            //    CFO changes by deltaPat; interest added back changes by deltaTlInterest (or deltaTotalInterest for OD-only)
            val interestAddBackDelta = if (isOdCcOnly) deltaTotalInterest else deltaTlInterest
            val stressedDebtService = if (isRateZero) {
                dscrYr.totalDebtService
            } else if (isOdCcOnly) {
                stressedTotalInterest
            } else {
                loan.totalTermLoanPrincipal + stressedTotalTlInt
            }
            val stressedCfads = if (isBase) {
                dscrYr.cashFlowAvailableForDebtService
            } else {
                round(dscrYr.cashFlowAvailableForDebtService + deltaPat + interestAddBackDelta)
            }

            val cfDscr = if (isBase) {
                dscrYr.cashFlowDscr
            } else if (stressedDebtService > 0.01) {
                stressedCfads / stressedDebtService
            } else null

            val accrualAddBack = if (isOdCcOnly) stressedTotalInterest else stressedTotalTlInt
            val accrualNum = stressedPat + pnl.depreciation + accrualAddBack
            val accDscr = if (isBase) {
                ratioYr.dscr
            } else if (stressedDebtService > 0.01) {
                accrualNum / stressedDebtService
            } else null

            sumCfads += stressedCfads
            sumDebtService += stressedDebtService
            if (accDscr != null) accrualDscrs.add(accDscr)

            YearlySensitivityPoint(
                year = yrNum,
                baseSales = pnl.grossSales,
                stressedSales = stressedSales,
                breakEvenSales = breakEvenSales,
                breakEvenPctOfSales = bepPct,
                marginOfSafetyPct = marginOfSafetyPct,
                stressedPat = stressedPat,
                stressedCfads = stressedCfads,
                totalDebtService = stressedDebtService,
                cashFlowDscr = cfDscr,
                accrualDscr = accDscr,
                basePat = pnl.profitAfterTax,
                baseInterest = pnl.totalInterest,
                stressedInterest = stressedTotalInterest,
                baseCashFlowDscr = dscrYr.cashFlowDscr
            )
        }

        val avgBepPct = if (isBase) baseBep.averageBreakEvenPct else yearlyPoints.map { it.breakEvenPctOfSales }.average()
        val avgMosPct = if (isBase) baseBep.averageMarginOfSafetyPct else yearlyPoints.map { it.marginOfSafetyPct }.average()
        val overallCfDscr = if (isBase) {
            baseDscr.overallCashFlowDscr
        } else if (sumDebtService > 0.01) {
            sumCfads / sumDebtService
        } else null
        val minCfDscr = yearlyPoints.mapNotNull { it.cashFlowDscr }.minOrNull()
        val avgAccrualDscr = if (isBase) {
            report.averageDscr
        } else if (accrualDscrs.isNotEmpty()) {
            accrualDscrs.average()
        } else null

        val totalNetProfit = yearlyPoints.sumOf { it.stressedPat }
        val baseTotalNetProfit = baseRef?.totalNetProfit ?: yearlyPoints.sumOf { it.basePat }
        val deltaNetProfit = totalNetProfit - baseTotalNetProfit
        val deltaNetProfitPct = if (abs(baseTotalNetProfit) > 1.0) {
            (deltaNetProfit / abs(baseTotalNetProfit)) * 100.0
        } else 0.0
        val totalInterestOutflow = yearlyPoints.sumOf { it.stressedInterest }
        val baseTotalInterest = yearlyPoints.sumOf { it.baseInterest }
        val deltaInterest = totalInterestOutflow - baseTotalInterest

        val statusBand = classifyStatus(overallCfDscr, avgBepPct, totalNetProfit)

        val deltaBep = if (baseRef != null) avgBepPct - baseRef.averageBreakEvenPct else 0.0
        val deltaDscr = if (baseRef?.overallCashFlowDscr != null && overallCfDscr != null) {
            overallCfDscr - baseRef.overallCashFlowDscr
        } else null

        return SensitivityScenarioResult(
            label = label,
            growthDeltaPct = growthDeltaPct,
            effectiveAnnualGrowthPct = effectiveGrowth,
            isBaseCase = isBase,
            year1Sales = yearlyPoints.firstOrNull()?.stressedSales ?: 0.0,
            year5Sales = yearlyPoints.lastOrNull()?.stressedSales ?: 0.0,
            fiveYearTotalSales = yearlyPoints.sumOf { it.stressedSales },
            averageBreakEvenPct = avgBepPct,
            year1BreakEvenPct = yearlyPoints.firstOrNull()?.breakEvenPctOfSales ?: 0.0,
            averageMarginOfSafetyPct = avgMosPct,
            overallCashFlowDscr = overallCfDscr,
            minCashFlowDscr = minCfDscr,
            averageAccrualDscr = avgAccrualDscr,
            deltaBreakEvenVsBasePct = deltaBep,
            deltaDscrVsBase = deltaDscr,
            statusBand = statusBand,
            yearlyPoints = yearlyPoints,
            interestRateDeltaPct = interestRateDeltaPct,
            effectiveTermLoanRatePct = stressedTlRate,
            effectiveOdRatePct = stressedOdRate,
            year1NetProfit = yearlyPoints.firstOrNull()?.stressedPat ?: 0.0,
            lastYearNetProfit = yearlyPoints.lastOrNull()?.stressedPat ?: 0.0,
            totalNetProfit = totalNetProfit,
            baseTotalNetProfit = baseTotalNetProfit,
            deltaNetProfitVsBase = deltaNetProfit,
            deltaNetProfitPct = deltaNetProfitPct,
            totalInterestOutflow = totalInterestOutflow,
            deltaInterestVsBase = deltaInterest
        )
    }

    private fun classifyStatus(
        overallDscr: Double?,
        avgBepPct: Double,
        totalNetProfit: Double
    ): SensitivityStatusBand {
        if (totalNetProfit <= 0.0) return SensitivityStatusBand.STRESSED
        val dscr = overallDscr ?: 2.0
        return when {
            dscr >= BANKABLE_DSCR_TARGET && avgBepPct <= 65.0 -> SensitivityStatusBand.RESILIENT
            dscr >= BANKABLE_DSCR_FLOOR && avgBepPct <= SAFE_BEP_CEILING_PCT -> SensitivityStatusBand.BANKABLE
            dscr >= 1.05 && avgBepPct <= 95.0 -> SensitivityStatusBand.WATCHLIST
            else -> SensitivityStatusBand.STRESSED
        }
    }
}
