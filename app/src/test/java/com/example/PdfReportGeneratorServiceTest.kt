package com.example

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.pdf.PdfDocument
import androidx.test.core.app.ApplicationProvider
import com.example.data.IndustryTemplateLibrary
import com.example.engine.FinancialDefaultSetup
import com.example.engine.FinancialEngine
import com.example.engine.FinancialProjectionCalculator
import com.example.export.PdfDocumentType
import com.example.export.PdfReportGeneratorService
import com.example.model.ConsultantProfile
import com.example.model.LoanType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import java.io.ByteArrayOutputStream
import java.io.OutputStream

/**
 * Test-only Robolectric shadow for [PdfDocument] because native Skia PDF JNI is unavailable
 * on the local JVM. Delegates page drawing to a real Android [Canvas] backed by a [Bitmap]
 * so all layout, table pagination, vector chart, watermark, and paint code executes faithfully.
 */
@Implements(PdfDocument::class)
class TestShadowPdfDocument {
    private val finishedPages = mutableListOf<PdfDocument.PageInfo>()
    private var currentPage: PdfDocument.Page? = null
    private var closed = false

    @Implementation
    fun __constructor__() {
        closed = false
    }

    @Implementation
    fun startPage(pageInfo: PdfDocument.PageInfo): PdfDocument.Page {
        check(!closed) { "document is closed!" }
        check(currentPage == null) { "current page not finished" }
        val bitmap = Bitmap.createBitmap(
            pageInfo.pageWidth.coerceAtLeast(1),
            pageInfo.pageHeight.coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(bitmap)
        val ctor = PdfDocument.Page::class.java.getDeclaredConstructor(
            Canvas::class.java,
            PdfDocument.PageInfo::class.java
        )
        ctor.isAccessible = true
        val page = ctor.newInstance(canvas, pageInfo)
        currentPage = page
        return page
    }

    @Implementation
    fun finishPage(page: PdfDocument.Page) {
        check(!closed) { "document is closed!" }
        check(currentPage == page) { "invalid page" }
        finishedPages.add(page.info)
        currentPage = null
    }

    @Implementation
    fun getPages(): List<PdfDocument.PageInfo> = finishedPages.toList()

    @Implementation
    fun writeTo(out: OutputStream) {
        check(!closed) { "document is closed!" }
        check(currentPage == null) { "cannot write with unfinished page" }
        val header = "%PDF-1.4\n% Generated in Robolectric test (${finishedPages.size} pages)\n%%EOF\n"
        out.write(header.toByteArray(Charsets.UTF_8))
        out.flush()
    }

    @Implementation
    fun close() {
        closed = true
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], shadows = [TestShadowPdfDocument::class])
class PdfReportGeneratorServiceTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @org.junit.Before
    fun clearFileProviderCache() {
        val cacheField = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache")
        cacheField.isAccessible = true
        (cacheField.get(null) as? MutableMap<*, *>)?.clear()
    }

    @Test
    fun generatesShareableFullProjectReportPdfWithValidUriAndIntents() = runBlocking {
        val service = PdfReportGeneratorService(context)
        val input = FinancialDefaultSetup.createDefaultInput(
            industryId = "food_processing",
            loanAmountRequired = 15_00_000.0,
            loanType = LoanType.BOTH,
            applicantBusinessName = "Annapurna Agro Foods"
        )
        val report = FinancialEngine.generate(input)
        val consultant = ConsultantProfile(
            consultantName = "R. Sharma",
            firmName = "Sharma Financial Advisory",
            qualification = "Chartered Financial Consultant",
            phone = "+91-9876543210",
            email = "advisory@example.com"
        )

        val result = service.generateShareablePdf(
            documentType = PdfDocumentType.FULL_PROJECT_REPORT,
            report = report,
            checklist = IndustryTemplateLibrary.defaultSupportingDocuments(),
            consultant = consultant
        )

        assertTrue("PDF generation should succeed: ${result.exceptionOrNull()}", result.isSuccess)
        val doc = result.getOrThrow()
        assertTrue("Generated PDF file must exist", doc.file.exists())
        assertTrue("Generated PDF must be non-empty", doc.sizeBytes > 0L)
        assertTrue("Generated PDF must start with %PDF- header", doc.file.readText().startsWith("%PDF-"))
        assertTrue("Full project report should span multiple pages", doc.pageCount >= 4)
        assertEquals(PdfReportGeneratorService.PDF_MIME_TYPE, doc.mimeType)
        assertEquals("Annapurna_Agro_Foods_Premium_Project_Report_CMA.pdf", doc.fileName)
        assertEquals("content", doc.contentUri.scheme)

        val shareIntent = service.createShareIntent(doc)
        assertEquals(Intent.ACTION_CHOOSER, shareIntent.action)
        @Suppress("DEPRECATION")
        val targetIntent = shareIntent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertNotNull(targetIntent)
        assertEquals(Intent.ACTION_SEND, targetIntent?.action)
        assertEquals(PdfReportGeneratorService.PDF_MIME_TYPE, targetIntent?.type)
        assertTrue(
            "Share intent must grant read URI permission",
            ((targetIntent?.flags ?: 0) and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0
        )

        val viewIntent = service.createViewIntent(doc)
        assertEquals(Intent.ACTION_VIEW, viewIntent.action)
        assertEquals(doc.contentUri, viewIntent.data)
        assertEquals(PdfReportGeneratorService.PDF_MIME_TYPE, viewIntent.type)
    }

    @Test
    fun generatesShareablePdfDirectlyFromCoreFinancialProjection() = runBlocking {
        val service = PdfReportGeneratorService(context)
        val projection = FinancialProjectionCalculator.calculate(
            input = FinancialDefaultSetup.defaultNewProject().copy(
                applicantBusinessName = "Shree Ganesh Precision Works"
            )
        )

        val result = service.generateFromProjection(
            projection = projection,
            consultant = ConsultantProfile(firmName = "LoanReport Advisory")
        )

        assertTrue("Projection PDF generation should succeed: ${result.exceptionOrNull()}", result.isSuccess)
        val doc = result.getOrThrow()
        assertTrue(doc.file.exists())
        assertTrue(doc.sizeBytes > 0L)
        assertTrue(doc.file.readText().startsWith("%PDF-"))
        assertTrue("Projection summary should have cover + financial schedule pages", doc.pageCount >= 2)
        assertEquals("Shree_Ganesh_Precision_Works_Financial_Projections.pdf", doc.fileName)
        assertEquals("content", doc.contentUri.scheme)
    }

    @Test
    fun generatesCmaPdfAndSupportsStreamingWithWatermark() = runBlocking {
        val service = PdfReportGeneratorService(context)
        val report = FinancialEngine.generate(
            FinancialDefaultSetup.createDefaultInput(
                industryId = "trading",
                loanAmountRequired = 6_00_000.0,
                loanType = LoanType.OD_CC,
                applicantBusinessName = "Mahalaxmi Traders"
            )
        )

        val cmaDoc = service.generateShareablePdf(
            documentType = PdfDocumentType.CMA_ANALYSIS,
            report = report
        ).getOrThrow()
        assertTrue(cmaDoc.file.exists())
        assertTrue(cmaDoc.pageCount >= 2)
        assertEquals("Mahalaxmi_Traders_CMA_Analytics_Report.pdf", cmaDoc.fileName)

        val baos = ByteArrayOutputStream()
        val streamedPages = service.generateToOutputStream(
            documentType = PdfDocumentType.FULL_PROJECT_REPORT,
            report = report,
            outputStream = baos,
            watermarkText = "PREVIEW – PAYMENT REQUIRED"
        ).getOrThrow()
        assertTrue(streamedPages >= 4)
        assertTrue("Streamed PDF bytes must be non-empty", baos.size() > 0)
        assertTrue(baos.toString(Charsets.UTF_8.name()).startsWith("%PDF-"))
    }

    @Test
    fun exportsGatheredProjectDataWithCustomAnnualRevenueAndCmaAnalytics() = runBlocking {
        val service = PdfReportGeneratorService(context)
        val input = FinancialDefaultSetup.createDefaultInput(
            industryId = "manufacturing",
            loanAmountRequired = 25_00_000.0,
            loanType = LoanType.BOTH,
            applicantBusinessName = "Apex Metal Fabricators"
        ).copy(
            estimatedYear1SalesOverride = 95_00_000.0
        )
        val report = FinancialEngine.generate(input)
        assertEquals(95_00_000.0, report.pnlYears.first().grossSales, 1.0)

        val cmaDoc = service.generateShareablePdf(
            documentType = PdfDocumentType.CMA_ANALYSIS,
            report = report
        ).getOrThrow()
        assertTrue(cmaDoc.file.exists())
        assertTrue("CMA Analytics PDF should include dashboard + CMA schedules", cmaDoc.pageCount >= 3)
        assertEquals("Apex_Metal_Fabricators_CMA_Analytics_Report.pdf", cmaDoc.fileName)

        val shareIntent = service.createShareIntent(cmaDoc)
        @Suppress("DEPRECATION")
        val targetIntent = shareIntent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        val body = targetIntent?.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        assertTrue("Share message should carry Project Report Pro branding", body.contains("Project Report Pro"))
    }

    @Test
    fun coverPageAndApplicantDetailsSerializeAndExportIntoPdf() = runBlocking {
        val service = PdfReportGeneratorService(context)
        val enrichedInput = FinancialDefaultSetup.createDefaultInput(
            industryId = "bakery",
            loanAmountRequired = 8_00_000.0,
            loanType = LoanType.TERM_LOAN,
            applicantBusinessName = "Golden Crust Bakery"
        ).copy(
            reportTitle = "PMMY Mudra Loan DPR",
            submittedToBank = "State Bank of India",
            bankBranchName = "SME Main Branch, Pune",
            loanSchemeName = "PMMY Mudra",
            projectLocation = "Pune, Maharashtra",
            reportPreparedDate = "04 Dec 2026",
            proprietorName = "Rajesh Sharma",
            constitution = "Proprietorship",
            businessStage = "New Enterprise",
            promoterQualification = "B.Com • 5 Years Bakery Experience",
            mobileNumber = "+91 98765 43210",
            emailAddress = "goldencrust@example.in",
            businessAddress = "Plot 12, MIDC Bhosari, Pune",
            panNumber = "ABCDE1234F",
            gstNumber = "27ABCDE1234F1Z5",
            udyamNumber = "UDYAM-MH-26-0012345"
        )

        val json = com.example.billing.ProjectInputSerializer.serialize(
            input = enrichedInput,
            sectionOverrides = emptyMap(),
            checklist = IndustryTemplateLibrary.defaultSupportingDocuments()
        )
        val restored = com.example.billing.ProjectInputSerializer.deserialize(json)
        assertNotNull(restored)
        assertEquals("PMMY Mudra Loan DPR", restored?.input?.reportTitle)
        assertEquals("State Bank of India", restored?.input?.submittedToBank)
        assertEquals("SME Main Branch, Pune", restored?.input?.bankBranchName)
        assertEquals("PMMY Mudra", restored?.input?.loanSchemeName)
        assertEquals("UDYAM-MH-26-0012345", restored?.input?.udyamNumber)

        val report = FinancialEngine.generate(restored!!.input)
        assertEquals("04 Dec 2026", report.generatedDateLabel)
        val coverSection = report.defaultSections.first { it.id == "cover" }
        val applicantSection = report.defaultSections.first { it.id == "applicant" }
        assertTrue(coverSection.narrative.contains("State Bank of India"))
        assertTrue(coverSection.narrative.contains("PMMY Mudra"))
        assertTrue(applicantSection.narrative.contains("Rajesh Sharma"))
        assertTrue(applicantSection.narrative.contains("UDYAM-MH-26-0012345"))

        val pdfDoc = service.generateShareablePdf(
            documentType = PdfDocumentType.FULL_PROJECT_REPORT,
            report = report,
            checklist = IndustryTemplateLibrary.defaultSupportingDocuments()
        ).getOrThrow()
        assertTrue(pdfDoc.file.exists())
        assertTrue(pdfDoc.pageCount >= 4)
    }

    @Test
    fun enrichedSevenYearProjectReportWithQuotationsAndAnalyticsExportsAllPdfTypes() = runBlocking {
        val service = PdfReportGeneratorService(context)
        val input = FinancialDefaultSetup.createDefaultInput(
            industryId = "manufacturing",
            loanAmountRequired = 16_00_000.0,
            loanType = LoanType.TERM_LOAN,
            applicantBusinessName = "Bharat Precision Engineering Works Pvt. Ltd. — Unit II"
        ).copy(
            loanTenureYears = 7,
            moratoriumMonths = 6,
            machineryCostOverride = 20_00_000.0,
            machineryQuotations = listOf(
                com.example.model.MachineryQuotation(
                    id = "MQ_1",
                    fileName = "CNC_Lathe_Quote.pdf",
                    localFilePath = "",
                    mimeType = "application/pdf",
                    fileSizeBytes = 245_000L,
                    vendorName = "Lakshmi Machine Works",
                    quotedAmount = 12_50_000.0
                ),
                com.example.model.MachineryQuotation(
                    id = "MQ_2",
                    fileName = "Hydraulic_Press_Quote.jpg",
                    localFilePath = "",
                    mimeType = "image/jpeg",
                    fileSizeBytes = 120_000L,
                    vendorName = "Pune Hydraulics",
                    quotedAmount = 7_50_000.0
                )
            )
        )
        val report = FinancialEngine.generate(input)
        assertEquals(7, report.projectionYears)

        // Full 22-section DPR with TOC, Break-Even chart, CF-DSCR, Sensitivity, and Quotations
        val fullDoc = service.generateShareablePdf(
            documentType = PdfDocumentType.FULL_PROJECT_REPORT,
            report = report,
            checklist = IndustryTemplateLibrary.defaultSupportingDocuments()
        ).getOrThrow()
        assertTrue(fullDoc.file.exists())
        assertTrue("Enriched 7-year report with analytics should span at least 6 pages", fullDoc.pageCount >= 6)
        assertTrue(fullDoc.file.readText().startsWith("%PDF-"))

        // Dedicated CMA Analytics PDF (with CF-DSCR & Sensitivity Stress Test)
        val cmaDoc = service.generateShareablePdf(
            documentType = PdfDocumentType.CMA_ANALYSIS,
            report = report
        ).getOrThrow()
        assertTrue(cmaDoc.file.exists())
        assertTrue("Enriched CMA PDF should span at least 4 pages", cmaDoc.pageCount >= 4)

        // Executive Financial Projections Summary PDF
        val summaryDoc = service.generateShareablePdf(
            documentType = PdfDocumentType.FINANCIAL_PROJECTION_SUMMARY,
            report = report
        ).getOrThrow()
        assertTrue(summaryDoc.file.exists())
        assertTrue(summaryDoc.pageCount >= 2)
        assertTrue(summaryDoc.fileName.endsWith("_Financial_Projections.pdf"))

        // Standard Bank Loan Project Report (Report Type 1 — Free, no CMA data)
        val standardDoc = service.generateShareablePdf(
            documentType = PdfDocumentType.STANDARD_LOAN_REPORT,
            report = report
        ).getOrThrow()
        assertTrue(standardDoc.file.exists())
        assertTrue("Standard 7-year bank loan report should span at least 4 pages", standardDoc.pageCount >= 4)
        assertTrue(standardDoc.file.readText().startsWith("%PDF-"))
        assertTrue(standardDoc.fileName.endsWith("_Standard_Loan_Report.pdf"))

        // Private watermarked preview file + immediate cleanup
        val preview = service.generateWatermarkedPreviewFile(
            documentType = PdfDocumentType.FULL_PROJECT_REPORT,
            report = report
        ).getOrThrow()
        assertTrue(preview.file.exists())
        assertTrue(preview.pageCount >= 6)
        service.clearPrivatePreviewFiles()
        assertTrue("Private watermarked preview file must be deleted on close", !preview.file.exists())
    }

    @Test
    fun compactTwelveSectionPdfSupportsSubsidyHistoricalsAssetsAndSectionToggles() = runBlocking {
        val service = PdfReportGeneratorService(context)
        val fullInput = FinancialDefaultSetup.createDefaultInput(
            industryId = "food_processing",
            loanAmountRequired = 15_00_000.0,
            loanType = LoanType.BOTH,
            applicantBusinessName = "Sahyadri Spice Mill"
        ).copy(
            loanSchemeName = "PMEGP",
            promoterContributionPct = 5.0,
            subsidyConfig = com.example.model.SubsidyConfig(
                scheme = com.example.model.SubsidySchemeType.PMEGP,
                category = com.example.model.SubsidyBeneficiaryCategory.SPECIAL_RURAL
            ),
            includeHistoricalYears = true,
            productPricingItems = listOf(
                com.example.model.ProductPricingItem("p1", "Turmeric Powder", "Kg", 15_000.0, 75.0, 260.0),
                com.example.model.ProductPricingItem("p2", "Chilli Powder", "Kg", 12_000.0, 75.0, 310.0)
            ),
            customFixedAssets = listOf(
                com.example.model.FixedAssetItem("a1", "Processing Shed", "Building / Civil", 4_00_000.0, 10.0),
                com.example.model.FixedAssetItem("a2", "Pulverizer Line", "Plant & Machinery", 9_00_000.0, 15.0),
                com.example.model.FixedAssetItem("a3", "Billing PC & Printer", "Computers & IT", 80_000.0, 40.0)
            )
        )
        val fullReport = FinancialEngine.generate(fullInput)
        val fullDoc = service.generateShareablePdf(
            documentType = PdfDocumentType.FULL_PROJECT_REPORT,
            report = fullReport
        ).getOrThrow()
        assertTrue("Compact DPR should span >= 5 pages", fullDoc.pageCount >= 5)

        val trimmedInput = fullInput.copy(
            disabledPdfSections = setOf(
                "applicant_profile",
                "business_market",
                "assets_machinery",
                "sales_wc_norms",
                "cma_schedules",
                "viability_disclaimer"
            )
        )
        val trimmedReport = FinancialEngine.generate(trimmedInput)
        val trimmedDoc = service.generateShareablePdf(
            documentType = PdfDocumentType.FULL_PROJECT_REPORT,
            report = trimmedReport
        ).getOrThrow()
        assertTrue(
            "Disabling 6 optional sections must reduce PDF page count (full=${fullDoc.pageCount}, trimmed=${trimmedDoc.pageCount})",
            trimmedDoc.pageCount < fullDoc.pageCount
        )

        // Verify JSON serialization round-trip of all new banking fields
        val withHistOverrides = trimmedInput.copy(
            historicalYearOverrides = com.example.engine.HistoricalDataBuilder.buildDefaultHistoricalInputs(fullReport)
        )
        val json = com.example.billing.ProjectInputSerializer.serialize(
            input = withHistOverrides,
            sectionOverrides = emptyMap(),
            checklist = IndustryTemplateLibrary.defaultSupportingDocuments()
        )
        val restored = com.example.billing.ProjectInputSerializer.deserialize(json)
        assertNotNull(restored)
        assertEquals(com.example.model.SubsidySchemeType.PMEGP, restored!!.input.subsidyConfig.scheme)
        assertEquals(com.example.model.SubsidyBeneficiaryCategory.SPECIAL_RURAL, restored.input.subsidyConfig.category)
        assertTrue(restored.input.includeHistoricalYears)
        assertEquals(2, restored.input.historicalYearOverrides.size)
        assertEquals(2, restored.input.productPricingItems.size)
        assertEquals(3, restored.input.customFixedAssets.size)
        assertEquals(trimmedInput.disabledPdfSections, restored.input.disabledPdfSections)
    }

    @Test
    fun schemeSpecificCoverThemesResolveAccuratelyAndRenderPdfs() = runBlocking {
        val shishu = com.example.export.PdfReportWriter.resolveSchemeCoverTheme("PMMY Mudra", 40_000.0)
        assertEquals("MUDRA", shishu.schemeId)
        assertTrue(shishu.schemeRibbonText.contains("SHISHU"))

        val kishore = com.example.export.PdfReportWriter.resolveSchemeCoverTheme("PMMY Mudra", 3_50_000.0)
        assertEquals("MUDRA", kishore.schemeId)
        assertTrue(kishore.schemeRibbonText.contains("KISHORE"))

        val tarun = com.example.export.PdfReportWriter.resolveSchemeCoverTheme("Mudra Loan", 12_00_000.0)
        assertEquals("MUDRA", tarun.schemeId)
        assertTrue(tarun.schemeRibbonText.contains("TARUN (₹5L – ₹20L)"))

        val tarunPlus = com.example.export.PdfReportWriter.resolveSchemeCoverTheme("PMMY Mudra", 25_00_000.0)
        assertEquals("MUDRA", tarunPlus.schemeId)
        assertTrue(tarunPlus.schemeRibbonText.contains("TARUN PLUS"))

        val pmegp = com.example.export.PdfReportWriter.resolveSchemeCoverTheme("PMEGP", 10_00_000.0)
        assertEquals("PMEGP", pmegp.schemeId)
        assertTrue(pmegp.schemeRibbonText.contains("PMEGP"))

        val cmegp = com.example.export.PdfReportWriter.resolveSchemeCoverTheme("CMEGP", 8_00_000.0)
        assertEquals("CMEGP", cmegp.schemeId)
        assertTrue(cmegp.schemeRibbonText.contains("CMEGP"))

        val cgtmse = com.example.export.PdfReportWriter.resolveSchemeCoverTheme("CGTMSE", 20_00_000.0)
        assertEquals("CGTMSE", cgtmse.schemeId)
        assertTrue(cgtmse.schemeRibbonText.contains("CGTMSE"))

        val standUp = com.example.export.PdfReportWriter.resolveSchemeCoverTheme("Stand-Up India", 15_00_000.0)
        assertEquals("STANDUP_INDIA", standUp.schemeId)
        assertTrue(standUp.schemeRibbonText.contains("STAND-UP INDIA"))

        val msme = com.example.export.PdfReportWriter.resolveSchemeCoverTheme("MSME General", 10_00_000.0)
        assertEquals("MSME", msme.schemeId)
        assertTrue(msme.schemeRibbonText.contains("MSME"))

        // Render Mudra and PMEGP Standard Loan PDFs end-to-end
        val service = PdfReportGeneratorService(context)
        val mudraInput = FinancialDefaultSetup.createDefaultInput(
            industryId = "bakery",
            loanAmountRequired = 4_50_000.0,
            loanType = LoanType.TERM_LOAN,
            applicantBusinessName = "Saraswati Bakery Works"
        ).copy(loanSchemeName = "PMMY Mudra")
        val mudraDoc = service.generateShareablePdf(
            documentType = PdfDocumentType.STANDARD_LOAN_REPORT,
            report = FinancialEngine.generate(mudraInput)
        ).getOrThrow()
        assertTrue(mudraDoc.file.exists())
        assertTrue(mudraDoc.pageCount >= 4)

        val pmegpInput = FinancialDefaultSetup.createDefaultInput(
            industryId = "food_processing",
            loanAmountRequired = 12_00_000.0,
            loanType = LoanType.BOTH,
            applicantBusinessName = "Deccan Agro Spices"
        ).copy(loanSchemeName = "PMEGP")
        val pmegpDoc = service.generateShareablePdf(
            documentType = PdfDocumentType.STANDARD_LOAN_REPORT,
            report = FinancialEngine.generate(pmegpInput)
        ).getOrThrow()
        assertTrue(pmegpDoc.file.exists())
        assertTrue(pmegpDoc.pageCount >= 4)
    }

    @Test
    fun installedCapacityUtilizationRemovedFromReportsAndDscrChartClassifiesThresholds() = runBlocking {
        val input = FinancialDefaultSetup.createDefaultInput(
            industryId = "food_processing",
            loanAmountRequired = 15_00_000.0,
            loanType = LoanType.BOTH,
            applicantBusinessName = "Narmada Food Craft"
        )
        val report = FinancialEngine.generate(input)

        // 1. Verify Installed Capacity Utilization is absent from P&L, CMA Form II, and CSV reports
        val detailedPnl = com.example.engine.DetailedPnLBuilder.build(report)
        assertTrue(
            "Detailed P&L must not contain Installed Capacity Utilization",
            detailedPnl.rows.none { it.label.contains("Capacity Utilization", ignoreCase = true) }
        )

        val cmaBundle = com.example.engine.DetailedCmaBuilder.build(report)
        assertTrue(
            "CMA Form II must not contain Installed Capacity Utilization",
            cmaBundle.form2OperatingStatement.rows.none { it.label.contains("Capacity Utilization", ignoreCase = true) }
        )

        val csvBaos = ByteArrayOutputStream()
        com.example.export.CsvScheduleExporter.exportFinancialProjectionsCsv(
            report = report,
            consultant = ConsultantProfile(firmName = "Advisory"),
            outputStream = csvBaos
        )
        val csvText = csvBaos.toString(Charsets.UTF_8.name())
        assertTrue(
            "Financial Projections CSV must not contain Installed Capacity Utilization",
            !csvText.contains("Installed Capacity Utilization", ignoreCase = true)
        )

        // 2. Verify 5-Year DSCR interactive chart data points & threshold tiers
        val dscrPoints = com.example.ui.components.buildFiveYearDscrPoints(report)
        assertEquals(5, dscrPoints.size)
        dscrPoints.forEachIndexed { idx, pt ->
            assertEquals(idx + 1, pt.year)
            assertTrue("DSCR must be positive", pt.dscr > 0.0)
            val expectedTier = when {
                pt.dscr >= com.example.engine.CmaRatioBenchmarks.MIN_DSCR_IDEAL -> com.example.ui.components.DscrEligibilityTier.BANKABLE
                pt.dscr >= com.example.engine.CmaRatioBenchmarks.MIN_DSCR_FLOOR -> com.example.ui.components.DscrEligibilityTier.BORDERLINE
                else -> com.example.ui.components.DscrEligibilityTier.BELOW_NORM
            }
            assertEquals(expectedTier, pt.tier)
        }

        // 3. Verify OD/CC-only proposal gracefully falls back to 5-year Cash-Flow DSCR points
        val odReport = FinancialEngine.generate(
            FinancialDefaultSetup.createDefaultInput(
                industryId = "trading",
                loanAmountRequired = 6_00_000.0,
                loanType = LoanType.OD_CC,
                applicantBusinessName = "Shakti Traders"
            )
        )
        val odPoints = com.example.ui.components.buildFiveYearDscrPoints(odReport)
        assertEquals(5, odPoints.size)
        assertTrue(odPoints.all { it.isCashFlowFallback && it.dscr > 0.0 })

        // 4. Verify Premium Report PDF renders cleanly with dual-threshold DSCR bar chart
        val service = PdfReportGeneratorService(context)
        val premiumDoc = service.generateShareablePdf(
            documentType = PdfDocumentType.FULL_PROJECT_REPORT,
            report = report
        ).getOrThrow()
        assertTrue(premiumDoc.file.exists())
        assertTrue(premiumDoc.pageCount >= 4)
    }

    @Test
    fun breakEvenTableDataBuildsCvpCalculationAndPercentageBreakdownRows() {
        val report = FinancialEngine.generate(
            FinancialDefaultSetup.createDefaultInput(
                industryId = "manufacturing",
                loanAmountRequired = 12_00_000.0,
                loanType = LoanType.TERM_LOAN,
                applicantBusinessName = "Surya Precision Components"
            )
        )
        val bep = com.example.engine.BreakEvenCalculator.calculate(report)
        val table = com.example.ui.components.buildBreakEvenTableData(bep)

        // Header: Label + 5 projection years + Total/Avg column = 7 columns
        assertEquals(7, table.headers.size)
        assertEquals("5Y Total / Avg", table.headers.last())

        // Both CVP calculation section and Percentage Breakdown section must be present
        assertTrue(table.sectionHeaderRows.size == 2)
        assertTrue(table.rows.any { it.first().contains("Break-Even Sales (₹)") })
        assertTrue(table.rows.any { it.first().contains("Contribution Margin / P/V Ratio (%)") })
        assertTrue(table.rows.any { it.first().contains("Break-Even Point (% of Sales)") })
        assertTrue(table.rows.any { it.first().contains("Margin of Safety (% of Sales)") })

        // Every row must align exactly to header column count
        assertTrue(table.rows.all { it.size == table.headers.size })

        // Verify mathematical identities across all 5 years
        bep.yearlyBreakdown.forEach { yr ->
            assertEquals(100.0, yr.variableCostPct + yr.contributionMarginPct, 0.05)
            assertEquals(100.0, yr.breakEvenPctOfSales + yr.marginOfSafetyPct, 0.05)
            assertEquals(yr.operatingFixedCosts + yr.depreciationAndInterest, yr.totalFixedCosts, 0.5)
        }
    }
}




