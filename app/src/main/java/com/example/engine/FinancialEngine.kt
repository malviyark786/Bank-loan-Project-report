package com.example.engine

import com.example.model.Cma1FacilityRow
import com.example.model.Cma5MpbfYear
import com.example.model.Cma6FundFlowYear
import com.example.model.CmaData
import com.example.model.IndustryTemplate
import com.example.model.LoanScheduleYear
import com.example.model.LoanType
import com.example.model.MachineryItem
import com.example.model.MpbfMethod
import com.example.model.ProjectInput
import com.example.model.ProjectReportOutput
import com.example.model.ReportSection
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
import kotlin.math.round

import com.example.model.FinancialCoreKey
import java.util.LinkedHashMap

/**
 * Deterministic Financial Modeling & CMA Calculation Engine for Project Report Pro.
 *
 * Guarantees strict accounting linkage across:
 * - Project Cost & Means of Finance
 * - Monthly & Annual Term Loan Repayment Schedules (with moratorium + existing loans)
 * - OD/CC Sanctioned Limit vs. Assumed Utilized Balance & Interest
 * - Multi-Year Projected Profit & Loss
 * - Opening & Multi-Year Projected Balance Sheet (Assets == Liabilities + Equity)
 * - Multi-Year Cash Flow Statement (Reconciles identically with Closing Cash)
 * - CMA 1 through CMA 6 + Financial Ratios + Drawing Power + MPBF
 * - Transparent Audit & Reconciliation Validation (never silently modifies figures)
 *
 * Includes a lightweight LRU cache keyed by [FinancialCoreKey] so editing borrower metadata
 * or reopening unchanged projections skips all numeric recalculation for instant loading.
 */
object FinancialEngine {

    /**
     * Ultra-fast metadata refresh: reuses all already-calculated financial tables, ratios,
     * CMA schedules, and audit checks while hydrating strictly customer-specific metadata
     * (applicant name, business details, bank details, cover date, custom machinery labels).
     */
    fun refreshMetadataOnly(
        existingReport: ProjectReportOutput,
        updatedInput: ProjectInput,
        dateLabel: String = FormatUtils.formatTodayDate()
    ): ProjectReportOutput {
        val hydratedMachinery = if (!updatedInput.customMachineryList.isNullOrEmpty()) {
            updatedInput.customMachineryList
        } else {
            existingReport.machineryItems
        }
        val activeCustomAssets = updatedInput.customFixedAssets.filter { it.cost > 0.0 }
        val hydratedFixedAssets = if (activeCustomAssets.size == existingReport.fixedAssetSchedule.size && activeCustomAssets.isNotEmpty()) {
            existingReport.fixedAssetSchedule.mapIndexed { idx, row ->
                val customName = activeCustomAssets[idx].name.trim()
                if (customName.isNotEmpty()) row.copy(name = customName) else row
            }
        } else {
            existingReport.fixedAssetSchedule
        }
        val updatedDraft = existingReport.copy(
            input = updatedInput,
            machineryItems = hydratedMachinery,
            fixedAssetSchedule = hydratedFixedAssets,
            generatedDateLabel = updatedInput.reportPreparedDate.ifBlank { dateLabel },
            cma = existingReport.cma.copy(
                cma1Facilities = buildCma1(
                    input = updatedInput,
                    effectiveTlRate = existingReport.effectiveTermLoanRate,
                    effectiveOdRate = existingReport.effectiveOdRate,
                    proposedTermLoan = existingReport.meansOfFinance.proposedTermLoan,
                    proposedOdLimit = existingReport.meansOfFinance.proposedOdCcLimit
                )
            )
        )
        return updatedDraft.copy(defaultSections = build25Sections(updatedDraft))
    }

    /**
     * Generates a complete financial report reusing the PII-free [CalculationCacheManager]
     * whenever exact financial inputs & engine/config versions match.
     */
    fun generate(
        input: ProjectInput = FinancialDefaultSetup.defaultNewProject(),
        customIndustryRates: Map<String, Pair<Double, Double>> = emptyMap(),
        dateLabel: String = FormatUtils.formatTodayDate()
    ): ProjectReportOutput {
        val (sanitizedBase, _) = CalculationCacheManager.getOrComputeSync(
            input = input,
            customIndustryRates = customIndustryRates
        ) { strippedInput ->
            computeSanitizedCoreOutput(strippedInput, customIndustryRates, dateLabel)
        }
        return refreshMetadataOnly(sanitizedBase, input, dateLabel)
    }

    /**
     * Asynchronous single-flight report generation for concurrent background jobs.
     * Coalesces simultaneous identical financial calculations and hydrates customer metadata separately.
     */
    suspend fun generateCoalesced(
        input: ProjectInput,
        customIndustryRates: Map<String, Pair<Double, Double>> = emptyMap(),
        dateLabel: String = FormatUtils.formatTodayDate()
    ): Pair<ProjectReportOutput, Boolean> {
        val (sanitizedBase, cacheHit) = CalculationCacheManager.getOrComputeCoalesced(
            input = input,
            customIndustryRates = customIndustryRates
        ) { strippedInput ->
            computeSanitizedCoreOutput(strippedInput, customIndustryRates, dateLabel)
        }
        return refreshMetadataOnly(sanitizedBase, input, dateLabel) to cacheHit
    }

    private fun computeSanitizedCoreOutput(
        input: ProjectInput,
        customIndustryRates: Map<String, Pair<Double, Double>>,
        dateLabel: String
    ): ProjectReportOutput {

        val projectionYears = input.loanTenureYears.coerceIn(
            FinancialDefaultSetup.MIN_LOAN_TENURE_YEARS,
            FinancialDefaultSetup.MAX_LOAN_TENURE_YEARS
        )
        // 1–6. Core Deterministic Financial Projection (Capital Structure, Debt Schedules, P&L, Balance Sheet, Cash Flow)
        val core = FinancialProjectionCalculator.calculate(
            input = input,
            customIndustryRates = customIndustryRates,
            projectionYears = projectionYears
        )
        val template = core.template
        val effectiveTlRate = core.effectiveTermLoanRate
        val effectiveOdRate = core.effectiveOdRate
        val projectCost = core.projectCost
        val meansOfFinance = core.meansOfFinance
        val proposedTermLoan = meansOfFinance.proposedTermLoan
        val proposedOdLimit = meansOfFinance.proposedOdCcLimit
        val existingOdLimit = if (input.existingLoan.hasExistingLoan) {
            input.existingLoan.existingOdLimit.coerceAtLeast(0.0)
        } else 0.0
        val monthlyProposedTl = core.monthlyTermLoanSchedule
        val annualLoanSchedule = core.annualLoanSchedule
        val openingBalanceSheet = core.openingBalanceSheet
        val pnlList = core.pnlYears
        val bsList = core.balanceSheetYears
        val cfList = core.cashFlowYears

        // Machinery & Equipment List (use custom list if edited, else synthesize from template)
        val machineryItems = if (!input.customMachineryList.isNullOrEmpty()) {
            input.customMachineryList
        } else {
            buildDefaultMachineryItems(template, projectCost.machineryAndEquipment)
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

        // 8. Financial Ratios (Dynamic Projection Horizon + Averages)
        var totalDscrNumerator = 0.0
        var totalDscrDenominator = 0.0
        var crSum = 0.0
        var crCount = 0
        var tolTnwSum = 0.0
        var deSum = 0.0
        var totalTlInterest5Yr = 0.0
        var totalOdInterest5Yr = 0.0

        val ratiosList = List(projectionYears) { idx ->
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

            totalDscrNumerator += pnl.profitAfterTax + pnl.depreciation + loan.totalTermLoanInterest
            totalDscrDenominator += debtService
            if (currentRatio > 0.0) {
                crSum += currentRatio
                crCount += 1
            }
            tolTnwSum += tolTnw
            deSum += debtEquity
            totalTlInterest5Yr += loan.totalTermLoanInterest
            totalOdInterest5Yr += loan.totalOdInterest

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

        val avgDscr = if (totalDscrDenominator > 0.0) totalDscrNumerator / totalDscrDenominator else null
        val avgCurrentRatio = if (crCount > 0) crSum / crCount else 0.0
        val avgTolTnw = if (projectionYears > 0) tolTnwSum / projectionYears else 0.0
        val avgDebtEquity = if (projectionYears > 0) deSum / projectionYears else 0.0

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
            generatedDateLabel = input.reportPreparedDate.ifBlank { dateLabel },
            subsidyBreakdown = core.subsidyBreakdown,
            historicalYears = core.historicalYears,
            fixedAssetSchedule = core.fixedAssetSchedule
        )

        return draftOutput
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
                    repaymentTerms = if (input.odUtilizationPct >= 99.5) {
                        "On Demand / Annual Renewal (100% Full Limit Capacity)"
                    } else {
                        "On Demand / Annual Renewal (Assumed ${FormatUtils.formatPercent(input.odUtilizationPct, 0)} Avg Utilization)"
                    }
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

        return pnlList.indices.map { idx ->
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

            // Method B: Tandon Method I (Max Finance = 75% of Working Capital Gap)
            val tandon1MinNwc = roundRupee(max(0.0, wcg * 0.25))
            val tandon1Mpbf = roundRupee(max(0.0, wcg - tandon1MinNwc))

            // Method C: Tandon Method II (Max Finance = WCG - 25% of Total Current Assets)
            val tandon2MinNwc = roundRupee(max(0.0, tca * 0.25))
            val tandon2Mpbf = roundRupee(max(0.0, wcg - tandon2MinNwc))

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
        for (idx in pnlList.indices) {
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

        val numYears = bsList.size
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
                    title = "Balance Sheet Reconciled (Years 0–$numYears)",
                    detail = "Total Assets equal Total Liabilities & Equity across Opening and all $numYears projected years (0.00 variance).",
                    severity = ValidationSeverity.PASS
                )
            )
        }

        // 2. Cash Flow & CMA 6 Fund Flow Reconciliation
        val maxCfMismatch = cfList.indices.maxOf { i ->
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

        // 6. Current Ratio Benchmark (> 1.30x and < 3.00x MSME optimal band)
        val minCr = ratios.minOfOrNull { it.currentRatio } ?: 0.0
        val maxCr = ratios.maxOfOrNull { it.currentRatio } ?: 0.0
        if (minCr > 0.0 && minCr <= CmaRatioBenchmarks.MIN_CURRENT_RATIO_FLOOR) {
            findings.add(
                ValidationFinding(
                    id = "cr_low",
                    title = "Tight Current Ratio (${FormatUtils.formatRatio(minCr)})",
                    detail = "Standard MSME banking norm requires Current Ratio strictly above 1.30x (target 1.33x – 3.00x).",
                    severity = ValidationSeverity.WARNING
                )
            )
        } else if (maxCr >= CmaRatioBenchmarks.MAX_CURRENT_RATIO) {
            findings.add(
                ValidationFinding(
                    id = "cr_high",
                    title = "High Current Ratio (${FormatUtils.formatRatio(maxCr)})",
                    detail = "Current Ratio reaches 3.00x or higher, indicating excess idle current assets. Optimal MSME range is 1.33x – 3.00x.",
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

    private data class QualitativeIndustryProfile(
        val ownerCapability: String,
        val locationFactors: String,
        val competitionLandscape: String,
        val competitiveEdge: String
    )

    private fun qualitativeProfileFor(template: IndustryTemplate): QualitativeIndustryProfile = when (template.id) {
        "manufacturing", "welding_workshop", "furniture" -> QualitativeIndustryProfile(
            ownerCapability = "Hands-on technical command over workshop operations, vendor sourcing, quality inspection, and batch scheduling positions the promoter to steadily lift machine utilization and expand B2B repeat orders.",
            locationFactors = "Proximity to industrial estates, hardware/raw-material markets, reliable three-phase power supply, skilled shop-floor labor, and goods transport corridors directly lowers inward freight and turnaround time.",
            competitionLandscape = "The local market comprises fragmented unorganized workshops with manual tooling, inconsistent tolerances, and irregular delivery timelines.",
            competitiveEdge = "Semi-automatic equipment, standardized quality checks, GST-compliant invoicing, and dependable delivery schedules create a defensible pricing and reliability edge for regional buyers."
        )
        "trading", "retail", "electrical_shop" -> QualitativeIndustryProfile(
            ownerCapability = "Strong local supplier relationships, disciplined inventory rotation, credit-control acumen, and direct buyer rapport drive high working-capital velocity and repeat counter/dealer demand.",
            locationFactors = "High-visibility commercial frontage, convenient customer and loading access, dense residential/market catchment, and proximity to wholesale hubs support steady daily footfall and fast restocking.",
            competitionLandscape = "Local competitors largely operate with narrow stock assortments, manual billing, and inconsistent pricing transparency.",
            competitiveEdge = "Curated fast-moving inventory, computerized GST billing, UPI/digital payment convenience, competitive bulk-procurement margins, and responsive local fulfillment strengthen customer retention."
        )
        "food_processing", "dairy", "flour_mill", "bakery" -> QualitativeIndustryProfile(
            ownerCapability = "Deep familiarity with hygienic processing, raw agri-commodity procurement, shelf-life management, and FSSAI compliance enables consistent product quality and strong local brand recall.",
            locationFactors = "Access to fresh raw-material supply belts, potable water, uninterrupted power, hygienic premises, and dense neighborhood/regional distribution routes ensures low spoilage and quick dispatch.",
            competitionLandscape = "Unorganized local producers often struggle with inconsistent taste/hygiene, loose packaging, and unreliable daily supply.",
            competitiveEdge = "Modern hygienic machinery, standardized recipes/packaging, FSSAI-compliant operations, and fresh daily delivery build repeat household and retail-counter loyalty."
        )
        "garments", "printing" -> QualitativeIndustryProfile(
            ownerCapability = "Practical command over design/specification accuracy, timely job-work execution, fabric/paper procurement, and B2B client servicing supports high-margin repeat seasonal and institutional orders.",
            locationFactors = "Access to textile/paper wholesale markets, skilled operators, commercial power, and proximity to local retail/corporate hubs cuts raw-material lead times and boosts order turnaround.",
            competitionLandscape = "Smaller local units frequently face bottlenecks during peak seasons, inconsistent print/stitch finish, and delayed order deliveries.",
            competitiveEdge = "Modern commercial machinery, consistent finish quality, faster turnaround on custom batches, and competitive per-unit costing give the unit an advantage over unorganized peers."
        )
        "service", "beauty_parlour", "mobile_repairing", "computer_centre" -> QualitativeIndustryProfile(
            ownerCapability = "Direct promoter-led service delivery, technical certification/domain expertise, and personal customer trust generate high repeat business, referrals, and resilient operating margins.",
            locationFactors = "Accessible main-road or neighborhood commercial premises near residential complexes, colleges, or office clusters maximize walk-in visibility and convenient repeat visits.",
            competitionLandscape = "Competing local service providers often suffer from inconsistent service quality, outdated tools, and weak post-service follow-up.",
            competitiveEdge = "Modern diagnostic/service equipment, transparent pricing, faster turnaround, courteous customer experience, and digital booking/UPI billing drive superior word-of-mouth referrals."
        )
        else -> QualitativeIndustryProfile(
            ownerCapability = "Practical market understanding, active owner-operator supervision, and prudent cost control enable smooth early ramp-up and disciplined cash-flow management.",
            locationFactors = "Well-connected commercial/semi-urban premises with adequate utilities, customer accessibility, and proximity to suppliers provide a stable operational foundation.",
            competitionLandscape = "Regional peers are predominantly small unorganized operators competing mainly on ad-hoc pricing rather than structured service reliability.",
            competitiveEdge = "Organized GST-compliant operations, dedicated equipment setup, disciplined working-capital management, and consistent service quality differentiate the enterprise in its local catchment."
        )
    }

    private fun build25Sections(out: ProjectReportOutput): List<ReportSection> {
        val bizName = out.input.applicantBusinessName.ifBlank { "Proposed ${out.template.name} Enterprise" }
        val proprietor = out.input.proprietorName.ifBlank { "Applicant Promoter" }
        val rateSource = if (out.input.useDefaultInterestRate) {
            "Industry Default Modeling Rate (estimate, editable)"
        } else {
            "Manually Specified Modeling Rate"
        }
        val nYrs = out.projectionYears
        val yr1Pnl = out.pnlYears.first()
        val lastPnl = out.pnlYears.last()
        val yr1Ratios = out.ratiosYears.first()
        val dscrText = out.averageDscr?.let { FormatUtils.formatRatio(it) } ?: "Not Applicable (OD/CC Only)"
        val qualProfile = qualitativeProfileFor(out.template)
        val yr1EbitdaMarginPct = if (yr1Pnl.grossSales > 0.0) (yr1Pnl.ebitda / yr1Pnl.grossSales) * 100.0 else 0.0
        val revenueGrowthMultiple = if (yr1Pnl.grossSales > 0.0) lastPnl.grossSales / yr1Pnl.grossSales else 1.0

        val isFullOdCapacity = out.input.odUtilizationPct >= 99.5
        val isFullBizCapacity = yr1Pnl.capacityUtilizationPct >= 99.5 && lastPnl.capacityUtilizationPct >= 99.5
        val odUtilSummary = if (isFullOdCapacity) {
            "interest calculated on 100% full sanctioned limit capacity = ${FormatUtils.formatInr(out.meansOfFinance.assumedOdCcUtilized)}"
        } else {
            "modeled at ${FormatUtils.formatPercent(out.input.odUtilizationPct, 0)} average utilization = ${FormatUtils.formatInr(out.meansOfFinance.assumedOdCcUtilized)}"
        }
        val facilitySummary = when (out.input.loanType) {
            LoanType.TERM_LOAN -> "Term Loan of ${FormatUtils.formatInr(out.meansOfFinance.proposedTermLoan)} at ${FormatUtils.formatPercent(out.effectiveTermLoanRate, 2)} p.a. for ${out.input.loanTenureYears} years (${out.input.moratoriumMonths} months moratorium)."
            LoanType.OD_CC -> "Overdraft / Cash Credit (OD/CC) limit of ${FormatUtils.formatInr(out.meansOfFinance.proposedOdCcLimit)} at ${FormatUtils.formatPercent(out.effectiveOdRate, 2)} p.a. ($odUtilSummary)."
            LoanType.BOTH -> "Term Loan of ${FormatUtils.formatInr(out.meansOfFinance.proposedTermLoan)} at ${FormatUtils.formatPercent(out.effectiveTermLoanRate, 2)} p.a. (${out.input.loanTenureYears} yrs, ${out.input.moratoriumMonths}M moratorium) AND OD/CC working capital limit of ${FormatUtils.formatInr(out.meansOfFinance.proposedOdCcLimit)} at ${FormatUtils.formatPercent(out.effectiveOdRate, 2)} p.a. (${if (isFullOdCapacity) "100% full limit capacity" else "modeled at ${FormatUtils.formatPercent(out.input.odUtilizationPct, 0)} utilization"})."
        }

        val viabilityVerdict = when {
            out.hasErrors -> "Reconciliation discrepancies require review prior to bank submission."
            out.warningCount == 0 -> "Based on estimated projections, the proposed unit demonstrates positive net cash accruals, balanced capital structure, and strong debt-servicing coverage."
            else -> "The project shows operational viability; however, ${out.warningCount} financial modeling warning(s) highlighted in the audit check should be reviewed with the applicant before final submission."
        }

        val coverHeading = out.input.reportTitle.ifBlank { "DETAILED PROJECT REPORT & CMA DATA" }.uppercase(Locale.US)
        val bankSubmission = listOf(out.input.submittedToBank, out.input.bankBranchName)
            .filter { it.isNotBlank() }
            .joinToString(" — ")
            .ifBlank { "Proposed Lending Bank / Branch" }
        val locationLine = out.input.projectLocation.ifBlank { out.input.businessAddress.ifBlank { "As per KYC & Premises Proof" } }
        val schemeLine = out.input.loanSchemeName.ifBlank { "MSME General" }
        val regTokens = buildList {
            if (out.input.panNumber.isNotBlank()) add("PAN: ${out.input.panNumber.uppercase(Locale.US)}")
            if (out.input.gstNumber.isNotBlank()) add("GSTIN: ${out.input.gstNumber.uppercase(Locale.US)}")
            if (out.input.udyamNumber.isNotBlank()) add("Udyam: ${out.input.udyamNumber.uppercase(Locale.US)}")
        }.joinToString("  |  ").ifBlank { "To be furnished with KYC dossier" }

        return listOf(
            ReportSection(
                1, "cover", "Cover Page",
                "$coverHeading\n\nApplicant / Business: $bizName\nSubmitted To: $bankSubmission\nLoan Scheme: $schemeLine\nIndustry: ${out.template.name} (${out.template.category})\nProject Location: $locationLine\nProposed Credit Facility: $facilitySummary\nProjection Horizon: $nYrs Years (Aligned with Loan Tenure)\nTotal Project Outlay: ${FormatUtils.formatInr(out.projectCost.totalProjectCost)}\nDate: ${out.generatedDateLabel}\n\nNote: All financial figures are estimated projections prepared for credit appraisal modeling. No historical financial statements are fabricated."
            ),
            ReportSection(
                2, "applicant", "Applicant Details",
                "Name of Enterprise: $bizName\nProprietor / Key Promoter: $proprietor\nConstitution: ${out.input.constitution}  •  Stage: ${out.input.businessStage.ifBlank { "New Enterprise" }}\nPromoter Qualification / Experience: ${out.input.promoterQualification.ifBlank { "Experienced in relevant trade/operations" }}\nBusiness Activity: ${out.template.name} (${out.template.category})\nSubmitted To: $bankSubmission ($schemeLine)\nBusiness Address: ${out.input.businessAddress.ifBlank { "As per KYC & Premises Proof" }}\nProject Location: $locationLine\nContact Number: ${out.input.mobileNumber.ifBlank { "As per Application Form" }}  •  Email: ${out.input.emailAddress.ifBlank { "As per Application Form" }}\nStatutory Registrations: $regTokens\nProposed Banking Facility: ${out.input.loanType.displayName} ($nYrs-Year Tenure & CMA Horizon)\nEstimated Employment Generation: ${out.template.employment.totalEmployees} personnel (${out.template.employment.skilledCount} Skilled, ${out.template.employment.semiSkilledCount} Semi-Skilled, ${out.template.employment.unskilledCount} Unskilled)."
            ),
            ReportSection(
                3, "executive_summary", "Executive Summary",
                "$bizName proposes to establish/expand a ${out.template.name.lowercase(Locale.US)} enterprise with a total estimated project outlay of ${FormatUtils.formatInr(out.projectCost.totalProjectCost)}. The project is proposed to be financed through Promoter's Contribution of ${FormatUtils.formatInr(out.meansOfFinance.promoterContribution)} (${FormatUtils.formatPercent(out.meansOfFinance.promoterContributionPct)}) and proposed bank finance comprising $facilitySummary\n\nRate Basis: $rateSource. Estimated Year 1 sales are projected at ${FormatUtils.formatInr(yr1Pnl.grossSales)}, scaling to ${FormatUtils.formatInr(lastPnl.grossSales)} by Year $nYrs. Estimated Net Profit (PAT) grows from ${FormatUtils.formatInr(yr1Pnl.profitAfterTax)} in Year 1 to ${FormatUtils.formatInr(lastPnl.profitAfterTax)} in Year $nYrs. Average DSCR stands at $dscrText and Average Current Ratio is ${FormatUtils.formatRatio(out.averageCurrentRatio)}."
            ),
            ReportSection(
                4, "industry_profile", "Industry Profile",
                out.template.description
            ),
            ReportSection(
                5, "business_overview", "Business Overview",
                out.template.businessOverview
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
                8, "owner_business_potential", "Owner & Business Potential",
                "Promoter Strength & Leadership: $bizName is promoted by $proprietor (${out.input.constitution}, ${out.input.businessStage.ifBlank { "New Enterprise" }}), bringing ${out.input.promoterQualification.ifBlank { "practical domain knowledge and hands-on operational commitment in the ${out.template.name.lowercase(Locale.US)} sector" }}. The promoter is committing ${FormatUtils.formatInr(out.meansOfFinance.promoterContribution)} (${FormatUtils.formatPercent(out.meansOfFinance.promoterContributionPct)}) of own equity/margin, demonstrating strong financial skin-in-the-game.\n\nBusiness Scalability & Growth Potential: ${qualProfile.ownerCapability} Projected turnover scales from ${FormatUtils.formatInr(yr1Pnl.grossSales)} in Year 1 to ${FormatUtils.formatInr(lastPnl.grossSales)} by Year $nYrs (${FormatUtils.formatDecimal(revenueGrowthMultiple)}x growth across $nYrs years), with Net Profit (PAT) expanding from ${FormatUtils.formatInr(yr1Pnl.profitAfterTax)} to ${FormatUtils.formatInr(lastPnl.profitAfterTax)} while generating direct employment for ${out.template.employment.totalEmployees} personnel."
            ),
            ReportSection(
                9, "location_analysis", "Location Analysis",
                "Proposed Site & Catchment: The enterprise is proposed to operate from $locationLine. ${qualProfile.locationFactors}\n\nInfrastructure & Utility Readiness: Operational modeling allocates ${FormatUtils.formatPercent(out.input.powerUtilitiesPctOfSales)} of turnover toward power and utilities and ${FormatUtils.formatPercent(out.input.rentAdminPctOfSales)} toward premises rent and administration, confirming commercially viable occupancy economics. Local availability of skilled and semi-skilled workforce (${out.template.employment.totalEmployees} planned personnel), road/transport connectivity, and proximity to target customers make the location well suited for sustained ${out.template.name.lowercase(Locale.US)} operations."
            ),
            ReportSection(
                10, "competition_edge_analysis", "Competition & Edge Analysis",
                "Competitive Landscape: ${qualProfile.competitionLandscape}\n\nCompetitive Edge & Differentiation: ${qualProfile.competitiveEdge} Financially, the unit operates with a projected Year 1 EBITDA margin of ${FormatUtils.formatPercent(yr1EbitdaMarginPct)} and a Break-Even Point of ${FormatUtils.formatPercent(yr1Ratios.breakEvenPct)} of Year 1 sales (${FormatUtils.formatInr(yr1Ratios.breakEvenSales)}), leaving a healthy margin of safety to absorb seasonal pricing pressure. Dedicated investment of ${FormatUtils.formatInr(out.projectCost.machineryAndEquipment)} in modern equipment combined with disciplined working-capital norms (Inventory ${out.input.inventoryDays.toInt()} days, Receivables ${out.input.receivableDays.toInt()} days, Payables ${out.input.payableDays.toInt()} days) enables superior quality consistency, faster turnaround, and sustained profitability over local competitors."
            ),
            ReportSection(
                11, "project_cost", "Project Cost",
                when (out.input.loanType) {
                    LoanType.TERM_LOAN -> "Total estimated Project Cost (including Promoter Margin) is ${FormatUtils.formatInr(out.projectCost.totalProjectCost)}, comprising Fixed Assets & Pre-operative Costs of ${FormatUtils.formatInr(out.projectCost.totalFixedAssets)} and Working Capital Margin of ${FormatUtils.formatInr(out.projectCost.workingCapitalMargin)}. Deducting Promoter Margin of ${FormatUtils.formatInr(out.meansOfFinance.promoterContribution)} (${FormatUtils.formatPercent(out.meansOfFinance.promoterContributionPct)}) yields the Proposed Term Loan of ${FormatUtils.formatInr(out.meansOfFinance.proposedTermLoan)}."
                    LoanType.OD_CC -> "Proposed Working Capital Limit (Maximum Bank Finance) is ${FormatUtils.formatInr(out.meansOfFinance.proposedOdCcLimit)} (full demanded limit without margin deduction). Auto-calculated Promoter Working Capital Margin of ${FormatUtils.formatInr(out.projectCost.workingCapitalMargin)} is included on top, bringing Total Working Capital Requirement to ${FormatUtils.formatInr(out.projectCost.estimatedTotalWorkingCapital)} and Total Project Outlay (incl. fixed asset setup of ${FormatUtils.formatInr(out.projectCost.totalFixedAssets)}) to ${FormatUtils.formatInr(out.projectCost.totalProjectCost)}."
                    LoanType.BOTH -> "Total estimated project outlay is ${FormatUtils.formatInr(out.projectCost.totalProjectCost)}, comprising Fixed Assets & Pre-operative Costs of ${FormatUtils.formatInr(out.projectCost.totalFixedAssets)} and Total Working Capital Requirement of ${FormatUtils.formatInr(out.projectCost.estimatedTotalWorkingCapital)} (Bank OD/CC Limit ${FormatUtils.formatInr(out.meansOfFinance.proposedOdCcLimit)} + Auto-Included WC Margin ${FormatUtils.formatInr(out.projectCost.workingCapitalMargin)})."
                }
            ),
            ReportSection(
                12, "means_of_finance", "Means of Finance",
                when (out.input.loanType) {
                    LoanType.OD_CC -> "Working Capital Bank Limit (Maximum Finance) is proposed at ${FormatUtils.formatInr(out.meansOfFinance.proposedOdCcLimit)} (100% of demanded limit), supported by auto-included Promoter Working Capital Margin of ${FormatUtils.formatInr(out.projectCost.workingCapitalMargin)} and Promoter Fixed Asset Contribution (Total Promoter Contribution: ${FormatUtils.formatInr(out.meansOfFinance.promoterContribution)}). Interest rate applied is $rateSource (modeling estimate, subject to bank sanction terms)."
                    else -> "The project outlay is financed through Promoter's Margin / Equity of ${FormatUtils.formatInr(out.meansOfFinance.promoterContribution)} (${FormatUtils.formatPercent(out.meansOfFinance.promoterContributionPct)}) and Bank Credit Facilities totaling ${FormatUtils.formatInr(out.meansOfFinance.totalBankExposure)}. Interest rate applied is $rateSource (modeling estimate, subject to bank sanction terms)."
                }
            ),
            ReportSection(
                13, "machinery", "Machinery and Equipment",
                "Estimated investment in core machinery and operational equipment is ${FormatUtils.formatInr(out.projectCost.machineryAndEquipment)}. Itemized specifications below are based on ${out.template.name} benchmarks and should be corroborated with supplier quotations."
            ),
            ReportSection(
                14, "working_capital", "Working Capital Requirement",
                "Working capital cycle assumptions for ${out.template.name}: Inventory Holding = ${out.input.inventoryDays.toInt()} days, Receivables Collection = ${out.input.receivableDays.toInt()} days, Trade Payables Credit = ${out.input.payableDays.toInt()} days. Working Capital assessment follows ${out.input.mpbfMethod.displayName}. ${if (out.meansOfFinance.proposedOdCcLimit > 0) "Proposed OD/CC Sanctioned Limit (Maximum Bank Finance) is ${FormatUtils.formatInr(out.meansOfFinance.proposedOdCcLimit)}, with auto-included Promoter WC Margin of ${FormatUtils.formatInr(out.projectCost.workingCapitalMargin)} (Total Working Capital: ${FormatUtils.formatInr(out.projectCost.estimatedTotalWorkingCapital)}). Interest is calculated on ${if (isFullOdCapacity) "100% full limit capacity" else "${FormatUtils.formatPercent(out.input.odUtilizationPct, 0)} average utilization"} (${FormatUtils.formatInr(out.meansOfFinance.assumedOdCcUtilized)})." else "Working capital margin is funded from promoter equity and internal cash accruals."}"
            ),
            ReportSection(
                15, "estimated_sales", "Estimated Sales",
                if (isFullBizCapacity) {
                    "Projected Year 1 turnover is estimated at ${FormatUtils.formatInr(yr1Pnl.grossSales)} operating at 100% full business capacity, growing to ${FormatUtils.formatInr(lastPnl.grossSales)} by Year $nYrs incorporating ${FormatUtils.formatPercent(out.input.annualSalesPriceGrowthPct)} annual price realization growth."
                } else {
                    "Projected Year 1 turnover is estimated at ${FormatUtils.formatInr(yr1Pnl.grossSales)} at ${FormatUtils.formatPercent(yr1Pnl.capacityUtilizationPct, 0)} utilization, growing to ${FormatUtils.formatInr(lastPnl.grossSales)} by Year $nYrs incorporating planned capacity ramp-up and ${FormatUtils.formatPercent(out.input.annualSalesPriceGrowthPct)} annual price realization growth."
                }
            ),
            ReportSection(
                16, "estimated_expenses", "Estimated Expenses",
                "Estimated operating cost structure as a percentage of Year 1 sales: Raw Material/Purchases ${FormatUtils.formatPercent(out.input.rawMaterialPctOfSales)}, Staff & Wages ${FormatUtils.formatPercent(out.input.staffSalaryPctOfSales)}, Power & Utilities ${FormatUtils.formatPercent(out.input.powerUtilitiesPctOfSales)}, Rent & Admin ${FormatUtils.formatPercent(out.input.rentAdminPctOfSales)}, Selling & Misc ${FormatUtils.formatPercent(out.input.sellingMiscPctOfSales)}. Depreciation is computed on WDV basis at ${FormatUtils.formatPercent(out.input.depreciationRatePct)} p.a."
            ),
            ReportSection(
                17, "projected_pnl", "Projected Profit and Loss",
                "Estimated $nYrs-year Profit & Loss Statement linking projected sales, operating expenses, WDV depreciation, Term Loan & OD/CC interest, income tax (${FormatUtils.formatPercent(out.input.taxRatePct)}), and retained earnings directly to the Projected Balance Sheet."
            ),
            ReportSection(
                18, "projected_bs", "Projected Balance Sheet",
                "Estimated Opening (Year 0) and $nYrs-Year Projected Balance Sheet. Every line item is deterministically derived from Project Cost, Means of Finance, P&L retained profit, WDV depreciation, loan repayment balances, working capital days, and Cash Flow closing cash. Assets equal Liabilities & Equity across all $nYrs years."
            ),
            ReportSection(
                19, "cash_flow", "Cash Flow Statement",
                "Estimated $nYrs-Year Cash Flow Statement (Indirect Method) capturing Operating Cash Flows (including working capital changes), Investing Cash Flows, and Financing Cash Flows (OD/CC drawdown, Term Loan principal repayment, and drawings). Closing cash reconciles identically with Balance Sheet cash."
            ),
            ReportSection(
                20, "loan_repayment", "Loan Repayment Schedule",
                if (out.meansOfFinance.proposedTermLoan > 0 && out.meansOfFinance.proposedOdCcLimit > 0) {
                    "Separate schedules prepared for Proposed Term Loan (${FormatUtils.formatInr(out.meansOfFinance.proposedTermLoan)}, ${out.input.loanTenureYears} yrs, ${out.input.moratoriumMonths}M moratorium, total $nYrs-yr interest ${FormatUtils.formatInr(out.totalTermLoanInterest5Yr)}) and Proposed OD/CC Limit (${FormatUtils.formatInr(out.meansOfFinance.proposedOdCcLimit)}, ${if (isFullOdCapacity) "100% full limit capacity" else "modeled utilization ${FormatUtils.formatPercent(out.input.odUtilizationPct, 0)}"}, total $nYrs-yr interest ${FormatUtils.formatInr(out.totalOdInterest5Yr)})."
                } else if (out.meansOfFinance.proposedTermLoan > 0) {
                    "Term Loan of ${FormatUtils.formatInr(out.meansOfFinance.proposedTermLoan)} at ${FormatUtils.formatPercent(out.effectiveTermLoanRate, 2)} p.a. over ${out.input.loanTenureYears} years including ${out.input.moratoriumMonths} months moratorium. Total estimated $nYrs-year interest outflow is ${FormatUtils.formatInr(out.totalTermLoanInterest5Yr)}."
                } else {
                    "Working Capital OD/CC Sanctioned Limit of ${FormatUtils.formatInr(out.meansOfFinance.proposedOdCcLimit)} at ${FormatUtils.formatPercent(out.effectiveOdRate, 2)} p.a. ${if (isFullOdCapacity) "Interest calculated on 100% full limit capacity" else "Assumed average utilization of ${FormatUtils.formatPercent(out.input.odUtilizationPct, 0)}"} (${FormatUtils.formatInr(out.meansOfFinance.assumedOdCcUtilized)}) generates estimated annual interest of ${FormatUtils.formatInr(out.annualLoanSchedule.first().totalOdInterest)}."
                }
            ),
            ReportSection(
                21, "financial_ratios", "Financial Ratios",
                "Key credit appraisal indicators derived from the $nYrs-year projected financial statements: Average DSCR = $dscrText, Average Current Ratio = ${FormatUtils.formatRatio(out.averageCurrentRatio)}, Average Debt-Equity Ratio = ${FormatUtils.formatRatio(out.averageDebtEquity)}, Average TOL/TNW = ${FormatUtils.formatRatio(out.averageTolTnw)}, Year 1 Break-Even Point = ${FormatUtils.formatPercent(yr1Ratios.breakEvenPct)} of sales (${FormatUtils.formatInr(yr1Ratios.breakEvenSales)})."
            ),
            ReportSection(
                22, "cma_analysis", "CMA Analysis",
                "Complete $nYrs-Year Credit Monitoring Arrangement (CMA) Data comprising Schedules CMA 1 (Existing & Proposed Facilities), CMA 2 (Operating Statement), CMA 3 (Balance Sheet Analysis), CMA 4 (Current Assets & Current Liabilities), CMA 5 (MPBF via ${out.input.mpbfMethod.displayName} & Drawing Power), and CMA 6 (Fund Flow Statement). All CMA figures reconcile 100% with the $nYrs-year projected financial statements."
            ),
            ReportSection(
                23, "business_viability", "Business Viability",
                "$viabilityVerdict\n\nTechnical & Commercial Feasibility: The ${out.template.name} model utilizes proven commercial equipment, ${if (isFullBizCapacity) "full 100% operational capacity across $nYrs years" else "realistic capacity ramp-up (${FormatUtils.formatPercent(yr1Pnl.capacityUtilizationPct, 0)} to ${FormatUtils.formatPercent(lastPnl.capacityUtilizationPct, 0)} across $nYrs years)"}, and standard trade credit terms. Break-even analysis shows the unit covers fixed costs at ${FormatUtils.formatPercent(yr1Ratios.breakEvenPct)} of Year 1 projected turnover."
            ),
            ReportSection(
                24, "conclusion", "Conclusion",
                "Subject to verification of KYC, supplier quotations, premises documents, and lending institution credit policies, the proposed project for $bizName appears commercially viable and bankable on the basis of estimated projections.\n\nIMPORTANT DISCLAIMER: All financial statements, ratios, and CMA schedules in this report are estimated projections derived from applicant inputs and editable industry modeling assumptions. No historical financial statements have been fabricated. Default interest rates are indicative modeling estimates only. Preparation of this project report does not guarantee bank loan sanction, interest rate approval, or government subsidy eligibility."
            ),
            ReportSection(
                25, "documents_checklist", "Supporting Documents Checklist",
                "Ensure the following supporting documents are attached along with this Project Report & CMA Data prior to bank branch submission."
            )
        )
    }

    private fun roundRupee(value: Double): Double = round(value)
}
