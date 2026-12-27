package com.example.engine

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round

data class EmiAmortizationYear(
    val year: Int,
    val openingBalance: Double,
    val principalPaid: Double,
    val interestPaid: Double,
    val totalPayment: Double,
    val closingBalance: Double,
    val includesMoratorium: Boolean
)

data class EmiCalculationResult(
    val principal: Double,
    val annualRatePct: Double,
    val tenureYears: Int,
    val moratoriumMonths: Int,
    val repaymentMonths: Int,
    val monthlyEmi: Double,
    val moratoriumMonthlyInterest: Double,
    val totalInterest: Double,
    val totalPayable: Double,
    val principalSharePct: Double,
    val interestSharePct: Double,
    val annualDebtServicePeak: Double,
    val yearlySchedule: List<EmiAmortizationYear>
)

/**
 * Pure deterministic reducing-balance EMI calculator with MSME moratorium support
 * and complete year-by-year amortization breakdown.
 */
object EmiCalculatorEngine {

    fun calculate(
        principal: Double,
        annualRatePct: Double,
        tenureYears: Int,
        moratoriumMonths: Int = 0
    ): EmiCalculationResult {
        val safePrincipal = max(0.0, principal)
        val safeRate = annualRatePct.coerceIn(0.0, 48.0)
        val safeYears = tenureYears.coerceIn(1, 30)
        val totalMonths = safeYears * 12
        val safeMoratorium = moratoriumMonths.coerceIn(0, max(0, totalMonths - 6))
        val repaymentMonths = max(1, totalMonths - safeMoratorium)

        if (safePrincipal <= 0.0) {
            return EmiCalculationResult(
                principal = 0.0,
                annualRatePct = safeRate,
                tenureYears = safeYears,
                moratoriumMonths = safeMoratorium,
                repaymentMonths = repaymentMonths,
                monthlyEmi = 0.0,
                moratoriumMonthlyInterest = 0.0,
                totalInterest = 0.0,
                totalPayable = 0.0,
                principalSharePct = 100.0,
                interestSharePct = 0.0,
                annualDebtServicePeak = 0.0,
                yearlySchedule = emptyList()
            )
        }

        val monthlyRate = (safeRate / 100.0) / 12.0
        val moratoriumMonthlyInt = safePrincipal * monthlyRate

        val monthlyEmi = if (monthlyRate <= 0.0) {
            safePrincipal / repaymentMonths
        } else {
            val factor = (1.0 + monthlyRate).pow(repaymentMonths.toDouble())
            safePrincipal * monthlyRate * factor / (factor - 1.0)
        }

        // Build exact month-by-month reducing-balance schedule and aggregate by year
        var balance = safePrincipal
        var totalInterestAcc = 0.0
        val yearlyRows = mutableListOf<EmiAmortizationYear>()

        var yrOpening = balance
        var yrPrincipal = 0.0
        var yrInterest = 0.0
        var yrHasMoratorium = false

        for (m in 1..totalMonths) {
            val isMoratorium = m <= safeMoratorium
            if (isMoratorium) yrHasMoratorium = true

            val interest = balance * monthlyRate
            val principalPaid = when {
                isMoratorium -> 0.0
                m == totalMonths -> balance
                else -> min(balance, max(0.0, monthlyEmi - interest))
            }
            val closing = max(0.0, balance - principalPaid)

            yrPrincipal += principalPaid
            yrInterest += interest
            totalInterestAcc += interest
            balance = closing

            val isYearEnd = (m % 12 == 0) || (m == totalMonths)
            if (isYearEnd) {
                val yearNum = ((m - 1) / 12) + 1
                yearlyRows.add(
                    EmiAmortizationYear(
                        year = yearNum,
                        openingBalance = roundRupee(yrOpening),
                        principalPaid = roundRupee(yrPrincipal),
                        interestPaid = roundRupee(yrInterest),
                        totalPayment = roundRupee(yrPrincipal + yrInterest),
                        closingBalance = if (m == totalMonths) 0.0 else roundRupee(balance),
                        includesMoratorium = yrHasMoratorium
                    )
                )
                yrOpening = balance
                yrPrincipal = 0.0
                yrInterest = 0.0
                yrHasMoratorium = false
            }
        }

        val totalPayable = safePrincipal + totalInterestAcc
        val principalPct = if (totalPayable > 0.0) (safePrincipal / totalPayable) * 100.0 else 100.0
        val interestPct = if (totalPayable > 0.0) (totalInterestAcc / totalPayable) * 100.0 else 0.0
        val peakAnnualOutflow = yearlyRows.maxOfOrNull { it.totalPayment } ?: (monthlyEmi * 12.0)

        return EmiCalculationResult(
            principal = safePrincipal,
            annualRatePct = safeRate,
            tenureYears = safeYears,
            moratoriumMonths = safeMoratorium,
            repaymentMonths = repaymentMonths,
            monthlyEmi = monthlyEmi,
            moratoriumMonthlyInterest = moratoriumMonthlyInt,
            totalInterest = totalInterestAcc,
            totalPayable = totalPayable,
            principalSharePct = principalPct,
            interestSharePct = interestPct,
            annualDebtServicePeak = peakAnnualOutflow,
            yearlySchedule = yearlyRows
        )
    }

    /**
     * Estimates indicative DSCR for a simulated EMI against average annual operating cash available
     * (PAT + Depreciation + Term Loan Interest) from the current project projection.
     */
    fun estimateIndicativeDscr(
        emiResult: EmiCalculationResult,
        avgAnnualCashBeforeTermInterest: Double
    ): Double? {
        if (emiResult.annualDebtServicePeak <= 0.0 || avgAnnualCashBeforeTermInterest <= 0.0) return null
        return avgAnnualCashBeforeTermInterest / emiResult.annualDebtServicePeak
    }

    private fun roundRupee(value: Double): Double = round(value * 100.0) / 100.0
}
