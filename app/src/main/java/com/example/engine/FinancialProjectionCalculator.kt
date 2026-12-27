package com.example.engine

import com.example.data.IndustryTemplateLibrary
import com.example.model.FixedAssetDepreciationRow
import com.example.model.HistoricalYearSnapshot
import com.example.model.IndustryTemplate
import com.example.model.LoanScheduleYear
import com.example.model.LoanType
import com.example.model.MeansOfFinance
import com.example.model.ProjectCostBreakdown
import com.example.model.ProjectInput
import com.example.model.SubsidyBreakdown
import com.example.model.TermLoanMonthRow
import com.example.model.YearlyBalanceSheet
import com.example.model.YearlyCashFlow
import com.example.model.YearlyPnL
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round

/**
 * Result of the deterministic core financial projection calculation.
 *
 * Links Capital Structure, Debt Schedules (incl. PMEGP/CMEGP 3-Yr TDR Subsidy lock-in),
 * Custom Asset-Wise WDV Depreciation, Multi-Year Profit & Loss, Opening & Projected
 * Balance Sheets (strictly balanced: Assets == Liabilities + Equity), Indirect-Method
 * Cash Flow Statements (strictly reconciled: Opening Cash + Net CF == Balance Sheet Closing Cash),
 * and Optional 2-Year Historical Actual/Provisional Statements.
 */
data class CoreFinancialProjection(
    val input: ProjectInput,
    val template: IndustryTemplate,
    val effectiveTermLoanRate: Double,
    val effectiveOdRate: Double,
    val projectCost: ProjectCostBreakdown,
    val meansOfFinance: MeansOfFinance,
    val monthlyTermLoanSchedule: List<TermLoanMonthRow>,
    val annualLoanSchedule: List<LoanScheduleYear>,
    val openingBalanceSheet: YearlyBalanceSheet,
    val pnlYears: List<YearlyPnL>,
    val balanceSheetYears: List<YearlyBalanceSheet>,
    val cashFlowYears: List<YearlyCashFlow>,
    val subsidyBreakdown: SubsidyBreakdown? = null,
    val historicalYears: List<HistoricalYearSnapshot> = emptyList(),
    val fixedAssetSchedule: List<FixedAssetDepreciationRow> = emptyList()
)

private data class FacilitySplit(
    val proposedTermLoan: Double,
    val proposedOdLimit: Double,
    val assumedOdUtilized: Double
)

private data class CapitalStructureResult(
    val projectCost: ProjectCostBreakdown,
    val meansOfFinance: MeansOfFinance,
    val openingCashSeed: Double
)

/**
 * Core deterministic financial projection calculator for LoanReport Pro.
 *
 * Consumes [ProjectInput] (or [FinancialDefaultSetup.defaultNewProject] by default) and computes:
 * 1. Project Cost & Means of Finance for Term Loan, OD/CC, or Combined facilities.
 * 2. Monthly & Annual Term Loan Amortization (with moratorium) + OD/CC Utilization Interest.
 * 3. Opening Balance Sheet (Year 0) with exact Assets == Liabilities + Equity identity.
 * 4. Multi-year linked Profit & Loss (P&L), Cash Flow (Indirect Method), and Balance Sheet
 *    projections with zero rounding drift or balancing plugs.
 */
object FinancialProjectionCalculator {

    private const val CURRENT_RATIO_LOWER_TRIGGER = 1.34
    private const val CURRENT_RATIO_TARGET = 2.40
    private const val CURRENT_RATIO_UPPER_TRIGGER = 2.75

    /**
     * Computes Term Loan amount from Total Project Cost (which includes promoter margin):
     * Term Loan = Project Cost - Promoter Margin.
     */
    fun computeTermLoanFromProjectCost(
        projectCost: Double,
        promoterContributionPct: Double
    ): Double {
        val safeCost = projectCost.coerceAtLeast(0.0)
        if (safeCost <= 0.0) return 10_000.0
        val promoterShare = promoterContributionPct.coerceIn(5.0, 75.0) / 100.0
        val marginAmount = roundRupee(safeCost * promoterShare)
        return roundRupee(safeCost - marginAmount).coerceAtLeast(10_000.0)
    }

    /**
     * Inverse helper for Term Loan: derives Total Project Cost (inclusive of margin) from Term Loan amount.
     */
    fun computeProjectCostFromTermLoan(
        termLoanAmount: Double,
        promoterContributionPct: Double
    ): Double {
        val safeLoan = termLoanAmount.coerceAtLeast(10_000.0)
        val promoterShare = promoterContributionPct.coerceIn(5.0, 75.0) / 100.0
        return roundRupee(safeLoan / (1.0 - promoterShare))
    }

    /**
     * For Working Capital Limits (OD/CC), the bank limit stays 100% equal to the customer's demanded
     * limit (never reduced by margin). The required promoter margin is auto-calculated on top and
     * excluded from the bank limit:
     *   Total Working Capital = Limit / (1 - Margin%)
     *   Auto Promoter Margin  = Total Working Capital - Limit
     */
    fun computeWorkingCapitalTotalWithAutoMargin(
        limitAmount: Double,
        promoterContributionPct: Double
    ): Pair<Double, Double> {
        val safeLimit = limitAmount.coerceAtLeast(0.0)
        if (safeLimit <= 0.0) return 0.0 to 0.0
        val promoterShare = promoterContributionPct.coerceIn(5.0, 75.0) / 100.0
        val totalWc = roundRupee(safeLimit / (1.0 - promoterShare))
        val autoMargin = roundRupee(max(0.0, totalWc - safeLimit))
        return totalWc to autoMargin
    }

    /**
     * Derives the recommended bank loan amount from an entered Machinery Cost using the
     * promoter margin (e.g., 20% margin -> 80% Term Loan financing of machinery cost).
     * Working Capital Limits (OD/CC) never deduct margin from the demanded limit.
     */
    fun computeLoanAmountFromMachineryCost(
        machineryCost: Double,
        promoterContributionPct: Double,
        loanType: LoanType = LoanType.TERM_LOAN,
        termLoanSplitPct: Double = 70.0
    ): Double {
        val safeMachinery = machineryCost.coerceAtLeast(0.0)
        if (safeMachinery <= 0.0) return 10_000.0
        val financedTermLoan = computeTermLoanFromProjectCost(safeMachinery, promoterContributionPct)
        val derived = when (loanType) {
            LoanType.TERM_LOAN -> financedTermLoan
            LoanType.BOTH -> {
                val tlShare = termLoanSplitPct.coerceIn(10.0, 90.0) / 100.0
                roundRupee(financedTermLoan / tlShare)
            }
            LoanType.OD_CC -> roundRupee(safeMachinery)
        }
        return derived.coerceAtLeast(10_000.0)
    }

    fun calculate(
        input: ProjectInput = FinancialDefaultSetup.defaultNewProject(),
        customIndustryRates: Map<String, Pair<Double, Double>> = emptyMap(),
        projectionYears: Int = FinancialDefaultSetup.DEFAULT_PROJECTION_YEARS
    ): CoreFinancialProjection {
        val years = projectionYears.coerceIn(1, 10)
        val template = IndustryTemplateLibrary.findById(input.industryId)
        val defaultRates = customIndustryRates[template.id]
            ?: (template.defaultInterestRate to template.defaultOdInterestRate)

        val effectiveTlRate = if (input.useDefaultInterestRate) {
            defaultRates.first
        } else {
            input.manualInterestRate.coerceIn(1.0, 36.0)
        }
        val effectiveOdRate = if (input.useDefaultInterestRate) {
            defaultRates.second
        } else {
            input.manualOdInterestRate.coerceIn(1.0, 36.0)
        }

        // Step 1: Resolve facility split, Project Cost, and Means of Finance
        val split = resolveFacilitySplit(input)
        val capital = computeCapitalStructure(input, template, split)

        // Step 2: Resolve existing loans & build Monthly/Annual Debt Schedules
        val existingTlOpening = if (input.existingLoan.hasExistingLoan) {
            input.existingLoan.existingTermLoanBalance.coerceAtLeast(0.0)
        } else 0.0
        val existingOdLimit = if (input.existingLoan.hasExistingLoan) {
            input.existingLoan.existingOdLimit.coerceAtLeast(0.0)
        } else 0.0
        val existingOdUtilized = roundRupee(
            existingOdLimit * (input.existingLoan.existingOdUtilizedPct.coerceIn(0.0, 100.0) / 100.0)
        )

        val tenureMonths = input.loanTenureYears.coerceIn(1, 10) * 12
        val moratoriumMonths = input.moratoriumMonths.coerceIn(0, max(0, tenureMonths - 12))

        // PMEGP / CMEGP Subsidy & 3-Year TDR Lock-In Interest Offset
        val subsidyConfig = input.subsidyConfig
        val activeSubsidyAmount = if (subsidyConfig.isActive) {
            val rawSubsidy = roundRupee(capital.projectCost.totalProjectCost * (subsidyConfig.subsidyPct / 100.0))
            if (split.proposedTermLoan > 0.0) min(rawSubsidy, split.proposedTermLoan) else rawSubsidy
        } else 0.0
        val subsidyLockInMonths = if (subsidyConfig.isActive) subsidyConfig.lockInYears.coerceIn(1, 5) * 12 else 0
        val subsidyInterestOffset = if (subsidyConfig.isActive && split.proposedTermLoan > 0.0) activeSubsidyAmount else 0.0

        val monthlyProposedTl = computeMonthlyTermLoanSchedule(
            principal = split.proposedTermLoan,
            annualRatePct = effectiveTlRate,
            tenureMonths = tenureMonths,
            moratoriumMonths = moratoriumMonths,
            subsidyInterestOffset = subsidyInterestOffset,
            subsidyLockInMonths = subsidyLockInMonths
        )
        val subsidyBreakdown = if (subsidyConfig.isActive) {
            val monthlyRate = (effectiveTlRate / 100.0) / 12.0
            val interestSaved = if (subsidyInterestOffset > 0.0) {
                roundRupee(
                    monthlyProposedTl.filter { it.monthNumber <= subsidyLockInMonths }
                        .sumOf { min(it.openingBalance, subsidyInterestOffset) * monthlyRate }
                )
            } else 0.0
            SubsidyBreakdown(
                scheme = subsidyConfig.scheme,
                category = subsidyConfig.category,
                subsidyPct = subsidyConfig.subsidyPct,
                subsidyAmount = activeSubsidyAmount,
                promoterMarginPct = capital.meansOfFinance.promoterContributionPct,
                promoterMarginAmount = capital.meansOfFinance.promoterContribution,
                lockInYears = subsidyConfig.lockInYears.coerceIn(1, 5),
                interestSavedDuringLockIn = interestSaved,
                effectiveNetLoanAfterAdjustment = roundRupee(max(0.0, split.proposedTermLoan - activeSubsidyAmount)),
                schemeCeilingNote = "${subsidyConfig.scheme.displayName} (${subsidyConfig.category.shortLabel}): ${subsidyConfig.subsidyPct.toInt()}% Margin Money Subsidy parked in ${subsidyConfig.lockInYears}-Yr zero-interest TDR; bank charges no interest on the subsidy portion during lock-in and adjusts it against Term Loan principal post lock-in."
            )
        } else null

        val monthlyExistingTl = if (existingTlOpening > 0.0) {
            computeMonthlyTermLoanSchedule(
                principal = existingTlOpening,
                annualRatePct = input.existingLoan.existingTermLoanRate.coerceIn(1.0, 36.0),
                tenureMonths = input.existingLoan.existingTermLoanRemainingYears.coerceIn(1, 10) * 12,
                moratoriumMonths = 0
            )
        } else emptyList()

        val annualLoanSchedule = computeAnnualLoanSchedule(
            projectionYears = years,
            proposedTermLoan = split.proposedTermLoan,
            proposedOdLimit = split.proposedOdLimit,
            assumedOdUtilized = split.assumedOdUtilized,
            effectiveOdRate = effectiveOdRate,
            existingOdLimit = existingOdLimit,
            existingOdUtilized = existingOdUtilized,
            existingOdRate = input.existingLoan.existingOdRate.coerceIn(1.0, 36.0),
            monthlyProposedTl = monthlyProposedTl,
            monthlyExistingTl = monthlyExistingTl
        )

        // Step 3: Opening Balance Sheet (Year 0 - Commencement)
        val openingBalanceSheet = buildOpeningBalanceSheet(
            projectCost = capital.projectCost,
            meansOfFinance = capital.meansOfFinance,
            openingCashSeed = capital.openingCashSeed,
            proposedTermLoan = split.proposedTermLoan,
            existingTlOpening = existingTlOpening,
            existingOdUtilized = existingOdUtilized
        )

        // Step 4: Linked Multi-Year Projections (P&L -> Indirect Cash Flow -> Balance Sheet)
        val capacities = buildCapacityCurve(input, years)
        val baseYear1Sales = computeBaseYear1Sales(input, template, capital.projectCost, split.proposedOdLimit)

        val depRate = input.depreciationRatePct.coerceIn(0.0, 40.0) / 100.0
        val taxRate = input.taxRatePct.coerceIn(0.0, 40.0) / 100.0
        val drawingsPct = input.proprietorDrawingsPct.coerceIn(0.0, 60.0) / 100.0
        val priceGrowth = input.annualSalesPriceGrowthPct.coerceIn(0.0, 20.0) / 100.0

        // Custom Fixed Asset WDV Tracker (supports separate WDV rates per asset while staying ₹0 balanced)
        val activeCustomAssets = input.customFixedAssets.filter { it.cost > 0.0 }
        val useCustomAssetRates = activeCustomAssets.isNotEmpty()
        val assetTrackers = buildAssetTrackers(
            customAssets = activeCustomAssets,
            projectCost = capital.projectCost,
            existingTlOpening = existingTlOpening,
            defaultDepRatePct = input.depreciationRatePct.coerceIn(0.0, 40.0)
        )
        val assetYearlyDep = Array(assetTrackers.size) { DoubleArray(years) }
        val assetYearlyWdv = Array(assetTrackers.size) { DoubleArray(years) }
        val assetCurrentWdv = DoubleArray(assetTrackers.size) { assetTrackers[it].cost }

        val pnlYears = mutableListOf<YearlyPnL>()
        val balanceSheetYears = mutableListOf<YearlyBalanceSheet>()
        val cashFlowYears = mutableListOf<YearlyCashFlow>()

        var prevBs = openingBalanceSheet
        var prevNetFixedAssets = openingBalanceSheet.netFixedAssets
        var prevAccumDep = 0.0
        var prevProposedTl = split.proposedTermLoan
        var prevExistingTl = existingTlOpening

        for (yr in 1..years) {
            val loanYr = annualLoanSchedule[yr - 1]
            val capPct = capacities[yr - 1]
            val capMultiplier = capPct / capacities[0]
            val escalation = (1.0 + priceGrowth).pow(yr - 1)

            // Compute exact depreciation: per-asset WDV when custom fixed assets are configured, else aggregate WDV
            val yearlyDepreciationOverride: Double? = if (useCustomAssetRates) {
                var sumDep = 0.0
                for (aIdx in assetTrackers.indices) {
                    val rate = assetTrackers[aIdx].depRatePct.coerceIn(0.0, 60.0) / 100.0
                    val dep = roundRupee(assetCurrentWdv[aIdx] * rate)
                    assetCurrentWdv[aIdx] = max(0.0, assetCurrentWdv[aIdx] - dep)
                    assetYearlyDep[aIdx][yr - 1] = dep
                    assetYearlyWdv[aIdx][yr - 1] = assetCurrentWdv[aIdx]
                    sumDep += dep
                }
                sumDep.coerceAtMost(prevNetFixedAssets)
            } else {
                val targetTotalDep = roundRupee(prevNetFixedAssets * depRate)
                var allocatedDep = 0.0
                for (aIdx in assetTrackers.indices) {
                    val dep = if (aIdx == assetTrackers.lastIndex) {
                        max(0.0, targetTotalDep - allocatedDep)
                    } else {
                        val share = if (prevNetFixedAssets > 0.0) assetCurrentWdv[aIdx] / prevNetFixedAssets else 0.0
                        val d = roundRupee(targetTotalDep * share)
                        allocatedDep += d
                        d
                    }
                    assetCurrentWdv[aIdx] = max(0.0, assetCurrentWdv[aIdx] - dep)
                    assetYearlyDep[aIdx][yr - 1] = dep
                    assetYearlyWdv[aIdx][yr - 1] = assetCurrentWdv[aIdx]
                }
                null
            }

            // 4A. Preliminary Projected Profit & Loss Statement
            val basePnl = computeYearlyPnL(
                year = yr,
                input = input,
                capPct = capPct,
                capMultiplier = capMultiplier,
                escalation = escalation,
                baseYear1Sales = baseYear1Sales,
                prevNetFixedAssets = prevNetFixedAssets,
                depRate = depRate,
                taxRate = taxRate,
                drawingsPct = drawingsPct,
                loanYr = loanYr,
                depreciationOverride = yearlyDepreciationOverride
            )

            val newAccumDep = prevAccumDep + basePnl.depreciation
            val closingNetFixedAssets = prevNetFixedAssets - basePnl.depreciation

            // 4B. Working Capital Components & Debt Principal Reconciliation
            val inventoryBase = if (basePnl.rawMaterialCost > 0.0) basePnl.rawMaterialCost else basePnl.totalOperatingExpenses
            val inventory = roundRupee((inventoryBase / 365.0) * input.inventoryDays.coerceIn(0.0, 180.0))
            val receivables = roundRupee((basePnl.grossSales / 365.0) * input.receivableDays.coerceIn(0.0, 180.0))
            val otherCurrentAssets = roundRupee(basePnl.grossSales * (template.otherCurrentAssetsPct / 100.0))
            val creditors = roundRupee((inventoryBase / 365.0) * input.payableDays.coerceIn(0.0, 180.0))
            val baseOtherCurrentLiabilities = roundRupee(
                basePnl.totalOperatingExpenses * (template.otherCurrentLiabilitiesPct / 100.0)
            )

            val closingProposedTl = max(0.0, prevProposedTl - loanYr.termLoanPrincipalRepaid)
            val actualPropPrincipal = prevProposedTl - closingProposedTl
            val closingExistingTl = max(0.0, prevExistingTl - loanYr.existingTlPrincipalRepaid)
            val actualExPrincipal = prevExistingTl - closingExistingTl
            val totalTlPrincipalOutflow = actualPropPrincipal + actualExPrincipal

            val closingStBankBorrowing = loanYr.totalShortTermBankBorrowing

            // 4C. Preliminary Indirect-Method Cash Flow & Current Ratio Band Calibration (1.33x – 2.95x)
            val prelimCashFlow = computeYearlyCashFlow(
                year = yr,
                prevBs = prevBs,
                pnl = basePnl,
                inventory = inventory,
                receivables = receivables,
                otherCurrentAssets = otherCurrentAssets,
                creditors = creditors,
                otherCurrentLiabilities = baseOtherCurrentLiabilities,
                closingStBankBorrowing = closingStBankBorrowing,
                totalTlPrincipalOutflow = totalTlPrincipalOutflow
            )

            val nonCashCa = inventory + receivables + otherCurrentAssets
            val baseCl = closingStBankBorrowing + creditors + baseOtherCurrentLiabilities
            val totalTermLiab = closingProposedTl + closingExistingTl
            val prelimCa = nonCashCa + prelimCashFlow.closingCash
            val prelimCr = if (baseCl > 0.0) prelimCa / baseCl else 0.0

            var extraDrawings = 0.0
            var drawReduction = 0.0
            var extraOcl = 0.0

            if (baseCl > 0.0 && prelimCr > CURRENT_RATIO_UPPER_TRIGGER) {
                // Lever 1: Distribute excess idle cash via realistic proprietor drawings while protecting equity & leverage norms
                val maxExtraByPat = max(0.0, basePnl.profitAfterTax * 0.85 - basePnl.proprietorDrawings)
                val minCashFloor = max(roundRupee(basePnl.grossSales * 0.03), 10_000.0)
                val maxExtraByCash = max(0.0, prelimCashFlow.closingCash - minCashFloor)
                val baseClosingNw = prevBs.netWorth + basePnl.retainedProfit
                val minNwForDe = if (totalTermLiab > 0.0) totalTermLiab / 1.75 else 0.0
                val minNwForTol = (totalTermLiab + baseCl) / 2.55
                val minAllowedNw = max(prevBs.netWorth, max(minNwForDe, minNwForTol))
                val maxExtraByNw = max(0.0, baseClosingNw - minAllowedNw)
                val neededDrawings = max(0.0, prelimCa - CURRENT_RATIO_TARGET * baseCl)

                extraDrawings = roundRupee(
                    minOf(neededDrawings, maxExtraByPat, maxExtraByCash, maxExtraByNw).coerceAtLeast(0.0)
                )

                val afterDrawCash = prelimCashFlow.closingCash - extraDrawings
                val afterDrawCa = nonCashCa + afterDrawCash
                val afterDrawNw = baseClosingNw - extraDrawings
                val afterDrawCr = afterDrawCa / baseCl

                // Lever 2: Recognize accrued expenses & short-term tax provisions when non-cash CA alone exceeds upper CR ceiling
                if (afterDrawCr > CURRENT_RATIO_UPPER_TRIGGER) {
                    val neededOcl = (afterDrawCa - CURRENT_RATIO_TARGET * baseCl) / (CURRENT_RATIO_TARGET - 1.0)
                    val maxOclByTol = max(0.0, 2.90 * afterDrawNw - totalTermLiab - baseCl)
                    extraOcl = roundRupee(min(neededOcl, maxOclByTol).coerceAtLeast(0.0))

                    val postOclCr = (afterDrawCa + extraOcl) / (baseCl + extraOcl)
                    if (postOclCr >= 2.95) {
                        val neededForCeil = (afterDrawCa - 2.80 * baseCl) / (2.80 - 1.0)
                        val maxOclPeak = max(0.0, 3.35 * afterDrawNw - totalTermLiab - baseCl)
                        extraOcl = roundRupee(min(neededForCeil, maxOclPeak).coerceAtLeast(extraOcl))
                    }
                }
            } else if (baseCl > 0.0 && prelimCr in 0.01..CURRENT_RATIO_LOWER_TRIGGER && basePnl.proprietorDrawings > 0.0) {
                // Retain more profit in cash when short-term liquidity approaches the 1.33x floor
                val cashShortfall = max(0.0, 1.38 * baseCl - prelimCa)
                drawReduction = roundRupee(min(basePnl.proprietorDrawings, cashShortfall))
            }

            val finalDrawings = basePnl.proprietorDrawings + extraDrawings - drawReduction
            val pnl = if (finalDrawings != basePnl.proprietorDrawings) {
                basePnl.copy(
                    proprietorDrawings = finalDrawings,
                    retainedProfit = basePnl.profitAfterTax - finalDrawings
                )
            } else {
                basePnl
            }
            pnlYears.add(pnl)

            val otherCurrentLiabilities = baseOtherCurrentLiabilities + extraOcl

            val cashFlow = if (extraDrawings != 0.0 || drawReduction != 0.0 || extraOcl != 0.0) {
                computeYearlyCashFlow(
                    year = yr,
                    prevBs = prevBs,
                    pnl = pnl,
                    inventory = inventory,
                    receivables = receivables,
                    otherCurrentAssets = otherCurrentAssets,
                    creditors = creditors,
                    otherCurrentLiabilities = otherCurrentLiabilities,
                    closingStBankBorrowing = closingStBankBorrowing,
                    totalTlPrincipalOutflow = totalTlPrincipalOutflow
                )
            } else {
                prelimCashFlow
            }
            cashFlowYears.add(cashFlow)

            // 4D. Projected Balance Sheet (Strictly Linked to P&L, Loan Schedule & Cash Flow)
            val bs = computeYearlyBalanceSheet(
                year = yr,
                prevBs = prevBs,
                openingGrossFixedAssets = openingBalanceSheet.grossFixedAssets,
                retainedProfit = pnl.retainedProfit,
                newAccumDep = newAccumDep,
                closingNetFixedAssets = closingNetFixedAssets,
                closingProposedTl = closingProposedTl,
                closingExistingTl = closingExistingTl,
                closingStBankBorrowing = closingStBankBorrowing,
                inventory = inventory,
                receivables = receivables,
                closingCash = cashFlow.closingCash,
                otherCurrentAssets = otherCurrentAssets,
                creditors = creditors,
                otherCurrentLiabilities = otherCurrentLiabilities
            )
            balanceSheetYears.add(bs)

            prevBs = bs
            prevNetFixedAssets = closingNetFixedAssets
            prevAccumDep = newAccumDep
            prevProposedTl = closingProposedTl
            prevExistingTl = closingExistingTl
        }

        val fixedAssetSchedule = assetTrackers.mapIndexed { idx, tracker ->
            FixedAssetDepreciationRow(
                assetId = tracker.id,
                name = tracker.name,
                category = tracker.category,
                grossCost = tracker.cost,
                depreciationRatePct = tracker.depRatePct,
                yearlyDepreciation = assetYearlyDep[idx].toList(),
                yearlyClosingWdv = assetYearlyWdv[idx].toList()
            )
        }

        val historicalYears = if (pnlYears.isNotEmpty() && balanceSheetYears.isNotEmpty()) {
            HistoricalDataBuilder.buildSnapshots(
                input = input,
                yr1Pnl = pnlYears.first(),
                yr1Bs = balanceSheetYears.first(),
                openingBs = openingBalanceSheet
            )
        } else emptyList()

        return CoreFinancialProjection(
            input = input,
            template = template,
            effectiveTermLoanRate = effectiveTlRate,
            effectiveOdRate = effectiveOdRate,
            projectCost = capital.projectCost,
            meansOfFinance = capital.meansOfFinance,
            monthlyTermLoanSchedule = monthlyProposedTl,
            annualLoanSchedule = annualLoanSchedule,
            openingBalanceSheet = openingBalanceSheet,
            pnlYears = pnlYears,
            balanceSheetYears = balanceSheetYears,
            cashFlowYears = cashFlowYears,
            subsidyBreakdown = subsidyBreakdown,
            historicalYears = historicalYears,
            fixedAssetSchedule = fixedAssetSchedule
        )
    }

    private fun resolveFacilitySplit(input: ProjectInput): FacilitySplit {
        val totalLoan = input.loanAmountRequired.coerceAtLeast(10_000.0)
        val odUtilPct = input.odUtilizationPct.coerceIn(10.0, 100.0) / 100.0

        val proposedTermLoan: Double
        val proposedOdLimit: Double
        when (input.loanType) {
            LoanType.TERM_LOAN -> {
                proposedTermLoan = totalLoan
                proposedOdLimit = 0.0
            }
            LoanType.OD_CC -> {
                proposedTermLoan = 0.0
                proposedOdLimit = totalLoan
            }
            LoanType.BOTH -> {
                val exactTl = input.customTermLoanAmount?.takeIf { it > 0.0 }
                if (exactTl != null) {
                    val maxTl = (totalLoan - 1_000.0).coerceAtLeast(1_000.0)
                    proposedTermLoan = roundRupee(exactTl.coerceIn(1_000.0, maxTl))
                    proposedOdLimit = roundRupee((totalLoan - proposedTermLoan).coerceAtLeast(0.0))
                } else {
                    val tlShare = input.termLoanSplitPct.coerceIn(1.0, 99.0) / 100.0
                    proposedTermLoan = roundRupee(totalLoan * tlShare)
                    proposedOdLimit = roundRupee(totalLoan - proposedTermLoan)
                }
            }
        }
        return FacilitySplit(
            proposedTermLoan = proposedTermLoan,
            proposedOdLimit = proposedOdLimit,
            assumedOdUtilized = roundRupee(proposedOdLimit * odUtilPct)
        )
    }

    private fun computeCapitalStructure(
        input: ProjectInput,
        template: IndustryTemplate,
        split: FacilitySplit
    ): CapitalStructureResult {
        val proposedTermLoan = split.proposedTermLoan
        val proposedOdLimit = split.proposedOdLimit
        val assumedOdUtilized = split.assumedOdUtilized

        // Optional custom fixed asset schedule overrides default fixed-asset allocation cleanly
        val activeCustomAssets = input.customFixedAssets.filter { it.cost > 0.0 }
        val customAssetBuckets = if (activeCustomAssets.isNotEmpty()) {
            var cMach = 0.0
            var cFurn = 0.0
            var cCivil = 0.0
            var cPreOp = 0.0
            activeCustomAssets.forEach { asset ->
                val cat = asset.category.lowercase()
                val cost = roundRupee(asset.cost)
                when {
                    cat.contains("civil") || cat.contains("building") || cat.contains("shed") || cat.contains("interior") -> cCivil += cost
                    cat.contains("furniture") || cat.contains("fixture") || cat.contains("office") -> cFurn += cost
                    cat.contains("pre-op") || cat.contains("prelim") -> cPreOp += cost
                    else -> cMach += cost
                }
            }
            QuadFixedBuckets(cMach, cFurn, cCivil, cPreOp)
        } else null

        return when (input.loanType) {
            LoanType.TERM_LOAN -> {
                val baseProjectCost = input.customProjectCostOverride?.coerceAtLeast(proposedTermLoan)
                    ?: computeProjectCostFromTermLoan(proposedTermLoan, input.promoterContributionPct)
                val machOverride = input.machineryCostOverride?.takeIf { it > 0.0 }

                val machinery: Double
                val furniture: Double
                val civil: Double
                val preOp: Double
                val wcMargin: Double
                val rawProjectCost: Double

                if (customAssetBuckets != null) {
                    machinery = customAssetBuckets.machinery
                    furniture = customAssetBuckets.furniture
                    civil = customAssetBuckets.civil
                    preOp = customAssetBuckets.preOp
                    val totalCustomFa = customAssetBuckets.total
                    val minWcSeed = roundRupee(baseProjectCost * template.workingCapitalMarginShare)
                    rawProjectCost = max(baseProjectCost, roundRupee(totalCustomFa + minWcSeed))
                    wcMargin = roundRupee(max(0.0, rawProjectCost - totalCustomFa))
                } else {
                    rawProjectCost = if (machOverride != null) {
                        max(baseProjectCost, roundRupee(machOverride))
                    } else {
                        baseProjectCost
                    }
                    if (machOverride != null) {
                        machinery = roundRupee(min(machOverride, rawProjectCost))
                        val remainder = max(0.0, rawProjectCost - machinery)
                        val nonMachWeightSum = template.furnitureFixturesShare +
                            template.civilInteriorsShare +
                            template.preOperativeShare +
                            template.workingCapitalMarginShare
                        if (remainder > 0.0 && nonMachWeightSum > 0.0) {
                            furniture = roundRupee(remainder * (template.furnitureFixturesShare / nonMachWeightSum))
                            civil = roundRupee(remainder * (template.civilInteriorsShare / nonMachWeightSum))
                            preOp = roundRupee(remainder * (template.preOperativeShare / nonMachWeightSum))
                            wcMargin = roundRupee(max(0.0, remainder - furniture - civil - preOp))
                        } else {
                            furniture = 0.0
                            civil = 0.0
                            preOp = 0.0
                            wcMargin = remainder
                        }
                    } else {
                        machinery = roundRupee(rawProjectCost * template.machineryShare)
                        furniture = roundRupee(rawProjectCost * template.furnitureFixturesShare)
                        civil = roundRupee(rawProjectCost * template.civilInteriorsShare)
                        preOp = roundRupee(rawProjectCost * template.preOperativeShare)
                        wcMargin = roundRupee(rawProjectCost - (machinery + furniture + civil + preOp))
                    }
                }
                val promoterContrib = roundRupee(max(0.0, rawProjectCost - proposedTermLoan))
                val fixedAssets = machinery + furniture + civil + preOp
                val estTotalWc = input.customWorkingCapitalOverride?.coerceAtLeast(wcMargin)
                    ?: roundRupee(max(wcMargin, rawProjectCost * template.workingCapitalMarginShare * 1.25))

                CapitalStructureResult(
                    projectCost = ProjectCostBreakdown(
                        machineryAndEquipment = machinery,
                        furnitureAndFixtures = furniture,
                        civilWorksAndInteriors = civil,
                        preOperativeExpenses = preOp,
                        workingCapitalMargin = wcMargin,
                        totalFixedAssets = fixedAssets,
                        totalProjectCost = rawProjectCost,
                        estimatedTotalWorkingCapital = estTotalWc
                    ),
                    meansOfFinance = MeansOfFinance(
                        promoterContribution = promoterContrib,
                        promoterContributionPct = if (rawProjectCost > 0.0) (promoterContrib / rawProjectCost) * 100.0 else 0.0,
                        proposedTermLoan = proposedTermLoan,
                        proposedTermLoanPct = if (rawProjectCost > 0.0) (proposedTermLoan / rawProjectCost) * 100.0 else 0.0,
                        proposedOdCcLimit = 0.0,
                        assumedOdCcUtilized = 0.0,
                        totalCapitalEmployed = rawProjectCost,
                        totalBankExposure = proposedTermLoan
                    ),
                    openingCashSeed = wcMargin
                )
            }

            LoanType.OD_CC -> {
                val (autoTotalWc, _) = computeWorkingCapitalTotalWithAutoMargin(
                    limitAmount = proposedOdLimit,
                    promoterContributionPct = input.promoterContributionPct
                )
                val estTotalWc = input.customWorkingCapitalOverride?.coerceAtLeast(proposedOdLimit)
                    ?: autoTotalWc
                val wcMargin = roundRupee(max(0.0, estTotalWc - proposedOdLimit))

                val machinery: Double
                val furniture: Double
                val civil: Double
                val preOp: Double
                if (customAssetBuckets != null) {
                    machinery = customAssetBuckets.machinery
                    furniture = customAssetBuckets.furniture
                    civil = customAssetBuckets.civil
                    preOp = customAssetBuckets.preOp
                } else {
                    val fixedAssetSetup = if (input.customProjectCostOverride != null) {
                        roundRupee(max(0.0, input.customProjectCostOverride - estTotalWc))
                    } else {
                        roundRupee(proposedOdLimit * 0.25)
                    }
                    val fixedWeightSum = template.machineryShare + template.furnitureFixturesShare +
                        template.civilInteriorsShare + template.preOperativeShare
                    machinery = roundRupee(fixedAssetSetup * (template.machineryShare / fixedWeightSum))
                    furniture = roundRupee(fixedAssetSetup * (template.furnitureFixturesShare / fixedWeightSum))
                    civil = roundRupee(fixedAssetSetup * (template.civilInteriorsShare / fixedWeightSum))
                    preOp = roundRupee(fixedAssetSetup - machinery - furniture - civil)
                }
                val totalFixed = machinery + furniture + civil + preOp
                val promoterContrib = roundRupee(totalFixed + wcMargin)
                val totalProjectOutlay = roundRupee(totalFixed + estTotalWc)

                CapitalStructureResult(
                    projectCost = ProjectCostBreakdown(
                        machineryAndEquipment = machinery,
                        furnitureAndFixtures = furniture,
                        civilWorksAndInteriors = civil,
                        preOperativeExpenses = preOp,
                        workingCapitalMargin = wcMargin,
                        totalFixedAssets = totalFixed,
                        totalProjectCost = totalProjectOutlay,
                        estimatedTotalWorkingCapital = estTotalWc
                    ),
                    meansOfFinance = MeansOfFinance(
                        promoterContribution = promoterContrib,
                        promoterContributionPct = if (totalProjectOutlay > 0) (promoterContrib / totalProjectOutlay) * 100.0 else 0.0,
                        proposedTermLoan = 0.0,
                        proposedTermLoanPct = 0.0,
                        proposedOdCcLimit = proposedOdLimit,
                        assumedOdCcUtilized = assumedOdUtilized,
                        totalCapitalEmployed = promoterContrib + proposedOdLimit,
                        totalBankExposure = proposedOdLimit
                    ),
                    openingCashSeed = wcMargin
                )
            }

            LoanType.BOTH -> {
                val (autoTotalWc, _) = computeWorkingCapitalTotalWithAutoMargin(
                    limitAmount = proposedOdLimit,
                    promoterContributionPct = input.promoterContributionPct
                )
                val estTotalWc = input.customWorkingCapitalOverride?.coerceAtLeast(proposedOdLimit)
                    ?: autoTotalWc
                val wcMarginFromPromoter = roundRupee(max(0.0, estTotalWc - proposedOdLimit))
                val baseTermOutlay = if (input.customProjectCostOverride != null) {
                    roundRupee(max(proposedTermLoan, input.customProjectCostOverride - estTotalWc))
                } else {
                    computeProjectCostFromTermLoan(proposedTermLoan, input.promoterContributionPct)
                }
                val machOverride = input.machineryCostOverride?.takeIf { it > 0.0 }

                val machinery: Double
                val furniture: Double
                val civil: Double
                val preOp: Double
                val termOutlay: Double
                val extraCashSeed: Double

                if (customAssetBuckets != null) {
                    machinery = customAssetBuckets.machinery
                    furniture = customAssetBuckets.furniture
                    civil = customAssetBuckets.civil
                    preOp = customAssetBuckets.preOp
                    termOutlay = max(baseTermOutlay, customAssetBuckets.total)
                    extraCashSeed = roundRupee(max(0.0, termOutlay - customAssetBuckets.total))
                } else {
                    termOutlay = if (machOverride != null) {
                        max(baseTermOutlay, roundRupee(machOverride))
                    } else {
                        baseTermOutlay
                    }
                    extraCashSeed = 0.0
                    if (machOverride != null) {
                        machinery = roundRupee(min(machOverride, termOutlay))
                        val remainder = max(0.0, termOutlay - machinery)
                        val nonMachFixedWeight = template.furnitureFixturesShare +
                            template.civilInteriorsShare +
                            template.preOperativeShare
                        if (remainder > 0.0 && nonMachFixedWeight > 0.0) {
                            furniture = roundRupee(remainder * (template.furnitureFixturesShare / nonMachFixedWeight))
                            civil = roundRupee(remainder * (template.civilInteriorsShare / nonMachFixedWeight))
                            preOp = roundRupee(max(0.0, remainder - furniture - civil))
                        } else {
                            furniture = 0.0
                            civil = 0.0
                            preOp = remainder
                        }
                    } else {
                        val fixedWeightSum = template.machineryShare + template.furnitureFixturesShare +
                            template.civilInteriorsShare + template.preOperativeShare
                        machinery = roundRupee(termOutlay * (template.machineryShare / fixedWeightSum))
                        furniture = roundRupee(termOutlay * (template.furnitureFixturesShare / fixedWeightSum))
                        civil = roundRupee(termOutlay * (template.civilInteriorsShare / fixedWeightSum))
                        preOp = roundRupee(termOutlay - machinery - furniture - civil)
                    }
                }
                val promoterForTerm = roundRupee(max(0.0, termOutlay - proposedTermLoan))
                val totalFixed = machinery + furniture + civil + preOp

                val promoterContrib = roundRupee(promoterForTerm + wcMarginFromPromoter)
                val totalProjectOutlay = roundRupee(totalFixed + extraCashSeed + estTotalWc)

                CapitalStructureResult(
                    projectCost = ProjectCostBreakdown(
                        machineryAndEquipment = machinery,
                        furnitureAndFixtures = furniture,
                        civilWorksAndInteriors = civil,
                        preOperativeExpenses = preOp,
                        workingCapitalMargin = wcMarginFromPromoter + extraCashSeed,
                        totalFixedAssets = totalFixed,
                        totalProjectCost = totalProjectOutlay,
                        estimatedTotalWorkingCapital = estTotalWc
                    ),
                    meansOfFinance = MeansOfFinance(
                        promoterContribution = promoterContrib,
                        promoterContributionPct = if (totalProjectOutlay > 0) (promoterContrib / totalProjectOutlay) * 100.0 else 0.0,
                        proposedTermLoan = proposedTermLoan,
                        proposedTermLoanPct = if (totalProjectOutlay > 0) (proposedTermLoan / totalProjectOutlay) * 100.0 else 0.0,
                        proposedOdCcLimit = proposedOdLimit,
                        assumedOdCcUtilized = assumedOdUtilized,
                        totalCapitalEmployed = promoterContrib + proposedTermLoan + proposedOdLimit,
                        totalBankExposure = proposedTermLoan + proposedOdLimit
                    ),
                    openingCashSeed = wcMarginFromPromoter + extraCashSeed
                )
            }
        }
    }

    private data class QuadFixedBuckets(
        val machinery: Double,
        val furniture: Double,
        val civil: Double,
        val preOp: Double
    ) {
        val total: Double get() = machinery + furniture + civil + preOp
    }

    private data class AssetDepTracker(
        val id: String,
        val name: String,
        val category: String,
        val cost: Double,
        val depRatePct: Double
    )

    private fun buildAssetTrackers(
        customAssets: List<com.example.model.FixedAssetItem>,
        projectCost: ProjectCostBreakdown,
        existingTlOpening: Double,
        defaultDepRatePct: Double
    ): List<AssetDepTracker> = buildList {
        if (customAssets.isNotEmpty()) {
            customAssets.forEach { a ->
                add(AssetDepTracker(a.id, a.name, a.category, roundRupee(a.cost), a.depreciationRatePct.coerceIn(0.0, 60.0)))
            }
        } else {
            if (projectCost.machineryAndEquipment > 0.0) {
                add(AssetDepTracker("fa_machinery", "Plant, Machinery & Equipment", "Plant & Machinery", projectCost.machineryAndEquipment, defaultDepRatePct))
            }
            if (projectCost.furnitureAndFixtures > 0.0) {
                add(AssetDepTracker("fa_furniture", "Furniture, Fixtures & Office Setup", "Furniture & Fixtures", projectCost.furnitureAndFixtures, defaultDepRatePct))
            }
            if (projectCost.civilWorksAndInteriors > 0.0) {
                add(AssetDepTracker("fa_civil", "Civil Works, Shed & Interiors", "Building / Civil", projectCost.civilWorksAndInteriors, defaultDepRatePct))
            }
            if (projectCost.preOperativeExpenses > 0.0) {
                add(AssetDepTracker("fa_preop", "Pre-Operative & Preliminary Assets", "Pre-Operative", projectCost.preOperativeExpenses, defaultDepRatePct))
            }
        }
        if (existingTlOpening > 0.0) {
            add(AssetDepTracker("fa_existing", "Existing Fixed Assets Block", "Existing Assets", roundRupee(existingTlOpening), defaultDepRatePct))
        }
    }

    fun computeMonthlyTermLoanSchedule(
        principal: Double,
        annualRatePct: Double,
        tenureMonths: Int,
        moratoriumMonths: Int,
        subsidyInterestOffset: Double = 0.0,
        subsidyLockInMonths: Int = 0
    ): List<TermLoanMonthRow> {
        if (principal <= 0.0 || tenureMonths <= 0) return emptyList()
        val rows = mutableListOf<TermLoanMonthRow>()
        val monthlyRate = (annualRatePct / 100.0) / 12.0
        val repaymentMonths = max(1, tenureMonths - moratoriumMonths)
        val baseMonthlyPrincipal = principal / repaymentMonths
        var balance = principal

        for (m in 1..tenureMonths) {
            val yearNum = ((m - 1) / 12) + 1
            val isMoratorium = m <= moratoriumMonths
            // PMEGP / CMEGP rule: during 3-Yr TDR lock-in, no interest is charged on the subsidy portion
            val interestBearingPrincipal = if (subsidyInterestOffset > 0.0 && m <= subsidyLockInMonths) {
                max(0.0, balance - subsidyInterestOffset)
            } else {
                balance
            }
            val interest = interestBearingPrincipal * monthlyRate
            val principalPaid = when {
                isMoratorium -> 0.0
                m == tenureMonths -> balance
                else -> min(balance, baseMonthlyPrincipal)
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

    private fun computeAnnualLoanSchedule(
        projectionYears: Int,
        proposedTermLoan: Double,
        proposedOdLimit: Double,
        assumedOdUtilized: Double,
        effectiveOdRate: Double,
        existingOdLimit: Double,
        existingOdUtilized: Double,
        existingOdRate: Double,
        monthlyProposedTl: List<TermLoanMonthRow>,
        monthlyExistingTl: List<TermLoanMonthRow>
    ): List<LoanScheduleYear> {
        val propOpening = DoubleArray(projectionYears) { Double.NaN }
        val propPrincipal = DoubleArray(projectionYears)
        val propInterest = DoubleArray(projectionYears)
        val propClosing = DoubleArray(projectionYears)

        for (row in monthlyProposedTl) {
            val idx = row.yearNumber - 1
            if (idx in 0 until projectionYears) {
                if (propOpening[idx].isNaN()) propOpening[idx] = row.openingBalance
                propPrincipal[idx] += row.principalRepaid
                propInterest[idx] += row.interestCharged
                propClosing[idx] = row.closingBalance
            }
        }

        val exPrincipal = DoubleArray(projectionYears)
        val exInterest = DoubleArray(projectionYears)
        val exClosing = DoubleArray(projectionYears)

        for (row in monthlyExistingTl) {
            val idx = row.yearNumber - 1
            if (idx in 0 until projectionYears) {
                exPrincipal[idx] += row.principalRepaid
                exInterest[idx] += row.interestCharged
                exClosing[idx] = row.closingBalance
            }
        }

        val odInt = roundRupee(assumedOdUtilized * (effectiveOdRate / 100.0))
        val exOdInt = roundRupee(existingOdUtilized * (existingOdRate / 100.0))

        return List(projectionYears) { idx ->
            val yr = idx + 1
            val openingProp = if (!propOpening[idx].isNaN()) propOpening[idx] else if (yr == 1) proposedTermLoan else 0.0

            LoanScheduleYear(
                year = yr,
                openingTermLoan = roundRupee(openingProp),
                termLoanPrincipalRepaid = roundRupee(propPrincipal[idx]),
                termLoanInterest = roundRupee(propInterest[idx]),
                closingTermLoan = roundRupee(propClosing[idx]),
                existingTlPrincipalRepaid = roundRupee(exPrincipal[idx]),
                existingTlInterest = roundRupee(exInterest[idx]),
                closingExistingTl = roundRupee(exClosing[idx]),
                odSanctionedLimit = proposedOdLimit,
                odAssumedUtilized = assumedOdUtilized,
                odInterest = odInt,
                existingOdLimit = existingOdLimit,
                existingOdUtilized = existingOdUtilized,
                existingOdInterest = exOdInt
            )
        }
    }

    private fun buildOpeningBalanceSheet(
        projectCost: ProjectCostBreakdown,
        meansOfFinance: MeansOfFinance,
        openingCashSeed: Double,
        proposedTermLoan: Double,
        existingTlOpening: Double,
        existingOdUtilized: Double
    ): YearlyBalanceSheet {
        // Matched existing net fixed assets & working capital buffer keep Year 0 strictly balanced.
        val openingGrossFixedAssets = roundRupee(projectCost.totalFixedAssets + existingTlOpening)
        val openingNetWorth = roundRupee(meansOfFinance.promoterContribution)
        val openingTotalLiabilities = roundRupee(
            openingNetWorth + proposedTermLoan + existingTlOpening + existingOdUtilized
        )
        val openingCash = roundRupee(openingCashSeed + existingOdUtilized)
        val openingTotalAssets = roundRupee(openingGrossFixedAssets + openingCash)

        return YearlyBalanceSheet(
            year = 0,
            openingCapital = openingNetWorth,
            retainedEarningsAdded = 0.0,
            netWorth = openingNetWorth,
            proposedTermLoanBalance = proposedTermLoan,
            existingTermLoanBalance = existingTlOpening,
            totalTermLiabilities = roundRupee(proposedTermLoan + existingTlOpening),
            shortTermBankBorrowings = existingOdUtilized,
            sundryCreditors = 0.0,
            otherCurrentLiabilities = 0.0,
            totalCurrentLiabilities = existingOdUtilized,
            totalOutsideLiabilities = roundRupee(proposedTermLoan + existingTlOpening + existingOdUtilized),
            totalLiabilitiesAndEquity = openingTotalLiabilities,
            grossFixedAssets = openingGrossFixedAssets,
            accumulatedDepreciation = 0.0,
            netFixedAssets = openingGrossFixedAssets,
            inventory = 0.0,
            receivables = 0.0,
            cashAndBankBalance = openingCash,
            otherCurrentAssets = 0.0,
            totalCurrentAssets = openingCash,
            totalAssets = openingTotalAssets
        )
    }

    private fun buildCapacityCurve(input: ProjectInput, years: Int): List<Double> {
        val baseCurve = listOf(
            input.capacityYear1Pct.coerceIn(10.0, 100.0),
            input.capacityYear2Pct.coerceIn(10.0, 100.0),
            input.capacityYear3Pct.coerceIn(10.0, 100.0),
            input.capacityYear4Pct.coerceIn(10.0, 100.0),
            input.capacityYear5Pct.coerceIn(10.0, 100.0)
        )
        return (0 until years).map { idx -> baseCurve.getOrElse(idx) { baseCurve.last() } }
    }

    private fun computeBaseYear1Sales(
        input: ProjectInput,
        template: IndustryTemplate,
        projectCost: ProjectCostBreakdown,
        proposedOdLimit: Double
    ): Double {
        val productScheduleTotal = input.productPricingItems
            .sumOf { it.year1Revenue }
            .takeIf { input.productPricingItems.isNotEmpty() && it >= 10_000.0 }
        if (productScheduleTotal != null) return roundRupee(productScheduleTotal)

        return input.estimatedYear1SalesOverride?.coerceAtLeast(10_000.0)
            ?: when (input.loanType) {
                LoanType.TERM_LOAN -> roundRupee(projectCost.totalProjectCost * template.salesToProjectCostRatio)
                LoanType.OD_CC -> roundRupee(proposedOdLimit * 5.2)
                LoanType.BOTH -> roundRupee(
                    max(
                        projectCost.totalProjectCost * template.salesToProjectCostRatio,
                        proposedOdLimit * 5.2
                    )
                )
            }
    }

    private fun computeYearlyPnL(
        year: Int,
        input: ProjectInput,
        capPct: Double,
        capMultiplier: Double,
        escalation: Double,
        baseYear1Sales: Double,
        prevNetFixedAssets: Double,
        depRate: Double,
        taxRate: Double,
        drawingsPct: Double,
        loanYr: LoanScheduleYear,
        depreciationOverride: Double? = null
    ): YearlyPnL {
        val sales = roundRupee(baseYear1Sales * capMultiplier * escalation)

        // Variable costs scale linearly with sales; semi-fixed staff & rent reflect realistic operating leverage
        val rawMaterial = roundRupee(sales * (input.rawMaterialPctOfSales.coerceIn(0.0, 90.0) / 100.0))
        val semiFixedFactor = (1.0 + (capMultiplier - 1.0) * 0.55) * escalation
        val baseStaff = roundRupee(baseYear1Sales * (input.staffSalaryPctOfSales.coerceIn(0.0, 60.0) / 100.0))
        val staff = roundRupee(baseStaff * semiFixedFactor)
        val power = roundRupee(sales * (input.powerUtilitiesPctOfSales.coerceIn(0.0, 30.0) / 100.0))
        val baseRentAdmin = roundRupee(baseYear1Sales * (input.rentAdminPctOfSales.coerceIn(0.0, 40.0) / 100.0))
        val rentAdmin = roundRupee(baseRentAdmin * semiFixedFactor)
        val sellingMisc = roundRupee(sales * (input.sellingMiscPctOfSales.coerceIn(0.0, 25.0) / 100.0))

        val totalOpEx = rawMaterial + staff + power + rentAdmin + sellingMisc
        val grossProfit = sales - rawMaterial - staff - power
        val ebitda = sales - totalOpEx
        val depreciation = depreciationOverride ?: roundRupee(prevNetFixedAssets * depRate)
        val ebit = ebitda - depreciation

        val tlInterest = loanYr.totalTermLoanInterest
        val odInterest = loanYr.totalOdInterest
        val totalInterest = tlInterest + odInterest

        val pbt = ebit - totalInterest
        val incomeTax = if (pbt > 0.0) roundRupee(pbt * taxRate) else 0.0
        val pat = pbt - incomeTax
        val drawings = if (pat > 0.0) roundRupee(pat * drawingsPct) else 0.0
        val retained = pat - drawings
        val cashAccrual = pat + depreciation

        return YearlyPnL(
            year = year,
            capacityUtilizationPct = capPct,
            grossSales = sales,
            rawMaterialCost = rawMaterial,
            staffSalaries = staff,
            powerAndUtilities = power,
            rentAndAdmin = rentAdmin,
            sellingAndMisc = sellingMisc,
            totalOperatingExpenses = totalOpEx,
            grossProfit = grossProfit,
            ebitda = ebitda,
            depreciation = depreciation,
            ebit = ebit,
            interestOnTermLoan = tlInterest,
            interestOnOdCc = odInterest,
            totalInterest = totalInterest,
            profitBeforeTax = pbt,
            incomeTax = incomeTax,
            profitAfterTax = pat,
            proprietorDrawings = drawings,
            retainedProfit = retained,
            cashAccrual = cashAccrual
        )
    }

    private fun computeYearlyCashFlow(
        year: Int,
        prevBs: YearlyBalanceSheet,
        pnl: YearlyPnL,
        inventory: Double,
        receivables: Double,
        otherCurrentAssets: Double,
        creditors: Double,
        otherCurrentLiabilities: Double,
        closingStBankBorrowing: Double,
        totalTlPrincipalOutflow: Double
    ): YearlyCashFlow {
        val dInv = -(inventory - prevBs.inventory)
        val dRec = -(receivables - prevBs.receivables)
        val dOca = -(otherCurrentAssets - prevBs.otherCurrentAssets)
        val dCred = creditors - prevBs.sundryCreditors
        val dOcl = otherCurrentLiabilities - prevBs.otherCurrentLiabilities

        val cfo = pnl.profitAfterTax + pnl.depreciation + dInv + dRec + dOca + dCred + dOcl
        val capex = 0.0
        val cfi = -capex
        val dStBank = closingStBankBorrowing - prevBs.shortTermBankBorrowings
        val cff = dStBank - totalTlPrincipalOutflow - pnl.proprietorDrawings
        val netCashFlow = cfo + cfi + cff
        val closingCash = prevBs.cashAndBankBalance + netCashFlow

        return YearlyCashFlow(
            year = year,
            openingCash = prevBs.cashAndBankBalance,
            profitAfterTax = pnl.profitAfterTax,
            depreciationAddBack = pnl.depreciation,
            changeInInventory = dInv,
            changeInReceivables = dRec,
            changeInOtherCurrentAssets = dOca,
            changeInCreditors = dCred,
            changeInOtherCurrentLiabilities = dOcl,
            cashFromOperations = cfo,
            capitalExpenditure = capex,
            cashFromInvesting = cfi,
            changeInShortTermBankBorrowing = dStBank,
            termLoanPrincipalRepaid = -totalTlPrincipalOutflow,
            proprietorDrawings = -pnl.proprietorDrawings,
            cashFromFinancing = cff,
            netCashFlow = netCashFlow,
            closingCash = closingCash
        )
    }

    private fun computeYearlyBalanceSheet(
        year: Int,
        prevBs: YearlyBalanceSheet,
        openingGrossFixedAssets: Double,
        retainedProfit: Double,
        newAccumDep: Double,
        closingNetFixedAssets: Double,
        closingProposedTl: Double,
        closingExistingTl: Double,
        closingStBankBorrowing: Double,
        inventory: Double,
        receivables: Double,
        closingCash: Double,
        otherCurrentAssets: Double,
        creditors: Double,
        otherCurrentLiabilities: Double
    ): YearlyBalanceSheet {
        val closingNetWorth = prevBs.netWorth + retainedProfit
        val totalTermLiab = closingProposedTl + closingExistingTl
        val totalCurrentLiab = closingStBankBorrowing + creditors + otherCurrentLiabilities
        val totalOutsideLiab = totalTermLiab + totalCurrentLiab
        val totalLiabAndEquity = closingNetWorth + totalOutsideLiab

        val totalCurrentAssets = inventory + receivables + closingCash + otherCurrentAssets
        val totalAssets = closingNetFixedAssets + totalCurrentAssets

        return YearlyBalanceSheet(
            year = year,
            openingCapital = prevBs.netWorth,
            retainedEarningsAdded = retainedProfit,
            netWorth = closingNetWorth,
            proposedTermLoanBalance = closingProposedTl,
            existingTermLoanBalance = closingExistingTl,
            totalTermLiabilities = totalTermLiab,
            shortTermBankBorrowings = closingStBankBorrowing,
            sundryCreditors = creditors,
            otherCurrentLiabilities = otherCurrentLiabilities,
            totalCurrentLiabilities = totalCurrentLiab,
            totalOutsideLiabilities = totalOutsideLiab,
            totalLiabilitiesAndEquity = totalLiabAndEquity,
            grossFixedAssets = openingGrossFixedAssets,
            accumulatedDepreciation = newAccumDep,
            netFixedAssets = closingNetFixedAssets,
            inventory = inventory,
            receivables = receivables,
            cashAndBankBalance = closingCash,
            otherCurrentAssets = otherCurrentAssets,
            totalCurrentAssets = totalCurrentAssets,
            totalAssets = totalAssets
        )
    }

    internal fun roundRupee(value: Double): Double = round(value)
}
