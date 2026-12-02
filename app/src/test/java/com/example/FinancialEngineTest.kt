package com.example

import com.example.data.IndustryTemplateLibrary
import com.example.engine.FinancialEngine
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

                // 4. All 22 sections generated & no accounting errors
                assertEquals(22, out.defaultSections.size)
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

        // OD/CC Sanctioned vs Utilized distinction
        assertEquals(6_00_000.0, out.meansOfFinance.proposedOdCcLimit, 0.01)
        assertEquals(4_80_000.0, out.meansOfFinance.assumedOdCcUtilized, 0.01)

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
            "CMA 1",
            "CMA 2",
            "CMA 3",
            "CMA 4",
            "CMA 5",
            "CMA 6",
            "Financial Ratios"
        )
        expectedSheets.forEach { sheet ->
            assertTrue("Missing sheet $sheet in workbook.xml", workbookXml.contains("""name="$sheet""""))
        }
        for (i in 1..14) {
            assertTrue("Missing xl/worksheets/sheet$i.xml", entries.containsKey("xl/worksheets/sheet$i.xml"))
        }
    }
}
