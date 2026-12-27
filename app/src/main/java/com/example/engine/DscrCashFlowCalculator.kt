package com.example.engine

import androidx.compose.runtime.Immutable
import com.example.model.LoanScheduleYear
import com.example.model.ProjectReportOutput
import com.example.model.YearlyCashFlow
import kotlin.math.min

enum class DscrInterpretationBand(
    val badgeLabel: String,
    val isAcceptable: Boolean
) {
    STRONG("Strong Coverage", true),
    COMFORTABLE("Bankable", true),
    ADEQUATE("Acceptable Floor", true),
    TIGHT("Tight Coverage", false),
    DEFICIT("Shortfall Risk", false),
    NOT_APPLICABLE("No Term Debt", true)
}

@Immutable
data class YearlyCashFlowDscr(
    val year: Int,
    val operatingCashFlow: Double,
    val workingCapitalCashImpact: Double,
    val interestAddedBack: Double,
    val cashFlowAvailableForDebtService: Double,
    val totalDebtService: Double,
    val netSurplusAfterDebtService: Double,
    val cashFlowDscr: Double?
)

@Immutable
data class DscrCashFlowInterpretation(
    val band: DscrInterpretationBand,
    val headline: String,
    val summary: String,
    val bankPerspective: String,
    val recommendation: String
)

@Immutable
data class DscrCashFlowReport(
    val yearlyBreakdown: List<YearlyCashFlowDscr>,
    val overallCashFlowDscr: Double?,
    val averageCashFlowDscr: Double?,
    val minCashFlowDscr: Double?,
    val maxCashFlowDscr: Double?,
    val weakestYear: Int?,
    val accrualAverageDscr: Double?,
    val cumulativeCfads: Double,
    val cumulativeDebtService: Double,
    val cumulativeSurplus: Double,
    val isOdCcOnlyFacility: Boolean,
    val interpretation: DscrInterpretationBand,
    val details: DscrCashFlowInterpretation
)

/**
 * Dedicated Cash-Flow Debt Service Coverage Ratio (DSCR) calculation module.
 *
 * Computes Cash Flow Available for Debt Service (CFADS) directly from projected
 * Cash Flow Statements (`Cash From Operations + Interest Paid`), compares it against
 * scheduled Debt Service (`Principal Repaid + Interest Paid`), and produces a
 * bank credit-appraisal interpretation in a single O(N) pass.
 */
object DscrCashFlowCalculator {

    const val STRONG_THRESHOLD = 2.00
    const val COMFORTABLE_THRESHOLD = 1.50
    const val ADEQUATE_FLOOR = 1.25
    const val BREAKEVEN_FLOOR = 1.00

    fun calculate(report: ProjectReportOutput): DscrCashFlowReport = calculate(
        cashFlowYears = report.cashFlowYears,
        loanScheduleYears = report.annualLoanSchedule,
        accrualAverageDscr = report.averageDscr
    )

    fun calculate(
        cashFlowYears: List<YearlyCashFlow>,
        loanScheduleYears: List<LoanScheduleYear>,
        accrualAverageDscr: Double? = null
    ): DscrCashFlowReport {
        val count = min(cashFlowYears.size, loanScheduleYears.size)
        if (count == 0) {
            val emptyDetails = DscrCashFlowInterpretation(
                band = DscrInterpretationBand.NOT_APPLICABLE,
                headline = "No Projected Cash Flows Available",
                summary = "Enter project loan details to compute cash-flow DSCR across the 5-year projection.",
                bankPerspective = "Lenders evaluate projected cash flows alongside debt repayment schedules during credit appraisal.",
                recommendation = "Complete project inputs to generate a 5-year cash-flow DSCR assessment."
            )
            return DscrCashFlowReport(
                yearlyBreakdown = emptyList(),
                overallCashFlowDscr = null,
                averageCashFlowDscr = null,
                minCashFlowDscr = null,
                maxCashFlowDscr = null,
                weakestYear = null,
                accrualAverageDscr = accrualAverageDscr,
                cumulativeCfads = 0.0,
                cumulativeDebtService = 0.0,
                cumulativeSurplus = 0.0,
                isOdCcOnlyFacility = false,
                interpretation = DscrInterpretationBand.NOT_APPLICABLE,
                details = emptyDetails
            )
        }

        // Determine if any term-loan debt service exists across the projection horizon
        var hasTermDebtService = false
        for (i in 0 until count) {
            if (loanScheduleYears[i].totalDebtService > 0.01) {
                hasTermDebtService = true
                break
            }
        }
        val isOdCcOnly = !hasTermDebtService

        val breakdown = ArrayList<YearlyCashFlowDscr>(count)
        var sumCfads = 0.0
        var sumDebtService = 0.0
        var sumDscr = 0.0
        var validDscrCount = 0
        var minDscr = Double.POSITIVE_INFINITY
        var maxDscr = Double.NEGATIVE_INFINITY
        var weakestYr: Int? = null
        var sumWcImpact = 0.0

        for (i in 0 until count) {
            val cf = cashFlowYears[i]
            val loan = loanScheduleYears[i]

            val wcImpact = cf.changeInInventory +
                cf.changeInReceivables +
                cf.changeInOtherCurrentAssets +
                cf.changeInCreditors +
                cf.changeInOtherCurrentLiabilities

            val interestAddBack = if (isOdCcOnly) loan.totalInterest else loan.totalTermLoanInterest
            val debtService = if (isOdCcOnly) loan.totalInterest else loan.totalDebtService
            val cfads = cf.cashFromOperations + interestAddBack
            val surplus = cfads - debtService
            val ratio = if (debtService > 0.01) cfads / debtService else null

            sumCfads += cfads
            sumDebtService += debtService
            sumWcImpact += wcImpact

            if (ratio != null) {
                sumDscr += ratio
                validDscrCount++
                if (ratio < minDscr) {
                    minDscr = ratio
                    weakestYr = cf.year
                }
                if (ratio > maxDscr) {
                    maxDscr = ratio
                }
            }

            breakdown.add(
                YearlyCashFlowDscr(
                    year = cf.year,
                    operatingCashFlow = cf.cashFromOperations,
                    workingCapitalCashImpact = wcImpact,
                    interestAddedBack = interestAddBack,
                    cashFlowAvailableForDebtService = cfads,
                    totalDebtService = debtService,
                    netSurplusAfterDebtService = surplus,
                    cashFlowDscr = ratio
                )
            )
        }

        val overallDscr = if (sumDebtService > 0.01) sumCfads / sumDebtService else null
        val avgDscr = if (validDscrCount > 0) sumDscr / validDscrCount else null
        val safeMin = if (validDscrCount > 0) minDscr else null
        val safeMax = if (validDscrCount > 0) maxDscr else null
        val totalSurplus = sumCfads - sumDebtService

        val interpretationDetails = buildInterpretation(
            overallDscr = overallDscr,
            minDscr = safeMin,
            weakestYear = weakestYr,
            cumulativeSurplus = totalSurplus,
            cumulativeWcImpact = sumWcImpact,
            isOdCcOnly = isOdCcOnly
        )

        return DscrCashFlowReport(
            yearlyBreakdown = breakdown,
            overallCashFlowDscr = overallDscr,
            averageCashFlowDscr = avgDscr,
            minCashFlowDscr = safeMin,
            maxCashFlowDscr = safeMax,
            weakestYear = weakestYr,
            accrualAverageDscr = accrualAverageDscr,
            cumulativeCfads = sumCfads,
            cumulativeDebtService = sumDebtService,
            cumulativeSurplus = totalSurplus,
            isOdCcOnlyFacility = isOdCcOnly,
            interpretation = interpretationDetails.band,
            details = interpretationDetails
        )
    }

    private fun buildInterpretation(
        overallDscr: Double?,
        minDscr: Double?,
        weakestYear: Int?,
        cumulativeSurplus: Double,
        cumulativeWcImpact: Double,
        isOdCcOnly: Boolean
    ): DscrCashFlowInterpretation {
        if (overallDscr == null) {
            return DscrCashFlowInterpretation(
                band = DscrInterpretationBand.NOT_APPLICABLE,
                headline = "Zero Scheduled Debt Service",
                summary = "No principal or interest outflow is scheduled in the current projection.",
                bankPerspective = "Once a loan facility is configured, banks compute Cash-Flow DSCR to confirm operating cash comfortably services debt.",
                recommendation = "Configure a Term Loan or OD/CC amount to evaluate cash-flow debt coverage."
            )
        }

        val effectiveCheck = min(overallDscr, minDscr ?: overallDscr)
        val band = when {
            overallDscr >= STRONG_THRESHOLD && effectiveCheck >= COMFORTABLE_THRESHOLD -> DscrInterpretationBand.STRONG
            overallDscr >= COMFORTABLE_THRESHOLD && effectiveCheck >= ADEQUATE_FLOOR -> DscrInterpretationBand.COMFORTABLE
            overallDscr >= ADEQUATE_FLOOR && effectiveCheck >= BREAKEVEN_FLOOR -> DscrInterpretationBand.ADEQUATE
            overallDscr >= BREAKEVEN_FLOOR -> DscrInterpretationBand.TIGHT
            else -> DscrInterpretationBand.DEFICIT
        }

        val facilityTerm = if (isOdCcOnly) "interest obligations" else "term loan EMIs (principal + interest)"
        val ratioText = FormatUtils.formatRatio(overallDscr)
        val surplusText = FormatUtils.formatInrCompact(cumulativeSurplus)
        val weakNote = if (weakestYear != null && minDscr != null) {
            "Lowest coverage occurs in Year $weakestYear (${FormatUtils.formatRatio(minDscr)})."
        } else ""
        val wcNote = if (cumulativeWcImpact < -10_000.0) {
            " Working capital expansion absorbs ${FormatUtils.formatInrCompact(-cumulativeWcImpact)} across the 5-year horizon."
        } else ""

        return when (band) {
            DscrInterpretationBand.STRONG -> DscrCashFlowInterpretation(
                band = band,
                headline = "Strong Cash-Flow Repayment Cushion ($ratioText)",
                summary = "Projected operating cash flows cover scheduled $facilityTerm by $ratioText, generating a cumulative post-debt surplus of $surplusText.$wcNote",
                bankPerspective = "Exceeds standard Indian MSME banking benchmarks (≥ 1.50x) with substantial headroom against revenue dips or cost inflation.",
                recommendation = "Profile is strongly credit-ready. $weakNote You may even consider a slightly shorter tenure to save total interest."
            )
            DscrInterpretationBand.COMFORTABLE -> DscrCashFlowInterpretation(
                band = band,
                headline = "Bankable & Comfortable Coverage ($ratioText)",
                summary = "Operating cash flows after working-capital changes cover $facilityTerm by $ratioText with a 5-year surplus of $surplusText.$wcNote",
                bankPerspective = "Firmly within standard bank sanction comfort norms (≥ 1.50x average, ≥ 1.25x floor), demonstrating reliable debt servicing capacity.",
                recommendation = "Well-balanced structure for bank submission. $weakNote"
            )
            DscrInterpretationBand.ADEQUATE -> DscrCashFlowInterpretation(
                band = band,
                headline = "Acceptable Floor — Monitor Working Capital ($ratioText)",
                summary = "Projected cash flows meet the 1.25x minimum banking floor at $ratioText (5-year surplus $surplusText), leaving moderate buffer above $facilityTerm.$wcNote",
                bankPerspective = "Generally acceptable to lenders, though credit officers may scrutinize Year ${weakestYear ?: 1} liquidity and receivable collection days.",
                recommendation = "To reach the ideal 1.50x+ zone, use the EMI Calculator to extend tenure by 1–2 years or tighten inventory/receivable days."
            )
            DscrInterpretationBand.TIGHT -> DscrCashFlowInterpretation(
                band = band,
                headline = "Tight Cash-Flow Coverage ($ratioText)",
                summary = "Operating cash flows barely cover $facilityTerm at $ratioText. $weakNote$wcNote",
                bankPerspective = "Below standard MSME comfort norms (1.25x–1.50x); banks may view repayment capacity as vulnerable to minor sales slowdowns.",
                recommendation = "Consider extending loan tenure, adding a 3–6 month moratorium, reducing loan size, or improving operating margins."
            )
            DscrInterpretationBand.DEFICIT -> DscrCashFlowInterpretation(
                band = band,
                headline = "Cash-Flow Shortfall Risk ($ratioText)",
                summary = "Projected operating cash flow falls below scheduled $facilityTerm ($ratioText), creating a cash shortfall after working-capital requirements.$wcNote",
                bankPerspective = "A Cash-Flow DSCR below 1.00x signals inability to service debt solely from operating cash flows and typically triggers credit rejection.",
                recommendation = "Restructure the financing plan: lower debt quantum, increase promoter contribution, extend tenure, or reduce working-capital lock-up."
            )
            DscrInterpretationBand.NOT_APPLICABLE -> DscrCashFlowInterpretation(
                band = band,
                headline = "No Debt Service",
                summary = "No scheduled debt service.",
                bankPerspective = "Not applicable.",
                recommendation = "Add loan details to evaluate."
            )
        }
    }
}
