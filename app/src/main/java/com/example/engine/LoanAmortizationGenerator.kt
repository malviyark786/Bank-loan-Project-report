package com.example.engine

import androidx.compose.runtime.Immutable
import com.example.model.ProjectReportOutput
import com.example.model.TermLoanMonthRow
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

@Immutable
enum class AmortizationMode(
    val displayName: String,
    val shortLabel: String,
    val description: String
) {
    PROJECT_SCHEDULE(
        displayName = "Bank Schedule (Equal Principal)",
        shortLabel = "Bank Schedule",
        description = "Matches projected P&L & CMA tables — fixed monthly principal with declining interest."
    ),
    FIXED_EMI(
        displayName = "Fixed Monthly EMI (Reducing Balance)",
        shortLabel = "Fixed EMI",
        description = "Constant monthly installment post-moratorium with higher interest share in initial years."
    )
}

@Immutable
data class MonthlyAmortizationRow(
    val monthNumber: Int,
    val yearNumber: Int,
    val isMoratorium: Boolean,
    val openingBalance: Double,
    val principalPaid: Double,
    val interestPaid: Double,
    val totalInstallment: Double,
    val closingBalance: Double,
    val cumulativePrincipal: Double,
    val cumulativeInterest: Double
)

@Immutable
data class YearlyAmortizationRow(
    val year: Int,
    val monthsInYear: Int,
    val moratoriumMonthsInYear: Int,
    val openingBalance: Double,
    val principalPaid: Double,
    val interestPaid: Double,
    val totalInstallment: Double,
    val odCcInterest: Double,
    val totalDebtOutflow: Double,
    val closingBalance: Double,
    val cumulativePrincipal: Double,
    val cumulativeInterest: Double,
    val principalSharePct: Double,
    val interestSharePct: Double,
    val payoffProgressPct: Double,
    val monthlyRows: List<MonthlyAmortizationRow>
)

@Immutable
data class LoanAmortizationSchedule(
    val mode: AmortizationMode,
    val principalAmount: Double,
    val annualInterestRatePct: Double,
    val tenureYears: Int,
    val tenureMonths: Int,
    val moratoriumMonths: Int,
    val repaymentMonths: Int,
    val firstRepaymentInstallment: Double,
    val averageMonthlyInstallment: Double,
    val lastRepaymentInstallment: Double,
    val totalPrincipalPaid: Double,
    val totalTermLoanInterest: Double,
    val totalOdInterest: Double,
    val totalInterestAllFacilities: Double,
    val totalAmountPayable: Double,
    val principalPctOfTotal: Double,
    val interestPctOfTotal: Double,
    val interestToPrincipalRatioPct: Double,
    val hasTermLoan: Boolean,
    val hasOdCc: Boolean,
    val odSanctionedLimit: Double,
    val odAssumedUtilized: Double,
    val yearlyRows: List<YearlyAmortizationRow>,
    val monthlyRows: List<MonthlyAmortizationRow>
)

/**
 * Deterministic Loan Amortization Schedule Generator producing full-tenure
 * yearly and month-by-month principal & interest breakdowns.
 */
object LoanAmortizationGenerator {

    fun generate(
        report: ProjectReportOutput,
        mode: AmortizationMode = AmortizationMode.PROJECT_SCHEDULE
    ): LoanAmortizationSchedule {
        val principal = report.meansOfFinance.proposedTermLoan.coerceAtLeast(0.0)
        val ratePct = report.effectiveTermLoanRate.coerceIn(0.0, 36.0)
        val tenureYears = report.input.loanTenureYears.coerceIn(1, 15)
        val tenureMonths = tenureYears * 12
        val moratoriumMonths = report.input.moratoriumMonths.coerceIn(0, max(0, tenureMonths - 1))
        val odSanctioned = report.meansOfFinance.proposedOdCcLimit.coerceAtLeast(0.0)
        val odUtilized = report.annualLoanSchedule.firstOrNull()?.odAssumedUtilized ?: 0.0
        val annualOdInterest = report.annualLoanSchedule.firstOrNull()?.odInterest ?: 0.0

        val baseRows: List<TermLoanMonthRow> = when {
            principal <= 0.0 -> emptyList()
            mode == AmortizationMode.PROJECT_SCHEDULE && report.monthlyTermLoanSchedule.isNotEmpty() ->
                report.monthlyTermLoanSchedule
            mode == AmortizationMode.PROJECT_SCHEDULE ->
                FinancialProjectionCalculator.computeMonthlyTermLoanSchedule(
                    principal = principal,
                    annualRatePct = ratePct,
                    tenureMonths = tenureMonths,
                    moratoriumMonths = moratoriumMonths
                )
            else -> computeFixedEmiMonthlySchedule(
                principal = principal,
                annualRatePct = ratePct,
                tenureMonths = tenureMonths,
                moratoriumMonths = moratoriumMonths
            )
        }

        return buildScheduleFromMonthlyRows(
            mode = mode,
            principal = principal,
            annualRatePct = ratePct,
            tenureYears = tenureYears,
            tenureMonths = tenureMonths,
            moratoriumMonths = moratoriumMonths,
            odSanctionedLimit = odSanctioned,
            odAssumedUtilized = odUtilized,
            annualOdInterest = annualOdInterest,
            projectionYearsFallback = report.annualLoanSchedule.size.coerceAtLeast(5),
            rawMonthlyRows = baseRows
        )
    }

    fun generateFromTerms(
        principal: Double,
        annualInterestRatePct: Double,
        tenureYears: Int,
        moratoriumMonths: Int = 0,
        mode: AmortizationMode = AmortizationMode.PROJECT_SCHEDULE,
        odSanctionedLimit: Double = 0.0,
        odAssumedUtilized: Double = 0.0,
        odAnnualRatePct: Double = 0.0
    ): LoanAmortizationSchedule {
        val safePrincipal = principal.coerceAtLeast(0.0)
        val safeRate = annualInterestRatePct.coerceIn(0.0, 36.0)
        val safeTenureYears = tenureYears.coerceIn(1, 15)
        val tenureMonths = safeTenureYears * 12
        val safeMoratorium = moratoriumMonths.coerceIn(0, max(0, tenureMonths - 1))
        val annualOdInt = if (odAssumedUtilized > 0.0 && odAnnualRatePct > 0.0) {
            odAssumedUtilized * (odAnnualRatePct / 100.0)
        } else 0.0

        val rawRows = when {
            safePrincipal <= 0.0 -> emptyList()
            mode == AmortizationMode.PROJECT_SCHEDULE ->
                FinancialProjectionCalculator.computeMonthlyTermLoanSchedule(
                    principal = safePrincipal,
                    annualRatePct = safeRate,
                    tenureMonths = tenureMonths,
                    moratoriumMonths = safeMoratorium
                )
            else -> computeFixedEmiMonthlySchedule(
                principal = safePrincipal,
                annualRatePct = safeRate,
                tenureMonths = tenureMonths,
                moratoriumMonths = safeMoratorium
            )
        }

        return buildScheduleFromMonthlyRows(
            mode = mode,
            principal = safePrincipal,
            annualRatePct = safeRate,
            tenureYears = safeTenureYears,
            tenureMonths = tenureMonths,
            moratoriumMonths = safeMoratorium,
            odSanctionedLimit = odSanctionedLimit.coerceAtLeast(0.0),
            odAssumedUtilized = odAssumedUtilized.coerceAtLeast(0.0),
            annualOdInterest = annualOdInt,
            projectionYearsFallback = safeTenureYears,
            rawMonthlyRows = rawRows
        )
    }

    private fun computeFixedEmiMonthlySchedule(
        principal: Double,
        annualRatePct: Double,
        tenureMonths: Int,
        moratoriumMonths: Int
    ): List<TermLoanMonthRow> {
        if (principal <= 0.0 || tenureMonths <= 0) return emptyList()
        val rows = ArrayList<TermLoanMonthRow>(tenureMonths)
        val monthlyRate = (annualRatePct / 100.0) / 12.0
        val repaymentMonths = max(1, tenureMonths - moratoriumMonths)

        val fixedEmi = if (monthlyRate <= 0.0) {
            principal / repaymentMonths
        } else {
            val factor = (1.0 + monthlyRate).pow(repaymentMonths)
            principal * monthlyRate * factor / (factor - 1.0)
        }

        var balance = principal
        for (m in 1..tenureMonths) {
            val yearNum = ((m - 1) / 12) + 1
            val isMoratorium = m <= moratoriumMonths
            val interest = balance * monthlyRate
            val principalPaid = when {
                isMoratorium -> 0.0
                m == tenureMonths -> balance
                else -> min(balance, max(0.0, fixedEmi - interest))
            }
            val closing = max(0.0, balance - principalPaid)
            rows.add(
                TermLoanMonthRow(
                    monthNumber = m,
                    yearNumber = yearNum,
                    isMoratorium = isMoratorium,
                    openingBalance = balance,
                    principalRepaid = principalPaid,
                    interestCharged = interest,
                    totalInstallment = principalPaid + interest,
                    closingBalance = closing
                )
            )
            balance = closing
        }
        return rows
    }

    private fun buildScheduleFromMonthlyRows(
        mode: AmortizationMode,
        principal: Double,
        annualRatePct: Double,
        tenureYears: Int,
        tenureMonths: Int,
        moratoriumMonths: Int,
        odSanctionedLimit: Double,
        odAssumedUtilized: Double,
        annualOdInterest: Double,
        projectionYearsFallback: Int,
        rawMonthlyRows: List<TermLoanMonthRow>
    ): LoanAmortizationSchedule {
        val hasTermLoan = principal > 0.0 && rawMonthlyRows.isNotEmpty()
        val hasOdCc = odSanctionedLimit > 0.0

        var runningPrincipal = 0.0
        var runningInterest = 0.0
        val monthlyRows = rawMonthlyRows.map { row ->
            runningPrincipal += row.principalRepaid
            runningInterest += row.interestCharged
            MonthlyAmortizationRow(
                monthNumber = row.monthNumber,
                yearNumber = row.yearNumber,
                isMoratorium = row.isMoratorium,
                openingBalance = row.openingBalance,
                principalPaid = row.principalRepaid,
                interestPaid = row.interestCharged,
                totalInstallment = row.totalInstallment,
                closingBalance = row.closingBalance,
                cumulativePrincipal = runningPrincipal,
                cumulativeInterest = runningInterest
            )
        }

        val yearlyRows: List<YearlyAmortizationRow> = if (hasTermLoan) {
            val grouped = monthlyRows.groupBy { it.yearNumber }
            val maxYear = grouped.keys.maxOrNull() ?: tenureYears
            var cumPrin = 0.0
            var cumInt = 0.0
            (1..maxYear).mapNotNull { yr ->
                val yrMonths = grouped[yr].orEmpty()
                if (yrMonths.isEmpty()) return@mapNotNull null
                val opening = yrMonths.first().openingBalance
                val closing = yrMonths.last().closingBalance
                val yrPrincipal = yrMonths.sumOf { it.principalPaid }
                val yrInterest = yrMonths.sumOf { it.interestPaid }
                val yrInstallment = yrPrincipal + yrInterest
                val yrOdInt = if (hasOdCc) annualOdInterest else 0.0
                val totalOutflow = yrInstallment + yrOdInt
                cumPrin += yrPrincipal
                cumInt += yrInterest

                val denom = if (yrInstallment > 0.0) yrInstallment else 1.0
                val principalShare = (yrPrincipal / denom) * 100.0
                val interestShare = (yrInterest / denom) * 100.0
                val payoffPct = if (principal > 0.0) {
                    ((cumPrin / principal) * 100.0).coerceIn(0.0, 100.0)
                } else 100.0

                YearlyAmortizationRow(
                    year = yr,
                    monthsInYear = yrMonths.size,
                    moratoriumMonthsInYear = yrMonths.count { it.isMoratorium },
                    openingBalance = opening,
                    principalPaid = yrPrincipal,
                    interestPaid = yrInterest,
                    totalInstallment = yrInstallment,
                    odCcInterest = yrOdInt,
                    totalDebtOutflow = totalOutflow,
                    closingBalance = closing,
                    cumulativePrincipal = cumPrin,
                    cumulativeInterest = cumInt,
                    principalSharePct = principalShare,
                    interestSharePct = interestShare,
                    payoffProgressPct = payoffPct,
                    monthlyRows = yrMonths
                )
            }
        } else if (hasOdCc) {
            var cumOdInt = 0.0
            (1..projectionYearsFallback).map { yr ->
                cumOdInt += annualOdInterest
                YearlyAmortizationRow(
                    year = yr,
                    monthsInYear = 12,
                    moratoriumMonthsInYear = 0,
                    openingBalance = odAssumedUtilized,
                    principalPaid = 0.0,
                    interestPaid = 0.0,
                    totalInstallment = 0.0,
                    odCcInterest = annualOdInterest,
                    totalDebtOutflow = annualOdInterest,
                    closingBalance = odAssumedUtilized,
                    cumulativePrincipal = 0.0,
                    cumulativeInterest = cumOdInt,
                    principalSharePct = 0.0,
                    interestSharePct = 100.0,
                    payoffProgressPct = 0.0,
                    monthlyRows = emptyList()
                )
            }
        } else {
            emptyList()
        }

        val totalPrincipalPaid = yearlyRows.sumOf { it.principalPaid }
        val totalTlInterest = yearlyRows.sumOf { it.interestPaid }
        val totalOdInterest = yearlyRows.sumOf { it.odCcInterest }
        val totalInterestAll = totalTlInterest + totalOdInterest
        val totalPayable = totalPrincipalPaid + totalInterestAll

        val nonMoratoriumRows = monthlyRows.filterNot { it.isMoratorium }
        val firstRepayment = nonMoratoriumRows.firstOrNull()?.totalInstallment
            ?: monthlyRows.firstOrNull()?.totalInstallment ?: 0.0
        val lastRepayment = nonMoratoriumRows.lastOrNull()?.totalInstallment
            ?: monthlyRows.lastOrNull()?.totalInstallment ?: 0.0
        val avgInstallment = if (nonMoratoriumRows.isNotEmpty()) {
            nonMoratoriumRows.sumOf { it.totalInstallment } / nonMoratoriumRows.size
        } else if (hasOdCc) {
            annualOdInterest / 12.0
        } else 0.0

        val tlTotal = totalPrincipalPaid + totalTlInterest
        val principalPct = if (tlTotal > 0.0) (totalPrincipalPaid / tlTotal) * 100.0 else 0.0
        val interestPct = if (tlTotal > 0.0) (totalTlInterest / tlTotal) * 100.0 else 0.0
        val intToPrinPct = if (totalPrincipalPaid > 0.0) {
            (totalTlInterest / totalPrincipalPaid) * 100.0
        } else 0.0

        return LoanAmortizationSchedule(
            mode = mode,
            principalAmount = principal,
            annualInterestRatePct = annualRatePct,
            tenureYears = yearlyRows.size.coerceAtLeast(tenureYears),
            tenureMonths = tenureMonths,
            moratoriumMonths = moratoriumMonths,
            repaymentMonths = max(1, tenureMonths - moratoriumMonths),
            firstRepaymentInstallment = firstRepayment,
            averageMonthlyInstallment = avgInstallment,
            lastRepaymentInstallment = lastRepayment,
            totalPrincipalPaid = totalPrincipalPaid,
            totalTermLoanInterest = totalTlInterest,
            totalOdInterest = totalOdInterest,
            totalInterestAllFacilities = totalInterestAll,
            totalAmountPayable = totalPayable,
            principalPctOfTotal = principalPct,
            interestPctOfTotal = interestPct,
            interestToPrincipalRatioPct = intToPrinPct,
            hasTermLoan = hasTermLoan,
            hasOdCc = hasOdCc,
            odSanctionedLimit = odSanctionedLimit,
            odAssumedUtilized = odAssumedUtilized,
            yearlyRows = yearlyRows,
            monthlyRows = monthlyRows
        )
    }
}
