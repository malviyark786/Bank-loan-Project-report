package com.example

import com.example.data.IndustryTemplateLibrary
import com.example.engine.FinancialDefaultSetup
import com.example.engine.FinancialEngine
import com.example.engine.FinancialProjectionCalculator
import com.example.export.XlsxWorkbookExporter
import com.example.model.ConsultantProfile
import com.example.model.ExistingLoanInput
import com.example.model.LoanType
import com.example.model.MpbfMethod
import com.example.model.ProjectInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import kotlin.math.abs

class FinancialEngineTest {

    @Test
    fun all17IndustriesAndAll3LoanTypesBalanceAndReconcileExactly() {
        assertEquals(17, IndustryTemplateLibrary.templates.size)

        for (tpl in IndustryTemplateLibrary.templates) {
            for (loanType in LoanType.entries) {
                val input = ProjectInput(
                    applicantBusinessName = "Test ${tpl.name} Unit",
                    industryId = tpl.id,
                    loanAmountRequired = 12_00_000.0,
                    loanType = loanType,
                    loanTenureYears = tpl.defaultTenureYears,
                    moratoriumMonths = tpl.defaultMoratoriumMonths,
                    promoterContributionPct = tpl.defaultPromoterMarginPct,
                    rawMaterialPctOfSales = tpl.rawMaterialPctOfSales,
                    staffSalaryPctOfSales = tpl.staffSalaryPctOfSales,
                    powerUtilitiesPctOfSales = tpl.powerUtilitiesPctOfSales,
                    rentAdminPctOfSales = tpl.rentAdminPctOfSales,
                    sellingMiscPctOfSales = tpl.sellingMiscPctOfSales,
                    inventoryDays = tpl.inventoryDays,
                    receivableDays = tpl.receivableDays,
                    payableDays = tpl.payableDays,
                    odUtilizationPct = tpl.defaultOdUtilizationPct
                )
                val out = FinancialEngine.generate(input)

                // 1. Opening + 5 Projected Balance Sheets must balance to 0.00
                assertEquals(
                    "Opening BS mismatch for ${tpl.id} / $loanType",
                    0.0,
                    abs(out.openingBalanceSheet.balanceDifference),
                    0.01
                )
                out.balanceSheetYears.forEachIndexed { i, bs ->
                    assertEquals(
                        "Year ${i + 1} BS mismatch for ${tpl.id} / $loanType",
                        0.0,
                        abs(bs.balanceDifference),
                        0.01
                    )
                    // 2. Cash Flow Closing Cash must equal Balance Sheet Cash
                    val cf = out.cashFlowYears[i]
                    assertEquals(
                        "Year ${i + 1} CF cash mismatch for ${tpl.id} / $loanType",
                        bs.cashAndBankBalance,
                        cf.closingCash,
                        0.01
                    )
                    // 3. CMA 6 Long-Term Surplus must equal Net Change in Working Capital
                    val ff = out.cma.cma6FundFlowStatement[i]
                    assertEquals(
                        "Year ${i + 1} CMA 6 mismatch for ${tpl.id} / $loanType",
                        ff.longTermSurplusDeficit,
                        ff.netChangeInWorkingCapital,
                        0.01
                    )
                }

                // 4. All 25 sections generated (including Owner & Business Potential, Location Analysis, Competition & Edge Analysis) & no accounting errors
                assertEquals(25, out.defaultSections.size)
                assertTrue(out.defaultSections.any { it.id == "owner_business_potential" && it.narrative.isNotBlank() })
                assertTrue(out.defaultSections.any { it.id == "location_analysis" && it.narrative.isNotBlank() })
                assertTrue(out.defaultSections.any { it.id == "competition_edge_analysis" && it.narrative.isNotBlank() })
                assertFalse("Unexpected accounting error for ${tpl.id} / $loanType", out.hasErrors)
            }
        }
    }

    @Test
    fun termLoanMoratoriumAndExistingLoanReconcileProperly() {
        val input = ProjectInput(
            applicantBusinessName = "Apex Metal Works",
            industryId = "welding_workshop",
            loanAmountRequired = 15_00_000.0,
            loanType = LoanType.BOTH,
            termLoanSplitPct = 60.0,
            loanTenureYears = 5,
            moratoriumMonths = 6,
            existingLoan = ExistingLoanInput(
                hasExistingLoan = true,
                bankName = "State Bank",
                existingTermLoanBalance = 2_00_000.0,
                existingTermLoanRate = 11.0,
                existingTermLoanRemainingYears = 3,
                existingOdLimit = 1_50_000.0,
                existingOdUtilizedPct = 80.0,
                existingOdRate = 11.5
            )
        )
        val out = FinancialEngine.generate(input)

        // First 6 months must have 0 principal repayment (moratorium)
        val first6 = out.monthlyTermLoanSchedule.take(6)
        assertEquals(6, first6.size)
        first6.forEach { row ->
            assertTrue(row.isMoratorium)
            assertEquals(0.0, row.principalRepaid, 0.001)
            assertTrue(row.interestCharged > 0.0)
        }
        // Final month closing balance must be 0
        assertEquals(0.0, out.monthlyTermLoanSchedule.last().closingBalance, 0.01)

        // OD/CC Interest & Utilization default to 100% full sanctioned limit capacity
        assertEquals(6_00_000.0, out.meansOfFinance.proposedOdCcLimit, 0.01)
        assertEquals(6_00_000.0, out.meansOfFinance.assumedOdCcUtilized, 0.01)
        assertEquals(
            kotlin.math.round(6_00_000.0 * (out.effectiveOdRate / 100.0)),
            out.annualLoanSchedule.first().odInterest,
            0.01
        )
        // Business operations default to 100% full capacity across all projected years
        out.pnlYears.forEach { pnl ->
            assertEquals(100.0, pnl.capacityUtilizationPct, 0.001)
        }

        // Existing loans appear in CMA 1 and BS remains balanced
        assertEquals(2, out.cma.cma1Facilities.size)
        assertNotNull(out.averageDscr)
        out.balanceSheetYears.forEach { bs ->
            assertEquals(0.0, abs(bs.balanceDifference), 0.01)
        }
    }

    @Test
    fun mpbfMethodsSwitchCleanly() {
        val base = ProjectInput(
            applicantBusinessName = "Fresh Mart Retail",
            industryId = "retail",
            loanAmountRequired = 8_00_000.0,
            loanType = LoanType.OD_CC,
            mpbfMethod = MpbfMethod.TURNOVER_NAYAK
        )
        val nayak = FinancialEngine.generate(base)
        val tandon1 = FinancialEngine.generate(base.copy(mpbfMethod = MpbfMethod.TANDON_METHOD_1))
        val tandon2 = FinancialEngine.generate(base.copy(mpbfMethod = MpbfMethod.TANDON_METHOD_2))

        val yr1Nayak = nayak.cma.cma5MpbfAssessment.first()
        val yr1T1 = tandon1.cma.cma5MpbfAssessment.first()
        val yr1T2 = tandon2.cma.cma5MpbfAssessment.first()

        assertEquals(yr1Nayak.turnoverEligibleBankFinance20Pct, yr1Nayak.selectedMethodMpbf, 0.01)
        assertEquals(yr1T1.tandon1Mpbf, yr1T1.selectedMethodMpbf, 0.01)
        assertEquals(yr1T2.tandon2Mpbf, yr1T2.selectedMethodMpbf, 0.01)
    }

    @Test
    fun excelWorkbookContainsAll14RequiredSheets() {
        val report = FinancialEngine.generate(
            ProjectInput(
                applicantBusinessName = "Golden Crust Bakery",
                industryId = "bakery",
                loanAmountRequired = 10_00_000.0,
                loanType = LoanType.BOTH
            )
        )
        val baos = ByteArrayOutputStream()
        XlsxWorkbookExporter.export(report, ConsultantProfile(consultantName = "R. Sharma"), baos)

        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(baos.toByteArray())).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries[entry.name] = zis.bufferedReader().readText()
                entry = zis.nextEntry
            }
        }

        val workbookXml = entries["xl/workbook.xml"] ?: ""
        val expectedSheets = listOf(
            "Project Inputs",
            "Project Cost",
            "Means of Finance",
            "Projected P&amp;L",
            "Projected Balance Sheet",
            "Cash Flow",
            "Loan Repayment",
            "CMA Form I",
            "CMA Form II",
            "CMA Form III",
            "CMA Form IV",
            "CMA Form V (MPBF)",
            "CMA Form VI",
            "CMA Form VII Ratios",
            "Amortization Monthly",
            "Break-Even &amp; DSCR"
        )
        expectedSheets.forEach { sheet ->
            assertTrue("Missing sheet $sheet in workbook.xml", workbookXml.contains("""name="$sheet""""))
        }
        for (i in 1..16) {
            assertTrue("Missing xl/worksheets/sheet$i.xml", entries.containsKey("xl/worksheets/sheet$i.xml"))
        }
    }

    @Test
    fun coreProjectionCalculatorDefaultSetupSatisfiesAllDeterministicFormulas() {
        val defaultInput = FinancialDefaultSetup.defaultNewProject()
        val run1 = FinancialProjectionCalculator.calculate(defaultInput)
        val run2 = FinancialProjectionCalculator.calculate()

        // 1. Strict determinism across repeated runs & default parameter invocation
        assertEquals(run1.openingBalanceSheet, run2.openingBalanceSheet)
        assertEquals(run1.pnlYears, run2.pnlYears)
        assertEquals(run1.balanceSheetYears, run2.balanceSheetYears)
        assertEquals(run1.cashFlowYears, run2.cashFlowYears)

        // 2. Opening Balance Sheet identity
        assertEquals(0.0, abs(run1.openingBalanceSheet.balanceDifference), 0.01)

        var prevBs = run1.openingBalanceSheet
        for (i in 0 until FinancialDefaultSetup.DEFAULT_PROJECTION_YEARS) {
            val pnl = run1.pnlYears[i]
            val bs = run1.balanceSheetYears[i]
            val cf = run1.cashFlowYears[i]

            // 3. Deterministic P&L line-by-line formulas
            val expectedOpEx = pnl.rawMaterialCost + pnl.staffSalaries + pnl.powerAndUtilities +
                pnl.rentAndAdmin + pnl.sellingAndMisc
            assertEquals(expectedOpEx, pnl.totalOperatingExpenses, 0.01)
            assertEquals(pnl.grossSales - pnl.rawMaterialCost - pnl.staffSalaries - pnl.powerAndUtilities, pnl.grossProfit, 0.01)
            assertEquals(pnl.grossSales - pnl.totalOperatingExpenses, pnl.ebitda, 0.01)
            assertEquals(pnl.ebitda - pnl.depreciation, pnl.ebit, 0.01)
            assertEquals(pnl.interestOnTermLoan + pnl.interestOnOdCc, pnl.totalInterest, 0.01)
            assertEquals(pnl.ebit - pnl.totalInterest, pnl.profitBeforeTax, 0.01)
            assertEquals(pnl.profitBeforeTax - pnl.incomeTax, pnl.profitAfterTax, 0.01)
            assertEquals(pnl.profitAfterTax - pnl.proprietorDrawings, pnl.retainedProfit, 0.01)
            assertEquals(pnl.profitAfterTax + pnl.depreciation, pnl.cashAccrual, 0.01)

            // 4. Linked Balance Sheet identities
            assertEquals(0.0, abs(bs.balanceDifference), 0.01)
            assertEquals(prevBs.netWorth + pnl.retainedProfit, bs.netWorth, 0.01)
            assertEquals(prevBs.netFixedAssets - pnl.depreciation, bs.netFixedAssets, 0.01)

            // 5. Indirect Cash Flow reconciliation
            assertEquals(prevBs.cashAndBankBalance, cf.openingCash, 0.01)
            assertEquals(cf.cashFromOperations + cf.cashFromInvesting + cf.cashFromFinancing, cf.netCashFlow, 0.01)
            assertEquals(cf.openingCash + cf.netCashFlow, cf.closingCash, 0.01)
            assertEquals(bs.cashAndBankBalance, cf.closingCash, 0.01)

            prevBs = bs
        }
    }

    @Test
    fun allDefaultSetupPresetsAndIndustrySeedsProduceBankReadyBalancedReports() {
        val presets = FinancialDefaultSetup.quickPresets()
        assertTrue("Expected at least 4 quick presets", presets.size >= 4)

        presets.forEach { preset ->
            val report = FinancialEngine.generate(preset.input)
            assertFalse("Preset ${preset.id} should not have accounting errors", report.hasErrors)
            assertEquals(0.0, abs(report.openingBalanceSheet.balanceDifference), 0.01)
            report.balanceSheetYears.forEachIndexed { idx, bs ->
                assertEquals(0.0, abs(bs.balanceDifference), 0.01)
                assertEquals(bs.cashAndBankBalance, report.cashFlowYears[idx].closingCash, 0.01)
            }
            assertTrue("Preset ${preset.id} should project positive Year 1 sales", report.pnlYears.first().grossSales > 0.0)
            assertTrue("Preset ${preset.id} should project positive Year 1 PAT", report.pnlYears.first().profitAfterTax > 0.0)
        }

        // Verify createDefaultInput populates every industry accurately
        IndustryTemplateLibrary.templates.forEach { tpl ->
            val seeded = FinancialDefaultSetup.createDefaultInput(industryId = tpl.id)
            assertEquals(tpl.id, seeded.industryId)
            assertEquals(tpl.defaultTenureYears, seeded.loanTenureYears)
            assertEquals(tpl.defaultPromoterMarginPct, seeded.promoterContributionPct, 0.001)
            assertEquals(tpl.rawMaterialPctOfSales, seeded.rawMaterialPctOfSales, 0.001)
        }
    }

    @Test
    fun allDefaultTemplatesAndPresetsHaveAllCmaRatiosInAcceptableRange() {
        val failures = mutableListOf<String>()

        for (tpl in IndustryTemplateLibrary.templates) {
            for (loanType in LoanType.entries) {
                val input = FinancialDefaultSetup.createDefaultInput(
                    industryId = tpl.id,
                    loanAmountRequired = 10_00_000.0,
                    loanType = loanType,
                    applicantBusinessName = "Audit ${tpl.name}"
                )
                val report = FinancialEngine.generate(input)
                report.ratiosYears.forEach { r ->
                    if (r.currentRatio <= 1.30 || r.currentRatio >= 3.00) {
                        failures.add("${tpl.id}/${loanType.name} Yr ${r.year} -> Current Ratio ${String.format("%.2fx", r.currentRatio)} outside (1.30x, 3.00x)")
                    }
                }
                val summary = com.example.engine.CmaRatioBenchmarks.evaluate(report)
                if (!summary.allAcceptable) {
                    val bad = summary.evaluations
                        .filter { it.status != com.example.engine.RatioStatus.ACCEPTABLE }
                        .joinToString("; ") { "${it.shortLabel}: avg=${it.formattedAverage} range=[${it.formattedRange}] target=${it.benchmarkLabel}" }
                    failures.add("${tpl.id}/${loanType.name} -> $bad")
                }
            }
        }

        for (preset in FinancialDefaultSetup.quickPresets()) {
            val report = FinancialEngine.generate(preset.input)
            report.ratiosYears.forEach { r ->
                if (r.currentRatio <= 1.30 || r.currentRatio >= 3.00) {
                    failures.add("PRESET:${preset.id} Yr ${r.year} -> Current Ratio ${String.format("%.2fx", r.currentRatio)} outside (1.30x, 3.00x)")
                }
            }
            val summary = com.example.engine.CmaRatioBenchmarks.evaluate(report)
            if (!summary.allAcceptable) {
                val bad = summary.evaluations
                    .filter { it.status != com.example.engine.RatioStatus.ACCEPTABLE }
                    .joinToString("; ") { "${it.shortLabel}: avg=${it.formattedAverage} range=[${it.formattedRange}] target=${it.benchmarkLabel}" }
                failures.add("PRESET:${preset.id} -> $bad")
            }
        }

        assertTrue(
            "Found ${failures.size} scenario(s) with out-of-range CMA ratios:\n${failures.joinToString("\n")}",
            failures.isEmpty()
        )
    }

    @Test
    fun allCmaRatioEvaluationsIncludeFormulaMeaningAndLoanRelevance() {
        val report = FinancialEngine.generate(
            FinancialDefaultSetup.createDefaultInput(
                industryId = "bakery",
                loanAmountRequired = 10_00_000.0,
                loanType = LoanType.BOTH,
                applicantBusinessName = "Golden Crust Bakery"
            )
        )
        val summary = com.example.engine.CmaRatioBenchmarks.evaluate(report)
        assertEquals(9, summary.evaluations.size)
        summary.evaluations.forEach { eval ->
            assertTrue("Missing formula for ${eval.id}", eval.formula.isNotBlank())
            assertTrue("Missing meaning for ${eval.id}", eval.meaning.isNotBlank())
            assertTrue("Missing bank loan relevance for ${eval.id}", eval.whyItMatters.isNotBlank())
        }
    }

    @Test
    fun emiCalculatorEngineComputesExactReducingBalanceEmiMoratoriumAndSchedule() {
        // 1. Standard ₹10,00,000 loan at 12% p.a. for 5 years (60 months), no moratorium
        // Known exact EMI = 1000000 * 0.01 * (1.01^60) / (1.01^60 - 1) = 22244.44768...
        val standard = com.example.engine.EmiCalculatorEngine.calculate(
            principal = 10_00_000.0,
            annualRatePct = 12.0,
            tenureYears = 5,
            moratoriumMonths = 0
        )
        assertEquals(22_244.45, standard.monthlyEmi, 0.05)
        assertEquals(60, standard.repaymentMonths)
        assertEquals(5, standard.yearlySchedule.size)
        assertEquals(0.0, standard.yearlySchedule.last().closingBalance, 0.01)
        assertEquals(standard.principal + standard.totalInterest, standard.totalPayable, 0.01)
        assertEquals(100.0, standard.principalSharePct + standard.interestSharePct, 0.01)
        assertEquals(10_00_000.0, standard.yearlySchedule.sumOf { it.principalPaid }, 1.0)

        // 2. With 6-month moratorium: Year 1 has moratorium flag, higher EMI over 54 months, still closes at 0
        val withMoratorium = com.example.engine.EmiCalculatorEngine.calculate(
            principal = 10_00_000.0,
            annualRatePct = 12.0,
            tenureYears = 5,
            moratoriumMonths = 6
        )
        assertEquals(54, withMoratorium.repaymentMonths)
        assertEquals(10_000.0, withMoratorium.moratoriumMonthlyInterest, 0.01)
        assertTrue(withMoratorium.monthlyEmi > standard.monthlyEmi)
        assertTrue(withMoratorium.yearlySchedule.first().includesMoratorium)
        assertEquals(0.0, withMoratorium.yearlySchedule.last().closingBalance, 0.01)

        // 3. Zero-interest edge case
        val zeroRate = com.example.engine.EmiCalculatorEngine.calculate(
            principal = 6_00_000.0,
            annualRatePct = 0.0,
            tenureYears = 5,
            moratoriumMonths = 0
        )
        assertEquals(10_000.0, zeroRate.monthlyEmi, 0.01)
        assertEquals(0.0, zeroRate.totalInterest, 0.01)
        assertEquals(6_00_000.0, zeroRate.totalPayable, 0.01)
    }

    @Test
    fun dscrCashFlowCalculatorComputesCfadsOverallDscrAndBankInterpretation() {
        val termReport = FinancialEngine.generate(
            FinancialDefaultSetup.createDefaultInput(
                industryId = "bakery",
                loanAmountRequired = 10_00_000.0,
                loanType = LoanType.TERM_LOAN,
                applicantBusinessName = "Golden Crust Bakery"
            )
        )
        val cfDscr = com.example.engine.DscrCashFlowCalculator.calculate(termReport)
        assertEquals(5, cfDscr.yearlyBreakdown.size)
        assertNotNull(cfDscr.overallCashFlowDscr)
        assertFalse(cfDscr.isOdCcOnlyFacility)

        // Exact identity check for every projected year: CFADS = cashFromOperations + totalTermLoanInterest
        cfDscr.yearlyBreakdown.forEachIndexed { idx, row ->
            val cf = termReport.cashFlowYears[idx]
            val loan = termReport.annualLoanSchedule[idx]
            val expectedCfads = cf.cashFromOperations + loan.totalTermLoanInterest
            assertEquals(expectedCfads, row.cashFlowAvailableForDebtService, 0.01)
            assertEquals(loan.totalDebtService, row.totalDebtService, 0.01)
            assertEquals(expectedCfads - loan.totalDebtService, row.netSurplusAfterDebtService, 0.01)
            assertEquals(expectedCfads / loan.totalDebtService, row.cashFlowDscr!!, 0.0001)
        }

        // Cumulative weighted Cash-Flow DSCR identity
        assertEquals(
            cfDscr.cumulativeCfads / cfDscr.cumulativeDebtService,
            cfDscr.overallCashFlowDscr!!,
            0.0001
        )
        assertTrue(cfDscr.details.headline.isNotBlank())
        assertTrue(cfDscr.details.summary.isNotBlank())
        assertTrue(cfDscr.details.bankPerspective.isNotBlank())
        assertTrue(cfDscr.details.recommendation.isNotBlank())

        // OD/CC-only facility gracefully evaluates operating cash flow against OD interest
        val odReport = FinancialEngine.generate(
            FinancialDefaultSetup.createDefaultInput(
                industryId = "retail",
                loanAmountRequired = 8_00_000.0,
                loanType = LoanType.OD_CC,
                applicantBusinessName = "Fresh Mart Retail"
            )
        )
        val odDscr = com.example.engine.DscrCashFlowCalculator.calculate(odReport)
        assertTrue(odDscr.isOdCcOnlyFacility)
        assertNotNull(odDscr.overallCashFlowDscr)
        assertTrue(odDscr.overallCashFlowDscr!! > 1.0)
    }

    @Test
    fun breakEvenCalculatorMatchesContributionFormulaAndMarginOfSafety() {
        val report = FinancialEngine.generate(
            FinancialDefaultSetup.createDefaultInput(
                industryId = "manufacturing",
                loanAmountRequired = 12_00_000.0,
                loanType = LoanType.BOTH,
                applicantBusinessName = "Precision Parts Works"
            )
        )
        val bep = com.example.engine.BreakEvenCalculator.calculate(report)
        assertEquals(5, bep.yearlyBreakdown.size)
        assertTrue(bep.headline.isNotBlank())
        assertTrue(bep.interpretation.isNotBlank())
        assertTrue(bep.bankerNote.isNotBlank())

        bep.yearlyBreakdown.forEachIndexed { idx, row ->
            val pnl = report.pnlYears[idx]
            val ratio = report.ratiosYears[idx]
            val expectedVar = pnl.rawMaterialCost + pnl.powerAndUtilities + pnl.sellingAndMisc
            val expectedFixed = pnl.staffSalaries + pnl.rentAndAdmin + pnl.depreciation + pnl.totalInterest
            val expectedContribution = pnl.grossSales - expectedVar

            assertEquals(expectedVar, row.variableCosts, 0.01)
            assertEquals(expectedFixed, row.totalFixedCosts, 0.01)
            assertEquals(expectedContribution, row.contributionMargin, 0.01)
            assertEquals(ratio.breakEvenSales, row.breakEvenSales, 0.01)
            assertEquals(ratio.breakEvenPct, row.breakEvenPctOfSales, 0.001)
            assertEquals(pnl.grossSales - row.breakEvenSales, row.marginOfSafetySales, 0.01)
            assertEquals(100.0, row.breakEvenPctOfSales + row.marginOfSafetyPct, 0.01)
            assertTrue("Expected profitable Margin of Safety in Year ${row.year}", row.isProfitable)
        }
    }

    @Test
    fun loanAmortizationGeneratorCoversFullTenureAndReconcilesToZero() {
        val input = FinancialDefaultSetup.createDefaultInput(
            industryId = "manufacturing",
            loanAmountRequired = 24_00_000.0,
            loanType = LoanType.TERM_LOAN,
            applicantBusinessName = "Apex Precision Components"
        ).copy(
            loanTenureYears = 8,
            moratoriumMonths = 6
        )
        val report = FinancialEngine.generate(input)

        val modes = listOf(
            com.example.engine.AmortizationMode.PROJECT_SCHEDULE,
            com.example.engine.AmortizationMode.FIXED_EMI
        )
        modes.forEach { mode ->
            val sched = com.example.engine.LoanAmortizationGenerator.generate(report, mode)
            assertTrue("Expected term loan schedule in $mode", sched.hasTermLoan)
            assertEquals("Expected full 8-year amortization table in $mode", 8, sched.yearlyRows.size)
            assertEquals("Expected 96 monthly rows in $mode", 96, sched.monthlyRows.size)
            assertEquals(6, sched.yearlyRows.first().moratoriumMonthsInYear)
            assertEquals(sched.principalAmount, sched.totalPrincipalPaid, 1.0)
            assertEquals(0.0, sched.yearlyRows.last().closingBalance, 0.05)
            assertEquals(100.0, sched.yearlyRows.last().payoffProgressPct, 0.05)
            assertEquals(100.0, sched.principalPctOfTotal + sched.interestPctOfTotal, 0.05)
            assertTrue("Interest must be positive in $mode", sched.totalTermLoanInterest > 0.0)

            // Verify yearly continuity: each year's opening == previous year's closing
            for (i in 1 until sched.yearlyRows.size) {
                assertEquals(
                    sched.yearlyRows[i - 1].closingBalance,
                    sched.yearlyRows[i].openingBalance,
                    0.05
                )
            }
        }

        // Verify Fixed EMI keeps non-moratorium monthly installments constant (excluding tiny final rounding month)
        val emiSched = com.example.engine.LoanAmortizationGenerator.generate(
            report,
            com.example.engine.AmortizationMode.FIXED_EMI
        )
        val repayMonths = emiSched.monthlyRows.filterNot { it.isMoratorium }
        val firstEmi = repayMonths.first().totalInstallment
        repayMonths.dropLast(1).forEach { row ->
            assertEquals("Fixed EMI should stay constant across months", firstEmi, row.totalInstallment, 0.05)
        }
    }

    @Test
    fun twoTierFreemiumModelUnlocksStandardReportAndPricesPremiumCmaAt1000() {
        assertFalse(
            "Premium payment gate must be enabled (FREE_FOR_ALL_MODE == false)",
            com.example.viewmodel.LoanReportUiState.FREE_FOR_ALL_MODE
        )

        // Default Premium Report + CMA price is exactly ₹1,000 and minimum floor holds
        val defaultPricing = com.example.billing.PricingConfig()
        assertEquals(1000.0, defaultPricing.priceForPackage(com.example.billing.ReportPackageTier.WITH_CMA), 0.01)
        assertTrue(defaultPricing.priceForPackage(com.example.billing.ReportPackageTier.WITH_CMA_EXCEL) >= 1000.0)

        val legacyPricing = com.example.billing.PricingConfig(
            basicReportPriceInr = 299.0,
            reportWithCmaPriceInr = 599.0,
            reportWithCmaExcelPriceInr = 999.0
        )
        assertEquals(1000.0, legacyPricing.priceForPackage(com.example.billing.ReportPackageTier.BASIC), 0.01)
        assertEquals(1000.0, legacyPricing.priceForPackage(com.example.billing.ReportPackageTier.WITH_CMA), 0.01)
        assertEquals(1000.0, legacyPricing.priceForPackage(com.example.billing.ReportPackageTier.WITH_CMA_EXCEL), 0.01)
        assertEquals(
            1000.0,
            legacyPricing.calculatePayableInr(
                tier = com.example.billing.ReportPackageTier.WITH_CMA,
                selectedAddOnIds = emptySet(),
                alreadyPaidCreditInr = 0.0
            ),
            0.01
        )

        // Unpaid state: Standard Loan Report is FREE (direct download/share, NO preview),
        // while Premium Report + CMA is locked until ₹1,000 payment (watermarked preview allowed).
        val unpaidState = com.example.viewmodel.LoanReportUiState()
        assertFalse(unpaidState.isCurrentReportPaid)
        assertTrue(unpaidState.canExportKind(com.example.viewmodel.ExportKind.STANDARD_LOAN_REPORT_PDF))
        assertFalse(unpaidState.canPreviewPdfDocument(com.example.export.PdfDocumentType.STANDARD_LOAN_REPORT))

        assertFalse(unpaidState.canExportKind(com.example.viewmodel.ExportKind.PROJECT_REPORT_PDF))
        assertFalse(unpaidState.canExportKind(com.example.viewmodel.ExportKind.CMA_PDF))
        assertFalse(unpaidState.canExportKind(com.example.viewmodel.ExportKind.EXCEL_WORKBOOK))
        assertTrue(unpaidState.canPreviewPdfDocument(com.example.export.PdfDocumentType.FULL_PROJECT_REPORT))
    }

    @Test
    fun xlsxAndCsvExportersGenerateAmortizationAndFinancialProjectionSchedules() {
        val input = FinancialDefaultSetup.createDefaultInput(
            industryId = "manufacturing",
            loanAmountRequired = 18_00_000.0,
            loanType = LoanType.BOTH,
            applicantBusinessName = "Apex Precision, Tools & Co."
        ).copy(loanTenureYears = 7, moratoriumMonths = 6)
        val report = FinancialEngine.generate(input)

        // 1. Verify 16-sheet Excel (.xlsx) workbook includes Amortization Monthly & Break-Even & DSCR
        val xlsxOut = ByteArrayOutputStream()
        XlsxWorkbookExporter.export(report, ConsultantProfile(), xlsxOut)
        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(xlsxOut.toByteArray())).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries[entry.name] = zis.bufferedReader().readText()
                entry = zis.nextEntry
            }
        }
        val workbookXml = entries["xl/workbook.xml"] ?: ""
        assertTrue(workbookXml.contains("""name="Amortization Monthly""""))
        assertTrue(workbookXml.contains("""name="Break-Even &amp; DSCR""""))
        assertTrue(entries.containsKey("xl/worksheets/sheet15.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet16.xml"))
        assertTrue("Expected full 7th year in Loan Repayment sheet", entries["xl/worksheets/sheet7.xml"]!!.contains("Year 7"))
        assertTrue("Expected 84th month in Amortization Monthly sheet", entries["xl/worksheets/sheet15.xml"]!!.contains("<v>84.0</v>"))

        // 2. Verify Loan Amortization CSV (UTF-8 BOM, RFC-4180 escaping, yearly + 84 monthly rows)
        val amortCsvOut = ByteArrayOutputStream()
        com.example.export.CsvScheduleExporter.exportAmortizationCsv(report = report, outputStream = amortCsvOut)
        val amortCsv = amortCsvOut.toString(Charsets.UTF_8.name())
        assertTrue("Expected UTF-8 BOM for Excel compatibility", amortCsv.startsWith("\uFEFF"))
        assertTrue("Expected RFC-4180 quoted business name with comma", amortCsv.contains("\"Apex Precision, Tools & Co.\""))
        assertTrue(amortCsv.contains("SECTION 1: FULL-TENURE YEARLY AMORTIZATION BREAKDOWN"))
        assertTrue(amortCsv.contains("Year 7,"))
        assertTrue(amortCsv.contains("GRAND TOTAL,84,6"))
        assertTrue(amortCsv.contains("SECTION 2: MONTH-BY-MONTH AMORTIZATION SCHEDULE (84 MONTHS)"))
        assertTrue(amortCsv.contains("84,7,Repayment,"))

        // 3. Verify Financial Projections CSV includes all 6 schedules
        val projCsvOut = ByteArrayOutputStream()
        com.example.export.CsvScheduleExporter.exportFinancialProjectionsCsv(report, ConsultantProfile(), projCsvOut)
        val projCsv = projCsvOut.toString(Charsets.UTF_8.name())
        assertTrue(projCsv.startsWith("\uFEFF"))
        assertTrue(projCsv.contains("SCHEDULE 1: DETAILED PROJECTED PROFIT & LOSS STATEMENT"))
        assertTrue(projCsv.contains("SCHEDULE 2: BREAK-EVEN POINT & MARGIN OF SAFETY"))
        assertTrue(projCsv.contains("SCHEDULE 3: PROJECTED BALANCE SHEET"))
        assertTrue(projCsv.contains("SCHEDULE 4: PROJECTED CASH FLOW STATEMENT"))
        assertTrue(projCsv.contains("SCHEDULE 5: BANKING APPRAISAL RATIOS & CASH-FLOW DSCR"))
        assertTrue(projCsv.contains("SCHEDULE 6: FULL-TENURE YEARLY LOAN AMORTIZATION"))
    }

    @Test
    fun sensitivityAnalysisMatchesBaseCaseAndShowsMonotonicBepAndDscrImpact() {
        val report = FinancialEngine.generate(
            FinancialDefaultSetup.createDefaultInput(
                industryId = "manufacturing",
                loanAmountRequired = 15_00_000.0,
                loanType = LoanType.BOTH,
                applicantBusinessName = "Vertex Industrial Works"
            )
        )
        val baseBep = com.example.engine.BreakEvenCalculator.calculate(report)
        val baseDscr = com.example.engine.DscrCashFlowCalculator.calculate(report)
        val sens = com.example.engine.SensitivityAnalysisCalculator.analyze(report)

        assertEquals(7, sens.standardScenarios.size)
        assertTrue(sens.summaryHeadline.isNotBlank())
        assertTrue(sens.bankerVerdict.isNotBlank())

        // Base case (0% delta) must reconcile identically with BreakEvenCalculator & DscrCashFlowCalculator
        assertTrue(sens.baseScenario.isBaseCase)
        assertEquals(baseBep.averageBreakEvenPct, sens.baseScenario.averageBreakEvenPct, 0.001)
        assertEquals(baseDscr.overallCashFlowDscr!!, sens.baseScenario.overallCashFlowDscr!!, 0.001)
        assertEquals(report.averageDscr!!, sens.baseScenario.averageAccrualDscr!!, 0.001)

        // Across scenarios from -15% to +15%: Break-Even % must decrease monotonically & DSCR must increase monotonically
        for (i in 1 until sens.standardScenarios.size) {
            val prev = sens.standardScenarios[i - 1]
            val curr = sens.standardScenarios[i]
            assertTrue(
                "Expected higher Yr 5 sales for ${curr.label} vs ${prev.label}",
                curr.year5Sales > prev.year5Sales
            )
            assertTrue(
                "Expected lower Avg Break-Even % for ${curr.label} (${curr.averageBreakEvenPct}) vs ${prev.label} (${prev.averageBreakEvenPct})",
                curr.averageBreakEvenPct < prev.averageBreakEvenPct
            )
            assertTrue(
                "Expected higher Cash-Flow DSCR for ${curr.label} (${curr.overallCashFlowDscr}) vs ${prev.label} (${prev.overallCashFlowDscr})",
                curr.overallCashFlowDscr!! > prev.overallCashFlowDscr!!
            )
        }

        // Custom slider evaluation (-7.5% p.a.) sits strictly between -10% and -5%
        val customDown = com.example.engine.SensitivityAnalysisCalculator.evaluateCustomDelta(report, -7.5, sens)
        val down10 = sens.standardScenarios.first { it.growthDeltaPct == -10.0 }
        val down5 = sens.standardScenarios.first { it.growthDeltaPct == -5.0 }
        assertTrue(customDown.averageBreakEvenPct in down5.averageBreakEvenPct..down10.averageBreakEvenPct)
        assertTrue(customDown.overallCashFlowDscr!! in down10.overallCashFlowDscr!!..down5.overallCashFlowDscr!!)
    }

    @Test
    fun changingLoanTenureUpdatesEntireReportCmaAndExportsDynamically() {
        // 1. Default new project must be 5 years
        val defaultInput = FinancialDefaultSetup.defaultNewProject()
        assertEquals(5, defaultInput.loanTenureYears)
        val defaultReport = FinancialEngine.generate(defaultInput)
        assertEquals(5, defaultReport.projectionYears)
        assertEquals(5, defaultReport.pnlYears.size)
        assertEquals(5, defaultReport.cma.cma2OperatingStatement.size)
        assertEquals(5, defaultReport.cma.cma3BalanceSheetAnalysis.size)
        assertEquals(5, defaultReport.cma.cma4CurrentAssetsLiabilities.size)
        assertEquals(5, defaultReport.cma.cma5MpbfAssessment.size)
        assertEquals(5, defaultReport.cma.cma6FundFlowStatement.size)

        // 2. Test 2 years (minimum), 7 years (common extended term), and 10 years (maximum)
        listOf(2, 7, 10).forEach { tenure ->
            val input = FinancialDefaultSetup.createDefaultInput(
                industryId = "bakery",
                loanAmountRequired = 15_00_000.0,
                loanType = LoanType.BOTH,
                applicantBusinessName = "Dynamic $tenure-Year Bakery"
            ).copy(
                loanTenureYears = tenure,
                moratoriumMonths = if (tenure <= 2) 3 else 6
            )
            val report = FinancialEngine.generate(input)

            // All financial statements & CMA 2-6 schedules match selected tenure exactly
            assertEquals(tenure, report.projectionYears)
            assertEquals(tenure, report.pnlYears.size)
            assertEquals(tenure, report.balanceSheetYears.size)
            assertEquals(tenure, report.cashFlowYears.size)
            assertEquals(tenure, report.ratiosYears.size)
            assertEquals(tenure, report.annualLoanSchedule.size)
            assertEquals(tenure * 12, report.monthlyTermLoanSchedule.size)
            assertEquals(tenure, report.cma.cma2OperatingStatement.size)
            assertEquals(tenure, report.cma.cma3BalanceSheetAnalysis.size)
            assertEquals(tenure, report.cma.cma4CurrentAssetsLiabilities.size)
            assertEquals(tenure, report.cma.cma5MpbfAssessment.size)
            assertEquals(tenure, report.cma.cma6FundFlowStatement.size)

            // Analytics modules adapt to the same horizon
            val bep = com.example.engine.BreakEvenCalculator.calculate(report)
            val cfDscr = com.example.engine.DscrCashFlowCalculator.calculate(report)
            val amort = com.example.engine.LoanAmortizationGenerator.generate(report)
            assertEquals(tenure, bep.yearlyBreakdown.size)
            assertEquals(tenure, cfDscr.yearlyBreakdown.size)
            assertEquals(tenure, amort.yearlyRows.size)
            assertEquals(tenure * 12, amort.monthlyRows.size)
            assertEquals(0.0, amort.yearlyRows.last().closingBalance, 0.05)

            // Zero accounting variance across all years
            assertEquals(0.0, abs(report.openingBalanceSheet.balanceDifference), 0.01)
            report.balanceSheetYears.forEachIndexed { idx, bs ->
                assertEquals("Tenure $tenure Year ${idx + 1} BS mismatch", 0.0, abs(bs.balanceDifference), 0.01)
                assertEquals(bs.cashAndBankBalance, report.cashFlowYears[idx].closingCash, 0.01)
                val ff = report.cma.cma6FundFlowStatement[idx]
                assertEquals(ff.longTermSurplusDeficit, ff.netChangeInWorkingCapital, 0.01)
            }
            assertFalse("Unexpected error for $tenure-year tenure", report.hasErrors)

            // Verify Excel (.xlsx) and Financial Projections CSV include Year N across P&L, BS, and CMA sheets
            val xlsxOut = ByteArrayOutputStream()
            XlsxWorkbookExporter.export(report, ConsultantProfile(), xlsxOut)
            val entries = mutableMapOf<String, String>()
            ZipInputStream(ByteArrayInputStream(xlsxOut.toByteArray())).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    entries[entry.name] = zis.bufferedReader().readText()
                    entry = zis.nextEntry
                }
            }
            assertTrue("Missing Year $tenure in P&L sheet", entries["xl/worksheets/sheet4.xml"]!!.contains("Year $tenure"))
            assertTrue("Missing Year $tenure in Balance Sheet", entries["xl/worksheets/sheet5.xml"]!!.contains("Year $tenure"))
            assertTrue("Missing Year $tenure in CMA 2", entries["xl/worksheets/sheet9.xml"]!!.contains("Year $tenure"))
            assertTrue("Missing Year $tenure in CMA 5", entries["xl/worksheets/sheet12.xml"]!!.contains("Year $tenure"))
            assertTrue("Missing Year $tenure in CMA 6", entries["xl/worksheets/sheet13.xml"]!!.contains("Year $tenure"))

            val csvOut = ByteArrayOutputStream()
            com.example.export.CsvScheduleExporter.exportFinancialProjectionsCsv(report, ConsultantProfile(), csvOut)
            val csvText = csvOut.toString(Charsets.UTF_8.name())
            assertTrue("Missing Year $tenure header in CSV", csvText.contains("Year $tenure"))
        }
    }

    @Test
    fun machineryCostUpdatesLoanAmountReconcilesCapitalStructureAndSerializesQuotations() {
        // 1. Term Loan: ₹12,50,000 machinery at 20% promoter margin -> ₹10,00,000 Term Loan
        val derivedTl = com.example.engine.FinancialProjectionCalculator.computeLoanAmountFromMachineryCost(
            machineryCost = 12_50_000.0,
            promoterContributionPct = 20.0,
            loanType = LoanType.TERM_LOAN
        )
        assertEquals(10_00_000.0, derivedTl, 0.01)

        // 2. Combined TL + OD (70% TL split): ₹7,00,000 machinery at 20% margin -> ₹5,60,000 TL -> ₹8,00,000 total loan
        val derivedBoth = com.example.engine.FinancialProjectionCalculator.computeLoanAmountFromMachineryCost(
            machineryCost = 7_00_000.0,
            promoterContributionPct = 20.0,
            loanType = LoanType.BOTH,
            termLoanSplitPct = 70.0
        )
        assertEquals(8_00_000.0, derivedBoth, 0.01)

        // 3. Report with machineryCostOverride & attached quotations stays 100% balanced across all years
        val quotation = com.example.model.MachineryQuotation(
            id = "MQ_1",
            fileName = "CNC_Lathe_Quote.pdf",
            localFilePath = "/tmp/CNC_Lathe_Quote.pdf",
            mimeType = "application/pdf",
            fileSizeBytes = 245_760L,
            vendorName = "Bharat Machine Tools",
            quotedAmount = 12_50_000.0
        )
        val input = FinancialDefaultSetup.createDefaultInput(
            industryId = "manufacturing",
            loanAmountRequired = derivedTl,
            loanType = LoanType.TERM_LOAN,
            applicantBusinessName = "Apex Precision Works"
        ).copy(
            proprietorName = "Rajesh Kumar",
            loanSchemeName = "PMEGP",
            loanTenureYears = 7,
            useDefaultInterestRate = false,
            manualInterestRate = 10.5,
            machineryCostOverride = 12_50_000.0,
            machineryQuotations = listOf(quotation)
        )

        val report = FinancialEngine.generate(input)
        assertEquals(7, report.projectionYears)
        assertEquals(12_50_000.0, report.projectCost.machineryAndEquipment, 1.0)
        assertEquals(10_00_000.0, report.meansOfFinance.proposedTermLoan, 1.0)
        assertEquals(0.0, abs(report.openingBalanceSheet.balanceDifference), 0.01)
        report.balanceSheetYears.forEachIndexed { idx, bs ->
            assertEquals("Year ${idx + 1} BS mismatch", 0.0, abs(bs.balanceDifference), 0.01)
            assertEquals(bs.cashAndBankBalance, report.cashFlowYears[idx].closingCash, 0.01)
        }
        assertFalse("Unexpected validation errors", report.hasErrors)

        // 4. Verify switching industry preserves machineryCostOverride and attached quotations
        val switchedIndustry = FinancialDefaultSetup.createDefaultInput(
            industryId = "bakery",
            existing = input
        )
        assertEquals(12_50_000.0, switchedIndustry.machineryCostOverride!!, 0.01)
        assertEquals(1, switchedIndustry.machineryQuotations.size)
        assertEquals("CNC_Lathe_Quote.pdf", switchedIndustry.machineryQuotations.first().fileName)
        assertEquals("Bharat Machine Tools", switchedIndustry.machineryQuotations.first().vendorName)
        assertEquals(12_50_000.0, switchedIndustry.machineryQuotations.first().quotedAmount!!, 0.01)
    }

    @Test
    fun workingCapitalLimitPreservesFullFinanceWithAutoMarginAndTermLoanUsesProjectCostMinusMargin() {
        // 1. Working Capital Limit (OD/CC): customer asks for ₹10,00,000 limit at 20% margin
        //    -> Max Bank Finance MUST be ₹10,00,000 (NOT ₹8,00,000)
        //    -> Auto-included WC margin on top = ₹2,50,000 (Total WC = ₹12,50,000)
        val od20Input = FinancialDefaultSetup.createDefaultInput(
            industryId = "retail",
            loanAmountRequired = 10_00_000.0,
            loanType = LoanType.OD_CC,
            applicantBusinessName = "Metro Trading Co"
        ).copy(promoterContributionPct = 20.0)
        val od20Report = FinancialEngine.generate(od20Input)

        assertEquals(10_00_000.0, od20Report.meansOfFinance.proposedOdCcLimit, 0.01)
        assertEquals(10_00_000.0, od20Report.meansOfFinance.totalBankExposure, 0.01)
        assertEquals(2_50_000.0, od20Report.projectCost.workingCapitalMargin, 0.01)
        assertEquals(12_50_000.0, od20Report.projectCost.estimatedTotalWorkingCapital, 0.01)
        assertEquals(0.0, abs(od20Report.openingBalanceSheet.balanceDifference), 0.01)
        od20Report.balanceSheetYears.forEachIndexed { idx, bs ->
            assertEquals("OD 20% Yr ${idx + 1} BS mismatch", 0.0, abs(bs.balanceDifference), 0.01)
            assertEquals(bs.cashAndBankBalance, od20Report.cashFlowYears[idx].closingCash, 0.01)
        }
        // MPBF under Turnover (Nayak) and Tandon Method I must NOT cap ₹10L limit down to ₹8L
        val yr1Mpbf = od20Report.cma.cma5MpbfAssessment.first()
        assertEquals(10_00_000.0, yr1Mpbf.proposedBankFinance, 0.01)
        assertTrue("Expected Nayak MPBF >= ₹10L, got ${yr1Mpbf.turnoverEligibleBankFinance20Pct}", yr1Mpbf.turnoverEligibleBankFinance20Pct >= 10_00_000.0)
        assertTrue("Expected Tandon I MPBF > ₹8L (not capped to utilization), got ${yr1Mpbf.tandon1Mpbf}", yr1Mpbf.tandon1Mpbf > 8_00_000.0)

        // 2. Working Capital Limit (OD/CC) at 25% margin:
        //    -> Demanded ₹10,00,000 stays ₹10,00,000; auto margin = ₹3,33,333; Total WC = ₹13,33,333
        val od25Report = FinancialEngine.generate(od20Input.copy(promoterContributionPct = 25.0))
        assertEquals(10_00_000.0, od25Report.meansOfFinance.proposedOdCcLimit, 0.01)
        assertEquals(10_00_000.0, od25Report.meansOfFinance.totalBankExposure, 0.01)
        assertEquals(3_33_333.0, od25Report.projectCost.workingCapitalMargin, 1.0)
        assertEquals(13_33_333.0, od25Report.projectCost.estimatedTotalWorkingCapital, 1.0)
        assertEquals(0.0, abs(od25Report.openingBalanceSheet.balanceDifference), 0.01)
        od25Report.balanceSheetYears.forEach { bs ->
            assertEquals(0.0, abs(bs.balanceDifference), 0.01)
        }

        // 3. Term Loan: Project Cost = ₹10,00,000 (includes 20% margin)
        //    -> Promoter Margin = ₹2,00,000, Term Loan = Project Cost - Margin = ₹8,00,000
        val tl20Loan = FinancialProjectionCalculator.computeTermLoanFromProjectCost(
            projectCost = 10_00_000.0,
            promoterContributionPct = 20.0
        )
        assertEquals(8_00_000.0, tl20Loan, 0.01)
        val tl20Input = FinancialDefaultSetup.createDefaultInput(
            industryId = "bakery",
            loanAmountRequired = tl20Loan,
            loanType = LoanType.TERM_LOAN,
            applicantBusinessName = "Royal Bakehouse"
        ).copy(
            promoterContributionPct = 20.0,
            customProjectCostOverride = 10_00_000.0
        )
        val tl20Report = FinancialEngine.generate(tl20Input)
        assertEquals(10_00_000.0, tl20Report.projectCost.totalProjectCost, 0.01)
        assertEquals(2_00_000.0, tl20Report.meansOfFinance.promoterContribution, 0.01)
        assertEquals(8_00_000.0, tl20Report.meansOfFinance.proposedTermLoan, 0.01)
        assertEquals(8_00_000.0, tl20Report.meansOfFinance.totalBankExposure, 0.01)
        assertEquals(0.0, abs(tl20Report.openingBalanceSheet.balanceDifference), 0.01)
        tl20Report.balanceSheetYears.forEachIndexed { idx, bs ->
            assertEquals("TL 20% Yr ${idx + 1} BS mismatch", 0.0, abs(bs.balanceDifference), 0.01)
            assertEquals(bs.cashAndBankBalance, tl20Report.cashFlowYears[idx].closingCash, 0.01)
        }

        // 4. Term Loan at 25% margin on ₹10,00,000 Project Cost -> ₹2,50,000 Margin, ₹7,50,000 Term Loan
        val tl25Loan = FinancialProjectionCalculator.computeTermLoanFromProjectCost(
            projectCost = 10_00_000.0,
            promoterContributionPct = 25.0
        )
        assertEquals(7_50_000.0, tl25Loan, 0.01)
        val tl25Report = FinancialEngine.generate(
            tl20Input.copy(
                promoterContributionPct = 25.0,
                loanAmountRequired = tl25Loan,
                customProjectCostOverride = 10_00_000.0
            )
        )
        assertEquals(10_00_000.0, tl25Report.projectCost.totalProjectCost, 0.01)
        assertEquals(2_50_000.0, tl25Report.meansOfFinance.promoterContribution, 0.01)
        assertEquals(7_50_000.0, tl25Report.meansOfFinance.proposedTermLoan, 0.01)
        assertEquals(0.0, abs(tl25Report.openingBalanceSheet.balanceDifference), 0.01)
    }

    @Test
    fun fullFormDetailedCmaFormatCoversAllSevenFormsAndReconciles() {
        val input = FinancialDefaultSetup.createDefaultInput(
            industryId = "manufacturing",
            loanAmountRequired = 20_00_000.0,
            loanType = LoanType.BOTH,
            applicantBusinessName = "Precision Metal Craft"
        )
        val report = FinancialEngine.generate(input)
        val bundle = com.example.engine.DetailedCmaBuilder.build(report)

        assertEquals(7, bundle.allForms.size)
        assertEquals("CMA FORM I", bundle.form1BankingArrangement.formCode)
        assertEquals("CMA FORM II", bundle.form2OperatingStatement.formCode)
        assertEquals("CMA FORM III", bundle.form3BalanceSheetAnalysis.formCode)
        assertEquals("CMA FORM IV", bundle.form4CurrentAssetsLiabilities.formCode)
        assertEquals("CMA FORM V", bundle.form5MpbfAssessment.formCode)
        assertEquals("CMA FORM VI", bundle.form6FundFlowStatement.formCode)
        assertEquals("CMA FORM VII", bundle.form7FinancialIndicators.formCode)

        // Form I includes grand total banking exposure matching totalBankExposure
        val form1GrandTotal = bundle.form1BankingArrangement.rows.last()
        assertEquals(report.meansOfFinance.totalBankExposure, form1GrandTotal.rawNumbers[3] ?: -1.0, 0.01)

        // Form III includes Opening + all projected years and reconciles Balance Check = 0 for every column
        assertEquals(report.projectionYears + 2, bundle.form3BalanceSheetAnalysis.headers.size)
        val bsCheckRow = bundle.form3BalanceSheetAnalysis.rows.last()
        bsCheckRow.rawNumbers.forEach { diff ->
            assertEquals(0.0, abs(diff ?: 1.0), 0.01)
        }

        // Form VI Fund Flow Reconciliation Variance = 0 for every projected year
        val ffVarianceRow = bundle.form6FundFlowStatement.rows.last()
        ffVarianceRow.rawNumbers.forEach { variance ->
            assertEquals(0.0, abs(variance ?: 1.0), 0.01)
        }

        // Form IV includes holding levels and Form V includes Nayak + Tandon I + Tandon II + DP
        assertTrue(bundle.form4CurrentAssetsLiabilities.rows.any { it.label.contains("Closing Stock Holding Level") })
        assertTrue(bundle.form3BalanceSheetAnalysis.rows.any { it.label.contains("Closing Stock") && it.label.contains("WIP") })
        assertTrue(bundle.form2OperatingStatement.rows.any { it.label.contains("Opening Stock") })
        assertTrue(bundle.form2OperatingStatement.rows.any { it.label.contains("Closing Stock") && it.label.contains("WIP") })
        assertTrue(bundle.form5MpbfAssessment.rows.any { it.label.contains("Tandon Method I") })
        assertTrue(bundle.form5MpbfAssessment.rows.any { it.label.contains("Tandon Method II") })
        assertTrue(bundle.form5MpbfAssessment.rows.any { it.label.contains("Total Drawing Power") })

        // Form VII includes Quick Ratio, FACR, RONW, ROCE, Accrual & Cash-Flow DSCR
        assertTrue(bundle.form7FinancialIndicators.rows.any { it.label.contains("Quick / Acid-Test") })
        assertTrue(bundle.form7FinancialIndicators.rows.any { it.label.contains("FACR") })
        assertTrue(bundle.form7FinancialIndicators.rows.any { it.label.contains("RONW") })
        assertTrue(bundle.form7FinancialIndicators.rows.any { it.label.contains("ROCE") })
    }

    @Test
    fun detailedProfitAndLossReconcilesLineByLineAndCumulativeTotals() {
        val input = FinancialDefaultSetup.createDefaultInput(
            industryId = "bakery",
            loanAmountRequired = 15_00_000.0,
            loanType = LoanType.BOTH,
            applicantBusinessName = "Artisan Bakehouse"
        )
        val report = FinancialEngine.generate(input)
        val detailed = com.example.engine.DetailedPnLBuilder.build(report)
        val n = report.projectionYears

        // Header has Particulars + N projected years + Cumulative Total column
        assertEquals(n + 2, detailed.headers.size)
        assertTrue(detailed.headers.last().contains("Total"))

        // All 7 sections (Parts A through G) exist
        val sections = detailed.rows.filter { it.kind == com.example.engine.CmaRowKind.SECTION_HEADER }
        assertEquals(7, sections.size)

        fun rowByPrefix(prefix: String) = detailed.rows.first { it.label.startsWith(prefix) }

        // Verify Opening Stock + Purchases - Closing Stock == Cost of Material Consumed in every year & N-Year Total
        val openingStock = rowByPrefix("2(a).")
        val purchases = rowByPrefix("2(b).")
        val closingStock = rowByPrefix("2(c).")
        val materialConsumed = rowByPrefix("   Sub-Total: Cost of Material")

        // Verify exact sub-head splits add up with ₹0 variance to parent buckets in every year & cumulative column
        val directWages = rowByPrefix("2(d).")
        val supSalaries = rowByPrefix("2(e).")
        val staffSubtotal = rowByPrefix("   Sub-Total: Staff Salaries")

        val elecPower = rowByPrefix("2(f).")
        val fuelWater = rowByPrefix("2(g).")
        val powerSubtotal = rowByPrefix("   Sub-Total: Power, Fuel")

        val rent = rowByPrefix("5(a).")
        val repairs = rowByPrefix("5(b).")
        val adminIns = rowByPrefix("5(c).")
        val rentAdminSubtotal = rowByPrefix("   Sub-Total: Rent, Repairs")

        val marketing = rowByPrefix("5(d).")
        val freightMisc = rowByPrefix("5(e).")
        val sellingSubtotal = rowByPrefix("   Sub-Total: Selling, Distribution")

        for (i in 0..n) {
            assertEquals(
                materialConsumed.rawNumbers[i]!!,
                openingStock.rawNumbers[i]!! + purchases.rawNumbers[i]!! - closingStock.rawNumbers[i]!!,
                0.01
            )
            if (i < n) {
                assertEquals(
                    "P&L Closing Stock must match Balance Sheet Closing Stock in Year ${i + 1}",
                    report.balanceSheetYears[i].inventory,
                    closingStock.rawNumbers[i]!!,
                    0.01
                )
            }
            assertEquals(
                staffSubtotal.rawNumbers[i]!!,
                directWages.rawNumbers[i]!! + supSalaries.rawNumbers[i]!!,
                0.01
            )
            assertEquals(
                powerSubtotal.rawNumbers[i]!!,
                elecPower.rawNumbers[i]!! + fuelWater.rawNumbers[i]!!,
                0.01
            )
            assertEquals(
                rentAdminSubtotal.rawNumbers[i]!!,
                rent.rawNumbers[i]!! + repairs.rawNumbers[i]!! + adminIns.rawNumbers[i]!!,
                0.01
            )
            assertEquals(
                sellingSubtotal.rawNumbers[i]!!,
                marketing.rawNumbers[i]!! + freightMisc.rawNumbers[i]!!,
                0.01
            )
        }

        // Verify core profit lines & cumulative totals reconcile with report.pnlYears
        val patRow = rowByPrefix("15. NET PROFIT AFTER TAX")
        val cashAccrualRow = rowByPrefix("18. GROSS CASH ACCRUALS")
        assertEquals(report.pnlYears.sumOf { it.grossSales }, detailed.summary.cumulativeSales, 0.01)
        assertEquals(report.pnlYears.sumOf { it.profitAfterTax }, patRow.rawNumbers[n]!!, 0.01)
        assertEquals(report.pnlYears.sumOf { it.cashAccrual }, cashAccrualRow.rawNumbers[n]!!, 0.01)

        // Verify zero duplicate row labels in Detailed P&L and across every CMA Form
        val pnlLabels = detailed.rows.map { it.label.trim() }
        assertEquals("Duplicate row found in Detailed P&L", pnlLabels.size, pnlLabels.toSet().size)
        val cmaBundle = com.example.engine.DetailedCmaBuilder.build(report)
        cmaBundle.allForms.forEach { form ->
            val labels = form.rows.map { it.label.trim() }
            assertEquals("Duplicate row found in ${form.formCode}", labels.size, labels.toSet().size)
        }

        // Non-manufacturing industries (e.g., Bakery, Trading, Retail, Service) must NOT mention WIP anywhere
        listOf("bakery", "trading", "retail", "service").forEach { industryId ->
            val nonMfgReport = FinancialEngine.generate(
                FinancialDefaultSetup.createDefaultInput(industryId = industryId)
            )
            val nonMfgPnl = com.example.engine.DetailedPnLBuilder.build(nonMfgReport)
            val nonMfgCma = com.example.engine.DetailedCmaBuilder.build(nonMfgReport)
            assertTrue(
                "$industryId P&L must mention Closing Stock without WIP",
                nonMfgPnl.rows.any { it.label.contains("Closing Stock") } &&
                    nonMfgPnl.rows.none { it.label.contains("WIP", ignoreCase = true) }
            )
            nonMfgCma.allForms.forEach { form ->
                assertTrue(
                    "$industryId ${form.formCode} must not mention WIP",
                    form.rows.none { it.label.contains("WIP", ignoreCase = true) }
                )
            }
        }
    }

    @Test
    fun pmegpAndCmegpSubsidyPresetsReduceInterestDuringLockInAndKeepReconciliationZero() {
        val baseInput = FinancialDefaultSetup.createDefaultInput(
            industryId = "manufacturing",
            loanAmountRequired = 18_00_000.0,
            loanType = LoanType.TERM_LOAN,
            applicantBusinessName = "Narmada Agro Processing"
        )
        val noSubsidyReport = FinancialEngine.generate(baseInput)

        val pmegpInput = baseInput.copy(
            loanSchemeName = "PMEGP",
            promoterContributionPct = 5.0,
            subsidyConfig = com.example.model.SubsidyConfig(
                scheme = com.example.model.SubsidySchemeType.PMEGP,
                category = com.example.model.SubsidyBeneficiaryCategory.SPECIAL_RURAL,
                lockInYears = 3
            )
        )
        val pmegpReport = FinancialEngine.generate(pmegpInput)
        val sb = pmegpReport.subsidyBreakdown
        assertNotNull("Expected SubsidyBreakdown for PMEGP", sb)
        assertEquals(35.0, sb!!.subsidyPct, 0.01)
        assertEquals(pmegpReport.projectCost.totalProjectCost * 0.35, sb.subsidyAmount, 5.0)
        assertTrue("3-Yr TDR lock-in must save positive interest", sb.interestSavedDuringLockIn > 0.0)
        assertTrue(
            "Year 1 Term Loan interest should be lower with PMEGP subsidy offset",
            pmegpReport.annualLoanSchedule.first().termLoanInterest < noSubsidyReport.annualLoanSchedule.first().termLoanInterest
        )
        pmegpReport.balanceSheetYears.forEach { bs ->
            assertEquals("PMEGP Balance Sheet Yr ${bs.year} must balance to ₹0", 0.0, bs.balanceDifference, 0.5)
        }
        pmegpReport.cashFlowYears.forEachIndexed { idx, cf ->
            assertEquals(
                "PMEGP Cash Flow Yr ${cf.year} must match BS cash",
                pmegpReport.balanceSheetYears[idx].cashAndBankBalance,
                cf.closingCash,
                0.5
            )
        }
    }

    @Test
    fun unitWiseProductPricingAndCustomFixedAssetsDriveProjectionsAndReconcileToZero() {
        val products = listOf(
            com.example.model.ProductPricingItem(
                id = "p1",
                name = "Cold Pressed Oil 1L",
                unit = "Bottles",
                annualCapacityUnits = 20_000.0,
                year1UtilizationPct = 75.0,
                sellingPricePerUnit = 240.0
            ),
            com.example.model.ProductPricingItem(
                id = "p2",
                name = "Oil Cake Pack",
                unit = "Kg",
                annualCapacityUnits = 30_000.0,
                year1UtilizationPct = 80.0,
                sellingPricePerUnit = 40.0
            )
        )
        val expectedYr1Sales = (20_000.0 * 0.75 * 240.0) + (30_000.0 * 0.80 * 40.0) // 36,00,000 + 9,60,000 = 45,60,000

        val assets = listOf(
            com.example.model.FixedAssetItem("a1", "Factory Shed", "Building / Civil", 5_00_000.0, 10.0),
            com.example.model.FixedAssetItem("a2", "Oil Expeller Machine", "Plant & Machinery", 10_00_000.0, 15.0),
            com.example.model.FixedAssetItem("a3", "Billing Computers", "Computers & IT", 1_00_000.0, 40.0)
        )
        val expectedYr1Dep = (5_00_000.0 * 0.10) + (10_00_000.0 * 0.15) + (1_00_000.0 * 0.40) // 50k + 150k + 40k = 2,40,000

        val input = FinancialDefaultSetup.createDefaultInput(
            industryId = "food_processing",
            loanAmountRequired = 15_00_000.0,
            loanType = LoanType.TERM_LOAN,
            applicantBusinessName = "Surya Cold Press Unit"
        ).copy(
            productPricingItems = products,
            customFixedAssets = assets
        )

        val report = FinancialEngine.generate(input)
        assertEquals(expectedYr1Sales, report.pnlYears.first().grossSales, 1.0)
        assertEquals(3, report.fixedAssetSchedule.size)
        assertEquals(expectedYr1Dep, report.pnlYears.first().depreciation, 1.0)
        assertEquals(
            expectedYr1Dep,
            report.fixedAssetSchedule.sumOf { it.yearlyDepreciation.first() },
            1.0
        )
        report.balanceSheetYears.forEach { bs ->
            assertEquals("Custom-asset Balance Sheet Yr ${bs.year} must balance to ₹0", 0.0, bs.balanceDifference, 0.5)
        }
        report.cashFlowYears.forEachIndexed { idx, cf ->
            assertEquals(
                "Custom-asset Cash Flow Yr ${cf.year} must reconcile",
                report.balanceSheetYears[idx].cashAndBankBalance,
                cf.closingCash,
                0.5
            )
        }
    }

    @Test
    fun twoYearHistoricalFinancialsAppearInDetailedPnLAndCmaFormsAndSerializeCleanly() {
        val baseInput = FinancialDefaultSetup.createDefaultInput(
            industryId = "trading",
            loanAmountRequired = 10_00_000.0,
            loanType = LoanType.BOTH,
            applicantBusinessName = "Navkar Agro Traders"
        ).copy(
            businessStage = "Existing / Expansion",
            includeHistoricalYears = true
        )
        val report = FinancialEngine.generate(baseInput)
        assertEquals(2, report.historicalYears.size)
        report.historicalYears.forEach { snap ->
            assertEquals("Historical BS ${snap.label} must balance to ₹0", 0.0, snap.balanceSheet.balanceDifference, 0.5)
        }

        val detailedPnl = com.example.engine.DetailedPnLBuilder.build(report)
        assertEquals("FY-2 (Act)", detailedPnl.headers[1])
        assertEquals("FY-1 (Prov)", detailedPnl.headers[2])
        assertEquals("Year 1", detailedPnl.headers[3])

        val cma = com.example.engine.DetailedCmaBuilder.build(report)
        val form2 = cma.form2OperatingStatement
        val form3 = cma.form3BalanceSheetAnalysis
        assertTrue("CMA Form II must include FY-2 (Act)", form2.headers[1].contains("FY-2"))
        assertTrue("CMA Form III must include FY-2 (Act)", form3.headers[1].contains("FY-2"))

        // Verify editable overrides propagate cleanly into historical snapshots
        val overrides = com.example.engine.HistoricalDataBuilder.buildDefaultHistoricalInputs(report).mapIndexed { i, h ->
            if (i == 0) h.copy(grossSales = 18_50_000.0) else h
        }
        val overriddenReport = FinancialEngine.generate(baseInput.copy(historicalYearOverrides = overrides))
        assertEquals(18_50_000.0, overriddenReport.historicalYears.first().pnl.grossSales, 1.0)
        assertEquals(0.0, overriddenReport.historicalYears.first().balanceSheet.balanceDifference, 0.5)
    }

    @Test
    fun bankabilityAutoTunerImprovesWeakDscrProposal() {
        val stressedInput = FinancialDefaultSetup.createDefaultInput(
            industryId = "manufacturing",
            loanAmountRequired = 25_00_000.0,
            loanType = LoanType.TERM_LOAN,
            applicantBusinessName = "Stressed Forging Works"
        ).copy(
            loanTenureYears = 3,
            moratoriumMonths = 0,
            promoterContributionPct = 10.0,
            proprietorDrawingsPct = 45.0,
            rawMaterialPctOfSales = 68.0
        )
        val baseline = FinancialEngine.generate(stressedInput)
        val result = com.example.engine.BankabilityAutoTuner.optimize(stressedInput)

        assertTrue("Auto-Tuner should improve stressed proposal", result.improved)
        assertTrue(
            "Tuned Avg DSCR should exceed baseline Avg DSCR",
            (result.tunedReport.averageDscr ?: 0.0) > (baseline.averageDscr ?: 0.0)
        )
        assertTrue("Changes summary should explain tuning adjustments", result.changesSummary.isNotEmpty())
    }

    @Test
    fun twoWaySensitivityAnalysisCorrectlyModelsSalesGrowthAndInterestRateImpactOnDscrAndNetProfit() {
        val input = FinancialDefaultSetup.createDefaultInput(
            industryId = "manufacturing",
            loanAmountRequired = 15_00_000.0,
            loanType = LoanType.BOTH,
            applicantBusinessName = "Precision Gears India"
        )
        val report = FinancialEngine.generate(input)
        val sens = com.example.engine.SensitivityAnalysisCalculator.analyze(report)

        // 1. Base case (0% sales shift, 0% rate shift) must match FinancialEngine Net Profit identically
        val baseTotalPat = report.pnlYears.sumOf { it.profitAfterTax }
        assertEquals(baseTotalPat, sens.baseScenario.totalNetProfit, 1.0)
        assertEquals(0.0, sens.baseScenario.deltaNetProfitVsBase, 0.01)
        assertEquals(0.0, sens.baseScenario.deltaInterestVsBase, 0.01)
        assertTrue("Max safe rate hike should be non-negative", sens.maxSafeRateHikePct >= 0.0)

        // 2. Interest rate hike (+2.0%) must increase interest, reduce Net Profit, and reduce Cash-Flow DSCR
        val rateUp = com.example.engine.SensitivityAnalysisCalculator.evaluateCombinedScenario(
            report = report,
            growthDeltaPct = 0.0,
            interestRateDeltaPct = 2.0,
            baseReport = sens
        )
        val rateDown = com.example.engine.SensitivityAnalysisCalculator.evaluateCombinedScenario(
            report = report,
            growthDeltaPct = 0.0,
            interestRateDeltaPct = -2.0,
            baseReport = sens
        )
        assertTrue("Rate hike must raise total interest outflow", rateUp.deltaInterestVsBase > 0.0)
        assertTrue("Rate hike must reduce cumulative Net Profit", rateUp.totalNetProfit < sens.baseScenario.totalNetProfit)
        assertTrue(
            "Rate hike must reduce overall Cash-Flow DSCR",
            (rateUp.overallCashFlowDscr ?: 0.0) < (sens.baseScenario.overallCashFlowDscr ?: 0.0)
        )
        assertTrue("Rate cut must reduce total interest outflow", rateDown.deltaInterestVsBase < 0.0)
        assertTrue("Rate cut must increase cumulative Net Profit", rateDown.totalNetProfit > sens.baseScenario.totalNetProfit)
        assertTrue(
            "Rate cut must increase overall Cash-Flow DSCR",
            (rateDown.overallCashFlowDscr ?: 0.0) > (sens.baseScenario.overallCashFlowDscr ?: 0.0)
        )

        // 3. Combined severe stress (-10% sales growth & +2% rate) must be strictly worse than single-factor shocks
        val salesDownOnly = com.example.engine.SensitivityAnalysisCalculator.evaluateCombinedScenario(
            report = report,
            growthDeltaPct = -10.0,
            interestRateDeltaPct = 0.0,
            baseReport = sens
        )
        val combinedStress = com.example.engine.SensitivityAnalysisCalculator.evaluateCombinedScenario(
            report = report,
            growthDeltaPct = -10.0,
            interestRateDeltaPct = 2.0,
            baseReport = sens
        )
        assertTrue(
            "Combined stress PAT must be lower than sales-drop-only PAT",
            combinedStress.totalNetProfit < salesDownOnly.totalNetProfit
        )
        assertTrue(
            "Combined stress DSCR must be lower than sales-drop-only DSCR",
            (combinedStress.overallCashFlowDscr ?: 0.0) < (salesDownOnly.overallCashFlowDscr ?: 0.0)
        )

        // 4. Two-way 5x5 matrix monotonicity across both axes
        val matrix = com.example.engine.SensitivityAnalysisCalculator.buildTwoWayMatrix(report, sens)
        assertEquals(5, matrix.growthDeltasPct.size)
        assertEquals(5, matrix.rateDeltasPct.size)
        assertEquals(5, matrix.cells.size)
        matrix.cells.forEach { row ->
            assertEquals(5, row.size)
            // Higher interest rate (left -> right) strictly decreases Net Profit
            for (c in 0 until row.lastIndex) {
                assertTrue(
                    "Net Profit should fall as interest rate rises across columns",
                    row[c].totalNetProfit > row[c + 1].totalNetProfit
                )
            }
        }
        // Higher sales growth (top -> bottom) strictly increases Net Profit for each rate column
        for (c in 0 until 5) {
            for (r in 0 until 4) {
                assertTrue(
                    "Net Profit should rise as sales growth increases down rows",
                    matrix.cells[r][c].totalNetProfit < matrix.cells[r + 1][c].totalNetProfit
                )
            }
        }
    }

    @Test
    fun pdfAmortizationBreakdownTableBuildsPrincipalAndInterestSplitForBothReports() {
        // 1. Standard 5-Year Term Loan
        val tlInput = FinancialDefaultSetup.createDefaultInput(
            industryId = "manufacturing",
            loanAmountRequired = 10_00_000.0,
            loanType = LoanType.TERM_LOAN,
            applicantBusinessName = "Bharat Engineering Works"
        ).copy(loanTenureYears = 5, moratoriumMonths = 6)
        val tlReport = FinancialEngine.generate(tlInput)
        val tlModel = com.example.export.PdfAmortizationSectionBuilder.buildModel(tlReport)

        assertTrue("5-year title should mention 5-Year", tlModel.sectionTitle.contains("5-Year"))
        assertEquals(listOf("Year", "Opening Bal.", "Principal (₹)", "Interest (₹)", "Total Paid", "Prin / Int %", "Closing Bal.", "Paid %"), tlModel.headers)
        assertEquals(6, tlModel.rows.size) // 5 years + 1 TOTAL row
        assertTrue("Year 1 with moratorium should be marked with *", tlModel.rows.first()[0].contains("*"))
        assertEquals("TOTAL (5Y)", tlModel.rows.last()[0])
        assertEquals("100.0%", tlModel.rows.last()[7])
        assertTrue("Grand total row must be bold", tlModel.boldRows.contains(5))

        // 2. 7-Year Combined (Term Loan + OD/CC) inserts explicit 5-YR TOTAL subtotal row
        val comboInput = tlInput.copy(loanType = LoanType.BOTH, loanTenureYears = 7, moratoriumMonths = 0)
        val comboReport = FinancialEngine.generate(comboInput)
        val comboModel = com.example.export.PdfAmortizationSectionBuilder.buildModel(comboReport)

        assertEquals(9, comboModel.rows.size) // 7 years + 5-YR TOTAL + TOTAL (7Y)
        assertEquals("5-YR TOTAL", comboModel.rows[5][0])
        assertEquals("TOTAL (7Y)", comboModel.rows.last()[0])
        assertTrue("5-YR TOTAL row must be bold", comboModel.boldRows.contains(5))
        assertTrue("Grand TOTAL row must be bold", comboModel.boldRows.contains(8))

        // 3. OD/CC-Only 5-Year facility
        val odInput = tlInput.copy(loanType = LoanType.OD_CC, loanTenureYears = 5)
        val odReport = FinancialEngine.generate(odInput)
        val odModel = com.example.export.PdfAmortizationSectionBuilder.buildModel(odReport)

        assertEquals(6, odModel.rows.size) // 5 years + TOTAL (5Y)
        assertEquals("TOTAL (5Y)", odModel.rows.last()[0])
    }

    @Test
    fun comprehensiveFinancialRatioAnalysisComputesCurrentQuickDebtEquityAndRoiForBankAppraisal() {
        val input = FinancialDefaultSetup.createDefaultInput(
            industryId = "manufacturing",
            loanAmountRequired = 12_00_000.0,
            loanType = LoanType.BOTH,
            applicantBusinessName = "Shakti Precision Components"
        ).copy(loanTenureYears = 5)
        val report = FinancialEngine.generate(input)
        val analysis = com.example.engine.CmaRatioBenchmarks.buildComprehensiveAnalysis(report)

        // 1. All four headline ratios are present in health evaluations
        val evalIds = analysis.healthSummary.evaluations.map { it.id }.toSet()
        assertTrue(evalIds.contains("current_ratio"))
        assertTrue(evalIds.contains("quick_ratio"))
        assertTrue(evalIds.contains("debt_equity"))
        assertTrue(evalIds.contains("roi"))

        // 2. Quick Ratio formula matches (Current Assets - Inventory) / Current Liabilities and never exceeds Current Ratio
        report.balanceSheetYears.forEachIndexed { i, bs ->
            val expectedQuick = if (bs.totalCurrentLiabilities > 0.0) {
                (bs.totalCurrentAssets - bs.inventory) / bs.totalCurrentLiabilities
            } else 0.0
            assertEquals(expectedQuick, analysis.yearlyQuickRatios[i], 0.001)
            assertTrue(
                "Quick Ratio must be <= Current Ratio in Year ${i + 1}",
                analysis.yearlyQuickRatios[i] <= report.ratiosYears[i].currentRatio + 0.001
            )
        }

        // 3. ROI formula matches (PAT / Total Project Cost) * 100 and Cumulative ROI sums accurately
        val totalCost = report.projectCost.totalProjectCost
        assertEquals(totalCost, analysis.totalProjectInvestment, 0.01)
        report.pnlYears.forEachIndexed { i, pnl ->
            val expectedRoi = (pnl.profitAfterTax / totalCost) * 100.0
            assertEquals(expectedRoi, analysis.yearlyRoiPct[i], 0.01)
        }
        val expectedCumRoi = (report.pnlYears.sumOf { it.profitAfterTax } / totalCost) * 100.0
        assertEquals(expectedCumRoi, analysis.cumulativeRoiPct, 0.01)
        assertNotNull("Payback period should be computed when cash accruals are positive", analysis.paybackPeriodYears)
        assertTrue((analysis.paybackPeriodYears ?: 0.0) > 0.0)

        // 4. CMA Form VII includes both Quick Ratio and Return on Investment (ROI)
        val form7Labels = com.example.engine.DetailedCmaBuilder.build(report).form7FinancialIndicators.rows.map { it.label }
        assertTrue(form7Labels.any { it.contains("Quick / Acid-Test Ratio") })
        assertTrue(form7Labels.any { it.contains("Return on Investment — ROI") })
    }

    @Test
    fun compositeLoanEditableTermLoanPreservesExactAmountAndReconciles() {
        val input = FinancialDefaultSetup.createDefaultInput(
            industryId = "manufacturing",
            loanAmountRequired = 15_00_000.0,
            loanType = LoanType.BOTH,
            applicantBusinessName = "Bharat Composite Forge"
        ).copy(
            customTermLoanAmount = 8_25_000.0,
            termLoanSplitPct = 55.0
        )

        val report = FinancialEngine.generate(input)
        assertEquals(8_25_000.0, report.meansOfFinance.proposedTermLoan, 0.01)
        assertEquals(6_75_000.0, report.meansOfFinance.proposedOdCcLimit, 0.01)
        assertEquals(15_00_000.0, report.meansOfFinance.totalBankExposure, 0.01)
        assertEquals(8_25_000.0, report.monthlyTermLoanSchedule.first().openingBalance, 0.01)
        assertEquals(0.0, report.monthlyTermLoanSchedule.last().closingBalance, 0.01)
        assertFalse("Composite report with custom TL should have zero accounting errors", report.hasErrors)
    }
}
