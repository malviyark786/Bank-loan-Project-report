package com.example

import com.example.billing.PaymentOrderRecord
import com.example.billing.PaymentStatus
import com.example.billing.PricingConfig
import com.example.billing.ProjectInputSerializer
import com.example.billing.ReportPackageTier
import com.example.billing.SalesReportSummary
import com.example.viewmodel.ExportKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PayPerReportLogicTest {

    @Test
    fun `package tier gating unlocks strictly matching export formats`() {
        // Standard Bank Loan Project Report (no CMA) is always FREE
        assertTrue(ReportPackageTier.NONE.allowsExport(ExportKind.STANDARD_LOAN_REPORT_PDF))
        assertFalse(ReportPackageTier.NONE.allowsExport(ExportKind.PROJECT_REPORT_PDF))
        assertFalse(ReportPackageTier.NONE.allowsExport(ExportKind.CMA_PDF))
        assertFalse(ReportPackageTier.NONE.allowsExport(ExportKind.EXCEL_WORKBOOK))

        assertTrue(ReportPackageTier.BASIC.allowsExport(ExportKind.STANDARD_LOAN_REPORT_PDF))
        assertFalse(ReportPackageTier.BASIC.allowsExport(ExportKind.PROJECT_REPORT_PDF))
        assertFalse(ReportPackageTier.BASIC.allowsExport(ExportKind.CMA_PDF))
        assertFalse(ReportPackageTier.BASIC.allowsExport(ExportKind.EXCEL_WORKBOOK))

        // Premium ₹1,000 tier unlocks full Project Report + CMA & Ratio/Balance Sheet Analysis
        assertTrue(ReportPackageTier.WITH_CMA.allowsExport(ExportKind.STANDARD_LOAN_REPORT_PDF))
        assertTrue(ReportPackageTier.WITH_CMA.allowsExport(ExportKind.PROJECT_REPORT_PDF))
        assertTrue(ReportPackageTier.WITH_CMA.allowsExport(ExportKind.CMA_PDF))
        assertFalse(ReportPackageTier.WITH_CMA.allowsExport(ExportKind.EXCEL_WORKBOOK))

        assertTrue(ReportPackageTier.WITH_CMA_EXCEL.allowsExport(ExportKind.STANDARD_LOAN_REPORT_PDF))
        assertTrue(ReportPackageTier.WITH_CMA_EXCEL.allowsExport(ExportKind.PROJECT_REPORT_PDF))
        assertTrue(ReportPackageTier.WITH_CMA_EXCEL.allowsExport(ExportKind.CMA_PDF))
        assertTrue(ReportPackageTier.WITH_CMA_EXCEL.allowsExport(ExportKind.EXCEL_WORKBOOK))
        assertTrue(ReportPackageTier.WITH_CMA_EXCEL.allowsExport(ExportKind.AMORTIZATION_CSV))
        assertTrue(ReportPackageTier.WITH_CMA_EXCEL.allowsExport(ExportKind.FINANCIAL_PROJECTIONS_CSV))
        assertFalse(ReportPackageTier.WITH_CMA.allowsExport(ExportKind.AMORTIZATION_CSV))
        assertFalse(ReportPackageTier.WITH_CMA.allowsExport(ExportKind.FINANCIAL_PROJECTIONS_CSV))
    }

    @Test
    fun `materially different business or loan triggers new purchase while minor edits stay free`() {
        val lockedKey = ProjectInputSerializer.buildBusinessKey("Sharma Precision Works", "manufacturing")
        val lockedLoan = 10_00_000.0

        // Minor edit to same business name & 15% loan correction -> free regeneration allowed
        assertFalse(
            ProjectInputSerializer.isMateriallyDifferentApplication(
                lockedBusinessKey = lockedKey,
                lockedLoanAmount = lockedLoan,
                currentBusinessName = "Sharma Precision Works Pvt Ltd",
                currentIndustryId = "manufacturing",
                currentLoanAmount = 11_50_000.0
            )
        )

        // Switching to a different business -> requires new purchase
        assertTrue(
            ProjectInputSerializer.isMateriallyDifferentApplication(
                lockedBusinessKey = lockedKey,
                lockedLoanAmount = lockedLoan,
                currentBusinessName = "Patel Dairy Foods",
                currentIndustryId = "manufacturing",
                currentLoanAmount = 10_00_000.0
            )
        )

        // Switching industry -> requires new purchase
        assertTrue(
            ProjectInputSerializer.isMateriallyDifferentApplication(
                lockedBusinessKey = lockedKey,
                lockedLoanAmount = lockedLoan,
                currentBusinessName = "Sharma Precision Works",
                currentIndustryId = "bakery",
                currentLoanAmount = 10_00_000.0
            )
        )

        // Loan change > 25% -> requires new purchase
        assertTrue(
            ProjectInputSerializer.isMateriallyDifferentApplication(
                lockedBusinessKey = lockedKey,
                lockedLoanAmount = lockedLoan,
                currentBusinessName = "Sharma Precision Works",
                currentIndustryId = "manufacturing",
                currentLoanAmount = 14_00_000.0
            )
        )
    }

    @Test
    fun `pricing calculation applies admin prices, minimum 1000 floor, add-ons, and upgrade credit`() {
        val cfg = PricingConfig(
            basicReportPriceInr = 1200.0,
            reportWithCmaPriceInr = 1600.0,
            reportWithCmaExcelPriceInr = 2200.0
        )
        assertEquals(1200.0, cfg.calculatePayableInr(ReportPackageTier.BASIC, emptySet()), 0.01)
        assertEquals(1600.0, cfg.calculatePayableInr(ReportPackageTier.WITH_CMA, emptySet()), 0.01)
        // With Bank Branch Sanction Summary add-on (199 INR)
        assertEquals(1799.0, cfg.calculatePayableInr(ReportPackageTier.WITH_CMA, setOf("executive_pitch")), 0.01)
        // Upgrade from Basic (1200 paid) to Complete Bundle (2200) = 1000 difference
        assertEquals(1000.0, cfg.calculatePayableInr(ReportPackageTier.WITH_CMA_EXCEL, emptySet(), 1200.0), 0.01)

        // Minimum ₹1,000 floor enforced when lower prices are supplied
        val lowCfg = PricingConfig(basicReportPriceInr = 350.0, reportWithCmaPriceInr = 700.0, reportWithCmaExcelPriceInr = 999.0)
        assertEquals(1000.0, lowCfg.calculatePayableInr(ReportPackageTier.BASIC, emptySet()), 0.01)
        assertEquals(1000.0, lowCfg.calculatePayableInr(ReportPackageTier.WITH_CMA, emptySet()), 0.01)
        assertEquals(1000.0, lowCfg.calculatePayableInr(ReportPackageTier.WITH_CMA_EXCEL, emptySet()), 0.01)
    }

    @Test
    fun `ca certified add-on options are removed from defaults and filtered out of legacy configs`() {
        val defaultAddOns = PricingConfig.defaultAddOns()
        assertFalse(defaultAddOns.any { it.id == "ca_review" || it.name.contains("CA Cert", ignoreCase = true) })

        val legacyJson = """[{"id":"ca_review","name":"CA Certification Review Checklist","description":"Legacy","priceInr":249.0,"enabled":true},{"id":"subsidy_note","name":"PMEGP / MUDRA / CGTMSE Eligibility Note","description":"Scheme","priceInr":149.0,"enabled":true}]"""
        val legacyConfig = PricingConfig(addOnServicesJson = legacyJson)
        val parsed = legacyConfig.parseAddOns()
        assertEquals(1, parsed.size)
        assertEquals("subsidy_note", parsed.first().id)
        // Selecting deprecated ca_review adds 0 INR
        assertEquals(1000.0, legacyConfig.calculatePayableInr(ReportPackageTier.BASIC, setOf("ca_review")), 0.01)
    }

    @Test
    fun `sales report summary computes net revenue, refunds, and package breakdown`() {
        val orders = listOf(
            PaymentOrderRecord(
                orderId = "O1",
                industryName = "Manufacturing",
                reportPackage = ReportPackageTier.WITH_CMA_EXCEL.code,
                priceInr = 999.0,
                paymentStatus = PaymentStatus.VERIFIED_PAID.code
            ),
            PaymentOrderRecord(
                orderId = "O2",
                industryName = "Bakery",
                reportPackage = ReportPackageTier.BASIC.code,
                priceInr = 299.0,
                paymentStatus = PaymentStatus.VERIFIED_PAID.code
            ),
            PaymentOrderRecord(
                orderId = "O3",
                industryName = "Bakery",
                reportPackage = ReportPackageTier.WITH_CMA.code,
                priceInr = 599.0,
                paymentStatus = PaymentStatus.REFUNDED.code
            ),
            PaymentOrderRecord(
                orderId = "O4",
                industryName = "Dairy",
                reportPackage = ReportPackageTier.BASIC.code,
                priceInr = 299.0,
                paymentStatus = PaymentStatus.FAILED.code
            )
        )
        val summary = SalesReportSummary.compute(orders)
        assertEquals(4, summary.totalOrders)
        assertEquals(2, summary.paidOrders)
        assertEquals(1, summary.refundedOrders)
        assertEquals(1, summary.failedOrders)
        assertEquals(1298.0, summary.netRevenueInr, 0.01)
        assertEquals(599.0, summary.refundedAmountInr, 0.01)
        assertEquals(1897.0, summary.grossSalesInr, 0.01)
    }
}
