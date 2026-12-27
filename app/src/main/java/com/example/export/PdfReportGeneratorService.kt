package com.example.export

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import com.example.engine.CoreFinancialProjection
import com.example.engine.DetailedCmaBuilder
import com.example.engine.FormatUtils
import com.example.model.ChecklistItem
import com.example.model.ConsultantProfile
import com.example.model.LoanType
import com.example.model.ProjectReportOutput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class PdfDocumentType(
    val displayTitle: String,
    val fileSuffix: String
) {
    STANDARD_LOAN_REPORT("Standard Bank Loan Project Report", "Standard_Loan_Report"),
    FULL_PROJECT_REPORT("Premium Project Report + CMA & Analytics", "Premium_Project_Report_CMA"),
    CMA_ANALYSIS("CMA Dashboard Analytics & Data PDF", "CMA_Analytics_Report"),
    FINANCIAL_PROJECTION_SUMMARY("Financial Projections Summary PDF", "Financial_Projections")
}

/**
 * Metadata and shareable handles for a generated bank loan report PDF document.
 */
data class GeneratedPdfDocument(
    val file: File,
    val contentUri: Uri,
    val fileName: String,
    val mimeType: String = PdfReportGeneratorService.PDF_MIME_TYPE,
    val documentType: PdfDocumentType,
    val pageCount: Int,
    val sizeBytes: Long,
    val generatedAtMillis: Long = System.currentTimeMillis(),
    val savedLocationLabel: String = "Ready to open or share"
) {
    val formattedSize: String
        get() = when {
            sizeBytes >= 1_048_576L -> String.format(Locale.US, "%.2f MB", sizeBytes / 1_048_576.0)
            sizeBytes >= 1_024L -> String.format(Locale.US, "%.1f KB", sizeBytes / 1_024.0)
            else -> "$sizeBytes B"
        }
}

/**
 * Private in-app preview handle for a watermarked PDF.
 * Stored in an isolated cache directory and never exposed via FileProvider or share intents.
 */
data class WatermarkedPreviewDocument(
    val file: File,
    val documentType: PdfDocumentType,
    val pageCount: Int,
    val firstPageBitmap: Bitmap? = null
)

/**
 * Dedicated Android PDF Generator Service for LoanReport Pro.
 *
 * Accepts either calculated [CoreFinancialProjection] data or full [ProjectReportOutput]
 * and formats it into a bank-ready, A4 paginated, shareable PDF document with:
 * - Executive Cover Page, KPI highlights, and Consultant branding/signature
 * - Visual 5-Year Revenue vs. PAT Chart
 * - Project Cost, Means of Finance, P&L, Opening & 5-Year Balance Sheet, Cash Flow, and Loan Schedule
 * - Optional CMA 1–6 schedules and 22-section narratives
 * - Safe FileProvider URI generation, cache pruning, and Android Share/View Intent builders
 */
class PdfReportGeneratorService(
    private val context: Context
) {
    companion object {
        const val PDF_MIME_TYPE = "application/pdf"
        const val PREVIEW_WATERMARK_TEXT = "WATERMARKED PREVIEW  •  PAY TO DOWNLOAD"
        private const val EXPORTS_DIR_NAME = "exports"
        private const val PRIVATE_PREVIEW_DIR_NAME = "secure_preview"
        private const val MAX_CACHED_FILES = 12
        private const val STALE_FILE_AGE_MS = 24L * 60L * 60L * 1000L
    }

    fun buildFileName(
        businessName: String,
        industryName: String,
        documentType: PdfDocumentType
    ): String {
        val base = FormatUtils.sanitizeFileName(businessName.ifBlank { industryName })
        return "${base}_${documentType.fileSuffix}.pdf"
    }

    /**
     * Streams a formatted banking PDF directly to a Storage Access Framework (SAF) [OutputStream].
     * Returns the generated page count wrapped in [Result].
     */
    suspend fun generateToOutputStream(
        documentType: PdfDocumentType,
        report: ProjectReportOutput,
        outputStream: OutputStream,
        sectionOverrides: Map<String, String> = emptyMap(),
        checklist: List<ChecklistItem> = emptyList(),
        consultant: ConsultantProfile = ConsultantProfile(),
        watermarkText: String? = null
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            BufferedOutputStream(outputStream, 64 * 1024).use { os ->
                renderReportToStream(
                    documentType = documentType,
                    report = report,
                    sectionOverrides = sectionOverrides,
                    checklist = checklist,
                    consultant = consultant,
                    outputStream = os,
                    watermarkText = watermarkText
                )
            }
        }
    }

    /**
     * Generates a cached, shareable PDF document from full [ProjectReportOutput]
     * and returns a [GeneratedPdfDocument] ready for sharing or viewing via FileProvider.
     */
    suspend fun generateShareablePdf(
        documentType: PdfDocumentType,
        report: ProjectReportOutput,
        sectionOverrides: Map<String, String> = emptyMap(),
        checklist: List<ChecklistItem> = emptyList(),
        consultant: ConsultantProfile = ConsultantProfile(),
        watermarkText: String? = null
    ): Result<GeneratedPdfDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val exportDir = prepareExportsDirectory()
            val fileName = buildFileName(
                businessName = report.input.applicantBusinessName,
                industryName = report.template.name,
                documentType = documentType
            )
            val outFile = File(exportDir, fileName)
            val pageCount = BufferedOutputStream(FileOutputStream(outFile), 64 * 1024).use { os ->
                renderReportToStream(
                    documentType = documentType,
                    report = report,
                    sectionOverrides = sectionOverrides,
                    checklist = checklist,
                    consultant = consultant,
                    outputStream = os,
                    watermarkText = watermarkText
                )
            }
            verifyAndPackageDocument(outFile, fileName, documentType, pageCount)
        }
    }

    /**
     * Returns true on Android 10 (API 29) and above where zero-permission MediaStore.Downloads
     * allows one-tap saving directly into the public Downloads/LoanReportPro directory.
     */
    fun supportsDirectDownloadsFolder(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    /**
     * Generates a professional, clean PDF and saves it directly into the device's
     * Downloads/LoanReportPro folder via zero-permission MediaStore.Downloads (API 29+).
     * Also retains a cached FileProvider handle so Open/Share work seamlessly.
     */
    suspend fun saveToDeviceDownloads(
        documentType: PdfDocumentType,
        report: ProjectReportOutput,
        sectionOverrides: Map<String, String> = emptyMap(),
        checklist: List<ChecklistItem> = emptyList(),
        consultant: ConsultantProfile = ConsultantProfile(),
        watermarkText: String? = null
    ): Result<GeneratedPdfDocument> = withContext(Dispatchers.IO) {
        runCatching {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                throw IllegalStateException(
                    "Direct Downloads folder requires Android 10 or higher; use Save As."
                )
            }
            val exportDir = prepareExportsDirectory()
            val fileName = buildFileName(
                businessName = report.input.applicantBusinessName,
                industryName = report.template.name,
                documentType = documentType
            )
            // Render once into local cache file so we verify non-empty output before inserting into MediaStore
            val cacheFile = File(exportDir, fileName)
            val pageCount = BufferedOutputStream(FileOutputStream(cacheFile), 64 * 1024).use { os ->
                renderReportToStream(
                    documentType = documentType,
                    report = report,
                    sectionOverrides = sectionOverrides,
                    checklist = checklist,
                    consultant = consultant,
                    outputStream = os,
                    watermarkText = watermarkText
                )
            }
            check(cacheFile.exists() && cacheFile.length() > 0L) {
                "Generated PDF file is empty or could not be written."
            }

            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, PDF_MIME_TYPE)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/LoanReportPro")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val downloadsUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Unable to create file in Downloads folder.")

            try {
                resolver.openOutputStream(downloadsUri)?.use { destOs ->
                    cacheFile.inputStream().use { srcIs -> srcIs.copyTo(destOs) }
                } ?: throw IllegalStateException("Unable to open output stream for Downloads file.")

                val publishValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(downloadsUri, publishValues, null, null)
            } catch (err: Exception) {
                runCatching { resolver.delete(downloadsUri, null, null) }
                throw err
            }

            GeneratedPdfDocument(
                file = cacheFile,
                contentUri = downloadsUri,
                fileName = fileName,
                mimeType = PDF_MIME_TYPE,
                documentType = documentType,
                pageCount = pageCount,
                sizeBytes = cacheFile.length(),
                savedLocationLabel = "Saved to Downloads/LoanReportPro"
            )
        }
    }

    /**
     * Generates a private, strictly in-app watermarked PDF for view-only inspection before payment.
     * Writes into an isolated cache directory that is never shared with external apps or FileProvider.
     */
    suspend fun generateWatermarkedPreviewFile(
        documentType: PdfDocumentType,
        report: ProjectReportOutput,
        sectionOverrides: Map<String, String> = emptyMap(),
        checklist: List<ChecklistItem> = emptyList(),
        consultant: ConsultantProfile = ConsultantProfile(),
        watermarkText: String = PREVIEW_WATERMARK_TEXT
    ): Result<WatermarkedPreviewDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val previewDir = File(context.cacheDir, PRIVATE_PREVIEW_DIR_NAME).apply { mkdirs() }
            // Delete only older preview files for this same documentType so switching between
            // Project Report, CMA Analytics, and Executive Summary stays cached & instant.
            val docPrefix = "preview_${documentType.fileSuffix}_"
            previewDir.listFiles()?.forEach { f ->
                if (f.name.startsWith(docPrefix)) runCatching { f.delete() }
            }

            val outFile = File(previewDir, "${docPrefix}${System.currentTimeMillis()}.pdf")
            val pageCount = BufferedOutputStream(FileOutputStream(outFile), 64 * 1024).use { os ->
                renderReportToStream(
                    documentType = documentType,
                    report = report,
                    sectionOverrides = sectionOverrides,
                    checklist = checklist,
                    consultant = consultant,
                    outputStream = os,
                    watermarkText = watermarkText
                )
            }
            if (!outFile.exists() || outFile.length() <= 0L) {
                throw IllegalStateException("Generated preview PDF is empty.")
            }
            val firstPageBitmap = renderFirstPagePreviewBitmap(outFile)
            WatermarkedPreviewDocument(
                file = outFile,
                documentType = documentType,
                pageCount = pageCount,
                firstPageBitmap = firstPageBitmap
            )
        }
    }

    /**
     * Pre-renders Page 0 at exact 1:1 A4 resolution (RGB_565) off the main thread so the
     * in-app preview dialog displays the cover page on its very first frame with zero secondary spinner.
     */
    private fun renderFirstPagePreviewBitmap(pdfFile: File): Bitmap? = runCatching {
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (renderer.pageCount <= 0) return@runCatching null
                renderer.openPage(0).use { page ->
                    val targetWidth = 480
                    val targetHeight = (page.height * (targetWidth.toFloat() / page.width.toFloat()))
                        .toInt()
                        .coerceAtLeast(1)
                    val bmp = createBitmap(targetWidth, targetHeight, Bitmap.Config.RGB_565)
                    Canvas(bmp).drawColor(AndroidColor.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }
        }
    }.getOrNull()

    /**
     * Immediately deletes all private watermarked preview PDF files from app cache.
     */
    fun clearPrivatePreviewFiles() {
        runCatching {
            val previewDir = File(context.cacheDir, PRIVATE_PREVIEW_DIR_NAME)
            if (previewDir.exists()) {
                previewDir.listFiles()?.forEach { runCatching { it.delete() } }
            }
        }
    }

    /**
     * Generates a standalone, shareable Bank Loan Financial Projection PDF directly from
     * calculated [CoreFinancialProjection] data (P&L, Balance Sheet, Cash Flow, Debt Schedule).
     */
    suspend fun generateFromProjection(
        projection: CoreFinancialProjection,
        consultant: ConsultantProfile = ConsultantProfile(),
        dateLabel: String = FormatUtils.formatTodayDate(),
        watermarkText: String? = null
    ): Result<GeneratedPdfDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val exportDir = prepareExportsDirectory()
            val fileName = buildFileName(
                businessName = projection.input.applicantBusinessName,
                industryName = projection.template.name,
                documentType = PdfDocumentType.FINANCIAL_PROJECTION_SUMMARY
            )
            val outFile = File(exportDir, fileName)
            val pageCount = BufferedOutputStream(FileOutputStream(outFile), 64 * 1024).use { os ->
                writeProjectionSummaryPdf(
                    projection = projection,
                    consultant = consultant,
                    dateLabel = dateLabel,
                    outputStream = os,
                    watermarkText = watermarkText
                )
            }
            verifyAndPackageDocument(
                file = outFile,
                fileName = fileName,
                documentType = PdfDocumentType.FINANCIAL_PROJECTION_SUMMARY,
                pageCount = pageCount
            )
        }
    }

    /**
     * Formats [CoreFinancialProjection] directly into an A4 professional bank loan projection PDF.
     */
    fun writeProjectionSummaryPdf(
        projection: CoreFinancialProjection,
        consultant: ConsultantProfile = ConsultantProfile(),
        dateLabel: String = FormatUtils.formatTodayDate(),
        outputStream: OutputStream,
        watermarkText: String? = null
    ): Int {
        val input = projection.input
        val bizName = input.applicantBusinessName.ifBlank { "Proposed ${projection.template.name} Enterprise" }
        val writer = PdfReportWriter(
            headerTitle = "Bank Loan Financial Projections",
            applicantName = bizName,
            generatedDate = dateLabel,
            watermarkText = watermarkText
        )

        val mf = projection.meansOfFinance
        val pc = projection.projectCost
        val facilitySummary = when (input.loanType) {
            LoanType.TERM_LOAN -> "Term Loan: ${FormatUtils.formatInr(mf.proposedTermLoan)} @ ${FormatUtils.formatPercent(projection.effectiveTermLoanRate, 2)} p.a. (${input.loanTenureYears} Yrs, ${input.moratoriumMonths}M Moratorium)"
            LoanType.OD_CC -> "OD/CC Limit: ${FormatUtils.formatInr(mf.proposedOdCcLimit)} @ ${FormatUtils.formatPercent(projection.effectiveOdRate, 2)} p.a. (Assumed Utilization: ${FormatUtils.formatPercent(input.odUtilizationPct, 0)} = ${FormatUtils.formatInr(mf.assumedOdCcUtilized)})"
            LoanType.BOTH -> "Term Loan: ${FormatUtils.formatInr(mf.proposedTermLoan)} @ ${FormatUtils.formatPercent(projection.effectiveTermLoanRate, 2)} p.a. + OD/CC Limit: ${FormatUtils.formatInr(mf.proposedOdCcLimit)} @ ${FormatUtils.formatPercent(projection.effectiveOdRate, 2)} p.a."
        }

        val yr1Pnl = projection.pnlYears.first()
        val yr5Pnl = projection.pnlYears.last()
        val kpis = listOf(
            "Total Project Cost" to FormatUtils.formatInr(pc.totalProjectCost),
            "Total Bank Loan" to FormatUtils.formatInr(mf.totalBankExposure),
            "Promoter Contribution" to "${FormatUtils.formatInr(mf.promoterContribution)} (${FormatUtils.formatPercent(mf.promoterContributionPct)})",
            "Year 1 Est. Sales" to FormatUtils.formatInr(yr1Pnl.grossSales),
            "Year ${projection.pnlYears.size} Est. Sales" to FormatUtils.formatInr(yr5Pnl.grossSales),
            "Year 1 Est. PAT" to FormatUtils.formatInr(yr1Pnl.profitAfterTax)
        )

        val submittedToText = listOf(input.submittedToBank, input.bankBranchName)
            .filter { it.isNotBlank() }
            .joinToString(" — ")
        writer.drawCoverPage(
            documentBadge = "Project Report Pro • Bank Project Reports | CMA Data | Financial Projections",
            mainTitle = input.reportTitle.ifBlank { "Financial Projection Report" },
            businessName = bizName,
            industryName = "${projection.template.name} (${projection.template.category})",
            facilitySummary = facilitySummary,
            kpis = kpis,
            consultant = consultant,
            submittedTo = submittedToText,
            loanScheme = input.loanSchemeName,
            location = input.projectLocation.ifBlank { input.businessAddress },
            proprietorName = input.proprietorName
        )

        writer.startNewPage(false)

        // 1. Project Cost & Means of Finance
        writer.drawSectionHeading(1, "Project Cost & Means of Finance")
        val pcRows = listOf(
            listOf("Machinery & Equipment", FormatUtils.formatInr(pc.machineryAndEquipment)),
            listOf("Furniture, Fixtures & Office Setup", FormatUtils.formatInr(pc.furnitureAndFixtures)),
            listOf("Civil Works & Interiors", FormatUtils.formatInr(pc.civilWorksAndInteriors)),
            listOf("Pre-Operative Expenses", FormatUtils.formatInr(pc.preOperativeExpenses)),
            listOf("Total Fixed Assets", FormatUtils.formatInr(pc.totalFixedAssets)),
            listOf("Working Capital Requirement / Margin", FormatUtils.formatInr(if (input.loanType == LoanType.TERM_LOAN) pc.workingCapitalMargin else pc.estimatedTotalWorkingCapital)),
            listOf("Total Project Cost Outlay", FormatUtils.formatInr(pc.totalProjectCost))
        )
        writer.drawTable(
            headers = listOf("Project Cost Component", "Estimated Amount (₹)"),
            rows = pcRows,
            colWeights = listOf(0.68f, 0.32f),
            rightAlignCols = setOf(1),
            boldRows = setOf(4, 6)
        )

        // 2. Projected Profit & Loss + Chart
        writer.drawSectionHeading(2, "Projected Profit & Loss Statement (Estimated, ₹)")
        val yrHeaders = listOf("Particulars") + projection.pnlYears.map { "Year ${it.year}" }
        val yrColWeight = 0.70f / projection.pnlYears.size.coerceAtLeast(1)
        val yrWeights = listOf(0.30f) + List(projection.pnlYears.size) { yrColWeight }
        val rightCols = (1..projection.pnlYears.size).toSet()

        val openingStocks = projection.pnlYears.indices.map { i ->
            if (i == 0) projection.openingBalanceSheet.inventory
            else projection.balanceSheetYears.getOrNull(i - 1)?.inventory ?: 0.0
        }
        val closingStocks = projection.pnlYears.indices.map { i ->
            projection.balanceSheetYears.getOrNull(i)?.inventory ?: 0.0
        }
        val purchases = projection.pnlYears.indices.map { i ->
            projection.pnlYears[i].rawMaterialCost + closingStocks[i] - openingStocks[i]
        }
        val stockLabel = DetailedCmaBuilder.closingStockLabel(projection.template)

        val pnlRows = listOf(
            listOf("Net Sales") + projection.pnlYears.map { FormatUtils.formatInr(it.grossSales, false) },
            listOf("Opening Stock") + openingStocks.map { FormatUtils.formatInr(it, false) },
            listOf("Add: Purchases / Direct Additions") + purchases.map { FormatUtils.formatInr(it, false) },
            listOf("Less: $stockLabel") + closingStocks.map { FormatUtils.formatInr(it, false) },
            listOf("Total Operating Expenses") + projection.pnlYears.map { FormatUtils.formatInr(it.totalOperatingExpenses, false) },
            listOf("Gross Profit") + projection.pnlYears.map { FormatUtils.formatInr(it.grossProfit, false) },
            listOf("EBITDA (PBDIT)") + projection.pnlYears.map { FormatUtils.formatInr(it.ebitda, false) },
            listOf("Depreciation (WDV)") + projection.pnlYears.map { FormatUtils.formatInr(it.depreciation, false) },
            listOf("Total Interest (TL + OD)") + projection.pnlYears.map { FormatUtils.formatInr(it.totalInterest, false) },
            listOf("Profit Before Tax (PBT)") + projection.pnlYears.map { FormatUtils.formatInr(it.profitBeforeTax, false) },
            listOf("Income Tax") + projection.pnlYears.map { FormatUtils.formatInr(it.incomeTax, false) },
            listOf("Net Profit After Tax (PAT)") + projection.pnlYears.map { FormatUtils.formatInr(it.profitAfterTax, false) },
            listOf("Retained Profit") + projection.pnlYears.map { FormatUtils.formatInr(it.retainedProfit, false) },
            listOf("Cash Accrual (PAT + Dep)") + projection.pnlYears.map { FormatUtils.formatInr(it.cashAccrual, false) }
        )
        writer.drawTable(yrHeaders, pnlRows, yrWeights, rightCols, setOf(0, 5, 6, 9, 11, 13))

        writer.drawFinancialTrendChart(
            title = "Projected Turnover vs. Net Profit (PAT)",
            labels = projection.pnlYears.map { "Yr ${it.year}" },
            primarySeriesLabel = "Gross Sales",
            primaryValues = projection.pnlYears.map { it.grossSales },
            secondarySeriesLabel = "Net Profit (PAT)",
            secondaryValues = projection.pnlYears.map { it.profitAfterTax },
            formatCompact = { FormatUtils.formatInrCompact(it) }
        )

        // 3. Opening & Projected Balance Sheet
        writer.drawSectionHeading(3, "Projected Balance Sheet (Opening & Years 1–${projection.balanceSheetYears.size}, ₹)")
        val allBs = listOf(projection.openingBalanceSheet) + projection.balanceSheetYears
        val bsHeaders = listOf("Particulars", "Opening") + projection.balanceSheetYears.map { "Year ${it.year}" }
        val bsColW = 0.72f / allBs.size.coerceAtLeast(1)
        val bsWeights = listOf(0.28f) + List(allBs.size) { bsColW }
        val bsRight = (1..allBs.size).toSet()

        val bsRows = listOf(
            listOf("Net Worth (TNW)") + allBs.map { FormatUtils.formatInr(it.netWorth, false) },
            listOf("Term Liabilities (TL)") + allBs.map { FormatUtils.formatInr(it.totalTermLiabilities, false) },
            listOf("Short-Term Bank (OD/CC)") + allBs.map { FormatUtils.formatInr(it.shortTermBankBorrowings, false) },
            listOf("Creditors & Other CL") + allBs.map { FormatUtils.formatInr(it.otherCurrentLiabilitiesExclBank, false) },
            listOf("Total Liabilities & Equity") + allBs.map { FormatUtils.formatInr(it.totalLiabilitiesAndEquity, false) },
            listOf("Net Fixed Assets") + allBs.map { FormatUtils.formatInr(it.netFixedAssets, false) },
            listOf(stockLabel) + allBs.map { FormatUtils.formatInr(it.inventory, false) },
            listOf("Trade Receivables") + allBs.map { FormatUtils.formatInr(it.receivables, false) },
            listOf("Cash & Bank Balance") + allBs.map { FormatUtils.formatInr(it.cashAndBankBalance, false) },
            listOf("Other Current Assets") + allBs.map { FormatUtils.formatInr(it.otherCurrentAssets, false) },
            listOf("Total Assets") + allBs.map { FormatUtils.formatInr(it.totalAssets, false) }
        )
        writer.drawTable(bsHeaders, bsRows, bsWeights, bsRight, setOf(4, 10))

        // 4. Cash Flow Statement
        writer.drawSectionHeading(4, "Projected Cash Flow Statement (Indirect Method, ₹)")
        val cfRows = listOf(
            listOf("Opening Cash Balance") + projection.cashFlowYears.map { FormatUtils.formatInr(it.openingCash, false) },
            listOf("Cash From Operations (CFO)") + projection.cashFlowYears.map { FormatUtils.formatInr(it.cashFromOperations, false) },
            listOf("Cash From Investing (CFI)") + projection.cashFlowYears.map { FormatUtils.formatInr(it.cashFromInvesting, false) },
            listOf("Cash From Financing (CFF)") + projection.cashFlowYears.map { FormatUtils.formatInr(it.cashFromFinancing, false) },
            listOf("Net Cash Flow") + projection.cashFlowYears.map { FormatUtils.formatInr(it.netCashFlow, false) },
            listOf("Closing Cash Balance") + projection.cashFlowYears.map { FormatUtils.formatInr(it.closingCash, false) }
        )
        writer.drawTable(yrHeaders, cfRows, yrWeights, rightCols, setOf(4, 5))

        // 5. Loan Repayment & Interest Schedule
        writer.drawSectionHeading(5, "Loan Repayment & Facility Schedule (₹)")
        val loanRows = projection.annualLoanSchedule.map { y ->
            listOf(
                "Year ${y.year}",
                FormatUtils.formatInr(y.openingTermLoan, false),
                FormatUtils.formatInr(y.totalTermLoanPrincipal, false),
                FormatUtils.formatInr(y.totalTermLoanInterest, false),
                FormatUtils.formatInr(y.totalClosingTermDebt, false),
                FormatUtils.formatInr(y.totalOdInterest, false)
            )
        }
        writer.drawTable(
            headers = listOf("Year", "Opening TL", "TL Principal", "TL Interest", "Closing TL", "OD Interest"),
            rows = loanRows,
            colWeights = listOf(0.14f, 0.18f, 0.17f, 0.17f, 0.18f, 0.16f),
            rightAlignCols = setOf(1, 2, 3, 4, 5)
        )

        return writer.writeTo(outputStream)
    }

    /**
     * Creates a share chooser [Intent] configured with [ClipData] and read URI permissions
     * for reliable sharing across email, WhatsApp, Drive, and banking apps.
     */
    fun createShareIntent(
        document: GeneratedPdfDocument,
        subject: String? = null,
        bodyText: String? = null
    ): Intent {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = document.mimeType
            putExtra(Intent.EXTRA_STREAM, document.contentUri)
            putExtra(Intent.EXTRA_SUBJECT, subject ?: document.fileName)
            putExtra(
                Intent.EXTRA_TEXT,
                bodyText ?: "Please find attached ${document.documentType.displayTitle} (${document.pageCount} pages, ${document.formattedSize}) prepared via Project Report Pro."
            )
            clipData = ClipData.newRawUri(document.fileName, document.contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, "Share ${document.documentType.displayTitle}")
    }

    /**
     * Creates an [Intent] to open the generated PDF in any installed PDF viewer app.
     */
    fun createViewIntent(document: GeneratedPdfDocument): Intent {
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(document.contentUri, document.mimeType)
            clipData = ClipData.newRawUri(document.fileName, document.contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun renderReportToStream(
        documentType: PdfDocumentType,
        report: ProjectReportOutput,
        sectionOverrides: Map<String, String>,
        checklist: List<ChecklistItem>,
        consultant: ConsultantProfile,
        outputStream: OutputStream,
        watermarkText: String?
    ): Int {
        return when (documentType) {
            PdfDocumentType.STANDARD_LOAN_REPORT -> PdfStandardLoanReportExporter.export(
                report = report,
                sectionOverrides = sectionOverrides,
                consultant = consultant,
                outputStream = outputStream,
                watermarkText = watermarkText
            )
            PdfDocumentType.FULL_PROJECT_REPORT -> PdfProjectReportExporter.export(
                report = report,
                sectionOverrides = sectionOverrides,
                checklist = checklist,
                consultant = consultant,
                outputStream = outputStream,
                watermarkText = watermarkText
            )
            PdfDocumentType.CMA_ANALYSIS -> PdfCmaExporter.export(
                report = report,
                consultant = consultant,
                outputStream = outputStream,
                watermarkText = watermarkText
            )
            PdfDocumentType.FINANCIAL_PROJECTION_SUMMARY -> {
                val projection = CoreFinancialProjection(
                    input = report.input,
                    template = report.template,
                    effectiveTermLoanRate = report.effectiveTermLoanRate,
                    effectiveOdRate = report.effectiveOdRate,
                    projectCost = report.projectCost,
                    meansOfFinance = report.meansOfFinance,
                    monthlyTermLoanSchedule = report.monthlyTermLoanSchedule,
                    annualLoanSchedule = report.annualLoanSchedule,
                    openingBalanceSheet = report.openingBalanceSheet,
                    pnlYears = report.pnlYears,
                    balanceSheetYears = report.balanceSheetYears,
                    cashFlowYears = report.cashFlowYears
                )
                writeProjectionSummaryPdf(
                    projection = projection,
                    consultant = consultant,
                    dateLabel = report.generatedDateLabel,
                    outputStream = outputStream,
                    watermarkText = watermarkText
                )
            }
        }
    }

    private fun prepareExportsDirectory(): File {
        val exportDir = File(context.cacheDir, EXPORTS_DIR_NAME).apply { mkdirs() }
        pruneOldExports(exportDir)
        return exportDir
    }

    private fun pruneOldExports(exportDir: File) {
        val now = System.currentTimeMillis()
        val existingFiles = exportDir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        existingFiles.forEachIndexed { idx, file ->
            if (idx >= MAX_CACHED_FILES || (now - file.lastModified() > STALE_FILE_AGE_MS)) {
                runCatching { file.delete() }
            }
        }
    }

    private fun verifyAndPackageDocument(
        file: File,
        fileName: String,
        documentType: PdfDocumentType,
        pageCount: Int
    ): GeneratedPdfDocument {
        check(file.exists() && file.length() > 0L) {
            "Generated PDF file is empty or could not be written."
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return GeneratedPdfDocument(
            file = file,
            contentUri = uri,
            fileName = fileName,
            mimeType = PDF_MIME_TYPE,
            documentType = documentType,
            pageCount = pageCount,
            sizeBytes = file.length()
        )
    }
}
