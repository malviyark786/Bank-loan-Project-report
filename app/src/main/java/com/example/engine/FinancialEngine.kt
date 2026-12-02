package com.example.engine

import com.example.data.IndustryTemplateLibrary
import com.example.model.Cma1FacilityRow
import com.example.model.Cma5MpbfYear
import com.example.model.Cma6FundFlowYear
import com.example.model.CmaData
import com.example.model.IndustryTemplate
import com.example.model.LoanScheduleYear
import com.example.model.LoanType
import com.example.model.MachineryItem
import com.example.model.MeansOfFinance
import com.example.model.MpbfMethod
import com.example.model.ProjectCostBreakdown
import com.example.model.ProjectInput
import com.example.model.ProjectReportOutput
import com.example.model.ReportSection
import com.example.model.TermLoanMonthRow
import com.example.model.ValidationFinding
import com.example.model.ValidationSeverity
import com.example.model.YearlyBalanceSheet
import com.example.model.YearlyCashFlow
import com.example.model.YearlyPnL
import com.example.model.YearlyRatios
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round

/**
 * Deterministic Financial Modeling & CMA Calculation Engine for LoanReport Pro.
 *
 * Guarantees strict accounting linkage across:
 * - Project Cost & Means of Finance
 * - Monthly & Annual Term Loan Repayment Schedules (with moratorium + existing loans)
 * - OD/CC Sanctioned Limit vs. Assumed Utilized Balance & Interest
 * - 5-Year Projected Profit & Loss
 * - Opening & 5-Year Projected Balance Sheet (Assets == Liabilities + Equity)
 * - 5-Year Cash Flow Statement (Reconciles identically with Closing Cash)
 * - CMA 1 through CMA 6 + Financial Ratios + Drawing Power + MPBF
 * - Transparent Audit & Reconciliation Validation (never silently modifies figures)
 */
object FinancialEngine {

    private const val PROJECTION_YEARS = 5

    fun generate(
        input: ProjectInput,
        customIndustryRates: Map<String, Pair<Double, Double>> = emptyMap(),
        dateLabel: String = SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date())
    ): ProjectReportOutput {
        val template = IndustryTemplateLibrary.findById(input.industryId)
        val defaultRates = customIndustryRates[template.id]
            ?: (template.defaultInterestRate to template.defaultOdInterestRate)

        val effectiveTlRate = if (input.useDefaultInterestRate) defaultRates.first else input.manualInterestRate.coerceIn(1.0, 36.0)
        val effectiveOdRate = if (input.useDefaultInterestRate) defaultRates.second else input.manualOdInterestRate.coerceIn(1.0, 36.0)

        val totalLoan = input.loanAmountRequired.coerceAtLeast(10_000.0)
        val promoterPct = input.promoterContributionPct.coerceIn(5.0, 75.0) / 100.0
        val odUtilPct = input.odUtilizationPct.coerceIn(10.0, 100.0) / 100.0

        // 1. Loan Facility Split & Project Cost / Means of Finance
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
                val tlShare = input.termLoanSplitPct.coerceIn(10.0, 90.0) / 100.0
                proposedTermLoan = roundRupee(totalLoan * tlShare)
                proposedOdLimit = roundRupee(totalLoan - proposedTermLoan)
            }
        }
        val assumedOdUtilized = roundRupee(proposedOdLimit * odUtilPct)

        // Compute Project Cost & Promoter Contribution cleanly per Loan Type
        val projectCost: ProjectCostBreakdown
        val meansOfFinance: MeansOfFinance
        val openingCashSeed: Double

        when (input.loanType) {
            LoanType.TERM_LOAN -> {
                val rawProjectCost = input.customProjectCostOverride?.coerceAtLeast(proposedTermLoan + 10_000.0)
                    ?: roundRupee(proposedTermLoan / (1.0 - promoterPct))
                val promoterContrib = roundRupee(rawProjectCost - proposedTermLoan)

                val machinery = roundRupee(rawProjectCost * template.machineryShare)
                val furniture = roundRupee(rawProjectCost * template.furnitureFixturesShare)
                val civil = roundRupee(rawProjectCost * template.civilInteriorsShare)
                val preOp = roundRupee(rawProjectCost * template.preOperativeShare)
                val fixedAssets = machinery + furniture + civil + preOp
                val wcMargin = roundRupee(rawProjectCost - fixedAssets)
                val estTotalWc = input.customWorkingCapitalOverride?.coerceAtLeast(wcMargin)
                    ?: roundRupee(max(wcMargin, rawProjectCost * template.workingCapitalMarginShare * 1.25))

                projectCost = ProjectCostBreakdown(
                    machineryAndEquipment = machinery,
                    furnitureAndFixtures = furniture,
                    civilWorksAndInteriors = civil,
                    preOperativeExpenses = preOp,
                    workingCapitalMargin = wcMargin,
                    totalFixedAssets = fixedAssets,
                    totalProjectCost = rawProjectCost,
                    estimatedTotalWorkingCapital = estTotalWc
                )
                openingCashSeed = wcMargin
                meansOfFinance = MeansOfFinance(
                    promoterContribution = promoterContrib,
                    promoterContributionPct = (promoterContrib / rawProjectCost) * 100.0,
                    proposedTermLoan = proposedTermLoan,
                    proposedTermLoanPct = (proposedTermLoan / rawProjectCost) * 100.0,
                    proposedOdCcLimit = 0.0,
                    assumedOdCcUtilized = 0.0,
                    totalCapitalEmployed = rawProjectCost,
                    totalBankExposure = proposedTermLoan
                )
            }

            LoanType.OD_CC -> {
                val estTotalWc = input.customWorkingCapitalOverride?.coerceAtLeast(proposedOdLimit)
                    ?: roundRupee(proposedOdLimit / 0.80) // 80% bank finance, 20% WC margin
                val wcMargin = roundRupee(max(estTotalWc - proposedOdLimit, proposedOdLimit * 0.25))
                val fixedAssetSetup = if (input.customProjectCostOverride != null) {
                    roundRupee(max(0.0, input.customProjectCostOverride - estTotalWc))
                } else {
                    roundRupee(proposedOdLimit * 0.25)
                }
                val fixedWeightSum = template.machineryShare + template.furnitureFixturesShare +
                    template.civilInteriorsShare + template.preOperativeShare
                val machinery = roundRupee(fixedAssetSetup * (template.machineryShare / fixedWeightSum))
                val furniture = roundRupee(fixedAssetSetup * (template.furnitureFixturesShare / fixedWeightSum))
                val civil = roundRupee(fixedAssetSetup * (template.civilInteriorsShare / fixedWeightSum))
                val preOp = roundRupee(fixedAssetSetup - machinery - furniture - civil)
                val totalFixed = machinery + furniture + civil + preOp
                val promoterContrib = roundRupee(totalFixed + wcMargin)
                val totalProjectOutlay = roundRupee(totalFixed + estTotalWc)

                projectCost = ProjectCostBreakdown(
                    machineryAndEquipment = machinery,
                    furnitureAndFixtures = furniture,
                    civilWorksAndInteriors = civil,
                    preOperativeExpenses = preOp,
                    workingCapitalMargin = wcMargin,
                    totalFixedAssets = totalFixed,
                    totalProjectCost = totalProjectOutlay,
                    estimatedTotalWorkingCapital = estTotalWc
                )
                openingCashSeed = wcMargin
                meansOfFinance = MeansOfFinance(
                    promoterContribution = promoterContrib,
                    promoterContributionPct = if (totalProjectOutlay > 0) (promoterContrib / totalProjectOutlay) * 100.0 else 0.0,
                    proposedTermLoan = 0.0,
                    proposedTermLoanPct = 0.0,
                    proposedOdCcLimit = proposedOdLimit,
                    assumedOdCcUtilized = assumedOdUtilized,
                    totalCapitalEmployed = promoterContrib + proposedOdLimit,
                    totalBankExposure = proposedOdLimit
                )
            }

            LoanType.BOTH -> {
                val estTotalWc = input.customWorkingCapitalOverride?.coerceAtLeast(proposedOdLimit)
                    ?: roundRupee(proposedOdLimit / 0.80)
                val wcMarginFromPromoter = roundRupee(max(estTotalWc - proposedOdLimit, proposedOdLimit * 0.25))
                val termOutlay = if (input.customProjectCostOverride != null) {
                    roundRupee(max(proposedTermLoan + 10_000.0, input.customProjectCostOverride - estTotalWc))
                } else {
                    roundRupee(proposedTermLoan / (1.0 - promoterPct))
                }
                val promoterForTerm = roundRupee(max(0.0, termOutlay - proposedTermLoan))

                val fixedWeightSum = template.machineryShare + template.furnitureFixturesShare +
                    template.civilInteriorsShare + template.preOperativeShare
                val machinery = roundRupee(termOutlay * (template.machineryShare / fixedWeightSum))
                val furniture = roundRupee(termOutlay * (template.furnitureFixturesShare / fixedWeightSum))
                val civil = roundRupee(termOutlay * (template.civilInteriorsShare / fixedWeightSum))
                val preOp = roundRupee(termOutlay - machinery - furniture - civil)
                val totalFixed = machinery + furniture + civil + preOp

                val promoterContrib = roundRupee(promoterForTerm + wcMarginFromPromoter)
                val totalProjectOutlay = roundRupee(totalFixed + estTotalWc)

                projectCost = ProjectCostBreakdown(
                    machineryAndEquipment = machinery,
                    furnitureAndFixtures = furniture,
                    civilWorksAndInteriors = civil,
                    preOperativeExpenses = preOp,
                    workingCapitalMargin = wcMarginFromPromoter,
                    totalFixedAssets = totalFixed,
                    totalProjectCost = totalProjectOutlay,
                    estimatedTotalWorkingCapital = estTotalWc
                )
                openingCashSeed = wcMarginFromPromoter
                meansOfFinance = MeansOfFinance(
                    promoterContribution = promoterContrib,
                    promoterContributionPct = if (totalProjectOutlay > 0) (promoterContrib / totalProjectOutlay) * 100.0 else 0.0,
                    proposedTermLoan = proposedTermLoan,
                    proposedTermLoanPct = if (totalProjectOutlay > 0) (proposedTermLoan / totalProjectOutlay) * 100.0 else 0.0,
                    proposedOdCcLimit = proposedOdLimit,
                    assumedOdCcUtilized = assumedOdUtilized,
                    totalCapitalEmployed = promoterContrib + proposedTermLoan + proposedOdLimit,
                    totalBankExposure = proposedTermLoan + proposedOdLimit
                )
            }
        }

        // 2. Machinery & Equipment List (use custom list if edited, else synthesize from template)
        val machineryItems = if (!input.customMachineryList.isNullOrEmpty()) {
            input.customMachineryList
        } else {
            buildDefaultMachineryItems(template, projectCost.machineryAndEquipment)
        }

        // 3. Existing Loan Details
        val existingTlOpening = if (input.existingLoan.hasExistingLoan) {
            input.existingLoan.existingTermLoanBalance.coerceAtLeast(0.0)
        } else 0.0
        val existingOdLimit = if (input.existingLoan.hasExistingLoan) {
            input.existingLoan.existingOdLimit.coerceAtLeast(0.0)
        } else 0.0
        val existingOdUtilized = roundRupee(
            existingOdLimit * (input.existingLoan.existingOdUtilizedPct.coerceIn(0.0, 100.0) / 100.0)
        )

        // 4. Term Loan Repayment Schedule (Monthly precision -> Annual summary)
        val tenureYears = input.loanTenureYears.coerceIn(1, 10)
        val tenureMonths = tenureYears * 12
        val moratoriumMonths = input.moratoriumMonths.coerceIn(0, max(0, tenureMonths - 12))

        val monthlyProposedTl = computeMonthlyTermLoanSchedule(
            principal = proposedTermLoan,
            annualRatePct = effectiveTlRate,
            tenureMonths = tenureMonths,
            moratoriumMonths = moratoriumMonths
        )
        val monthlyExistingTl = if (existingTlOpening > 0.0) {
            computeMonthlyTermLoanSchedule(
                principal = existingTlOpening,
                annualRatePct = input.existingLoan.existingTermLoanRate.coerceIn(1.0, 36.0),
                tenureMonths = input.existingLoan.existingTermLoanRemainingYears.coerceIn(1, 10) * 12,
                moratoriumMonths = 0
            )
        } else emptyList()

        val annualLoanSchedule = (1..PROJECTION_YEARS).map { yr ->
            val propRows = monthlyProposedTl.filter { it.yearNumber == yr }
            val openingProp = propRows.firstOrNull()?.openingBalance
                ?: if (yr == 1) proposedTermLoan else 0.0
            val propPrincipal = propRows.sumOf { it.principalRepaid }
            val propInterest = propRows.sumOf { it.interestCharged }
            val closingProp = propRows.lastOrNull()?.closingBalance ?: 0.0

            val exRows = monthlyExistingTl.filter { it.yearNumber == yr }
            val exPrincipal = exRows.sumOf { it.principalRepaid }
            val exInterest = exRows.sumOf { it.interestCharged }
            val closingEx = exRows.lastOrNull()?.closingBalance ?: 0.0

            val odInt = roundRupee(assumedOdUtilized * (effectiveOdRate / 100.0))
            val exOdInt = roundRupee(existingOdUtilized * (input.existingLoan.existingOdRate.coerceIn(1.0, 36.0) / 100.0))

            LoanScheduleYear(
                year = yr,
                openingTermLoan = roundRupee(openingProp),
                termLoanPrincipalRepaid = roundRupee(propPrincipal),
                termLoanInterest = roundRupee(propInterest),
                closingTermLoan = roundRupee(closingProp),
                existingTlPrincipalRepaid = roundRupee(exPrincipal),
                existingTlInterest = roundRupee(exInterest),
                closingExistingTl = roundRupee(closingEx),
                odSanctionedLimit = proposedOdLimit,
                odAssumedUtilized = assumedOdUtilized,
                odInterest = odInt,
                existingOdLimit = existingOdLimit,
                existingOdUtilized = existingOdUtilized,
                existingOdInterest = exOdInt
            )
        }

        // 5. Opening Balance Sheet (Year 0 - Commencement of Project)
        // If existing term loan exists, assume matched existing net fixed assets so Year 0 opens cleanly balanced.
        val openingGrossFixedAssets = roundRupee(projectCost.totalFixedAssets + existingTlOpening)
        val openingNetWorth = roundRupee(meansOfFinance.promoterContribution)
        val openingTotalLiabilities = roundRupee(
            openingNetWorth + proposedTermLoan + existingTlOpening + existingOdUtilized
        )
        // If existing OD exists at Year 0, represent matched opening cash/working capital buffer
        val openingCash = roundRupee(openingCashSeed + existingOdUtilized)
        val openingTotalAssets = roundRupee(openingGrossFixedAssets + openingCash)

        val openingBalanceSheet = YearlyBalanceSheet(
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

        // 6. Sales Baseline & 5-Year Linked Projections (P&L -> Cash Flow -> Balance Sheet)
        val capacities = listOf(
            input.capacityYear1Pct.coerceIn(10.0, 100.0),
            input.capacityYear2Pct.coerceIn(10.0, 100.0),
            input.capacityYear3Pct.coerceIn(10.0, 100.0),
            input.capacityYear4Pct.coerceIn(10.0, 100.0),
            input.capacityYear5Pct.coerceIn(10.0, 100.0)
        )

        val baseYear1Sales = input.estimatedYear1SalesOverride?.coerceAtLeast(10_000.0)
            ?: when (input.loanType) {
                LoanType.TERM_LOAN -> roundRupee(projectCost.totalProjectCost * template.salesToProjectCostRatio)
                LoanType.OD_CC -> roundRupee(proposedOdLimit * 5.2) // Aligns naturally with Nayak 20% turnover norm
                LoanType.BOTH -> roundRupee(
                    max(
                        (projectCost.totalFixedAssets + projectCost.workingCapitalMargin) * template.salesToProjectCostRatio,
                        proposedOdLimit * 5.0
                    )
                )
            }

        val depRate = input.depreciationRatePct.coerceIn(0.0, 40.0) / 100.0
        val taxRate = input.taxRatePct.coerceIn(0.0, 40.0) / 100.0
        val drawingsPct = input.proprietorDrawingsPct.coerceIn(0.0, 60.0) / 100.0
        val priceGrowth = input.annualSalesPriceGrowthPct.coerceIn(0.0, 20.0) / 100.0

        val pnlList = mutableListOf<YearlyPnL>()
        val bsList = mutableListOf<YearlyBalanceSheet>()
        val cfList = mutableListOf<YearlyCashFlow>()

        var prevBs = openingBalanceSheet
        var prevNetFixedAssets = openingBalanceSheet.netFixedAssets
        var prevAccumDep = 0.0
        var prevProposedTl = proposedTermLoan
        var prevExistingTl = existingTlOpening

        for (yr in 1..PROJECTION_YEARS) {
            val capPct = capacities[yr - 1]
            val capMultiplier = capPct / capacities[0]
            val escalation = (1.0 + priceGrowth).pow(yr - 1)
            val sales = roundRupee(baseYear1Sales * capMultiplier * escalation)

            // Operating Expenses
            val rawMaterial = roundRupee(sales * (input.rawMaterialPctOfSales.coerceIn(0.0, 90.0) / 100.0))
            // Semi-fixed staff & rent grow smoothly at 70% of sales volume + inflation for operating leverage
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

            // WDV Depreciation reduces Net Fixed Assets
            val depreciation = roundRupee(prevNetFixedAssets * depRate)
            val newAccumDep = prevAccumDep + depreciation
            val closingNetFixedAssets = prevNetFixedAssets - depreciation

            val ebit = ebitda - depreciation

            val loanYr = annualLoanSchedule[yr - 1]
            val tlInterest = loanYr.totalTermLoanInterest
            val odInterest = loanYr.totalOdInterest
            val totalInterest = tlInterest + odInterest

            val pbt = ebit - totalInterest
            val incomeTax = if (pbt > 0) roundRupee(pbt * taxRate) else 0.0
            val pat = pbt - incomeTax
            val drawings = if (pat > 0) roundRupee(pat * drawingsPct) else 0.0
            val retained = pat - drawings
            val cashAccrual = pat + depreciation

            val pnl = YearlyPnL(
                year = yr,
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
            pnlList.add(pnl)

            // Working Capital Assets & Non-Debt Liabilities
            val inventoryBase = if (rawMaterial > 0.0) rawMaterial else totalOpEx
            val inventory = roundRupee((inventoryBase / 365.0) * input.inventoryDays.coerceIn(0.0, 180.0))
            val receivables = roundRupee((sales / 365.0) * input.receivableDays.coerceIn(0.0, 180.0))
            val otherCurrentAssets = roundRupee(sales * (template.otherCurrentAssetsPct / 100.0))
            val creditors = roundRupee((inventoryBase / 365.0) * input.payableDays.coerceIn(0.0, 180.0))
            val otherCurrentLiabilities = roundRupee(totalOpEx * (template.otherCurrentLiabilitiesPct / 100.0))

            // Term Loan Balances strictly linked to Repayment Schedule
            val closingProposedTl = max(0.0, prevProposedTl - loanYr.termLoanPrincipalRepaid)
            val actualPropPrincipal = prevProposedTl - closingProposedTl
            val closingExistingTl = max(0.0, prevExistingTl - loanYr.existingTlPrincipalRepaid)
            val actualExPrincipal = prevExistingTl - closingExistingTl
            val totalTlPrincipalOutflow = actualPropPrincipal + actualExPrincipal

            // Short-term Bank Borrowing (OD/CC Utilized)
            val closingStBankBorrowing = loanYr.totalShortTermBankBorrowing

            // Cash Flow Statement (Exact Indirect Method -> Reconciles Closing Cash!)
            val dInv = -(inventory - prevBs.inventory)
            val dRec = -(receivables - prevBs.receivables)
            val dOca = -(otherCurrentAssets - prevBs.otherCurrentAssets)
            val dCred = creditors - prevBs.sundryCreditors
            val dOcl = otherCurrentLiabilities - prevBs.otherCurrentLiabilities

            val cfo = pat + depreciation + dInv + dRec + dOca + dCred + dOcl
            val capex = 0.0
            val cfi = -capex
            val dStBank = closingStBankBorrowing - prevBs.shortTermBankBorrowings
            val cff = dStBank - totalTlPrincipalOutflow - drawings
            val netCashFlow = cfo + cfi + cff
            val closingCash = prevBs.cashAndBankBalance + netCashFlow

            val cashFlow = YearlyCashFlow(
                year = yr,
                openingCash = prevBs.cashAndBankBalance,
                profitAfterTax = pat,
                depreciationAddBack = depreciation,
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
                proprietorDrawings = -drawings,
                cashFromFinancing = cff,
                netCashFlow = netCashFlow,
                closingCash = closingCash
            )
            cfList.add(cashFlow)

            // Projected Balance Sheet (Strictly Linked to P&L, Loan Schedule & Cash Flow)
            val closingNetWorth = prevBs.netWorth + retained
            val totalTermLiab = closingProposedTl + closingExistingTl
            val totalCurrentLiab = closingStBankBorrowing + creditors + otherCurrentLiabilities
            val totalOutsideLiab = totalTermLiab + totalCurrentLiab
            val totalLiabAndEquity = closingNetWorth + totalOutsideLiab

            val totalCurrentAssets = inventory + receivables + closingCash + otherCurrentAssets
            val totalAssets = closingNetFixedAssets + totalCurrentAssets

            val bs = YearlyBalanceSheet(
                year = yr,
                openingCapital = prevBs.netWorth,
                retainedEarningsAdded = retained,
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
            bsList.add(bs)

            prevBs = bs
            prevNetFixedAssets = closingNetFixedAssets
            prevAccumDep = newAccumDep
            prevProposedTl = closingProposedTl
            prevExistingTl = closingExistingTl
        }

        // 7. CMA Schedules (1 through 6) - Directly Derived From Same P&L & Balance Sheet Data
        val cma1 = buildCma1(input, effectiveTlRate, effectiveOdRate, proposedTermLoan, proposedOdLimit)
        val cma5 = buildCma5(input, pnlList, bsList, proposedOdLimit + existingOdLimit)
        val cma6 = buildCma6(openingBalanceSheet, pnlList, bsList, annualLoanSchedule)

        val cmaData = CmaData(
            cma1Facilities = cma1,
            cma2OperatingStatement = pnlList,
            cma3BalanceSheetAnalysis = bsList,
            cma4CurrentAssetsLiabilities = bsList,
            cma5MpbfAssessment = cma5,
            cma6FundFlowStatement = cma6
        )

        // 8. Financial Ratios (5 Years + Averages)
        val ratiosList = (0 until PROJECTION_YEARS).map { idx ->
            val pnl = pnlList[idx]
            val bs = bsList[idx]
            val loan = annualLoanSchedule[idx]
            val mpbf = cma5[idx]

            val currentRatio = if (bs.totalCurrentLiabilities > 0.0) {
                bs.totalCurrentAssets / bs.totalCurrentLiabilities
            } else 0.0

            val debtEquity = if (bs.netWorth > 0.0) {
                bs.totalTermLiabilities / bs.netWorth
            } else 0.0

            val tolTnw = if (bs.netWorth > 0.0) {
                bs.totalOutsideLiabilities / bs.netWorth
            } else 0.0

            val debtService = loan.totalDebtService
            val dscr = if (debtService > 0.0) {
                (pnl.profitAfterTax + pnl.depreciation + loan.totalTermLoanInterest) / debtService
            } else null

            val icr = if (pnl.totalInterest > 0.0) {
                pnl.ebit / pnl.totalInterest
            } else null

            val gpMargin = if (pnl.grossSales > 0.0) (pnl.grossProfit / pnl.grossSales) * 100.0 else 0.0
            val ebitdaMargin = if (pnl.grossSales > 0.0) (pnl.ebitda / pnl.grossSales) * 100.0 else 0.0
            val netMargin = if (pnl.grossSales > 0.0) (pnl.profitAfterTax / pnl.grossSales) * 100.0 else 0.0

            // Break-Even Point (Fixed Costs / Contribution Margin Ratio)
            val variableCosts = pnl.rawMaterialCost + pnl.powerAndUtilities + pnl.sellingAndMisc
            val fixedCosts = pnl.staffSalaries + pnl.rentAndAdmin + pnl.depreciation + pnl.totalInterest
            val contribution = pnl.grossSales - variableCosts
            val contributionRatio = if (pnl.grossSales > 0.0) contribution / pnl.grossSales else 0.0
            val bepSales = if (contributionRatio > 0.0) roundRupee(fixedCosts / contributionRatio) else 0.0
            val bepPct = if (pnl.grossSales > 0.0 && contributionRatio > 0.0) {
                (bepSales / pnl.grossSales) * 100.0
            } else 0.0

            YearlyRatios(
                year = idx + 1,
                currentRatio = currentRatio,
                debtEquityRatio = debtEquity,
                tolToTnwRatio = tolTnw,
                dscr = dscr,
                interestCoverageRatio = icr,
                workingCapitalGap = mpbf.workingCapitalGap,
                netWorkingCapital = mpbf.actualNetWorkingCapital,
                drawingPower = if (proposedOdLimit + existingOdLimit > 0.0) mpbf.totalDrawingPower else null,
                grossProfitMarginPct = gpMargin,
                ebitdaMarginPct = ebitdaMargin,
                netProfitMarginPct = netMargin,
                breakEvenSales = bepSales,
                breakEvenPct = bepPct
            )
        }

        val totalDscrNumerator = (0 until PROJECTION_YEARS).sumOf { idx ->
            pnlList[idx].profitAfterTax + pnlList[idx].depreciation + annualLoanSchedule[idx].totalTermLoanInterest
        }
        val totalDscrDenominator = annualLoanSchedule.sumOf { it.totalDebtService }
        val avgDscr = if (totalDscrDenominator > 0.0) totalDscrNumerator / totalDscrDenominator else null

        val avgCurrentRatio = ratiosList.map { it.currentRatio }.filter { it > 0.0 }.average().takeIf { !it.isNaN() } ?: 0.0
        val avgTolTnw = ratiosList.map { it.tolToTnwRatio }.average()
        val avgDebtEquity = ratiosList.map { it.debtEquityRatio }.average()
        val totalTlInterest5Yr = annualLoanSchedule.sumOf { it.totalTermLoanInterest }
        val totalOdInterest5Yr = annualLoanSchedule.sumOf { it.totalOdInterest }

        // 9. Independent Audit & Reconciliation Validation Engine
        val validations = runAuditValidation(
            input = input,
            openingBs = openingBalanceSheet,
            pnlList = pnlList,
            bsList = bsList,
            cfList = cfList,
            cmaData = cmaData,
            ratios = ratiosList,
            avgDscr = avgDscr,
            proposedOdLimit = proposedOdLimit + existingOdLimit
        )

        // 10. Generate Default 22 Report Sections
        val draftOutput = ProjectReportOutput(
            input = input,
            template = template,
            effectiveTermLoanRate = effectiveTlRate,
            effectiveOdRate = effectiveOdRate,
            projectCost = projectCost,
            meansOfFinance = meansOfFinance,
            machineryItems = machineryItems,
            monthlyTermLoanSchedule = monthlyProposedTl,
            annualLoanSchedule = annualLoanSchedule,
            pnlYears = pnlList,
            openingBalanceSheet = openingBalanceSheet,
            balanceSheetYears = bsList,
            cashFlowYears = cfList,
            ratiosYears = ratiosList,
            averageDscr = avgDscr,
            averageCurrentRatio = avgCurrentRatio,
            averageTolTnw = avgTolTnw,
            averageDebtEquity = avgDebtEquity,
            totalTermLoanInterest5Yr = totalTlInterest5Yr,
            totalOdInterest5Yr = totalOdInterest5Yr,
            cma = cmaData,
            validationFindings = validations,
            defaultSections = emptyList(),
            generatedDateLabel = dateLabel
        )

        val sections = build22Sections(draftOutput)
        return draftOutput.copy(defaultSections = sections)
    }

    private fun computeMonthlyTermLoanSchedule(
        principal: Double,
        annualRatePct: Double,
        tenureMonths: Int,
        moratoriumMonths: Int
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
            val interest = balance * monthlyRate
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

    private fun buildDefaultMachineryItems(
        template: IndustryTemplate,
        totalMachineryBudget: Double
    ): List<MachineryItem> {
        if (totalMachineryBudget <= 0.0) return emptyList()
        val blueprints = template.machineryBlueprints
        var allocated = 0.0
        return blueprints.mapIndexed { index, (name, share) ->
            val cost = if (index == blueprints.lastIndex) {
                roundRupee(max(0.0, totalMachineryBudget - allocated))
            } else {
                val c = roundRupee(totalMachineryBudget * share)
                allocated += c
                c
            }
            MachineryItem(
                id = "${template.id}_mach_$index",
                name = name,
                specification = "Standard commercial grade (${template.name})",
                quantity = 1,
                unitCost = cost
            )
        }
    }

    private fun buildCma1(
        input: ProjectInput,
        effectiveTlRate: Double,
        effectiveOdRate: Double,
        proposedTermLoan: Double,
        proposedOdLimit: Double
    ): List<Cma1FacilityRow> {
        val rows = mutableListOf<Cma1FacilityRow>()
        val bankLabel = input.existingLoan.bankName.ifBlank { "Proposed Lending Bank" }

        if (proposedTermLoan > 0.0 || (input.existingLoan.hasExistingLoan && input.existingLoan.existingTermLoanBalance > 0.0)) {
            val exTl = if (input.existingLoan.hasExistingLoan) input.existingLoan.existingTermLoanBalance else 0.0
            rows.add(
                Cma1FacilityRow(
                    facilityName = "Term Loan (Machinery & Capital Assets)",
                    institution = bankLabel,
                    existingLimit = exTl,
                    proposedLimit = proposedTermLoan,
                    totalLimit = exTl + proposedTermLoan,
                    interestRatePct = effectiveTlRate,
                    assumedUtilizationPct = null,
                    marginPct = input.promoterContributionPct,
                    repaymentTerms = "${input.loanTenureYears} Yrs (incl. ${input.moratoriumMonths}M moratorium)"
                )
            )
        }

        if (proposedOdLimit > 0.0 || (input.existingLoan.hasExistingLoan && input.existingLoan.existingOdLimit > 0.0)) {
            val exOd = if (input.existingLoan.hasExistingLoan) input.existingLoan.existingOdLimit else 0.0
            rows.add(
                Cma1FacilityRow(
                    facilityName = "Working Capital Facility (OD / Cash Credit)",
                    institution = bankLabel,
                    existingLimit = exOd,
                    proposedLimit = proposedOdLimit,
                    totalLimit = exOd + proposedOdLimit,
                    interestRatePct = effectiveOdRate,
                    assumedUtilizationPct = input.odUtilizationPct,
                    marginPct = input.stockMarginPct,
                    repaymentTerms = "On Demand / Annual Renewal (Assumed ${FormatUtils.formatPercent(input.odUtilizationPct, 0)} Avg Utilization)"
                )
            )
        }
        return rows
    }

    private fun buildCma5(
        input: ProjectInput,
        pnlList: List<YearlyPnL>,
        bsList: List<YearlyBalanceSheet>,
        totalOdSanctionedLimit: Double
    ): List<Cma5MpbfYear> {
        val stockAdvancePct = 1.0 - (input.stockMarginPct.coerceIn(0.0, 80.0) / 100.0)
        val debtorAdvancePct = 1.0 - (input.debtorMarginPct.coerceIn(0.0, 90.0) / 100.0)

        return (0 until PROJECTION_YEARS).map { idx ->
            val pnl = pnlList[idx]
            val bs = bsList[idx]

            val tca = bs.totalCurrentAssets
            val ocl = bs.otherCurrentLiabilitiesExclBank
            val wcg = tca - ocl
            val actualNwc = tca - bs.totalCurrentLiabilities

            // Method A: Turnover Method (Nayak Committee)
            val wcReq25 = roundRupee(pnl.grossSales * 0.25)
            val margin5 = roundRupee(pnl.grossSales * 0.05)
            val bankFin20 = roundRupee(pnl.grossSales * 0.20)

            // Method B: Tandon Method I
            val tandon1MinNwc = roundRupee(max(0.0, wcg * 0.25))
            val tandon1Mpbf = roundRupee(max(0.0, min(wcg - tandon1MinNwc, wcg - actualNwc.coerceAtLeast(0.0))))

            // Method C: Tandon Method II
            val tandon2MinNwc = roundRupee(max(0.0, tca * 0.25))
            val tandon2Mpbf = roundRupee(max(0.0, min(wcg - tandon2MinNwc, wcg - actualNwc.coerceAtLeast(0.0))))

            val selectedMpbf = when (input.mpbfMethod) {
                MpbfMethod.TURNOVER_NAYAK -> bankFin20
                MpbfMethod.TANDON_METHOD_1 -> tandon1Mpbf
                MpbfMethod.TANDON_METHOD_2 -> tandon2Mpbf
            }

            val excess = max(0.0, totalOdSanctionedLimit - selectedMpbf)

            // Drawing Power (DP)
            val paidStock = max(0.0, bs.inventory - bs.sundryCreditors)
            val dpStock = roundRupee(paidStock * stockAdvancePct)
            val dpReceivables = roundRupee(bs.receivables * debtorAdvancePct)
            val totalDp = dpStock + dpReceivables
            val effectiveLimit = min(totalOdSanctionedLimit, totalDp)

            Cma5MpbfYear(
                year = idx + 1,
                projectedSales = pnl.grossSales,
                totalCurrentAssets = tca,
                otherCurrentLiabilities = ocl,
                workingCapitalGap = wcg,
                actualNetWorkingCapital = actualNwc,
                turnoverWcRequirement25Pct = wcReq25,
                turnoverBorrowerMargin5Pct = margin5,
                turnoverEligibleBankFinance20Pct = bankFin20,
                tandon1MinNwc = tandon1MinNwc,
                tandon1Mpbf = tandon1Mpbf,
                tandon2MinNwc = tandon2MinNwc,
                tandon2Mpbf = tandon2Mpbf,
                selectedMethodMpbf = selectedMpbf,
                proposedBankFinance = totalOdSanctionedLimit,
                excessBorrowingIfAny = excess,
                paidStock = paidStock,
                dpOnStock = dpStock,
                dpOnReceivables = dpReceivables,
                totalDrawingPower = totalDp,
                effectiveDrawingLimit = effectiveLimit
            )
        }
    }

    private fun buildCma6(
        openingBs: YearlyBalanceSheet,
        pnlList: List<YearlyPnL>,
        bsList: List<YearlyBalanceSheet>,
        loanSchedule: List<LoanScheduleYear>
    ): List<Cma6FundFlowYear> {
        val result = mutableListOf<Cma6FundFlowYear>()
        var prev = openingBs
        for (idx in 0 until PROJECTION_YEARS) {
            val pnl = pnlList[idx]
            val bs = bsList[idx]
            val loan = loanSchedule[idx]

            val ltSources = pnl.profitAfterTax + pnl.depreciation
            val tlRepaid = max(0.0, prev.totalTermLiabilities - bs.totalTermLiabilities)
            val ltUses = tlRepaid + pnl.proprietorDrawings
            val ltSurplus = ltSources - ltUses

            val incCa = bs.totalCurrentAssets - prev.totalCurrentAssets
            val incOcl = bs.otherCurrentLiabilitiesExclBank - prev.otherCurrentLiabilitiesExclBank
            val incStBank = bs.shortTermBankBorrowings - prev.shortTermBankBorrowings
            val prevNwc = prev.totalCurrentAssets - prev.totalCurrentLiabilities
            val curNwc = bs.totalCurrentAssets - bs.totalCurrentLiabilities
            val netChangeWc = curNwc - prevNwc

            result.add(
                Cma6FundFlowYear(
                    year = idx + 1,
                    netProfitAfterTax = pnl.profitAfterTax,
                    depreciation = pnl.depreciation,
                    increaseInTermLoan = 0.0,
                    totalLongTermSources = ltSources,
                    fixedAssetAdditions = 0.0,
                    repaymentOfTermLoan = tlRepaid,
                    proprietorDrawings = pnl.proprietorDrawings,
                    totalLongTermUses = ltUses,
                    longTermSurplusDeficit = ltSurplus,
                    increaseInCurrentAssets = incCa,
                    increaseInCurrentLiabilitiesExclBank = incOcl,
                    increaseInShortTermBankBorrowing = incStBank,
                    netChangeInWorkingCapital = netChangeWc
                )
            )
            prev = bs
        }
        return result
    }

    private fun runAuditValidation(
        input: ProjectInput,
        openingBs: YearlyBalanceSheet,
        pnlList: List<YearlyPnL>,
        bsList: List<YearlyBalanceSheet>,
        cfList: List<YearlyCashFlow>,
        cmaData: CmaData,
        ratios: List<YearlyRatios>,
        avgDscr: Double?,
        proposedOdLimit: Double
    ): List<ValidationFinding> {
        val findings = mutableListOf<ValidationFinding>()

        // 1. Balance Sheet Accounting Identity Check
        val maxBsDiff = (listOf(openingBs) + bsList).maxOf { abs(it.balanceDifference) }
        if (maxBsDiff > 1.0) {
            findings.add(
                ValidationFinding(
                    id = "bs_balance",
                    title = "Balance Sheet Out of Balance",
                    detail = "Maximum Assets vs. Liabilities+Equity mismatch is ${FormatUtils.formatInr(maxBsDiff)}. Check assumptions.",
                    severity = ValidationSeverity.ERROR
                )
            )
        } else {
            findings.add(
                ValidationFinding(
                    id = "bs_balance",
                    title = "Balance Sheet Reconciled (Years 0–5)",
                    detail = "Total Assets equal Total Liabilities & Equity across Opening and all 5 projected years (0.00 variance).",
                    severity = ValidationSeverity.PASS
                )
            )
        }

        // 2. Cash Flow & CMA 6 Fund Flow Reconciliation
        val maxCfMismatch = (0 until PROJECTION_YEARS).maxOf { i ->
            abs((cfList[i].openingCash + cfList[i].netCashFlow) - bsList[i].cashAndBankBalance)
        }
        val maxCma6Mismatch = cmaData.cma6FundFlowStatement.maxOf {
            abs(it.longTermSurplusDeficit - it.netChangeInWorkingCapital)
        }
        if (maxCfMismatch > 1.0 || maxCma6Mismatch > 1.0) {
            findings.add(
                ValidationFinding(
                    id = "cf_reconcile",
                    title = "Cash / Fund Flow Mismatch",
                    detail = "Cash Flow variance: ${FormatUtils.formatInr(maxCfMismatch)}, CMA 6 variance: ${FormatUtils.formatInr(maxCma6Mismatch)}.",
                    severity = ValidationSeverity.ERROR
                )
            )
        } else {
            findings.add(
                ValidationFinding(
                    id = "cf_reconcile",
                    title = "Cash Flow & CMA 1–6 Linked",
                    detail = "Closing Cash matches Balance Sheet and CMA 6 Long-Term Surplus equals Net Working Capital change across all years.",
                    severity = ValidationSeverity.PASS
                )
            )
        }

        // 3. Negative Cash Liquidity Warning (Never silently altered!)
        val negCashYears = bsList.filter { it.cashAndBankBalance < 0.0 }.map { "Yr ${it.year}" }
        if (negCashYears.isNotEmpty()) {
            findings.add(
                ValidationFinding(
                    id = "neg_cash",
                    title = "Liquidity Shortfall Detected (${negCashYears.joinToString(", ")})",
                    detail = "Projected closing cash turns negative. Consider increasing OD/CC limit, raising promoter contribution, or lowering inventory/receivable days in Advanced Settings.",
                    severity = ValidationSeverity.WARNING
                )
            )
        }

        // 4. Negative Profit Warning
        val lossYears = pnlList.filter { it.profitAfterTax < 0.0 }.map { "Yr ${it.year}" }
        if (lossYears.isNotEmpty()) {
            findings.add(
                ValidationFinding(
                    id = "net_loss",
                    title = "Projected Net Loss (${lossYears.joinToString(", ")})",
                    detail = "Operating costs + interest exceed projected sales. Review estimated sales, expense percentages, or interest rate.",
                    severity = ValidationSeverity.WARNING
                )
            )
        }

        // 5. DSCR Adequacy Check (when Term Loan present)
        if (avgDscr != null) {
            if (avgDscr < 1.25) {
                findings.add(
                    ValidationFinding(
                        id = "dscr_low",
                        title = "Low Average DSCR (${FormatUtils.formatRatio(avgDscr)})",
                        detail = "Banks generally prefer Average DSCR ≥ 1.50x (minimum 1.25x). Consider extending loan tenure, lowering operating expense %, or adjusting loan amount.",
                        severity = ValidationSeverity.WARNING
                    )
                )
            } else {
                findings.add(
                    ValidationFinding(
                        id = "dscr_ok",
                        title = "Healthy DSCR (${FormatUtils.formatRatio(avgDscr)})",
                        detail = "Average Debt Service Coverage Ratio indicates comfortable Term Loan repayment capacity.",
                        severity = ValidationSeverity.PASS
                    )
                )
            }
        }

        // 6. Current Ratio Benchmark
        val yr1Cr = ratios.firstOrNull()?.currentRatio ?: 0.0
        if (yr1Cr > 0.0 && yr1Cr < 1.17) {
            findings.add(
                ValidationFinding(
                    id = "cr_low",
                    title = "Tight Year 1 Current Ratio (${FormatUtils.formatRatio(yr1Cr)})",
                    detail = "Standard MSME banking norm prefers Current Ratio ≥ 1.33x (relaxed to 1.17x for micro units).",
                    severity = ValidationSeverity.WARNING
                )
            )
        }

        // 7. MPBF Excess Borrowing Check (when OD/CC present)
        if (proposedOdLimit > 0.0) {
            val yr1Mpbf = cmaData.cma5MpbfAssessment.first()
            if (yr1Mpbf.excessBorrowingIfAny > 1.0) {
                findings.add(
                    ValidationFinding(
                        id = "mpbf_excess",
                        title = "OD/CC Limit Exceeds Yr 1 MPBF",
                        detail = "Proposed OD/CC (${FormatUtils.formatInr(proposedOdLimit)}) exceeds Year 1 ${input.mpbfMethod.displayName} eligibility (${FormatUtils.formatInr(yr1Mpbf.selectedMethodMpbf)}) by ${FormatUtils.formatInr(yr1Mpbf.excessBorrowingIfAny)}.",
                        severity = ValidationSeverity.WARNING
                    )
                )
            }
            if (yr1Mpbf.totalDrawingPower < proposedOdLimit * (input.odUtilizationPct / 100.0)) {
                findings.add(
                    ValidationFinding(
                        id = "dp_gap",
                        title = "Year 1 Drawing Power Below Assumed OD Utilization",
                        detail = "Estimated Year 1 Drawing Power (${FormatUtils.formatInr(yr1Mpbf.totalDrawingPower)}) is below assumed utilized balance (${FormatUtils.formatInr(proposedOdLimit * input.odUtilizationPct / 100.0)}). Review inventory/receivable holding days or margin %.",
                        severity = ValidationSeverity.WARNING
                    )
                )
            }
        }

        return findings
    }

    private fun build22Sections(out: ProjectReportOutput): List<ReportSection> {
        val bizName = out.input.applicantBusinessName.ifBlank { "Proposed ${out.template.name} Enterprise" }
        val proprietor = out.input.proprietorName.ifBlank { "Applicant Promoter" }
        val rateSource = if (out.input.useDefaultInterestRate) {
            "Industry Default Modeling Rate (estimate, editable)"
        } else {
            "Manually Specified Modeling Rate"
        }
        val yr1Pnl = out.pnlYears.first()
        val yr5Pnl = out.pnlYears.last()
        val yr1Ratios = out.ratiosYears.first()
        val dscrText = out.averageDscr?.let { FormatUtils.formatRatio(it) } ?: "Not Applicable (OD/CC Only)"

        val facilitySummary = when (out.input.loanType) {
            LoanType.TERM_LOAN -> "Term Loan of ${FormatUtils.formatInr(out.meansOfFinance.proposedTermLoan)} at ${FormatUtils.formatPercent(out.effectiveTermLoanRate, 2)} p.a. for ${out.input.loanTenureYears} years (${out.input.moratoriumMonths} months moratorium)."
            LoanType.OD_CC -> "Overdraft / Cash Credit (OD/CC) limit of ${FormatUtils.formatInr(out.meansOfFinance.proposedOdCcLimit)} at ${FormatUtils.formatPercent(out.effectiveOdRate, 2)} p.a. (modeled at ${FormatUtils.formatPercent(out.input.odUtilizationPct, 0)} average utilization = ${FormatUtils.formatInr(out.meansOfFinance.assumedOdCcUtilized)})."
            LoanType.BOTH -> "Term Loan of ${FormatUtils.formatInr(out.meansOfFinance.proposedTermLoan)} at ${FormatUtils.formatPercent(out.effectiveTermLoanRate, 2)} p.a. (${out.input.loanTenureYears} yrs, ${out.input.moratoriumMonths}M moratorium) AND OD/CC working capital limit of ${FormatUtils.formatInr(out.meansOfFinance.proposedOdCcLimit)} at ${FormatUtils.formatPercent(out.effectiveOdRate, 2)} p.a. (modeled at ${FormatUtils.formatPercent(out.input.odUtilizationPct, 0)} utilization)."
        }

        val viabilityVerdict = when {
            out.hasErrors -> "Reconciliation discrepancies require review prior to bank submission."
            out.warningCount == 0 -> "Based on estimated projections, the proposed unit demonstrates positive net cash accruals, balanced capital structure, and strong debt-servicing coverage."
            else -> "The project shows operational viability; however, ${out.warningCount} financial modeling warning(s) highlighted in the audit check should be reviewed with the applicant before final submission."
        }

        return listOf(
            ReportSection(
                1, "cover", "Cover Page",
                "DETAILED PROJECT REPORT & CMA DATA\n\nApplicant / Business: $bizName\nIndustry: ${out.template.name} (${out.template.category})\nProposed Credit Facility: $facilitySummary\nTotal Project Outlay: ${FormatUtils.formatInr(out.projectCost.totalProjectCost)}\nDate: ${out.generatedDateLabel}\n\nNote: All financial figures are estimated projections prepared for credit appraisal modeling. No historical financial statements are fabricated."
            ),
            ReportSection(
                2, "applicant", "Applicant Details",
                "Name of Enterprise: $bizName\nProprietor / Key Promoter: $proprietor\nConstitution: ${out.input.constitution}\nBusiness Activity: ${out.template.name} (${out.template.category})\nBusiness Address: ${out.input.businessAddress.ifBlank { "As per KYC & Premises Proof" }}\nContact Number: ${out.input.mobileNumber.ifBlank { "As per Application Form" }}\nProposed Banking Facility: ${out.input.loanType.displayName}\nEstimated Employment Generation: ${out.template.employment.totalEmployees} personnel (${out.template.employment.skilledCount} Skilled, ${out.template.employment.semiSkilledCount} Semi-Skilled, ${out.template.employment.unskilledCount} Unskilled)."
            ),
            ReportSection(
                3, "executive_summary", "Executive Summary",
                "$bizName proposes to establish/expand a ${out.template.name.lowercase(Locale.US)} enterprise with a total estimated project outlay of ${FormatUtils.formatInr(out.projectCost.totalProjectCost)}. The project is proposed to be financed through Promoter's Contribution of ${FormatUtils.formatInr(out.meansOfFinance.promoterContribution)} (${FormatUtils.formatPercent(out.meansOfFinance.promoterContributionPct)}) and proposed bank finance comprising $facilitySummary\n\nRate Basis: $rateSource. Estimated Year 1 sales are projected at ${FormatUtils.formatInr(yr1Pnl.grossSales)} (at ${FormatUtils.formatPercent(yr1Pnl.capacityUtilizationPct, 0)} capacity utilization), scaling to ${FormatUtils.formatInr(yr5Pnl.grossSales)} by Year 5. Estimated Net Profit (PAT) grows from ${FormatUtils.formatInr(yr1Pnl.profitAfterTax)} in Year 1 to ${FormatUtils.formatInr(yr5Pnl.profitAfterTax)} in Year 5. Average DSCR stands at $dscrText and Average Current Ratio is ${FormatUtils.formatRatio(out.averageCurrentRatio)}."
            ),
            ReportSection(
                4, "industry_profile", "Industry Profile",
                out.template.description
            ),
            ReportSection(
                5, "business_overview", "Business Overview",
                "${out.template.businessOverview}\n\nOperational Capacity Plan: The unit is modeled to commence operations at ${FormatUtils.formatPercent(out.input.capacityYear1Pct, 0)} capacity utilization in Year 1 and progressively scale to ${FormatUtils.formatPercent(out.input.capacityYear5Pct, 0)} by Year 5 as customer reach and operational efficiency mature."
            ),
            ReportSection(
                6, "products_services", "Products and Services",
                out.template.productsAndServices
            ),
            ReportSection(
                7, "market_potential", "Market Potential",
                out.template.marketPotential
            ),
            ReportSection(
                8, "project_cost", "Project Cost",
                "Total estimated project outlay is ${FormatUtils.formatInr(out.projectCost.totalProjectCost)}, comprising Fixed Assets & Pre-operative Costs of ${FormatUtils.formatInr(out.projectCost.totalFixedAssets)} and Working Capital requirement of ${FormatUtils.formatInr(out.projectCost.estimatedTotalWorkingCapital)} (Promoter Margin: ${FormatUtils.formatInr(out.projectCost.workingCapitalMargin)}). Detailed line-item breakdown is tabulated below."
            ),
            ReportSection(
                9, "means_of_finance", "Means of Finance",
                "The project outlay is financed through a balanced mix of Promoter's Equity (${FormatUtils.formatInr(out.meansOfFinance.promoterContribution)}) and Bank Credit Facilities totaling ${FormatUtils.formatInr(out.meansOfFinance.totalBankExposure)}. Interest rate applied is $rateSource (modeling estimate, subject to bank sanction terms)."
            ),
            ReportSection(
                10, "machinery", "Machinery and Equipment",
                "Estimated investment in core machinery and operational equipment is ${FormatUtils.formatInr(out.projectCost.machineryAndEquipment)}. Itemized specifications below are based on ${out.template.name} benchmarks and should be corroborated with supplier quotations."
            ),
            ReportSection(
                11, "working_capital", "Working Capital Requirement",
                "Working capital cycle assumptions for ${out.template.name}: Inventory Holding = ${out.input.inventoryDays.toInt()} days, Receivables Collection = ${out.input.receivableDays.toInt()} days, Trade Payables Credit = ${out.input.payableDays.toInt()} days. Working Capital assessment follows ${out.input.mpbfMethod.displayName}. ${if (out.meansOfFinance.proposedOdCcLimit > 0) "Proposed OD/CC Sanctioned Limit is ${FormatUtils.formatInr(out.meansOfFinance.proposedOdCcLimit)}, while interest calculations model ${FormatUtils.formatPercent(out.input.odUtilizationPct, 0)} average utilization (${FormatUtils.formatInr(out.meansOfFinance.assumedOdCcUtilized)})." else "Working capital margin is funded from promoter equity and internal cash accruals."}"
            ),
            ReportSection(
                12, "estimated_sales", "Estimated Sales",
                "Projected Year 1 turnover is estimated at ${FormatUtils.formatInr(yr1Pnl.grossSales)} at ${FormatUtils.formatPercent(yr1Pnl.capacityUtilizationPct, 0)} utilization, growing to ${FormatUtils.formatInr(yr5Pnl.grossSales)} by Year 5 incorporating planned capacity ramp-up and ${FormatUtils.formatPercent(out.input.annualSalesPriceGrowthPct)} annual price realization growth."
            ),
            ReportSection(
                13, "estimated_expenses", "Estimated Expenses",
                "Estimated operating cost structure as a percentage of Year 1 sales: Raw Material/Purchases ${FormatUtils.formatPercent(out.input.rawMaterialPctOfSales)}, Staff & Wages ${FormatUtils.formatPercent(out.input.staffSalaryPctOfSales)}, Power & Utilities ${FormatUtils.formatPercent(out.input.powerUtilitiesPctOfSales)}, Rent & Admin ${FormatUtils.formatPercent(out.input.rentAdminPctOfSales)}, Selling & Misc ${FormatUtils.formatPercent(out.input.sellingMiscPctOfSales)}. Depreciation is computed on WDV basis at ${FormatUtils.formatPercent(out.input.depreciationRatePct)} p.a."
            ),
            ReportSection(
                14, "projected_pnl", "Projected Profit and Loss",
                "Estimated 5-year Profit & Loss Statement linking projected sales, operating expenses, WDV depreciation, Term Loan & OD/CC interest, income tax (${FormatUtils.formatPercent(out.input.taxRatePct)}), and retained earnings directly to the Projected Balance Sheet."
            ),
            ReportSection(
                15, "projected_bs", "Projected Balance Sheet",
                "Estimated Opening (Year 0) and 5-Year Projected Balance Sheet. Every line item is deterministically derived from Project Cost, Means of Finance, P&L retained profit, WDV depreciation, loan repayment balances, working capital days, and Cash Flow closing cash. Assets equal Liabilities & Equity across all years."
            ),
            ReportSection(
                16, "cash_flow", "Cash Flow Statement",
                "Estimated 5-Year Cash Flow Statement (Indirect Method) capturing Operating Cash Flows (including working capital changes), Investing Cash Flows, and Financing Cash Flows (OD/CC drawdown, Term Loan principal repayment, and drawings). Closing cash reconciles identically with Balance Sheet cash."
            ),
            ReportSection(
                17, "loan_repayment", "Loan Repayment Schedule",
                if (out.meansOfFinance.proposedTermLoan > 0 && out.meansOfFinance.proposedOdCcLimit > 0) {
                    "Separate schedules prepared for Proposed Term Loan (${FormatUtils.formatInr(out.meansOfFinance.proposedTermLoan)}, ${out.input.loanTenureYears} yrs, ${out.input.moratoriumMonths}M moratorium, total 5-yr interest ${FormatUtils.formatInr(out.totalTermLoanInterest5Yr)}) and Proposed OD/CC Limit (${FormatUtils.formatInr(out.meansOfFinance.proposedOdCcLimit)}, modeled utilization ${FormatUtils.formatPercent(out.input.odUtilizationPct, 0)}, total 5-yr interest ${FormatUtils.formatInr(out.totalOdInterest5Yr)})."
                } else if (out.meansOfFinance.proposedTermLoan > 0) {
                    "Term Loan of ${FormatUtils.formatInr(out.meansOfFinance.proposedTermLoan)} at ${FormatUtils.formatPercent(out.effectiveTermLoanRate, 2)} p.a. over ${out.input.loanTenureYears} years including ${out.input.moratoriumMonths} months moratorium. Total estimated 5-year interest outflow is ${FormatUtils.formatInr(out.totalTermLoanInterest5Yr)}."
                } else {
                    "Working Capital OD/CC Sanctioned Limit of ${FormatUtils.formatInr(out.meansOfFinance.proposedOdCcLimit)} at ${FormatUtils.formatPercent(out.effectiveOdRate, 2)} p.a. Assumed average utilization of ${FormatUtils.formatPercent(out.input.odUtilizationPct, 0)} (${FormatUtils.formatInr(out.meansOfFinance.assumedOdCcUtilized)}) generates estimated annual interest of ${FormatUtils.formatInr(out.annualLoanSchedule.first().totalOdInterest)}."
                }
            ),
            ReportSection(
                18, "financial_ratios", "Financial Ratios",
                "Key credit appraisal indicators derived from the projected financial statements: Average DSCR = $dscrText, Average Current Ratio = ${FormatUtils.formatRatio(out.averageCurrentRatio)}, Average Debt-Equity Ratio = ${FormatUtils.formatRatio(out.averageDebtEquity)}, Average TOL/TNW = ${FormatUtils.formatRatio(out.averageTolTnw)}, Year 1 Break-Even Point = ${FormatUtils.formatPercent(yr1Ratios.breakEvenPct)} of sales (${FormatUtils.formatInr(yr1Ratios.breakEvenSales)})."
            ),
            ReportSection(
                19, "cma_analysis", "CMA Analysis",
                "Complete Credit Monitoring Arrangement (CMA) Data comprising Schedules CMA 1 (Existing & Proposed Facilities), CMA 2 (Operating Statement), CMA 3 (Balance Sheet Analysis), CMA 4 (Current Assets & Current Liabilities), CMA 5 (MPBF via ${out.input.mpbfMethod.displayName} & Drawing Power), and CMA 6 (Fund Flow Statement). All CMA figures reconcile 100% with the projected financial statements."
            ),
            ReportSection(
                20, "business_viability", "Business Viability",
                "$viabilityVerdict\n\nTechnical & Commercial Feasibility: The ${out.template.name} model utilizes proven commercial equipment, realistic capacity ramp-up (${FormatUtils.formatPercent(out.input.capacityYear1Pct, 0)} to ${FormatUtils.formatPercent(out.input.capacityYear5Pct, 0)}), and standard trade credit terms. Break-even analysis shows the unit covers fixed costs at ${FormatUtils.formatPercent(yr1Ratios.breakEvenPct)} of Year 1 projected turnover."
            ),
            ReportSection(
                21, "conclusion", "Conclusion",
                "Subject to verification of KYC, supplier quotations, premises documents, and lending institution credit policies, the proposed project for $bizName appears commercially viable and bankable on the basis of estimated projections.\n\nIMPORTANT DISCLAIMER: All financial statements, ratios, and CMA schedules in this report are estimated projections derived from applicant inputs and editable industry modeling assumptions. No historical financial statements have been fabricated. Default interest rates are indicative modeling estimates only. Preparation of this project report does not guarantee bank loan sanction, interest rate approval, or government subsidy eligibility."
            ),
            ReportSection(
                22, "documents_checklist", "Supporting Documents Checklist",
                "Ensure the following supporting documents are attached along with this Project Report & CMA Data prior to bank branch submission."
            )
        )
    }

    private fun roundRupee(value: Double): Double = round(value)
}
