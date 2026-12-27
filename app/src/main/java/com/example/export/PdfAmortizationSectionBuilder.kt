package com.example.export

import com.example.engine.AmortizationMode
import com.example.engine.FormatUtils
import com.example.engine.LoanAmortizationGenerator
import com.example.engine.LoanAmortizationSchedule
import com.example.model.ProjectReportOutput
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Structured PDF table & summary model for the 5-Year (or full-tenure)
 * Loan Amortization Schedule Breakdown showing Principal & Interest components per year.
 * Shared across BOTH the Standard Bank Loan Report and the Premium Project Report + CMA.
 */
data class PdfAmortizationBreakdownModel(
    val sectionTitle: String,
    val schedule: LoanAmortizationSchedule,
    val fixedEmiSchedule: LoanAmortizationSchedule,
    val metrics: List<Pair<String, String>>,
    val headers: List<String>,
    val rows: List<List<String>>,
    val colWeights: List<Float>,
    val rightAlignCols: Set<Int>,
    val boldRows: Set<Int>,
    val footnoteTitle: String,
    val footnoteMessage: String
)

object PdfAmortizationSectionBuilder {

    fun buildModel(report: ProjectReportOutput): PdfAmortizationBreakdownModel {
        val amort = LoanAmortizationGenerator.generate(report, AmortizationMode.PROJECT_SCHEDULE)
        val fixedEmi = LoanAmortizationGenerator.generate(report, AmortizationMode.FIXED_EMI)
        val subsidy = report.subsidyBreakdown
        val yrs = amort.yearlyRows
        val n = yrs.size.coerceAtLeast(report.projectionYears)

        if (!amort.hasTermLoan) {
            val odLimit = report.annualLoanSchedule.firstOrNull()?.let { it.odSanctionedLimit + it.existingOdLimit }
                ?: amort.odSanctionedLimit
            val odUtil = report.annualLoanSchedule.firstOrNull()?.totalShortTermBankBorrowing
                ?: amort.odAssumedUtilized
            val totalOdInt = report.annualLoanSchedule.sumOf { it.totalOdInterest }

            var runningOdInt = 0.0
            val rows = report.annualLoanSchedule.map { y ->
                runningOdInt += y.totalOdInterest
                listOf(
                    "Year ${y.year}",
                    FormatUtils.formatInr(y.odSanctionedLimit + y.existingOdLimit, false),
                    FormatUtils.formatInr(y.totalShortTermBankBorrowing, false),
                    FormatUtils.formatPercent(report.effectiveOdRate, 2),
                    FormatUtils.formatInr(y.totalOdInterest, false),
                    FormatUtils.formatInr(runningOdInt, false)
                )
            } + listOf(
                listOf(
                    "TOTAL (${report.annualLoanSchedule.size}Y)",
                    FormatUtils.formatInr(odLimit, false),
                    FormatUtils.formatInr(odUtil, false),
                    FormatUtils.formatPercent(report.effectiveOdRate, 2),
                    FormatUtils.formatInr(totalOdInt, false),
                    FormatUtils.formatInr(totalOdInt, false)
                )
            )

            return PdfAmortizationBreakdownModel(
                sectionTitle = "Detailed ${report.annualLoanSchedule.size}-Year OD/CC Interest & Facility Schedule (₹)",
                schedule = amort,
                fixedEmiSchedule = fixedEmi,
                metrics = listOf(
                    "OD/CC Sanctioned" to FormatUtils.formatInrCompact(odLimit),
                    "Assumed Utilized" to FormatUtils.formatInrCompact(odUtil),
                    "Interest Rate" to "${FormatUtils.formatPercent(report.effectiveOdRate, 2)} p.a.",
                    "${report.annualLoanSchedule.size}-Yr Total Interest" to FormatUtils.formatInrCompact(totalOdInt)
                ),
                headers = listOf("Year", "OD/CC Limit", "Utilized Bal.", "Rate p.a.", "Annual Interest", "Cumulative Int."),
                rows = rows,
                colWeights = listOf(0.14f, 0.19f, 0.19f, 0.12f, 0.18f, 0.18f),
                rightAlignCols = setOf(1, 2, 3, 4, 5),
                boldRows = setOf(rows.lastIndex),
                footnoteTitle = "Working Capital Facility Interest Basis (OD / Cash Credit)",
                footnoteMessage = "OD/CC is a revolving working-capital limit with no fixed principal amortization schedule. Interest is charged monthly on utilized balance at ${FormatUtils.formatPercent(report.effectiveOdRate, 2)} p.a. (${FormatUtils.formatPercent(report.input.odUtilizationPct, 0)} modeled utilization)."
            )
        }

        val includeOd = amort.hasOdCc
        val hasMoreThan5Years = yrs.size > 5
        val title = when {
            yrs.size == 5 -> "Detailed 5-Year Loan Amortization Schedule (Principal & Interest Breakdown, ₹)"
            yrs.size > 5 -> "Detailed ${yrs.size}-Year Loan Amortization Schedule (5-Year Breakdown + Full Tenure, ₹)"
            else -> "Detailed ${yrs.size}-Year Loan Amortization Schedule (Principal & Interest Breakdown, ₹)"
        }

        val metrics = listOf(
            "Loan Principal" to FormatUtils.formatInrCompact(amort.principalAmount),
            "Total Interest" to FormatUtils.formatInrCompact(amort.totalInterestAllFacilities),
            "Principal / Interest" to "${FormatUtils.formatPercent(amort.principalPctOfTotal, 1)} / ${FormatUtils.formatPercent(amort.interestPctOfTotal, 1)}",
            "Avg Monthly Outflow" to "${FormatUtils.formatInr(amort.averageMonthlyInstallment, false)}/mo"
        )

        val headers = if (includeOd) {
            listOf("Year", "Opening Bal.", "Principal (₹)", "TL Interest", "OD/CC Int.", "Total Paid", "Prin / Int %", "Closing Bal.")
        } else {
            listOf("Year", "Opening Bal.", "Principal (₹)", "Interest (₹)", "Total Paid", "Prin / Int %", "Closing Bal.", "Paid %")
        }
        val colWeights = if (includeOd) {
            listOf(0.10f, 0.13f, 0.13f, 0.12f, 0.11f, 0.14f, 0.14f, 0.13f)
        } else {
            listOf(0.10f, 0.15f, 0.14f, 0.13f, 0.14f, 0.13f, 0.13f, 0.08f)
        }
        val rightAlignCols = setOf(1, 2, 3, 4, 5, 6, 7)

        val rows = mutableListOf<List<String>>()
        val boldRows = mutableSetOf<Int>()

        yrs.forEachIndexed { idx, y ->
            val yrLabel = if (y.moratoriumMonthsInYear > 0) "Year ${y.year}*" else "Year ${y.year}"
            val splitLabel = formatPrinIntSplit(y.principalPaid, y.interestPaid + y.odCcInterest)
            if (includeOd) {
                rows.add(
                    listOf(
                        yrLabel,
                        FormatUtils.formatInr(y.openingBalance, false),
                        FormatUtils.formatInr(y.principalPaid, false),
                        FormatUtils.formatInr(y.interestPaid, false),
                        FormatUtils.formatInr(y.odCcInterest, false),
                        FormatUtils.formatInr(y.totalDebtOutflow, false),
                        splitLabel,
                        FormatUtils.formatInr(y.closingBalance, false)
                    )
                )
            } else {
                rows.add(
                    listOf(
                        yrLabel,
                        FormatUtils.formatInr(y.openingBalance, false),
                        FormatUtils.formatInr(y.principalPaid, false),
                        FormatUtils.formatInr(y.interestPaid, false),
                        FormatUtils.formatInr(y.totalInstallment, false),
                        formatPrinIntSplit(y.principalPaid, y.interestPaid),
                        FormatUtils.formatInr(y.closingBalance, false),
                        FormatUtils.formatPercent(y.payoffProgressPct, 1)
                    )
                )
            }

            // Insert explicit 5-Year Subtotal row right after Year 5 when tenure exceeds 5 years
            if (hasMoreThan5Years && idx == 4) {
                val first5 = yrs.take(5)
                val p5 = first5.sumOf { it.principalPaid }
                val tlInt5 = first5.sumOf { it.interestPaid }
                val odInt5 = first5.sumOf { it.odCcInterest }
                val tot5 = if (includeOd) p5 + tlInt5 + odInt5 else p5 + tlInt5
                val close5 = first5.last().closingBalance
                val paid5Pct = first5.last().payoffProgressPct
                boldRows.add(rows.size)
                if (includeOd) {
                    rows.add(
                        listOf(
                            "5-YR TOTAL",
                            "—",
                            FormatUtils.formatInr(p5, false),
                            FormatUtils.formatInr(tlInt5, false),
                            FormatUtils.formatInr(odInt5, false),
                            FormatUtils.formatInr(tot5, false),
                            formatPrinIntSplit(p5, tlInt5 + odInt5),
                            FormatUtils.formatInr(close5, false)
                        )
                    )
                } else {
                    rows.add(
                        listOf(
                            "5-YR TOTAL",
                            "—",
                            FormatUtils.formatInr(p5, false),
                            FormatUtils.formatInr(tlInt5, false),
                            FormatUtils.formatInr(tot5, false),
                            formatPrinIntSplit(p5, tlInt5),
                            FormatUtils.formatInr(close5, false),
                            FormatUtils.formatPercent(paid5Pct, 1)
                        )
                    )
                }
            }
        }

        // Grand Total Row
        boldRows.add(rows.size)
        val totalLabel = if (hasMoreThan5Years) "TOTAL (${n}Y)" else "TOTAL (${yrs.size}Y)"
        val finalClosing = yrs.lastOrNull()?.closingBalance ?: 0.0
        if (includeOd) {
            rows.add(
                listOf(
                    totalLabel,
                    "—",
                    FormatUtils.formatInr(amort.totalPrincipalPaid, false),
                    FormatUtils.formatInr(amort.totalTermLoanInterest, false),
                    FormatUtils.formatInr(amort.totalOdInterest, false),
                    FormatUtils.formatInr(amort.totalAmountPayable, false),
                    formatPrinIntSplit(amort.totalPrincipalPaid, amort.totalInterestAllFacilities),
                    FormatUtils.formatInr(finalClosing, false)
                )
            )
        } else {
            val grandTotalTl = amort.totalPrincipalPaid + amort.totalTermLoanInterest
            rows.add(
                listOf(
                    totalLabel,
                    "—",
                    FormatUtils.formatInr(amort.totalPrincipalPaid, false),
                    FormatUtils.formatInr(amort.totalTermLoanInterest, false),
                    FormatUtils.formatInr(grandTotalTl, false),
                    formatPrinIntSplit(amort.totalPrincipalPaid, amort.totalTermLoanInterest),
                    FormatUtils.formatInr(finalClosing, false),
                    "100.0%"
                )
            )
        }

        val moratoriumNote = if (amort.moratoriumMonths > 0) {
            " *Includes ${amort.moratoriumMonths}-month moratorium (interest-only period before principal repayment starts)."
        } else ""
        val subsidyNote = subsidy?.let {
            " ${it.scheme.displayName} ${it.lockInYears}-Yr TDR Interest Saved: ${FormatUtils.formatInr(it.interestSavedDuringLockIn, false)}."
        }.orEmpty()
        val fixedEmiNote = if (fixedEmi.firstRepaymentInstallment > 0.0) {
            " Fixed Monthly EMI reference (reducing balance): ${FormatUtils.formatInr(fixedEmi.firstRepaymentInstallment, false)}/mo."
        } else ""

        return PdfAmortizationBreakdownModel(
            sectionTitle = title,
            schedule = amort,
            fixedEmiSchedule = fixedEmi,
            metrics = metrics,
            headers = headers,
            rows = rows,
            colWeights = colWeights,
            rightAlignCols = rightAlignCols,
            boldRows = boldRows,
            footnoteTitle = "Amortization Basis: ${amort.tenureYears} Yrs (${amort.tenureMonths} Mos) @ ${FormatUtils.formatPercent(amort.annualInterestRatePct, 2)} p.a.",
            footnoteMessage = "Prepared on Bank Schedule (Equal Monthly Principal with declining interest) reconciling identically with Projected P&L, Balance Sheet & Cash Flow.$fixedEmiNote$moratoriumNote$subsidyNote"
        )
    }

    /**
     * Renders the complete KPI Strip, Stacked Principal vs Interest Chart (for Term Loans),
     * Detailed Yearly Amortization Table, and Basis Footnote into the active [PdfReportWriter].
     */
    fun appendToPdf(
        writer: PdfReportWriter,
        report: ProjectReportOutput,
        includeBreakdownChart: Boolean = true,
        precomputedModel: PdfAmortizationBreakdownModel? = null
    ) {
        val model = precomputedModel ?: buildModel(report)

        writer.drawMetricCardsRow(
            metrics = model.metrics,
            accentColor = PdfReportWriter.COLOR_NAVY
        )

        if (includeBreakdownChart && model.schedule.hasTermLoan && model.schedule.yearlyRows.isNotEmpty()) {
            // Focus chart on the 5-year projection window (or up to 7 years if tenure is longer)
            val chartRows = model.schedule.yearlyRows.take(if (model.schedule.yearlyRows.size > 5) 5 else model.schedule.yearlyRows.size)
            writer.drawAmortizationBreakdownChart(
                title = if (model.schedule.yearlyRows.size > 5) {
                    "5-Year Principal vs. Interest Repayment Mix (Years 1–5)"
                } else {
                    "${chartRows.size}-Year Principal vs. Interest Repayment Mix"
                },
                subtitle = "Annual Term Loan Principal vs. Total Interest Outflow • Rate ${FormatUtils.formatPercent(model.schedule.annualInterestRatePct, 2)} p.a.",
                labels = chartRows.map { "Year ${it.year}" },
                principalValues = chartRows.map { it.principalPaid },
                interestValues = chartRows.map { it.interestPaid + it.odCcInterest },
                formatCompact = { FormatUtils.formatInrCompact(it) }
            )
        }

        writer.drawTable(
            headers = model.headers,
            rows = model.rows,
            colWeights = model.colWeights,
            rightAlignCols = model.rightAlignCols,
            boldRows = model.boldRows
        )

        writer.drawCalloutBox(
            title = model.footnoteTitle,
            message = model.footnoteMessage,
            isWarning = false
        )
    }

    private fun formatPrinIntSplit(principal: Double, interest: Double): String {
        val total = principal + interest
        if (total <= 0.01) return "0% / 0%"
        val pPct = ((principal / total) * 100.0).roundToInt().coerceIn(0, 100)
        val iPct = (100 - pPct).coerceIn(0, 100)
        return String.format(Locale.US, "%d%% / %d%%", pPct, iPct)
    }
}
