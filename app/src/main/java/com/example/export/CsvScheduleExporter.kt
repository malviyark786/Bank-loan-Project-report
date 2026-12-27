package com.example.export

import com.example.engine.AmortizationMode
import com.example.engine.BreakEvenCalculator
import com.example.engine.CmaRowKind
import com.example.engine.DetailedCmaBuilder
import com.example.engine.DetailedPnLBuilder
import com.example.engine.FormatUtils
import com.example.engine.LoanAmortizationGenerator
import com.example.model.ConsultantProfile
import com.example.model.ProjectReportOutput
import java.io.BufferedWriter
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.util.Locale
import kotlin.math.round

/**
 * RFC-4180 compliant UTF-8 (with BOM for Excel) CSV exporter for:
 * 1. Loan Amortization Schedules (Full-tenure yearly breakdown + month-by-month ledger)
 * 2. Financial Projection Schedules (P&L, Break-Even, Balance Sheet, Cash Flow, DSCR, & Amortization)
 */
object CsvScheduleExporter {

    private const val UTF8_BOM = "\uFEFF"

    fun exportAmortizationCsv(
        report: ProjectReportOutput,
        mode: AmortizationMode = AmortizationMode.PROJECT_SCHEDULE,
        outputStream: OutputStream
    ) {
        val schedule = LoanAmortizationGenerator.generate(report, mode)
        val biz = report.input.applicantBusinessName.ifBlank { "Proposed ${report.template.name} Enterprise" }

        BufferedWriter(OutputStreamWriter(outputStream, Charsets.UTF_8)).use { w ->
            w.write(UTF8_BOM)
            writeRow(w, "LOAN AMORTIZATION SCHEDULE", biz)
            writeRow(w, "Industry", report.template.name, "Generated Date", report.generatedDateLabel)
            writeRow(w, "Amortization Method", schedule.mode.displayName)
            writeRow(
                w,
                "Term Loan Principal (INR)", fmtWhole(schedule.principalAmount),
                "Annual Interest Rate (%)", fmtDec(schedule.annualInterestRatePct)
            )
            writeRow(
                w,
                "Loan Tenure (Years)", schedule.tenureYears.toString(),
                "Tenure (Months)", schedule.tenureMonths.toString(),
                "Moratorium (Months)", schedule.moratoriumMonths.toString()
            )
            writeRow(
                w,
                "Total Principal Paid (INR)", fmtWhole(schedule.totalPrincipalPaid),
                "Total Term Loan Interest (INR)", fmtWhole(schedule.totalTermLoanInterest),
                "Total OD/CC Interest (INR)", fmtWhole(schedule.totalOdInterest),
                "Total Payable (INR)", fmtWhole(schedule.totalAmountPayable)
            )
            w.newLine()

            // Section 1: Yearly Principal & Interest Breakdown
            writeRow(w, "SECTION 1: FULL-TENURE YEARLY AMORTIZATION BREAKDOWN")
            writeRow(
                w,
                "Year",
                "Months",
                "Moratorium Months",
                "Opening Balance (INR)",
                "Principal Paid (INR)",
                "Term Loan Interest (INR)",
                "OD/CC Interest (INR)",
                "Total Outflow (INR)",
                "Closing Balance (INR)",
                "Cumulative Principal (INR)",
                "Cumulative Interest (INR)",
                "Principal Share (%)",
                "Interest Share (%)",
                "Paid Off (%)"
            )
            schedule.yearlyRows.forEach { y ->
                writeRow(
                    w,
                    "Year ${y.year}",
                    y.monthsInYear.toString(),
                    y.moratoriumMonthsInYear.toString(),
                    fmtWhole(y.openingBalance),
                    fmtWhole(y.principalPaid),
                    fmtWhole(y.interestPaid),
                    fmtWhole(y.odCcInterest),
                    fmtWhole(y.totalDebtOutflow),
                    fmtWhole(y.closingBalance),
                    fmtWhole(y.cumulativePrincipal),
                    fmtWhole(y.cumulativeInterest),
                    fmtDec(y.principalSharePct),
                    fmtDec(y.interestSharePct),
                    fmtDec(y.payoffProgressPct)
                )
            }
            writeRow(
                w,
                "GRAND TOTAL",
                schedule.tenureMonths.toString(),
                schedule.moratoriumMonths.toString(),
                "",
                fmtWhole(schedule.totalPrincipalPaid),
                fmtWhole(schedule.totalTermLoanInterest),
                fmtWhole(schedule.totalOdInterest),
                fmtWhole(schedule.totalAmountPayable),
                fmtWhole(schedule.yearlyRows.lastOrNull()?.closingBalance ?: 0.0),
                fmtWhole(schedule.totalPrincipalPaid),
                fmtWhole(schedule.totalTermLoanInterest),
                fmtDec(schedule.principalPctOfTotal),
                fmtDec(schedule.interestPctOfTotal),
                if (schedule.hasTermLoan) "100.00" else "0.00"
            )

            // Section 2: Month-by-Month Schedule
            if (schedule.monthlyRows.isNotEmpty()) {
                w.newLine()
                writeRow(w, "SECTION 2: MONTH-BY-MONTH AMORTIZATION SCHEDULE (${schedule.monthlyRows.size} MONTHS)")
                writeRow(
                    w,
                    "Month",
                    "Year",
                    "Phase",
                    "Opening Balance (INR)",
                    "Principal Paid (INR)",
                    "Interest Paid (INR)",
                    "Total Installment (INR)",
                    "Closing Balance (INR)",
                    "Cumulative Principal (INR)",
                    "Cumulative Interest (INR)"
                )
                schedule.monthlyRows.forEach { m ->
                    writeRow(
                        w,
                        m.monthNumber.toString(),
                        m.yearNumber.toString(),
                        if (m.isMoratorium) "Moratorium" else "Repayment",
                        fmtWhole(m.openingBalance),
                        fmtWhole(m.principalPaid),
                        fmtWhole(m.interestPaid),
                        fmtWhole(m.totalInstallment),
                        fmtWhole(m.closingBalance),
                        fmtWhole(m.cumulativePrincipal),
                        fmtWhole(m.cumulativeInterest)
                    )
                }
            }
            w.flush()
        }
    }

    fun exportFinancialProjectionsCsv(
        report: ProjectReportOutput,
        consultant: ConsultantProfile,
        outputStream: OutputStream
    ) {
        val biz = report.input.applicantBusinessName.ifBlank { "Proposed ${report.template.name} Enterprise" }
        val bep = BreakEvenCalculator.calculate(report)
        val amort = LoanAmortizationGenerator.generate(report, AmortizationMode.PROJECT_SCHEDULE)
        val yrHeaders = (listOf("Particulars (Estimated INR)") + report.pnlYears.map { "Year ${it.year}" }).toTypedArray()

        BufferedWriter(OutputStreamWriter(outputStream, Charsets.UTF_8)).use { w ->
            w.write(UTF8_BOM)

            // Header Block
            writeRow(w, "FINANCIAL PROJECTIONS & SCHEDULES (ESTIMATED)", biz)
            writeRow(w, "Industry", report.template.name, "Loan Type", report.input.loanType.displayName)
            writeRow(
                w,
                "Total Project Cost (INR)", fmtWhole(report.projectCost.totalProjectCost),
                "Promoter Contribution (INR)", fmtWhole(report.meansOfFinance.promoterContribution),
                "Proposed Term Loan (INR)", fmtWhole(report.meansOfFinance.proposedTermLoan),
                "Proposed OD/CC Limit (INR)", fmtWhole(report.meansOfFinance.proposedOdCcLimit)
            )
            writeRow(
                w,
                "Prepared By", consultant.consultantName.ifBlank { "Project Report Pro" },
                "Generated Date", report.generatedDateLabel
            )
            w.newLine()

            // 1. Detailed Projected Profit & Loss Account
            val detailedPnl = DetailedPnLBuilder.build(report)
            writeRow(w, "SCHEDULE 1: DETAILED PROJECTED PROFIT & LOSS STATEMENT")
            writeRow(w, *detailedPnl.headers.toTypedArray())
            detailedPnl.rows.forEach { row ->
                if (row.kind == CmaRowKind.SECTION_HEADER) {
                    writeRow(w, row.label)
                } else {
                    val cells = row.values.mapIndexed { idx, display ->
                        val raw = row.rawNumbers.getOrNull(idx)
                        when {
                            raw == null -> display
                            row.isDecimal -> fmtDec(raw)
                            else -> fmtWhole(raw)
                        }
                    }
                    writeSeriesRow(w, row.label, cells)
                }
            }
            w.newLine()

            // 2. Break-Even Point (CVP) Schedule
            writeRow(w, "SCHEDULE 2: BREAK-EVEN POINT & MARGIN OF SAFETY")
            writeRow(w, *yrHeaders)
            writeSeriesRow(w, "Variable Costs", bep.yearlyBreakdown.map { fmtWhole(it.variableCosts) })
            writeSeriesRow(w, "Contribution Margin", bep.yearlyBreakdown.map { fmtWhole(it.contributionMargin) })
            writeSeriesRow(w, "P/V Ratio (%)", bep.yearlyBreakdown.map { fmtDec(it.contributionMarginPct) })
            writeSeriesRow(w, "Fixed Costs (incl. Interest & Dep.)", bep.yearlyBreakdown.map { fmtWhole(it.totalFixedCosts) })
            writeSeriesRow(w, "Break-Even Sales", bep.yearlyBreakdown.map { fmtWhole(it.breakEvenSales) })
            writeSeriesRow(w, "Break-Even Point (% of Sales)", bep.yearlyBreakdown.map { fmtDec(it.breakEvenPctOfSales) })
            writeSeriesRow(w, "Margin of Safety Sales", bep.yearlyBreakdown.map { fmtWhole(it.marginOfSafetySales) })
            writeSeriesRow(w, "Margin of Safety (%)", bep.yearlyBreakdown.map { fmtDec(it.marginOfSafetyPct) })
            w.newLine()

            // 3. Projected Balance Sheet (Full CMA Form III)
            val cmaBundle = DetailedCmaBuilder.build(report)
            writeRow(w, "SCHEDULE 3: PROJECTED BALANCE SHEET (CMA FORM III)")
            writeCmaFormRows(w, cmaBundle.form3BalanceSheetAnalysis)
            w.newLine()

            // 4. Projected Cash Flow Statement
            writeRow(w, "SCHEDULE 4: PROJECTED CASH FLOW STATEMENT")
            writeRow(w, *yrHeaders)
            writeSeriesRow(w, "Opening Cash Balance", report.cashFlowYears.map { fmtWhole(it.openingCash) })
            writeSeriesRow(w, "Cash Flow from Operations (CFO)", report.cashFlowYears.map { fmtWhole(it.cashFromOperations) })
            writeSeriesRow(w, "Cash Flow from Investing (CFI)", report.cashFlowYears.map { fmtWhole(it.cashFromInvesting) })
            writeSeriesRow(w, "Cash Flow from Financing (CFF)", report.cashFlowYears.map { fmtWhole(it.cashFromFinancing) })
            writeSeriesRow(w, "Net Cash Flow", report.cashFlowYears.map { fmtWhole(it.netCashFlow) })
            writeSeriesRow(w, "Closing Cash Balance", report.cashFlowYears.map { fmtWhole(it.closingCash) })
            w.newLine()

            // 5. Key Banking Ratios & Cash-Flow DSCR (Full CMA Form VII)
            writeRow(w, "SCHEDULE 5: BANKING APPRAISAL RATIOS & CASH-FLOW DSCR (CMA FORM VII)")
            writeCmaFormRows(w, cmaBundle.form7FinancialIndicators)
            w.newLine()

            // 6. Full-Tenure Yearly Loan Amortization Summary
            writeRow(w, "SCHEDULE 6: FULL-TENURE YEARLY LOAN AMORTIZATION")
            writeRow(w, "Year", "Opening Balance (INR)", "Principal Paid (INR)", "TL Interest (INR)", "OD/CC Interest (INR)", "Total Outflow (INR)", "Closing Balance (INR)", "Paid Off (%)")
            amort.yearlyRows.forEach { y ->
                writeRow(
                    w,
                    "Year ${y.year}",
                    fmtWhole(y.openingBalance),
                    fmtWhole(y.principalPaid),
                    fmtWhole(y.interestPaid),
                    fmtWhole(y.odCcInterest),
                    fmtWhole(y.totalDebtOutflow),
                    fmtWhole(y.closingBalance),
                    fmtDec(y.payoffProgressPct)
                )
            }
            writeRow(
                w,
                "GRAND TOTAL",
                "",
                fmtWhole(amort.totalPrincipalPaid),
                fmtWhole(amort.totalTermLoanInterest),
                fmtWhole(amort.totalOdInterest),
                fmtWhole(amort.totalAmountPayable),
                fmtWhole(amort.yearlyRows.lastOrNull()?.closingBalance ?: 0.0),
                if (amort.hasTermLoan) "100.00" else "0.00"
            )

            // 7. Remaining CMA Schedules (Forms I, IV, V & VI — Forms II, III & VII are in Schedules 1, 3 & 5 above)
            listOf(
                cmaBundle.form1BankingArrangement,
                cmaBundle.form4CurrentAssetsLiabilities,
                cmaBundle.form5MpbfAssessment,
                cmaBundle.form6FundFlowStatement
            ).forEach { form ->
                w.newLine()
                writeRow(w, "${form.formCode}: ${form.title.uppercase()}")
                writeCmaFormRows(w, form)
            }
            w.flush()
        }
    }

    private fun writeCmaFormRows(writer: BufferedWriter, form: com.example.engine.CmaFormTable) {
        writeRow(writer, *form.headers.toTypedArray())
        form.rows.forEach { row ->
            if (row.kind == CmaRowKind.SECTION_HEADER) {
                writeRow(writer, row.label)
            } else {
                val cells = buildList {
                    add(row.label)
                    row.values.forEachIndexed { idx, display ->
                        val raw = row.rawNumbers.getOrNull(idx)
                        if (raw != null) {
                            add(if (row.isDecimal) fmtDec(raw) else fmtWhole(raw))
                        } else {
                            add(display)
                        }
                    }
                }
                writeRow(writer, *cells.toTypedArray())
            }
        }
    }

    private fun writeSeriesRow(writer: BufferedWriter, label: String, values: List<String>) {
        val cells = ArrayList<String>(values.size + 1)
        cells.add(label)
        cells.addAll(values)
        writeRow(writer, *cells.toTypedArray())
    }

    private fun writeRow(writer: BufferedWriter, vararg cells: String) {
        cells.forEachIndexed { idx, value ->
            if (idx > 0) writer.write(",")
            writer.write(escapeCsv(value))
        }
        writer.newLine()
    }

    private fun escapeCsv(value: String): String {
        val needsQuoting = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        if (!needsQuoting) return value
        return "\"${value.replace("\"", "\"\"")}\""
    }

    private fun fmtWhole(value: Double): String {
        val safe = if (value.isNaN() || value.isInfinite()) 0.0 else round(value)
        return safe.toLong().toString()
    }

    private fun fmtDec(value: Double): String {
        val safe = if (value.isNaN() || value.isInfinite()) 0.0 else value
        return String.format(Locale.US, "%.2f", safe)
    }
}
