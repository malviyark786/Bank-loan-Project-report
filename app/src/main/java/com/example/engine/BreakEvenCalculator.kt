package com.example.engine

import androidx.compose.runtime.Immutable
import com.example.model.ProjectReportOutput
import kotlin.math.round

/**
 * Bank credit safety classification for Break-Even Point (BEP) as a percentage of projected sales.
 */
@Immutable
enum class BreakEvenSafetyBand(val label: String) {
    EXCELLENT("Excellent Cushion"),
    HEALTHY("Healthy Margin"),
    MODERATE("Moderate Buffer"),
    TIGHT("Tight Buffer"),
    AT_RISK("High Risk")
}

/**
 * Year-by-year Cost-Volume-Profit (CVP) and Break-Even breakdown aligned with [FinancialEngine].
 */
@Immutable
data class YearlyBreakEven(
    val year: Int,
    val capacityUtilizationPct: Double,
    val projectedSales: Double,
    val variableCosts: Double,
    val operatingFixedCosts: Double,
    val depreciationAndInterest: Double,
    val totalFixedCosts: Double,
    val totalCosts: Double,
    val contributionMargin: Double,
    val contributionMarginPct: Double,
    val variableCostPct: Double,
    val breakEvenSales: Double,
    val breakEvenPctOfSales: Double,
    val breakEvenCapacityPct: Double,
    val marginOfSafetySales: Double,
    val marginOfSafetyPct: Double,
    val projectedProfitBeforeTax: Double
) {
    val isProfitable: Boolean get() = projectedSales > breakEvenSales && contributionMargin > 0.0
    val fixedCostPctOfSales: Double
        get() = if (projectedSales > 0.0) (totalFixedCosts / projectedSales) * 100.0 else 0.0
    val pbtMarginPct: Double
        get() = if (projectedSales > 0.0) (projectedProfitBeforeTax / projectedSales) * 100.0 else 0.0
}

/**
 * Complete 5-year Break-Even Point analysis with Margin of Safety and lender interpretation.
 */
@Immutable
data class BreakEvenReport(
    val yearlyBreakdown: List<YearlyBreakEven>,
    val averageBreakEvenPct: Double,
    val averageMarginOfSafetyPct: Double,
    val averageContributionMarginPct: Double,
    val year1BreakEvenSales: Double,
    val year5BreakEvenSales: Double,
    val peakBreakEvenYear: Int,
    val peakBreakEvenPct: Double,
    val safetyBand: BreakEvenSafetyBand,
    val headline: String,
    val interpretation: String,
    val bankerNote: String
)

/**
 * Single-pass O(N) Cost-Volume-Profit (CVP) & Break-Even Point calculation engine.
 *
 * Uses the exact same Fixed vs. Variable expense classification as [FinancialEngine]:
 * - Variable Costs = Raw Material / COGS + Power & Utilities + Selling & Misc
 * - Fixed Costs = Staff Salaries + Rent & Admin + Depreciation (WDV) + Total Interest
 * - Contribution Margin = Gross Sales - Variable Costs
 * - Break-Even Sales (₹) = Total Fixed Costs ÷ (Contribution Margin ÷ Gross Sales)
 * - Margin of Safety (₹) = Projected Sales - Break-Even Sales
 */
object BreakEvenCalculator {

    fun calculate(report: ProjectReportOutput): BreakEvenReport {
        val pnlList = report.pnlYears
        val rows = ArrayList<YearlyBreakEven>(pnlList.size)

        var sumBepPct = 0.0
        var sumMosPct = 0.0
        var sumContribPct = 0.0
        var peakBepPct = Double.NEGATIVE_INFINITY
        var peakBepYear = 1

        for (pnl in pnlList) {
            val sales = pnl.grossSales
            val variableCosts = pnl.rawMaterialCost + pnl.powerAndUtilities + pnl.sellingAndMisc
            val operatingFixed = pnl.staffSalaries + pnl.rentAndAdmin
            val depAndInt = pnl.depreciation + pnl.totalInterest
            val totalFixed = operatingFixed + depAndInt
            val totalCosts = variableCosts + totalFixed

            val contribution = sales - variableCosts
            val contributionRatio = if (sales > 0.0) contribution / sales else 0.0
            val contributionPct = contributionRatio * 100.0
            val variablePct = if (sales > 0.0) (variableCosts / sales) * 100.0 else 0.0

            val bepSales = if (contributionRatio > 0.0) {
                round(totalFixed / contributionRatio)
            } else {
                0.0
            }
            val bepPct = if (sales > 0.0 && contributionRatio > 0.0) {
                (bepSales / sales) * 100.0
            } else {
                0.0
            }
            val bepCapacityPct = pnl.capacityUtilizationPct * (bepPct / 100.0)
            val mosSales = if (contributionRatio > 0.0) sales - bepSales else 0.0
            val mosPct = if (sales > 0.0 && contributionRatio > 0.0) {
                (mosSales / sales) * 100.0
            } else {
                0.0
            }

            rows.add(
                YearlyBreakEven(
                    year = pnl.year,
                    capacityUtilizationPct = pnl.capacityUtilizationPct,
                    projectedSales = sales,
                    variableCosts = variableCosts,
                    operatingFixedCosts = operatingFixed,
                    depreciationAndInterest = depAndInt,
                    totalFixedCosts = totalFixed,
                    totalCosts = totalCosts,
                    contributionMargin = contribution,
                    contributionMarginPct = contributionPct,
                    variableCostPct = variablePct,
                    breakEvenSales = bepSales,
                    breakEvenPctOfSales = bepPct,
                    breakEvenCapacityPct = bepCapacityPct,
                    marginOfSafetySales = mosSales,
                    marginOfSafetyPct = mosPct,
                    projectedProfitBeforeTax = pnl.profitBeforeTax
                )
            )

            sumBepPct += bepPct
            sumMosPct += mosPct
            sumContribPct += contributionPct
            if (bepPct > peakBepPct) {
                peakBepPct = bepPct
                peakBepYear = pnl.year
            }
        }

        val count = rows.size.coerceAtLeast(1)
        val avgBepPct = sumBepPct / count
        val avgMosPct = sumMosPct / count
        val avgContribPct = sumContribPct / count
        val resolvedPeakPct = if (peakBepPct.isFinite()) peakBepPct else 0.0

        val yr1 = rows.firstOrNull()
        val yr5 = rows.lastOrNull()
        val hasInvalidContribution = rows.any { it.contributionMargin <= 0.0 }

        val band = when {
            hasInvalidContribution || resolvedPeakPct > 85.0 -> BreakEvenSafetyBand.AT_RISK
            resolvedPeakPct <= 45.0 -> BreakEvenSafetyBand.EXCELLENT
            resolvedPeakPct <= 60.0 -> BreakEvenSafetyBand.HEALTHY
            resolvedPeakPct <= CmaRatioBenchmarks.MAX_BREAK_EVEN_PCT -> BreakEvenSafetyBand.MODERATE
            else -> BreakEvenSafetyBand.TIGHT
        }

        val lastYearNum = yr5?.year ?: count
        val yr1BepFmt = FormatUtils.formatPercent(yr1?.breakEvenPctOfSales ?: 0.0)
        val yr5BepFmt = FormatUtils.formatPercent(yr5?.breakEvenPctOfSales ?: 0.0)
        val avgMosFmt = FormatUtils.formatPercent(avgMosPct)

        val (headline, interpretation, bankerNote) = when (band) {
            BreakEvenSafetyBand.EXCELLENT -> Triple(
                "Strong operating cushion with low break-even threshold",
                "The project breaks even at $yr1BepFmt of Year 1 sales and improves to $yr5BepFmt by Year $lastYearNum, preserving a wide $avgMosFmt average Margin of Safety.",
                "Credit appraisal view: Even under a severe revenue dip, fixed overheads and debt interest remain comfortably covered."
            )
            BreakEvenSafetyBand.HEALTHY -> Triple(
                "Healthy break-even level within MSME bank comfort zone",
                "Fixed overheads and interest are recovered at $yr1BepFmt of Year 1 turnover (improving to $yr5BepFmt in Year $lastYearNum), leaving an average $avgMosFmt safety buffer.",
                "Credit appraisal view: Well below the 70% banking ceiling, showing resilient profitability and operating leverage."
            )
            BreakEvenSafetyBand.MODERATE -> Triple(
                "Acceptable break-even threshold with steady margin of safety",
                "Peak break-even occurs in Year $peakBepYear at ${FormatUtils.formatPercent(resolvedPeakPct)} and declines to $yr5BepFmt by Year $lastYearNum as projected turnover scales.",
                "Credit appraisal view: Meets the ≤ 70% MSME benchmark; disciplined control over staff and rent overheads will widen profit cushion."
            )
            BreakEvenSafetyBand.TIGHT -> Triple(
                "Elevated break-even ratio — narrow revenue cushion",
                "Peak break-even reaches ${FormatUtils.formatPercent(resolvedPeakPct)} in Year $peakBepYear, leaving a narrower Margin of Safety ($avgMosFmt average).",
                "Credit appraisal view: Consider trimming fixed overheads, moderating debt tenure, or improving gross contribution margin before submission."
            )
            BreakEvenSafetyBand.AT_RISK -> Triple(
                "High break-even risk — revenue shortfall could cause losses",
                "Fixed and variable costs consume nearly all projected turnover (peak BEP ${FormatUtils.formatPercent(resolvedPeakPct)} in Year $peakBepYear).",
                "Credit appraisal view: Revise pricing, cost assumptions, or proposed loan structure to bring break-even below 70%."
            )
        }

        return BreakEvenReport(
            yearlyBreakdown = rows,
            averageBreakEvenPct = avgBepPct,
            averageMarginOfSafetyPct = avgMosPct,
            averageContributionMarginPct = avgContribPct,
            year1BreakEvenSales = yr1?.breakEvenSales ?: 0.0,
            year5BreakEvenSales = yr5?.breakEvenSales ?: 0.0,
            peakBreakEvenYear = peakBepYear,
            peakBreakEvenPct = resolvedPeakPct,
            safetyBand = band,
            headline = headline,
            interpretation = interpretation,
            bankerNote = bankerNote
        )
    }
}
