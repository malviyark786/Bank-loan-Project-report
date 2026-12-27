package com.example.engine

import com.example.model.HistoricalYearInput
import com.example.model.HistoricalYearSnapshot
import com.example.model.ProjectInput
import com.example.model.ProjectReportOutput
import com.example.model.YearlyBalanceSheet
import com.example.model.YearlyPnL
import kotlin.math.max
import kotlin.math.round

/**
 * Generates auto-prefilled 2-year historical financial statements (FY-2 Actual & FY-1 Provisional)
 * for existing / expanding businesses and converts editable user overrides into strictly balanced
 * P&L and Balance Sheet snapshots compatible with Detailed P&L and CMA Forms II & III.
 */
object HistoricalDataBuilder {

    fun buildDefaultHistoricalInputs(
        input: ProjectInput,
        yr1Pnl: YearlyPnL,
        yr1Bs: YearlyBalanceSheet,
        openingBs: YearlyBalanceSheet
    ): List<HistoricalYearInput> {
        return listOf(
            estimateYear(
                label = "FY-2 (Act)",
                isProvisional = false,
                scale = 0.72,
                input = input,
                yr1Pnl = yr1Pnl,
                yr1Bs = yr1Bs,
                openingBs = openingBs
            ),
            estimateYear(
                label = "FY-1 (Prov)",
                isProvisional = true,
                scale = 0.86,
                input = input,
                yr1Pnl = yr1Pnl,
                yr1Bs = yr1Bs,
                openingBs = openingBs
            )
        )
    }

    fun buildDefaultHistoricalInputs(report: ProjectReportOutput): List<HistoricalYearInput> {
        val yr1Pnl = report.pnlYears.firstOrNull() ?: return emptyList()
        val yr1Bs = report.balanceSheetYears.firstOrNull() ?: return emptyList()
        return buildDefaultHistoricalInputs(report.input, yr1Pnl, yr1Bs, report.openingBalanceSheet)
    }

    fun buildSnapshots(
        input: ProjectInput,
        yr1Pnl: YearlyPnL,
        yr1Bs: YearlyBalanceSheet,
        openingBs: YearlyBalanceSheet
    ): List<HistoricalYearSnapshot> {
        if (!input.includeHistoricalYears) return emptyList()
        val sourceInputs = if (input.historicalYearOverrides.isNotEmpty()) {
            input.historicalYearOverrides
        } else {
            buildDefaultHistoricalInputs(input, yr1Pnl, yr1Bs, openingBs)
        }
        return sourceInputs.mapIndexed { idx, h ->
            toBalancedSnapshot(h, yearIndex = -(sourceInputs.size - idx), input = input)
        }
    }

    private fun estimateYear(
        label: String,
        isProvisional: Boolean,
        scale: Double,
        input: ProjectInput,
        yr1Pnl: YearlyPnL,
        yr1Bs: YearlyBalanceSheet,
        openingBs: YearlyBalanceSheet
    ): HistoricalYearInput {
        val sales = roundRupee(yr1Pnl.grossSales * scale)
        val rm = roundRupee(yr1Pnl.rawMaterialCost * scale)
        val opEx = roundRupee(
            (yr1Pnl.staffSalaries + yr1Pnl.powerAndUtilities + yr1Pnl.rentAndAdmin + yr1Pnl.sellingAndMisc) * scale
        )
        val dep = roundRupee(yr1Pnl.depreciation * (scale * 0.85))
        val existingInterest = if (input.existingLoan.hasExistingLoan) {
            roundRupee(
                input.existingLoan.existingTermLoanBalance * (input.existingLoan.existingTermLoanRate / 100.0) +
                    input.existingLoan.existingOdLimit * (input.existingLoan.existingOdUtilizedPct / 100.0) * (input.existingLoan.existingOdRate / 100.0)
            )
        } else {
            roundRupee(yr1Pnl.totalInterest * 0.25)
        }
        val pbt = sales - rm - opEx - dep - existingInterest
        val tax = if (pbt > 0.0) roundRupee(pbt * (input.taxRatePct.coerceIn(0.0, 40.0) / 100.0)) else 0.0

        val netFa = roundRupee(max(openingBs.netFixedAssets * scale * 0.72, dep * 4.5))
        val inv = roundRupee(yr1Bs.inventory * scale)
        val rec = roundRupee(yr1Bs.receivables * scale)
        val cash = roundRupee(max(sales * 0.04, 25_000.0))
        val totalAssetsEst = netFa + inv + rec + cash

        val termLoan = if (input.existingLoan.hasExistingLoan) {
            roundRupee(input.existingLoan.existingTermLoanBalance * (if (isProvisional) 1.05 else 1.25))
        } else {
            roundRupee(totalAssetsEst * 0.14)
        }
        val stBank = if (input.existingLoan.hasExistingLoan) {
            roundRupee(input.existingLoan.existingOdLimit * (input.existingLoan.existingOdUtilizedPct / 100.0) * scale)
        } else {
            roundRupee(totalAssetsEst * 0.08)
        }
        val creditors = roundRupee(yr1Bs.sundryCreditors * scale)
        val nw = roundRupee(max(25_000.0, totalAssetsEst - termLoan - stBank - creditors))

        return HistoricalYearInput(
            label = label,
            isProvisional = isProvisional,
            grossSales = sales,
            rawMaterialCost = rm,
            operatingExpenses = opEx,
            depreciation = dep,
            interest = existingInterest,
            incomeTax = tax,
            netFixedAssets = netFa,
            inventory = inv,
            receivables = rec,
            cashAndBank = cash,
            netWorth = nw,
            termLoanBalance = termLoan,
            shortTermBankBorrowing = stBank,
            sundryCreditors = creditors
        )
    }

    private fun toBalancedSnapshot(
        h: HistoricalYearInput,
        yearIndex: Int,
        input: ProjectInput
    ): HistoricalYearSnapshot {
        val sales = h.grossSales.coerceAtLeast(0.0)
        val rm = h.rawMaterialCost.coerceAtLeast(0.0)
        val otherOpEx = h.operatingExpenses.coerceAtLeast(0.0)

        // Split non-RM operating expenses proportionately using template/input ratios so Detailed P&L sub-heads sum with ₹0 variance
        val nonRmWeightSum = (input.staffSalaryPctOfSales + input.powerUtilitiesPctOfSales +
            input.rentAdminPctOfSales + input.sellingMiscPctOfSales).coerceAtLeast(1.0)
        val staff = roundRupee(otherOpEx * (input.staffSalaryPctOfSales / nonRmWeightSum))
        val power = roundRupee(otherOpEx * (input.powerUtilitiesPctOfSales / nonRmWeightSum))
        val rentAdmin = roundRupee(otherOpEx * (input.rentAdminPctOfSales / nonRmWeightSum))
        val selling = roundRupee(max(0.0, otherOpEx - staff - power - rentAdmin))

        val totalOpEx = rm + staff + power + rentAdmin + selling
        val grossProfit = sales - rm - staff - power
        val ebitda = sales - totalOpEx
        val dep = h.depreciation.coerceAtLeast(0.0)
        val ebit = ebitda - dep
        val totalInt = h.interest.coerceAtLeast(0.0)
        val tlInt = if (h.termLoanBalance + h.shortTermBankBorrowing > 0.0) {
            roundRupee(totalInt * (h.termLoanBalance / (h.termLoanBalance + h.shortTermBankBorrowing)))
        } else totalInt
        val odInt = roundRupee(max(0.0, totalInt - tlInt))
        val pbt = ebit - totalInt
        val tax = h.incomeTax.coerceAtLeast(0.0)
        val pat = pbt - tax
        val drawings = if (pat > 0.0) roundRupee(pat * (input.proprietorDrawingsPct.coerceIn(0.0, 50.0) / 100.0)) else 0.0
        val retained = pat - drawings

        val pnl = YearlyPnL(
            year = yearIndex,
            capacityUtilizationPct = if (h.isProvisional) 85.0 else 72.0,
            grossSales = sales,
            rawMaterialCost = rm,
            staffSalaries = staff,
            powerAndUtilities = power,
            rentAndAdmin = rentAdmin,
            sellingAndMisc = selling,
            totalOperatingExpenses = totalOpEx,
            grossProfit = grossProfit,
            ebitda = ebitda,
            depreciation = dep,
            ebit = ebit,
            interestOnTermLoan = tlInt,
            interestOnOdCc = odInt,
            totalInterest = totalInt,
            profitBeforeTax = pbt,
            incomeTax = tax,
            profitAfterTax = pat,
            proprietorDrawings = drawings,
            retainedProfit = retained,
            cashAccrual = pat + dep
        )

        val netFa = h.netFixedAssets.coerceAtLeast(0.0)
        val grossFa = roundRupee(netFa + dep)
        val inv = h.inventory.coerceAtLeast(0.0)
        val rec = h.receivables.coerceAtLeast(0.0)
        val cash = h.cashAndBank.coerceAtLeast(0.0)
        val nw = h.netWorth.coerceAtLeast(0.0)
        val tl = h.termLoanBalance.coerceAtLeast(0.0)
        val stBank = h.shortTermBankBorrowing.coerceAtLeast(0.0)
        val creditors = h.sundryCreditors.coerceAtLeast(0.0)

        val rawAssets = netFa + inv + rec + cash
        val rawLiabEq = nw + tl + stBank + creditors
        val diff = roundRupee(rawAssets - rawLiabEq)

        // Absorb any manual override gap into Other Current Liabilities or Other Current Assets so Form III stays reconciled
        val otherCl = if (diff > 0.0) diff else 0.0
        val otherCa = if (diff < 0.0) -diff else 0.0

        val totalCl = stBank + creditors + otherCl
        val totalOutsideLiab = tl + totalCl
        val totalLiabEq = nw + totalOutsideLiab
        val totalCa = inv + rec + cash + otherCa
        val totalAssets = netFa + totalCa

        val openingCap = max(0.0, nw - max(0.0, retained))
        val bs = YearlyBalanceSheet(
            year = yearIndex,
            openingCapital = openingCap,
            retainedEarningsAdded = nw - openingCap,
            netWorth = nw,
            proposedTermLoanBalance = 0.0,
            existingTermLoanBalance = tl,
            totalTermLiabilities = tl,
            shortTermBankBorrowings = stBank,
            sundryCreditors = creditors,
            otherCurrentLiabilities = otherCl,
            totalCurrentLiabilities = totalCl,
            totalOutsideLiabilities = totalOutsideLiab,
            totalLiabilitiesAndEquity = totalLiabEq,
            grossFixedAssets = grossFa,
            accumulatedDepreciation = dep,
            netFixedAssets = netFa,
            inventory = inv,
            receivables = rec,
            cashAndBankBalance = cash,
            otherCurrentAssets = otherCa,
            totalCurrentAssets = totalCa,
            totalAssets = totalAssets
        )

        return HistoricalYearSnapshot(
            label = h.label,
            isProvisional = h.isProvisional,
            pnl = pnl,
            balanceSheet = bs
        )
    }

    private fun roundRupee(value: Double): Double = round(value)
}
