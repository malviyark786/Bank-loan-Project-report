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
        assertFalse(ReportPackageTier.NONE.allowsExport(ExportKind.PROJECT_REPORT_PDF))
        assertFalse(ReportPackageTier.NONE.allowsExport(ExportKind.CMA_PDF))
        assertFalse(ReportPackageTier.NONE.allowsExport(ExportKind.EXCEL_WORKBOOK))

        assertTrue(ReportPackageTier.BASIC.allowsExport(ExportKind.PROJECT_REPORT_PDF))
        assertFalse(ReportPackageTier.BASIC.allowsExport(ExportKind.CMA_PDF))
        assertFalse(ReportPackageTier.BASIC.allowsExport(ExportKind.EXCEL_WORKBOOK))

        assertTrue(ReportPackageTier.WITH_CMA.allowsExport(ExportKind.PROJECT_REPORT_PDF))
        assertTrue(ReportPackageTier.WITH_CMA.allowsExport(ExportKind.CMA_PDF))
        assertFalse(ReportPackageTier.WITH_CMA.allowsExport(ExportKind.EXCEL_WORKBOOK))

        assertTrue(ReportPackageTier.WITH_CMA_EXCEL.allowsExport(ExportKind.PROJECT_REPORT_PDF))
        assertTrue(ReportPackageTier.WITH_CMA_EXCEL.allowsExport(ExportKind.CMA_PDF))
        assertTrue(ReportPackageTier.WITH_CMA_EXCEL.allowsExport(ExportKind.EXCEL_WORKBOOK))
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
    fun `pricing calculation applies admin prices, add-ons, and upgrade credit`() {
        val cfg = PricingConfig(
            basicReportPriceInr = 350.0,
            reportWithCmaPriceInr = 700.0,
            reportWithCmaExcelPriceInr = 1200.0
        )
        assertEquals(350.0, cfg.calculatePayableInr(ReportPackageTier.BASIC, emptySet()), 0.01)
        assertEquals(700.0, cfg.calculatePayableInr(ReportPackageTier.WITH_CMA, emptySet()), 0.01)
        // With CA review add-on (249 INR)
        assertEquals(949.0, cfg.calculatePayableInr(ReportPackageTier.WITH_CMA, setOf("ca_review")), 0.01)
        // Upgrade from Basic (350 paid) to Complete Bundle (1200) = 850 difference
        assertEquals(850.0, cfg.calculatePayableInr(ReportPackageTier.WITH_CMA_EXCEL, emptySet(), 350.0), 0.01)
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
