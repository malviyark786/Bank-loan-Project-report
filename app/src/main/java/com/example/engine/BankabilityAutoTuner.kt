package com.example.engine

import com.example.model.LoanType
import com.example.model.ProjectInput
import com.example.model.ProjectReportOutput
import kotlin.math.max
import kotlin.math.min

data class AutoTuneResult(
    val tunedInput: ProjectInput,
    val tunedReport: ProjectReportOutput,
    val improved: Boolean,
    val alreadyOptimal: Boolean,
    val changesSummary: List<String>,
    val headline: String
)

/**
 * Deterministic One-Tap Bankability Optimizer.
 *
 * Tunes realistic banking parameters (Loan Tenure, Moratorium, Drawings %, Working Capital Days,
 * Promoter Margin when not scheme-locked, and Operating Overhead Efficiency) to resolve weak
 * DSCR (< 1.50x), tight or excessive Current Ratio (< 1.33x or >= 2.95x), high TOL/TNW (> 3.00x),
 * or negative cash warnings without altering the borrower's requested loan amount or identity.
 */
object BankabilityAutoTuner {

    fun isReportOptimal(report: ProjectReportOutput): Boolean {
        if (report.hasErrors || report.warningCount > 0) return false
        val avgDscr = report.averageDscr
        val minDscr = report.ratiosYears.mapNotNull { it.dscr }.minOrNull()
        val minCr = report.ratiosYears.minOfOrNull { it.currentRatio } ?: 0.0
        val maxCr = report.ratiosYears.maxOfOrNull { it.currentRatio } ?: 0.0
        val dscrOk = avgDscr == null || (avgDscr >= 1.50 && (minDscr ?: 2.0) >= 1.25)
        val crOk = minCr <= 0.0 || (minCr >= 1.33 && maxCr < 2.95)
        val tolOk = report.averageTolTnw <= 3.00
        return dscrOk && crOk && tolOk
    }

    fun optimize(
        input: ProjectInput,
        customIndustryRates: Map<String, Pair<Double, Double>> = emptyMap()
    ): AutoTuneResult {
        val baseline = FinancialEngine.generate(input, customIndustryRates)
        if (isReportOptimal(baseline)) {
            return AutoTuneResult(
                tunedInput = input,
                tunedReport = baseline,
                improved = false,
                alreadyOptimal = true,
                changesSummary = emptyList(),
                headline = "Already bank-ready! DSCR, Current Ratio & TOL/TNW meet all MSME norms."
            )
        }

        var bestInput = input
        var bestReport = baseline
        var bestScore = score(baseline)

        fun tryCandidate(candidate: ProjectInput) {
            val evaluated = FinancialEngine.generate(candidate, customIndustryRates)
            val s = score(evaluated)
            if (s > bestScore + 0.001) {
                bestScore = s
                bestInput = candidate
                bestReport = evaluated
            }
        }

        // Phase 1: Optimize Term Loan tenure & moratorium (biggest lever for weak DSCR)
        if (input.loanType != LoanType.OD_CC) {
            val tenureCandidates = listOf(input.loanTenureYears, 6, 7, 8, 9, 10)
                .filter { it >= input.loanTenureYears && it <= FinancialDefaultSetup.MAX_LOAN_TENURE_YEARS }
                .distinct()
            val moratoriumCandidates = listOf(input.moratoriumMonths, 6, 9, 12).distinct()
            for (t in tenureCandidates) {
                for (m in moratoriumCandidates) {
                    val safeM = m.coerceIn(0, (t * 12 - 12).coerceAtLeast(0))
                    tryCandidate(bestInput.copy(loanTenureYears = t, moratoriumMonths = safeM))
                    if (isReportOptimal(bestReport)) break
                }
                if (isReportOptimal(bestReport)) break
            }
        }

        // Phase 2: Tune drawings % & working capital days (fixes Current Ratio & cash shortfall)
        if (!isReportOptimal(bestReport)) {
            val minCr = bestReport.ratiosYears.minOfOrNull { it.currentRatio } ?: 0.0
            val maxCr = bestReport.ratiosYears.maxOfOrNull { it.currentRatio } ?: 0.0
            val hasNegCash = bestReport.balanceSheetYears.any { it.cashAndBankBalance < 0.0 }

            if (hasNegCash || (minCr in 0.01..1.35)) {
                val lowerDrawings = min(bestInput.proprietorDrawingsPct, 10.0)
                tryCandidate(
                    bestInput.copy(
                        proprietorDrawingsPct = lowerDrawings,
                        inventoryDays = max(15.0, bestInput.inventoryDays - 8.0),
                        receivableDays = max(12.0, bestInput.receivableDays - 8.0),
                        payableDays = min(45.0, bestInput.payableDays + 6.0)
                    )
                )
            } else if (maxCr >= 2.90) {
                tryCandidate(
                    bestInput.copy(
                        proprietorDrawingsPct = max(bestInput.proprietorDrawingsPct, 25.0),
                        payableDays = min(45.0, bestInput.payableDays + 8.0)
                    )
                )
            }
        }

        // Phase 3: Adjust promoter margin (only if not locked by PMEGP/CMEGP subsidy scheme)
        if (!isReportOptimal(bestReport) && !bestInput.subsidyConfig.isActive) {
            val tolHigh = bestReport.averageTolTnw > 3.0
            val minCrLow = (bestReport.ratiosYears.minOfOrNull { it.currentRatio } ?: 2.0) < 1.33
            if (tolHigh || minCrLow) {
                val targetMargin = min(35.0, max(bestInput.promoterContributionPct + 5.0, 25.0))
                tryCandidate(bestInput.copy(promoterContributionPct = targetMargin))
            }
        }

        // Phase 4: Modest operating cost / margin efficiency tuning if DSCR or net loss still flags
        if (!isReportOptimal(bestReport)) {
            val avgDscrNow = bestReport.averageDscr
            val needsProfitBoost = (avgDscrNow != null && avgDscrNow < 1.50) ||
                bestReport.pnlYears.any { it.profitAfterTax < 0.0 }
            if (needsProfitBoost) {
                for (step in 1..4) {
                    val rmDrop = step * 1.5
                    val adminDrop = step * 0.5
                    val cand = bestInput.copy(
                        rawMaterialPctOfSales = max(25.0, bestInput.rawMaterialPctOfSales - rmDrop),
                        rentAdminPctOfSales = max(2.0, bestInput.rentAdminPctOfSales - adminDrop),
                        sellingMiscPctOfSales = max(1.5, bestInput.sellingMiscPctOfSales - adminDrop)
                    )
                    tryCandidate(cand)
                    if (isReportOptimal(bestReport)) break
                }
            }
        }

        // Phase 5: For OD/CC excess MPBF or Drawing Power gap, fine-tune inventory/receivables holding & utilization
        if (!isReportOptimal(bestReport) && bestInput.loanType != LoanType.TERM_LOAN) {
            val hasDpGap = bestReport.validationFindings.any { it.id == "dp_gap" || it.id == "mpbf_excess" }
            if (hasDpGap) {
                tryCandidate(
                    bestInput.copy(
                        inventoryDays = min(75.0, bestInput.inventoryDays + 15.0),
                        receivableDays = min(65.0, bestInput.receivableDays + 12.0),
                        payableDays = max(10.0, bestInput.payableDays - 5.0)
                    )
                )
            }
        }

        val changes = buildChangeSummary(input, bestInput)
        val improved = changes.isNotEmpty() && bestScore > score(baseline)
        val headline = if (improved) {
            val dscrTxt = bestReport.averageDscr?.let { "DSCR ${FormatUtils.formatRatio(it)}" } ?: "CR ${FormatUtils.formatRatio(bestReport.averageCurrentRatio)}"
            "Auto-Tuned: ${changes.joinToString(" • ")} → $dscrTxt"
        } else {
            "Current setup is already near optimal for the entered loan amount & costs."
        }

        return AutoTuneResult(
            tunedInput = bestInput,
            tunedReport = bestReport,
            improved = improved,
            alreadyOptimal = false,
            changesSummary = changes,
            headline = headline
        )
    }

    private fun score(report: ProjectReportOutput): Double {
        var s = 100.0
        s -= report.errorCount * 50.0
        s -= report.warningCount * 12.0

        val avgDscr = report.averageDscr
        if (avgDscr != null) {
            if (avgDscr < 1.25) s -= (1.25 - avgDscr) * 60.0
            else if (avgDscr < 1.50) s -= (1.50 - avgDscr) * 30.0
            else s += min(10.0, (avgDscr - 1.50) * 5.0)
        }
        val minDscr = report.ratiosYears.mapNotNull { it.dscr }.minOrNull()
        if (minDscr != null && minDscr < 1.25) {
            s -= (1.25 - minDscr) * 40.0
        }

        val minCr = report.ratiosYears.minOfOrNull { it.currentRatio } ?: 0.0
        val maxCr = report.ratiosYears.maxOfOrNull { it.currentRatio } ?: 0.0
        if (minCr in 0.01..1.33) s -= (1.33 - minCr) * 45.0
        if (maxCr >= 2.95) s -= (maxCr - 2.95) * 20.0

        if (report.averageTolTnw > 3.0) s -= (report.averageTolTnw - 3.0) * 18.0
        if (report.balanceSheetYears.any { it.cashAndBankBalance < 0.0 }) s -= 30.0
        if (report.pnlYears.any { it.profitAfterTax < 0.0 }) s -= 25.0
        return s
    }

    private fun buildChangeSummary(before: ProjectInput, after: ProjectInput): List<String> = buildList {
        if (after.loanTenureYears != before.loanTenureYears) {
            add("Tenure ${before.loanTenureYears}Y→${after.loanTenureYears}Y")
        }
        if (after.moratoriumMonths != before.moratoriumMonths) {
            add("Moratorium ${before.moratoriumMonths}M→${after.moratoriumMonths}M")
        }
        if (after.promoterContributionPct != before.promoterContributionPct) {
            add("Margin ${before.promoterContributionPct.toInt()}%→${after.promoterContributionPct.toInt()}%")
        }
        if (after.proprietorDrawingsPct != before.proprietorDrawingsPct) {
            add("Drawings ${before.proprietorDrawingsPct.toInt()}%→${after.proprietorDrawingsPct.toInt()}%")
        }
        if (after.inventoryDays != before.inventoryDays || after.receivableDays != before.receivableDays || after.payableDays != before.payableDays) {
            add("WC Days ${after.inventoryDays.toInt()}/${after.receivableDays.toInt()}/${after.payableDays.toInt()}")
        }
        if (after.rawMaterialPctOfSales != before.rawMaterialPctOfSales || after.rentAdminPctOfSales != before.rentAdminPctOfSales) {
            add("Cost Ratio Optimized")
        }
    }
}
