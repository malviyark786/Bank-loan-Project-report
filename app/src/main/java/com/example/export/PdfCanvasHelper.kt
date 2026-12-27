package com.example.export

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.graphics.withTranslation
import com.example.model.ConsultantProfile
import java.io.File
import java.io.OutputStream
import kotlin.math.min

/**
 * Reusable A4 Banking-Grade PDF pagination & layout helper.
 * Produces crisp institutional typography, navy headers, gold rules, zebra tables,
 * and consultant logo + signature blocks.
 */
class PdfReportWriter(
    private val headerTitle: String,
    private val applicantName: String,
    private val generatedDate: String,
    private val watermarkText: String? = null
) {
    companion object {
        const val PAGE_WIDTH = 595 // A4 at 72 DPI
        const val PAGE_HEIGHT = 842
        const val MARGIN_X = 36f
        const val MARGIN_TOP = 46f
        const val MARGIN_BOTTOM = 44f
        val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN_X * 2)

        const val COLOR_NAVY = 0xFF0D2B4E.toInt()
        const val COLOR_EMERALD = 0xFF0D6E52.toInt()
        const val COLOR_GOLD = 0xFFB8860B.toInt()
        const val COLOR_SLATE = 0xFF334155.toInt()
        const val COLOR_MUTED = 0xFF64748B.toInt()
        const val COLOR_ROW_ALT = 0xFFF4F6F9.toInt()
        const val COLOR_ROW_TOTAL = 0xFFE6EEF7.toInt()
        const val COLOR_SECTION_BG = 0xFFE2E8F0.toInt()
        const val COLOR_BORDER = 0xFFCBD5E1.toInt()
        const val COLOR_GRID = 0xFFE2E8F0.toInt()
        const val COLOR_WARN_BG = 0xFFFEF3C7.toInt()
        const val COLOR_WARN_TEXT = 0xFF92400E.toInt()
        const val COLOR_OK_BG = 0xFFDCFCE7.toInt()
        const val COLOR_OK_TEXT = 0xFF166534.toInt()
        private const val COLOR_BADGE_GOLD = 0xFFEAB308.toInt()
        private const val COLOR_DANGER_RED = 0xFFB91C1C.toInt()

        data class SchemeCoverTheme(
            val schemeId: String,
            val heroBgColor: Int,
            val accentStripeColor: Int,
            val badgeTextColor: Int,
            val kpiSecondaryColor: Int,
            val schemeRibbonText: String,
            val footerTagline: String
        )

        fun resolveSchemeCoverTheme(loanScheme: String, loanAmount: Double = 0.0): SchemeCoverTheme {
            val s = loanScheme.trim().lowercase()
            return when {
                s.contains("mudra") || s.contains("pmmy") -> {
                    val mudraTier = when {
                        loanAmount <= 0.0 -> "SHISHU / KISHORE / TARUN"
                        loanAmount <= 50_000.0 -> "SHISHU (UP TO ₹50K)"
                        loanAmount <= 5_00_000.0 -> "KISHORE (₹50K – ₹5L)"
                        loanAmount <= 20_00_000.0 -> "TARUN (₹5L – ₹20L)"
                        else -> "TARUN PLUS"
                    }
                    SchemeCoverTheme(
                        schemeId = "MUDRA",
                        heroBgColor = 0xFF1A237E.toInt(),
                        accentStripeColor = 0xFFEA580C.toInt(),
                        badgeTextColor = 0xFFFDE68A.toInt(),
                        kpiSecondaryColor = 0xFFEA580C.toInt(),
                        schemeRibbonText = "PRADHAN MANTRI MUDRA YOJANA (PMMY) • $mudraTier",
                        footerTagline = "MUDRA MICRO & SMALL ENTERPRISE CREDIT APPRAISAL"
                    )
                }
                s.contains("cmegp") -> SchemeCoverTheme(
                    schemeId = "CMEGP",
                    heroBgColor = 0xFF064E3B.toInt(),
                    accentStripeColor = 0xFFD97706.toInt(),
                    badgeTextColor = 0xFFFCD34D.toInt(),
                    kpiSecondaryColor = 0xFF047857.toInt(),
                    schemeRibbonText = "CMEGP STATE MARGIN MONEY SUBSIDY PROGRAMME",
                    footerTagline = "GOVERNMENT MARGIN MONEY SUBSIDY & BANK CREDIT APPRAISAL"
                )
                s.contains("pmegp") -> SchemeCoverTheme(
                    schemeId = "PMEGP",
                    heroBgColor = 0xFF064E3B.toInt(),
                    accentStripeColor = 0xFFD97706.toInt(),
                    badgeTextColor = 0xFFFCD34D.toInt(),
                    kpiSecondaryColor = 0xFF047857.toInt(),
                    schemeRibbonText = "PMEGP (KVIC / DIC) MARGIN MONEY SUBSIDY DPR",
                    footerTagline = "GOVERNMENT MARGIN MONEY SUBSIDY & BANK CREDIT APPRAISAL"
                )
                s.contains("stand-up") || s.contains("standup") -> SchemeCoverTheme(
                    schemeId = "STANDUP_INDIA",
                    heroBgColor = 0xFF0F3559.toInt(),
                    accentStripeColor = 0xFF0D9488.toInt(),
                    badgeTextColor = 0xFF5EEAD4.toInt(),
                    kpiSecondaryColor = 0xFF0F766E.toInt(),
                    schemeRibbonText = "STAND-UP INDIA • GREENFIELD ENTERPRISE CREDIT DPR",
                    footerTagline = "STAND-UP INDIA INSTITUTIONAL BANK CREDIT APPRAISAL"
                )
                s.contains("cgtmse") -> SchemeCoverTheme(
                    schemeId = "CGTMSE",
                    heroBgColor = 0xFF0F3559.toInt(),
                    accentStripeColor = 0xFF0D9488.toInt(),
                    badgeTextColor = 0xFF5EEAD4.toInt(),
                    kpiSecondaryColor = 0xFF0F766E.toInt(),
                    schemeRibbonText = "CGTMSE COLLATERAL-FREE MSME CREDIT PROPOSAL",
                    footerTagline = "COLLATERAL-FREE MSME CREDIT GUARANTEE APPRAISAL"
                )
                else -> SchemeCoverTheme(
                    schemeId = "MSME",
                    heroBgColor = COLOR_NAVY,
                    accentStripeColor = COLOR_GOLD,
                    badgeTextColor = COLOR_BADGE_GOLD,
                    kpiSecondaryColor = COLOR_EMERALD,
                    schemeRibbonText = "MSME BANK CREDIT PROPOSAL • INSTITUTIONAL DPR",
                    footerTagline = "ESTIMATED FINANCIAL PROJECTIONS FOR BANK CREDIT APPRAISAL"
                )
            }
        }

        private val TYPEFACE_SANS_NORMAL: Typeface by lazy { Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL) }
        private val TYPEFACE_SANS_BOLD: Typeface by lazy { Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
        private val TYPEFACE_SERIF_BOLD: Typeface by lazy { Typeface.create(Typeface.SERIF, Typeface.BOLD) }
    }

    private val document = PdfDocument()
    private var currentPage: PdfDocument.Page? = null
    private var canvas: Canvas? = null
    private var pageNumber = 0
    val totalPages: Int
        get() = pageNumber
    var cursorY = MARGIN_TOP
        private set

    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_NAVY
        textSize = 13f
        typeface = TYPEFACE_SANS_BOLD
    }
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_SLATE
        textSize = 9.2f
        typeface = TYPEFACE_SANS_NORMAL
    }
    private val boldBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_NAVY
        textSize = 9.2f
        typeface = TYPEFACE_SANS_BOLD
    }
    private val tableHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 8.2f
        typeface = TYPEFACE_SANS_BOLD
    }
    private val tableHeaderRightPaint = Paint(tableHeaderPaint).apply {
        textAlign = Paint.Align.RIGHT
    }
    private val tableCellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_SLATE
        textSize = 8.0f
        typeface = TYPEFACE_SANS_NORMAL
    }
    private val tableCellRightPaint = Paint(tableCellPaint).apply {
        textAlign = Paint.Align.RIGHT
    }
    private val tableTotalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_NAVY
        textSize = 8.2f
        typeface = TYPEFACE_SANS_BOLD
    }
    private val tableTotalRightPaint = Paint(tableTotalPaint).apply {
        textAlign = Paint.Align.RIGHT
    }
    private val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_MUTED
        textSize = 7.5f
        typeface = TYPEFACE_SANS_NORMAL
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.6f
        color = COLOR_BORDER
    }
    private val watermarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(46, 180, 83, 9)
        textSize = 28f
        typeface = TYPEFACE_SANS_BOLD
        textAlign = Paint.Align.CENTER
    }
    private val runningHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_MUTED
        textSize = 7.5f
        typeface = TYPEFACE_SANS_BOLD
    }
    private val sectionHeadingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 10.2f
        typeface = TYPEFACE_SANS_BOLD
    }
    private val kpiLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_MUTED
        textSize = 8.2f
        typeface = TYPEFACE_SANS_BOLD
    }
    private val kpiValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_NAVY
        textSize = 13.0f
        typeface = TYPEFACE_SANS_BOLD
    }
    private val metricLblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_MUTED
        textSize = 7.0f
        typeface = TYPEFACE_SANS_BOLD
    }
    private val metricValPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_NAVY
        textSize = 10.6f
        typeface = TYPEFACE_SANS_BOLD
    }
    private val calloutTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 8.8f
        typeface = TYPEFACE_SANS_BOLD
    }
    private val cachedLeftHeaderTitle: String by lazy {
        ellipsize(headerTitle.uppercase(), CONTENT_WIDTH * 0.54f, runningHeaderPaint)
    }
    private val cachedRightHeaderLabel: String by lazy {
        val safeApplicant = ellipsize(applicantName, CONTENT_WIDTH * 0.30f, footerPaint)
        "$safeApplicant  |  ESTIMATED PROJECTIONS"
    }
    private val cachedRightHeaderWidth: Float by lazy {
        footerPaint.measureText(cachedRightHeaderLabel)
    }
    private val cachedFooterLeft: String =
        "Generated by Project Report Pro • $generatedDate • Indicative Projections Only"

    fun startNewPage(isCover: Boolean = false) {
        finishCurrentPage()
        pageNumber++
        val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
        currentPage = document.startPage(pageInfo)
        canvas = currentPage!!.canvas
        cursorY = MARGIN_TOP

        if (!isCover) {
            drawRunningHeaderFooter()
            cursorY = MARGIN_TOP + 12f
        }
    }

    private fun drawWatermarkIfConfigured() {
        val text = watermarkText?.takeIf { it.isNotBlank() } ?: return
        val c = canvas ?: return
        c.withTranslation(PAGE_WIDTH / 2f, PAGE_HEIGHT / 2f) {
            rotate(-34f)
            drawText(text, 0f, -120f, watermarkPaint)
            drawText(text, 0f, 30f, watermarkPaint)
            drawText(text, 0f, 180f, watermarkPaint)
        }
    }

    private fun drawRunningHeaderFooter() {
        val c = canvas ?: return
        c.drawText(cachedLeftHeaderTitle, MARGIN_X, 24f, runningHeaderPaint)
        c.drawText(cachedRightHeaderLabel, PAGE_WIDTH - MARGIN_X - cachedRightHeaderWidth, 24f, footerPaint)

        strokePaint.color = COLOR_GOLD
        strokePaint.strokeWidth = 1.0f
        c.drawLine(MARGIN_X, 30f, PAGE_WIDTH - MARGIN_X, 30f, strokePaint)
        strokePaint.color = COLOR_BORDER
        strokePaint.strokeWidth = 0.6f

        val footerY = PAGE_HEIGHT - 22f
        c.drawLine(MARGIN_X, footerY - 10f, PAGE_WIDTH - MARGIN_X, footerY - 10f, strokePaint)
        c.drawText(cachedFooterLeft, MARGIN_X, footerY, footerPaint)
        val pageLbl = "Page $pageNumber"
        val pw = footerPaint.measureText(pageLbl)
        c.drawText(pageLbl, PAGE_WIDTH - MARGIN_X - pw, footerY, footerPaint)
    }

    fun ensureSpace(neededHeight: Float) {
        if (currentPage == null) {
            startNewPage(false)
        } else if (cursorY + neededHeight > PAGE_HEIGHT - MARGIN_BOTTOM) {
            startNewPage(false)
        }
    }

    fun drawCoverPage(
        documentBadge: String,
        mainTitle: String,
        businessName: String,
        industryName: String,
        facilitySummary: String,
        kpis: List<Pair<String, String>>,
        consultant: ConsultantProfile,
        submittedTo: String = "",
        loanScheme: String = "",
        location: String = "",
        proprietorName: String = "",
        loanAmount: Double = 0.0
    ) {
        startNewPage(isCover = true)
        val c = canvas!!
        val coverTheme = resolveSchemeCoverTheme(loanScheme, loanAmount)

        // Scheme-specific top hero band
        fillPaint.color = coverTheme.heroBgColor
        c.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 246f, fillPaint)

        // Subtle institutional top-left accent corner bar
        fillPaint.color = coverTheme.accentStripeColor
        c.drawRect(0f, 0f, 8f, 246f, fillPaint)

        // Scheme accent bottom stripe
        fillPaint.color = coverTheme.accentStripeColor
        c.drawRect(0f, 246f, PAGE_WIDTH.toFloat(), 252f, fillPaint)

        // Optional consultant logo top-right on cover
        val logoBitmap = loadBitmapSafe(consultant.logoFilePath, 140, 140)
        if (logoBitmap != null) {
            val logoBox = RectF(PAGE_WIDTH - MARGIN_X - 82f, 32f, PAGE_WIDTH - MARGIN_X, 114f)
            fillPaint.color = Color.WHITE
            c.drawRoundRect(logoBox, 8f, 8f, fillPaint)
            val pad = 6f
            val dst = RectF(logoBox.left + pad, logoBox.top + pad, logoBox.right - pad, logoBox.bottom - pad)
            c.drawBitmap(logoBitmap, null, dst, null)
            logoBitmap.recycle()
        }

        // Scheme Ribbon Pill at top of hero
        val ribbonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 7.8f
            typeface = TYPEFACE_SANS_BOLD
            letterSpacing = 0.06f
        }
        val titleMaxW = if (logoBitmap != null) CONTENT_WIDTH - 96f else CONTENT_WIDTH
        val ribbonText = ellipsize(coverTheme.schemeRibbonText, titleMaxW - 18f, ribbonPaint)
        val ribbonW = (ribbonPaint.measureText(ribbonText) + 18f).coerceAtMost(titleMaxW)
        val ribbonRect = RectF(MARGIN_X, 24f, MARGIN_X + ribbonW, 43f)
        fillPaint.color = coverTheme.accentStripeColor
        c.drawRoundRect(ribbonRect, 4f, 4f, fillPaint)
        c.drawText(ribbonText, MARGIN_X + 9f, 36.5f, ribbonPaint)

        // Document Badge line
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = coverTheme.badgeTextColor
            textSize = 8.6f
            typeface = TYPEFACE_SANS_BOLD
            letterSpacing = 0.06f
        }
        c.drawText(ellipsize(documentBadge.uppercase(), titleMaxW, badgePaint), MARGIN_X, 62f, badgePaint)

        val heroTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 21.0f
            typeface = TYPEFACE_SERIF_BOLD
        }
        val titleLines = wrapLines(mainTitle.ifBlank { "Detailed Project Report" }, titleMaxW, heroTitlePaint).take(2)
        var heroY = 92f
        titleLines.forEach { line ->
            c.drawText(line, MARGIN_X, heroY, heroTitlePaint)
            heroY += 24f
        }

        val bizPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_GRID
            textSize = 13.8f
            typeface = TYPEFACE_SANS_BOLD
        }
        drawWrappedTextAt(c, businessName, MARGIN_X, (heroY + 6f).coerceAtMost(148f), titleMaxW, bizPaint, 16.5f)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BORDER
            textSize = 9.6f
            typeface = TYPEFACE_SANS_NORMAL
        }
        val schemeTag = if (loanScheme.isNotBlank()) "  •  Scheme: $loanScheme" else ""
        c.drawText(ellipsize("Industry: $industryName$schemeTag", CONTENT_WIDTH, subPaint), MARGIN_X, 200f, subPaint)
        val dateAndLoc = buildList {
            if (location.isNotBlank()) add("Location: ${location.take(36)}")
            add("Date: $generatedDate")
        }.joinToString("  •  ")
        c.drawText(ellipsize(dateAndLoc, CONTENT_WIDTH, subPaint), MARGIN_X, 217f, subPaint)
        c.drawText(coverTheme.footerTagline, MARGIN_X, 234f, badgePaint)

        cursorY = 270f

        // Optional Bank Submission & Promoter Strip when populated
        val hasSubmissionMeta = submittedTo.isNotBlank() || proprietorName.isNotBlank()
        if (hasSubmissionMeta) {
            val metaRect = RectF(MARGIN_X, cursorY, PAGE_WIDTH - MARGIN_X, cursorY + 46f)
            fillPaint.color = Color.WHITE
            c.drawRoundRect(metaRect, 6f, 6f, fillPaint)
            strokePaint.color = COLOR_BORDER
            c.drawRoundRect(metaRect, 6f, 6f, strokePaint)
            fillPaint.color = coverTheme.accentStripeColor
            c.drawRect(MARGIN_X, cursorY, MARGIN_X + 4f, cursorY + 46f, fillPaint)

            val halfW = (CONTENT_WIDTH - 24f) / 2f
            c.drawText("SUBMITTED TO (BANK / BRANCH)", MARGIN_X + 14f, cursorY + 17f, kpiLabelPaint)
            c.drawText(
                submittedTo.ifBlank { "Proposed Lending Bank / Branch" }.take(38),
                MARGIN_X + 14f,
                cursorY + 34f,
                boldBodyPaint
            )
            c.drawText("PROMOTER / PROPRIETOR", MARGIN_X + 18f + halfW, cursorY + 17f, kpiLabelPaint)
            c.drawText(
                proprietorName.ifBlank { "Applicant Promoter" }.take(34),
                MARGIN_X + 18f + halfW,
                cursorY + 34f,
                boldBodyPaint
            )
            cursorY += 58f
        }

        // Facility Highlight Card
        fillPaint.color = COLOR_ROW_ALT
        val facRect = RectF(MARGIN_X, cursorY, PAGE_WIDTH - MARGIN_X, cursorY + 66f)
        c.drawRoundRect(facRect, 6f, 6f, fillPaint)
        strokePaint.color = COLOR_BORDER
        c.drawRoundRect(facRect, 6f, 6f, strokePaint)

        c.drawText("PROPOSED CREDIT FACILITY SUMMARY", MARGIN_X + 14f, cursorY + 18f, boldBodyPaint)
        drawWrappedTextAt(c, facilitySummary, MARGIN_X + 14f, cursorY + 35f, CONTENT_WIDTH - 28f, bodyPaint, 12.5f)
        cursorY += 80f

        // 2x3 KPI Grid
        val cardW = (CONTENT_WIDTH - 16f) / 2f
        val cardH = 50f
        kpis.take(6).forEachIndexed { idx, (label, value) ->
            val col = idx % 2
            val row = idx / 2
            val left = MARGIN_X + col * (cardW + 16f)
            val top = cursorY + row * (cardH + 10f)
            val rect = RectF(left, top, left + cardW, top + cardH)
            fillPaint.color = Color.WHITE
            c.drawRoundRect(rect, 6f, 6f, fillPaint)
            strokePaint.color = COLOR_BORDER
            c.drawRoundRect(rect, 6f, 6f, strokePaint)
            fillPaint.color = if (idx % 2 == 0) coverTheme.heroBgColor else coverTheme.kpiSecondaryColor
            c.drawRect(left, top, left + 4f, top + cardH, fillPaint)

            c.drawText(label.uppercase(), left + 14f, top + 18f, kpiLabelPaint)
            c.drawText(value, left + 14f, top + 38f, kpiValuePaint)
        }
        cursorY += ((kpis.take(6).size + 1) / 2) * (cardH + 10f) + 14f

        // Consultant Branding Footer on Cover
        val boxTop = PAGE_HEIGHT - 190f
        val boxRect = RectF(MARGIN_X, boxTop, PAGE_WIDTH - MARGIN_X, PAGE_HEIGHT - 84f)
        fillPaint.color = COLOR_ROW_ALT
        c.drawRoundRect(boxRect, 6f, 6f, fillPaint)
        strokePaint.color = COLOR_BORDER
        c.drawRoundRect(boxRect, 6f, 6f, strokePaint)

        c.drawText("PREPARED BY / PROJECT CONSULTANT", MARGIN_X + 14f, boxTop + 20f, boldBodyPaint)
        val firmLine = listOf(consultant.firmName, consultant.consultantName).filter { it.isNotBlank() }.joinToString(" — ")
            .ifBlank { "Project Report Pro Financial Advisory" }
        val qualLine = consultant.qualification.ifBlank { "Bank Project Reports | CMA Data | Financial Projections" }
        val contactLine = listOf(consultant.phone, consultant.email).filter { it.isNotBlank() }.joinToString("  |  ")
        c.drawText(firmLine, MARGIN_X + 14f, boxTop + 38f, titlePaint)
        c.drawText(qualLine, MARGIN_X + 14f, boxTop + 54f, bodyPaint)
        if (contactLine.isNotBlank()) {
            c.drawText(contactLine, MARGIN_X + 14f, boxTop + 70f, bodyPaint)
        }
        if (consultant.officeAddress.isNotBlank()) {
            drawWrappedTextAt(c, consultant.officeAddress, MARGIN_X + 14f, boxTop + 86f, CONTENT_WIDTH - 150f, footerPaint, 10f)
        }

        val sigBitmap = loadBitmapSafe(consultant.signatureFilePath, 220, 90)
        if (sigBitmap != null) {
            val sigRect = RectF(PAGE_WIDTH - MARGIN_X - 125f, boxTop + 24f, PAGE_WIDTH - MARGIN_X - 12f, boxTop + 82f)
            c.drawBitmap(sigBitmap, null, sigRect, null)
            sigBitmap.recycle()
            c.drawText("Authorized Signatory", PAGE_WIDTH - MARGIN_X - 115f, boxTop + 96f, footerPaint)
        }

        // Cover Disclaimer
        drawWrappedTextAt(
            c,
            "DISCLAIMER: Financial statements, ratios, and CMA schedules herein are estimated projections based on applicant inputs and editable industry modeling assumptions. No historical financial statements are fabricated. This report does not guarantee bank loan sanction, interest rate approval, or government subsidy.",
            MARGIN_X,
            PAGE_HEIGHT - 64f,
            CONTENT_WIDTH,
            footerPaint,
            10f
        )
    }

    fun drawSectionHeading(sectionNum: Int?, title: String) {
        ensureSpace(64f)
        val c = canvas!!
        cursorY += 6f
        val prefix = if (sectionNum != null) "$sectionNum. " else ""
        fillPaint.color = COLOR_NAVY
        c.drawRect(MARGIN_X, cursorY, PAGE_WIDTH - MARGIN_X, cursorY + 20f, fillPaint)
        val headingText = ellipsize("$prefix${title.uppercase()}", CONTENT_WIDTH - 16f, sectionHeadingPaint)
        c.drawText(headingText, MARGIN_X + 8f, cursorY + 13.5f, sectionHeadingPaint)
        fillPaint.color = COLOR_GOLD
        c.drawRect(MARGIN_X, cursorY + 20f, PAGE_WIDTH - MARGIN_X, cursorY + 22f, fillPaint)
        cursorY += 30f
    }

    /**
     * Draws a crisp two-column institutional Table of Contents / Document Index card.
     */
    fun drawTableOfContents(
        title: String,
        entries: List<Pair<String, String>>
    ) {
        if (entries.isEmpty()) return
        val half = (entries.size + 1) / 2
        val rowH = 15.5f
        val boxHeight = 32f + half * rowH + 10f
        ensureSpace(boxHeight + 8f)
        val c = canvas!!

        val boxRect = RectF(MARGIN_X, cursorY, PAGE_WIDTH - MARGIN_X, cursorY + boxHeight)
        fillPaint.color = Color.WHITE
        c.drawRoundRect(boxRect, 6f, 6f, fillPaint)
        strokePaint.color = COLOR_BORDER
        c.drawRoundRect(boxRect, 6f, 6f, strokePaint)

        // Header bar inside card
        fillPaint.color = COLOR_ROW_ALT
        c.drawRoundRect(RectF(MARGIN_X + 1f, cursorY + 1f, PAGE_WIDTH - MARGIN_X - 1f, cursorY + 24f), 5f, 5f, fillPaint)
        c.drawText(title.uppercase(), MARGIN_X + 12f, cursorY + 15.5f, boldBodyPaint)
        strokePaint.color = COLOR_GOLD
        strokePaint.strokeWidth = 1.0f
        c.drawLine(MARGIN_X, cursorY + 24f, PAGE_WIDTH - MARGIN_X, cursorY + 24f, strokePaint)
        strokePaint.color = COLOR_BORDER
        strokePaint.strokeWidth = 0.6f

        val colW = (CONTENT_WIDTH - 28f) / 2f
        val leftX = MARGIN_X + 12f
        val rightX = MARGIN_X + 16f + colW

        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_NAVY
            textSize = 7.9f
            typeface = TYPEFACE_SANS_BOLD
        }
        val itemPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_SLATE
            textSize = 7.9f
            typeface = TYPEFACE_SANS_NORMAL
        }
        val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 7.0f
            typeface = TYPEFACE_SANS_BOLD
            textAlign = Paint.Align.RIGHT
        }

        // Center divider
        val divX = MARGIN_X + CONTENT_WIDTH / 2f
        c.drawLine(divX, cursorY + 30f, divX, cursorY + boxHeight - 8f, strokePaint)

        entries.forEachIndexed { idx, (label, badge) ->
            val isRight = idx >= half
            val rowIdx = if (isRight) idx - half else idx
            val baseX = if (isRight) rightX else leftX
            val y = cursorY + 38f + rowIdx * rowH

            val dotIdx = label.indexOf('.')
            val tagWidth = tagPaint.measureText(badge) + 8f
            val availTitleW = (colW - tagWidth - 8f).coerceAtLeast(40f)
            if (dotIdx in 1..3) {
                val secNum = label.substring(0, dotIdx + 1)
                val secTitle = label.substring(dotIdx + 1).trim()
                val numW = numPaint.measureText(secNum) + 4f
                c.drawText(secNum, baseX, y, numPaint)
                c.drawText(ellipsize(secTitle, (availTitleW - numW).coerceAtLeast(30f), itemPaint), baseX + numW, y, itemPaint)
            } else {
                c.drawText(ellipsize(label, availTitleW, itemPaint), baseX, y, itemPaint)
            }
            c.drawText(badge, baseX + colW - 4f, y, tagPaint)
        }

        cursorY += boxHeight + 10f
    }

    /**
     * Draws a crisp horizontal row of 3–4 compact KPI highlight cards for analytics callouts.
     */
    fun drawMetricCardsRow(
        metrics: List<Pair<String, String>>,
        accentColor: Int = COLOR_NAVY
    ) {
        if (metrics.isEmpty()) return
        val cardH = 42f
        ensureSpace(cardH + 10f)
        val c = canvas!!
        val gap = 8f
        val count = metrics.size.coerceAtMost(4)
        val cardW = (CONTENT_WIDTH - gap * (count - 1)) / count.toFloat()

        metrics.take(count).forEachIndexed { idx, (label, value) ->
            val left = MARGIN_X + idx * (cardW + gap)
            val rect = RectF(left, cursorY, left + cardW, cursorY + cardH)
            fillPaint.color = Color.WHITE
            c.drawRoundRect(rect, 5f, 5f, fillPaint)
            strokePaint.color = COLOR_BORDER
            c.drawRoundRect(rect, 5f, 5f, strokePaint)
            fillPaint.color = accentColor
            c.drawRect(left, cursorY, left + cardW, cursorY + 2.8f, fillPaint)

            c.drawText(ellipsize(label.uppercase(), cardW - 14f, metricLblPaint), left + 7f, cursorY + 16f, metricLblPaint)
            c.drawText(ellipsize(value, cardW - 14f, metricValPaint), left + 7f, cursorY + 33f, metricValPaint)
        }
        cursorY += cardH + 10f
    }

    fun drawParagraph(text: String) {
        if (text.isBlank()) return
        text.split("\n").forEach { para ->
            if (para.isBlank()) {
                cursorY += 6f
            } else {
                val lines = wrapLines(para.trim(), CONTENT_WIDTH, bodyPaint)
                for (line in lines) {
                    ensureSpace(14f)
                    canvas!!.drawText(line, MARGIN_X, cursorY, bodyPaint)
                    cursorY += 12.5f
                }
                cursorY += 4f
            }
        }
    }

    fun drawCalloutBox(title: String, message: String, isWarning: Boolean) {
        val lines = wrapLines(message, CONTENT_WIDTH - 20f, bodyPaint)
        val height = 24f + lines.size * 12f
        ensureSpace(height + 8f)
        val c = canvas!!
        val rect = RectF(MARGIN_X, cursorY, PAGE_WIDTH - MARGIN_X, cursorY + height)
        fillPaint.color = if (isWarning) COLOR_WARN_BG else COLOR_OK_BG
        c.drawRoundRect(rect, 5f, 5f, fillPaint)

        calloutTitlePaint.color = if (isWarning) COLOR_WARN_TEXT else COLOR_OK_TEXT
        c.drawText(title, MARGIN_X + 10f, cursorY + 14f, calloutTitlePaint)
        var y = cursorY + 27f
        for (line in lines) {
            c.drawText(line, MARGIN_X + 10f, y, bodyPaint)
            y += 12f
        }
        cursorY += height + 8f
    }

    /**
     * Draws titled multi-paragraph narrative cards with full word wrapping and automatic page breaks.
     */
    fun drawStructuredNarrativeBlocks(items: List<Pair<String, String>>) {
        val textW = CONTENT_WIDTH - 22f
        val lineH = 11.4f
        val paraGap = 4.5f
        items.forEach { (heading, body) ->
            val paragraphs = body.trim().split("\n").map { it.trim() }
            val wrappedLines = buildList<String> {
                paragraphs.forEachIndexed { idx, para ->
                    if (para.isEmpty()) {
                        if (isNotEmpty() && last().isNotEmpty()) add("")
                    } else {
                        addAll(wrapLines(para, textW, bodyPaint))
                        if (idx < paragraphs.lastIndex && paragraphs[idx + 1].isNotEmpty()) {
                            add("")
                        }
                    }
                }
            }
            var textHeight = 0f
            for (l in wrappedLines) textHeight += if (l.isEmpty()) paraGap else lineH
            val blockH = 22f + textHeight + 6f
            ensureSpace(blockH + 6f)
            val c = canvas!!
            val rect = RectF(MARGIN_X, cursorY, PAGE_WIDTH - MARGIN_X, cursorY + blockH)
            fillPaint.color = COLOR_ROW_ALT
            c.drawRoundRect(rect, 4f, 4f, fillPaint)
            strokePaint.color = COLOR_BORDER
            c.drawRoundRect(rect, 4f, 4f, strokePaint)
            fillPaint.color = COLOR_NAVY
            c.drawRect(MARGIN_X, cursorY, MARGIN_X + 3.5f, cursorY + blockH, fillPaint)

            c.drawText(heading.uppercase(), MARGIN_X + 10f, cursorY + 13.5f, boldBodyPaint)
            var y = cursorY + 25.5f
            for (line in wrappedLines) {
                if (line.isEmpty()) {
                    y += paraGap
                } else {
                    c.drawText(line, MARGIN_X + 10f, y, bodyPaint)
                    y += lineH
                }
            }
            cursorY += blockH + 6f
        }
    }

    /**
     * Draws a crisp banking-grade table with automatic multi-page header repetition.
     * [colWeights] determine relative column widths (must sum ~1.0).
     * [rightAlignCols] specifies column indices to right-align (financial figures).
     * [boldRows] specifies row indices to render as highlighted total/summary rows.
     */
    fun drawTable(
        headers: List<String>,
        rows: List<List<String>>,
        colWeights: List<Float>,
        rightAlignCols: Set<Int> = emptySet(),
        boldRows: Set<Int> = emptySet(),
        sectionHeaderRows: Set<Int> = emptySet()
    ) {
        val totalWeight = colWeights.sum().coerceAtLeast(0.01f)
        val colWidths = colWeights.map { (it / totalWeight) * CONTENT_WIDTH }
        val colCount = headers.size
        val headerHeight = if (colCount >= 9) 17.5f else 19f
        val rowHeight = if (colCount >= 9) 14.8f else 16f
        val cellPad = if (colCount >= 9) 2.2f else 4f

        val origHeaderSize = tableHeaderPaint.textSize
        val origCellSize = tableCellPaint.textSize
        val origTotalSize = tableTotalPaint.textSize
        val scale = when {
            colCount >= 11 -> 0.72f
            colCount >= 9 -> 0.80f
            colCount == 8 -> 0.88f
            else -> 1.0f
        }
        val scaledHeaderSize = origHeaderSize * scale
        val scaledCellSize = origCellSize * scale
        val scaledTotalSize = origTotalSize * scale
        tableHeaderPaint.textSize = scaledHeaderSize
        tableHeaderRightPaint.textSize = scaledHeaderSize
        tableCellPaint.textSize = scaledCellSize
        tableCellRightPaint.textSize = scaledCellSize
        tableTotalPaint.textSize = scaledTotalSize
        tableTotalRightPaint.textSize = scaledTotalSize

        val headerEllipsisW = tableHeaderPaint.measureText("…")
        val cellEllipsisW = tableCellPaint.measureText("…")
        val totalEllipsisW = tableTotalPaint.measureText("…")
        val headerNumCharW = tableHeaderPaint.measureText("0") * 1.15f
        val cellNumCharW = tableCellPaint.measureText("0") * 1.15f
        val totalNumCharW = tableTotalPaint.measureText("0") * 1.15f
        val headerWideCharW = scaledHeaderSize * 0.85f
        val cellWideCharW = scaledCellSize * 0.85f
        val totalWideCharW = scaledTotalSize * 0.85f

        try {
            fun renderHeaderRow() {
                val c = canvas!!
                fillPaint.color = COLOR_NAVY
                c.drawRect(MARGIN_X, cursorY, PAGE_WIDTH - MARGIN_X, cursorY + headerHeight, fillPaint)
                var x = MARGIN_X
                val baselineY = cursorY + headerHeight * 0.66f
                headers.forEachIndexed { colIdx, text ->
                    val w = colWidths.getOrElse(colIdx) { 60f }
                    drawTableCellText(
                        c = c,
                        text = text,
                        x = x,
                        colWidth = w,
                        pad = cellPad,
                        baselineY = baselineY,
                        rightAlign = colIdx in rightAlignCols,
                        leftPaint = tableHeaderPaint,
                        rightPaint = tableHeaderRightPaint,
                        ellipsisWidth = headerEllipsisW,
                        numCharW = headerNumCharW,
                        wideCharW = headerWideCharW
                    )
                    x += w
                }
                cursorY += headerHeight
            }

            ensureSpace(headerHeight + rowHeight * min(3, rows.size.coerceAtLeast(1)))
            renderHeaderRow()
            strokePaint.color = COLOR_BORDER

            rows.forEachIndexed { rowIdx, cells ->
                val isSectionHeader = rowIdx in sectionHeaderRows
                val minNeeded = if (isSectionHeader) rowHeight * 2f else rowHeight
                if (cursorY + minNeeded > PAGE_HEIGHT - MARGIN_BOTTOM) {
                    startNewPage(false)
                    renderHeaderRow()
                    strokePaint.color = COLOR_BORDER
                }
                val c = canvas!!
                val baselineY = cursorY + rowHeight * 0.70f
                if (isSectionHeader) {
                    fillPaint.color = COLOR_SECTION_BG
                    c.drawRect(MARGIN_X, cursorY, PAGE_WIDTH - MARGIN_X, cursorY + rowHeight, fillPaint)
                    drawTableCellText(
                        c = c,
                        text = cells.firstOrNull().orEmpty(),
                        x = MARGIN_X,
                        colWidth = CONTENT_WIDTH,
                        pad = cellPad,
                        baselineY = baselineY,
                        rightAlign = false,
                        leftPaint = tableTotalPaint,
                        rightPaint = tableTotalRightPaint,
                        ellipsisWidth = totalEllipsisW,
                        numCharW = totalNumCharW,
                        wideCharW = totalWideCharW
                    )
                } else {
                    val isBold = rowIdx in boldRows
                    if (isBold) {
                        fillPaint.color = COLOR_ROW_TOTAL
                        c.drawRect(MARGIN_X, cursorY, PAGE_WIDTH - MARGIN_X, cursorY + rowHeight, fillPaint)
                    } else if (rowIdx % 2 == 1) {
                        fillPaint.color = COLOR_ROW_ALT
                        c.drawRect(MARGIN_X, cursorY, PAGE_WIDTH - MARGIN_X, cursorY + rowHeight, fillPaint)
                    }

                    val lPaint = if (isBold) tableTotalPaint else tableCellPaint
                    val rPaint = if (isBold) tableTotalRightPaint else tableCellRightPaint
                    val ellipsisW = if (isBold) totalEllipsisW else cellEllipsisW
                    val nCharW = if (isBold) totalNumCharW else cellNumCharW
                    val wCharW = if (isBold) totalWideCharW else cellWideCharW
                    var x = MARGIN_X
                    cells.forEachIndexed { colIdx, value ->
                        val w = colWidths.getOrElse(colIdx) { 60f }
                        drawTableCellText(
                            c = c,
                            text = value,
                            x = x,
                            colWidth = w,
                            pad = cellPad,
                            baselineY = baselineY,
                            rightAlign = colIdx in rightAlignCols,
                            leftPaint = lPaint,
                            rightPaint = rPaint,
                            ellipsisWidth = ellipsisW,
                            numCharW = nCharW,
                            wideCharW = wCharW
                        )
                        x += w
                    }
                }
                c.drawLine(MARGIN_X, cursorY + rowHeight, PAGE_WIDTH - MARGIN_X, cursorY + rowHeight, strokePaint)
                cursorY += rowHeight
            }
            cursorY += 10f
        } finally {
            tableHeaderPaint.textSize = origHeaderSize
            tableHeaderRightPaint.textSize = origHeaderSize
            tableCellPaint.textSize = origCellSize
            tableCellRightPaint.textSize = origCellSize
            tableTotalPaint.textSize = origTotalSize
            tableTotalRightPaint.textSize = origTotalSize
        }
    }

    private fun isCompactNumeric(text: String): Boolean {
        for (i in 0 until text.length) {
            val ch = text[i]
            val ok = (ch in '0'..'9') || ch == ',' || ch == '.' || ch == '-' ||
                ch == '+' || ch == '%' || ch == 'x' || ch == ' ' || ch == '₹' ||
                ch == '—' || ch == '(' || ch == ')' || ch == '/'
            if (!ok) return false
        }
        return true
    }

    private fun drawTableCellText(
        c: Canvas,
        text: String,
        x: Float,
        colWidth: Float,
        pad: Float,
        baselineY: Float,
        rightAlign: Boolean,
        leftPaint: Paint,
        rightPaint: Paint,
        ellipsisWidth: Float,
        numCharW: Float,
        wideCharW: Float
    ) {
        if (text.isEmpty()) return
        val maxW = (colWidth - pad * 2f).coerceAtLeast(8f)
        val upperBoundW = text.length * if (isCompactNumeric(text)) numCharW else wideCharW
        if (upperBoundW <= maxW || leftPaint.measureText(text) <= maxW) {
            if (rightAlign) {
                c.drawText(text, x + colWidth - pad, baselineY, rightPaint)
            } else {
                c.drawText(text, x + pad, baselineY, leftPaint)
            }
            return
        }
        val availW = (maxW - ellipsisWidth).coerceAtLeast(1f)
        val count = leftPaint.breakText(text, true, availW, null).coerceIn(1, text.length)
        val clipped = text.substring(0, count).trimEnd() + "…"
        if (rightAlign) {
            c.drawText(clipped, x + colWidth - pad, baselineY, rightPaint)
        } else {
            c.drawText(clipped, x + pad, baselineY, leftPaint)
        }
    }

    fun drawConsultantSignatureBlock(consultant: ConsultantProfile) {
        ensureSpace(96f)
        val c = canvas!!
        cursorY += 8f
        val rect = RectF(MARGIN_X, cursorY, PAGE_WIDTH - MARGIN_X, cursorY + 84f)
        fillPaint.color = COLOR_ROW_ALT
        c.drawRoundRect(rect, 6f, 6f, fillPaint)
        strokePaint.color = COLOR_BORDER
        c.drawRoundRect(rect, 6f, 6f, strokePaint)

        c.drawText("PREPARED BY", MARGIN_X + 12f, cursorY + 18f, boldBodyPaint)
        val name = listOf(consultant.consultantName, consultant.firmName)
            .filter { it.isNotBlank() }
            .joinToString(" | ")
            .ifBlank { "Authorized Project Finance Consultant" }
        c.drawText(name, MARGIN_X + 12f, cursorY + 34f, titlePaint)
        c.drawText(consultant.qualification.ifBlank { "Bank Loan & CMA Consultant" }, MARGIN_X + 12f, cursorY + 49f, bodyPaint)
        val contact = listOf(consultant.phone, consultant.email).filter { it.isNotBlank() }.joinToString(" • ")
        if (contact.isNotBlank()) {
            c.drawText(contact, MARGIN_X + 12f, cursorY + 63f, footerPaint)
        }
        if (consultant.officeAddress.isNotBlank()) {
            c.drawText(ellipsize(consultant.officeAddress, CONTENT_WIDTH - 150f, footerPaint), MARGIN_X + 12f, cursorY + 75f, footerPaint)
        }

        val sigBitmap = loadBitmapSafe(consultant.signatureFilePath, 220, 90)
        if (sigBitmap != null) {
            val dst = RectF(PAGE_WIDTH - MARGIN_X - 125f, cursorY + 12f, PAGE_WIDTH - MARGIN_X - 12f, cursorY + 62f)
            c.drawBitmap(sigBitmap, null, dst, null)
            sigBitmap.recycle()
        }
        c.drawText("Signature & Stamp", PAGE_WIDTH - MARGIN_X - 110f, cursorY + 75f, footerPaint)
        cursorY += 94f
    }

    /**
     * Draws a compact grouped vector bar chart comparing two 5-year financial series
     * (e.g., Gross Sales vs. Net Profit After Tax) directly onto the PDF canvas.
     */
    fun drawFinancialTrendChart(
        title: String,
        labels: List<String>,
        primarySeriesLabel: String,
        primaryValues: List<Double>,
        secondarySeriesLabel: String,
        secondaryValues: List<Double>,
        formatCompact: (Double) -> String
    ) {
        if (labels.isEmpty() || primaryValues.isEmpty()) return
        val chartBoxHeight = 166f
        ensureSpace(chartBoxHeight + 10f)
        val c = canvas!!

        val boxRect = RectF(MARGIN_X, cursorY, PAGE_WIDTH - MARGIN_X, cursorY + chartBoxHeight)
        fillPaint.color = Color.WHITE
        c.drawRoundRect(boxRect, 6f, 6f, fillPaint)
        strokePaint.color = COLOR_BORDER
        c.drawRoundRect(boxRect, 6f, 6f, strokePaint)

        // Chart Title & Legend
        c.drawText(title, MARGIN_X + 12f, cursorY + 17f, boldBodyPaint)

        val legendY = cursorY + 14f
        val legendPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_SLATE
            textSize = 7.6f
            typeface = TYPEFACE_SANS_BOLD
        }
        val secWidth = legendPaint.measureText(secondarySeriesLabel)
        val secX = PAGE_WIDTH - MARGIN_X - 12f - secWidth
        fillPaint.color = COLOR_EMERALD
        c.drawRect(secX - 11f, legendY - 6f, secX - 4f, legendY + 1f, fillPaint)
        c.drawText(secondarySeriesLabel, secX, legendY + 1f, legendPaint)

        val priWidth = legendPaint.measureText(primarySeriesLabel)
        val priX = secX - 24f - priWidth
        fillPaint.color = COLOR_NAVY
        c.drawRect(priX - 11f, legendY - 6f, priX - 4f, legendY + 1f, fillPaint)
        c.drawText(primarySeriesLabel, priX, legendY + 1f, legendPaint)

        // Plot Area
        val plotLeft = MARGIN_X + 54f
        val plotRight = PAGE_WIDTH - MARGIN_X - 14f
        val plotTop = cursorY + 34f
        val plotBottom = cursorY + chartBoxHeight - 24f
        val plotWidth = (plotRight - plotLeft).coerceAtLeast(40f)
        val plotHeight = (plotBottom - plotTop).coerceAtLeast(40f)

        val maxVal = (primaryValues + secondaryValues)
            .map { if (it.isFinite()) kotlin.math.max(0.0, it) else 0.0 }
            .maxOrNull()
            ?.coerceAtLeast(1.0) ?: 1.0

        // Horizontal grid lines (0%, 50%, 100%)
        val axisLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 7.0f
            textAlign = Paint.Align.RIGHT
        }
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.5f
            color = COLOR_GRID
        }
        listOf(0f, 0.5f, 1.0f).forEach { frac ->
            val y = plotBottom - (plotHeight * frac)
            c.drawLine(plotLeft, y, plotRight, y, gridPaint)
            c.drawText(formatCompact(maxVal * frac), plotLeft - 6f, y + 2.5f, axisLabelPaint)
        }

        // Baseline
        strokePaint.color = COLOR_BORDER
        c.drawLine(plotLeft, plotBottom, plotRight, plotBottom, strokePaint)

        // Grouped Bars
        val groupCount = labels.size
        val groupSlot = plotWidth / groupCount.toFloat()
        val barWidth = (groupSlot * 0.28f).coerceIn(10f, 26f)
        val barGap = 4f
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_NAVY
            textSize = 6.8f
            typeface = TYPEFACE_SANS_BOLD
            textAlign = Paint.Align.CENTER
        }
        val xLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_SLATE
            textSize = 7.8f
            typeface = TYPEFACE_SANS_BOLD
            textAlign = Paint.Align.CENTER
        }

        labels.forEachIndexed { idx, lbl ->
            val centerX = plotLeft + groupSlot * (idx + 0.5f)
            val v1 = primaryValues.getOrElse(idx) { 0.0 }.coerceAtLeast(0.0)
            val v2 = secondaryValues.getOrElse(idx) { 0.0 }.coerceAtLeast(0.0)

            val h1 = ((v1 / maxVal) * plotHeight).toFloat()
            val h2 = ((v2 / maxVal) * plotHeight).toFloat()

            val left1 = centerX - barGap / 2f - barWidth
            val right1 = centerX - barGap / 2f
            val left2 = centerX + barGap / 2f
            val right2 = centerX + barGap / 2f + barWidth

            fillPaint.color = COLOR_NAVY
            c.drawRect(left1, plotBottom - h1, right1, plotBottom, fillPaint)
            fillPaint.color = COLOR_EMERALD
            c.drawRect(left2, plotBottom - h2, right2, plotBottom, fillPaint)

            // Value labels above bars
            valuePaint.color = COLOR_NAVY
            c.drawText(formatCompact(v1), (left1 + right1) / 2f, (plotBottom - h1 - 3f).coerceAtLeast(plotTop - 2f), valuePaint)
            valuePaint.color = COLOR_EMERALD
            c.drawText(formatCompact(v2), (left2 + right2) / 2f, (plotBottom - h2 - 3f).coerceAtLeast(plotTop - 2f), valuePaint)

            // X-axis year label
            c.drawText(lbl, centerX, plotBottom + 13f, xLabelPaint)
        }

        cursorY += chartBoxHeight + 10f
    }

    /**
     * Draws a crisp single-series vector bar chart with a dashed horizontal banking
     * benchmark reference line and ACCEPTABLE/REVIEW pill badge for CMA ratio analytics.
     */
    fun drawCmaRatioBenchmarkChart(
        title: String,
        subtitle: String,
        labels: List<String>,
        values: List<Double>,
        benchmarkValue: Double,
        benchmarkLabel: String,
        isAcceptable: Boolean,
        barColor: Int = COLOR_NAVY,
        floorValue: Double? = null,
        floorLabel: String? = null,
        colorCodeByThresholds: Boolean = false,
        formatValue: (Double) -> String = { String.format(java.util.Locale.US, "%.2fx", it) }
    ) {
        if (labels.isEmpty() || values.isEmpty()) return
        val chartBoxHeight = 152f
        ensureSpace(chartBoxHeight + 10f)
        val c = canvas!!

        val boxRect = RectF(MARGIN_X, cursorY, PAGE_WIDTH - MARGIN_X, cursorY + chartBoxHeight)
        fillPaint.color = Color.WHITE
        c.drawRoundRect(boxRect, 6f, 6f, fillPaint)
        strokePaint.color = COLOR_BORDER
        c.drawRoundRect(boxRect, 6f, 6f, strokePaint)

        // Title & Subtitle
        c.drawText(title, MARGIN_X + 12f, cursorY + 16f, boldBodyPaint)
        c.drawText(subtitle, MARGIN_X + 12f, cursorY + 27f, footerPaint)

        // Status Pill Badge (top-right)
        val statusLabel = if (isAcceptable) "ACCEPTABLE" else "REVIEW"
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isAcceptable) COLOR_OK_TEXT else COLOR_WARN_TEXT
            textSize = 7.4f
            typeface = TYPEFACE_SANS_BOLD
        }
        val pillW = pillPaint.measureText(statusLabel) + 14f
        val pillRect = RectF(PAGE_WIDTH - MARGIN_X - 10f - pillW, cursorY + 7f, PAGE_WIDTH - MARGIN_X - 10f, cursorY + 21f)
        fillPaint.color = if (isAcceptable) COLOR_OK_BG else COLOR_WARN_BG
        c.drawRoundRect(pillRect, 7f, 7f, fillPaint)
        c.drawText(statusLabel, pillRect.left + 7f, pillRect.top + 10f, pillPaint)

        // Plot Area
        val plotLeft = MARGIN_X + 44f
        val plotRight = PAGE_WIDTH - MARGIN_X - 14f
        val plotTop = cursorY + 42f
        val plotBottom = cursorY + chartBoxHeight - 22f
        val plotWidth = (plotRight - plotLeft).coerceAtLeast(40f)
        val plotHeight = (plotBottom - plotTop).coerceAtLeast(36f)

        val safeValues = values.map { if (it.isFinite()) kotlin.math.max(0.0, it) else 0.0 }
        val maxVal = kotlin.math.max(
            safeValues.maxOrNull() ?: 1.0,
            benchmarkValue * 1.35
        ).coerceAtLeast(0.5) * 1.15

        val axisLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 6.9f
            textAlign = Paint.Align.RIGHT
        }
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.5f
            color = COLOR_GRID
        }
        listOf(0f, 0.5f, 1.0f).forEach { frac ->
            val y = plotBottom - (plotHeight * frac)
            c.drawLine(plotLeft, y, plotRight, y, gridPaint)
            c.drawText(formatValue(maxVal * frac), plotLeft - 5f, y + 2.5f, axisLabelPaint)
        }

        // Bars
        val slotW = plotWidth / labels.size.toFloat()
        val barW = (slotW * 0.42f).coerceIn(16f, 36f)
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = barColor
            textSize = 7.2f
            typeface = TYPEFACE_SANS_BOLD
            textAlign = Paint.Align.CENTER
        }
        val xLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_SLATE
            textSize = 7.6f
            typeface = TYPEFACE_SANS_BOLD
            textAlign = Paint.Align.CENTER
        }

        labels.forEachIndexed { idx, lbl ->
            val cx = plotLeft + slotW * (idx + 0.5f)
            val v = safeValues.getOrElse(idx) { 0.0 }
            val barH = ((v / maxVal) * plotHeight).toFloat().coerceIn(0f, plotHeight)
            val rect = RectF(cx - barW / 2f, plotBottom - barH, cx + barW / 2f, plotBottom)
            val resolvedBarColor = if (colorCodeByThresholds) {
                when {
                    v >= benchmarkValue -> COLOR_EMERALD
                    floorValue != null && v >= floorValue -> COLOR_GOLD
                    else -> COLOR_DANGER_RED
                }
            } else {
                barColor
            }
            fillPaint.color = resolvedBarColor
            c.drawRoundRect(rect, 3f, 3f, fillPaint)
            valuePaint.color = resolvedBarColor
            c.drawText(formatValue(v), cx, (plotBottom - barH - 3f).coerceAtLeast(plotTop - 2f), valuePaint)
            c.drawText(lbl, cx, plotBottom + 12f, xLabelPaint)
        }

        // Dashed Horizontal Banking Benchmark Line (Target)
        val benchY = plotBottom - ((benchmarkValue / maxVal) * plotHeight).toFloat().coerceIn(0f, plotHeight)
        val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
            color = if (colorCodeByThresholds) COLOR_EMERALD else COLOR_GOLD
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(6f, 4f), 0f)
        }
        c.drawLine(plotLeft, benchY, plotRight, benchY, dashPaint)

        val benchLblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (colorCodeByThresholds) COLOR_EMERALD else COLOR_GOLD
            textSize = 6.9f
            typeface = TYPEFACE_SANS_BOLD
            textAlign = Paint.Align.RIGHT
        }
        c.drawText(benchmarkLabel, plotRight - 2f, (benchY - 3f).coerceAtLeast(plotTop + 4f), benchLblPaint)

        // Optional Secondary Floor Threshold Line (e.g. Min 1.25x Bank Floor)
        if (floorValue != null && floorValue > 0.0) {
            val floorY = plotBottom - ((floorValue / maxVal) * plotHeight).toFloat().coerceIn(0f, plotHeight)
            val floorDashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.1f
                color = COLOR_GOLD
                pathEffect = android.graphics.DashPathEffect(floatArrayOf(4f, 4f), 0f)
            }
            c.drawLine(plotLeft, floorY, plotRight, floorY, floorDashPaint)

            if (!floorLabel.isNullOrBlank()) {
                val floorLblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = COLOR_WARN_TEXT
                    textSize = 6.6f
                    typeface = TYPEFACE_SANS_BOLD
                    textAlign = Paint.Align.RIGHT
                }
                c.drawText(floorLabel, plotRight - 2f, (floorY + 8.5f).coerceAtMost(plotBottom - 2f), floorLblPaint)
            }
        }

        strokePaint.color = COLOR_BORDER
        c.drawLine(plotLeft, plotBottom, plotRight, plotBottom, strokePaint)
        cursorY += chartBoxHeight + 10f
    }

    /**
     * Draws a comparative Break-Even Sales vs. Projected Gross Sales vector bar chart
     * with Margin of Safety shading and banking safety band pill badge.
     */
    fun drawBreakEvenBreakdownChart(
        title: String,
        subtitle: String,
        labels: List<String>,
        projectedSales: List<Double>,
        breakEvenSales: List<Double>,
        safetyBadge: String,
        isHealthy: Boolean,
        formatCompact: (Double) -> String
    ) {
        if (labels.isEmpty() || projectedSales.isEmpty()) return
        val chartBoxHeight = 160f
        ensureSpace(chartBoxHeight + 10f)
        val c = canvas!!

        val boxRect = RectF(MARGIN_X, cursorY, PAGE_WIDTH - MARGIN_X, cursorY + chartBoxHeight)
        fillPaint.color = Color.WHITE
        c.drawRoundRect(boxRect, 6f, 6f, fillPaint)
        strokePaint.color = COLOR_BORDER
        c.drawRoundRect(boxRect, 6f, 6f, strokePaint)

        c.drawText(title, MARGIN_X + 12f, cursorY + 16f, boldBodyPaint)
        c.drawText(ellipsize(subtitle, CONTENT_WIDTH - 130f, footerPaint), MARGIN_X + 12f, cursorY + 27f, footerPaint)

        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isHealthy) COLOR_OK_TEXT else COLOR_WARN_TEXT
            textSize = 7.2f
            typeface = TYPEFACE_SANS_BOLD
        }
        val pillW = pillPaint.measureText(safetyBadge) + 14f
        val pillRect = RectF(PAGE_WIDTH - MARGIN_X - 10f - pillW, cursorY + 7f, PAGE_WIDTH - MARGIN_X - 10f, cursorY + 21f)
        fillPaint.color = if (isHealthy) COLOR_OK_BG else COLOR_WARN_BG
        c.drawRoundRect(pillRect, 7f, 7f, fillPaint)
        c.drawText(safetyBadge, pillRect.left + 7f, pillRect.top + 10f, pillPaint)

        // Legend row
        val legendPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_SLATE
            textSize = 7.2f
            typeface = TYPEFACE_SANS_BOLD
        }
        val legendY = cursorY + 38f
        fillPaint.color = COLOR_NAVY
        c.drawRect(MARGIN_X + 12f, legendY - 5.5f, MARGIN_X + 19f, legendY + 1f, fillPaint)
        c.drawText("Projected Sales", MARGIN_X + 23f, legendY + 1f, legendPaint)
        fillPaint.color = COLOR_GOLD
        c.drawRect(MARGIN_X + 104f, legendY - 5.5f, MARGIN_X + 111f, legendY + 1f, fillPaint)
        c.drawText("Break-Even Sales", MARGIN_X + 115f, legendY + 1f, legendPaint)

        val plotLeft = MARGIN_X + 52f
        val plotRight = PAGE_WIDTH - MARGIN_X - 14f
        val plotTop = cursorY + 49f
        val plotBottom = cursorY + chartBoxHeight - 22f
        val plotWidth = (plotRight - plotLeft).coerceAtLeast(40f)
        val plotHeight = (plotBottom - plotTop).coerceAtLeast(36f)

        val maxVal = (projectedSales + breakEvenSales).maxOfOrNull { kotlin.math.max(0.0, it) }
            ?.coerceAtLeast(1.0) ?: 1.0

        val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 6.8f
            textAlign = Paint.Align.RIGHT
        }
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.5f
            color = COLOR_GRID
        }
        listOf(0f, 0.5f, 1.0f).forEach { frac ->
            val y = plotBottom - (plotHeight * frac)
            c.drawLine(plotLeft, y, plotRight, y, gridPaint)
            c.drawText(formatCompact(maxVal * frac), plotLeft - 5f, y + 2.5f, axisPaint)
        }

        val slotW = plotWidth / labels.size.toFloat()
        val barW = (slotW * 0.28f).coerceIn(8f, 22f)
        val gap = 3f
        val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = if (labels.size > 7) 5.8f else 6.6f
            typeface = TYPEFACE_SANS_BOLD
            textAlign = Paint.Align.CENTER
        }
        val xLblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_SLATE
            textSize = 7.4f
            typeface = TYPEFACE_SANS_BOLD
            textAlign = Paint.Align.CENTER
        }

        labels.forEachIndexed { idx, lbl ->
            val cx = plotLeft + slotW * (idx + 0.5f)
            val sVal = projectedSales.getOrElse(idx) { 0.0 }.coerceAtLeast(0.0)
            val bVal = breakEvenSales.getOrElse(idx) { 0.0 }.coerceAtLeast(0.0)
            val hSales = ((sVal / maxVal) * plotHeight).toFloat().coerceIn(0f, plotHeight)
            val hBep = ((bVal / maxVal) * plotHeight).toFloat().coerceIn(0f, plotHeight)

            val l1 = cx - gap / 2f - barW
            val r1 = cx - gap / 2f
            val l2 = cx + gap / 2f
            val r2 = cx + gap / 2f + barW

            fillPaint.color = COLOR_NAVY
            c.drawRect(l1, plotBottom - hSales, r1, plotBottom, fillPaint)
            fillPaint.color = COLOR_GOLD
            c.drawRect(l2, plotBottom - hBep, r2, plotBottom, fillPaint)

            if (labels.size <= 7 || idx % 2 == 0 || idx == labels.lastIndex) {
                valPaint.color = COLOR_NAVY
                c.drawText(formatCompact(sVal), (l1 + r1) / 2f, (plotBottom - hSales - 2.5f).coerceAtLeast(plotTop - 1f), valPaint)
                valPaint.color = COLOR_WARN_TEXT
                c.drawText(formatCompact(bVal), (l2 + r2) / 2f, (plotBottom - hBep - 2.5f).coerceAtLeast(plotTop - 1f), valPaint)
            }
            c.drawText(lbl, cx, plotBottom + 12f, xLblPaint)
        }

        strokePaint.color = COLOR_BORDER
        c.drawLine(plotLeft, plotBottom, plotRight, plotBottom, strokePaint)
        cursorY += chartBoxHeight + 10f
    }

    /**
     * Draws a Sensitivity Stress-Test Bar Chart plotting Cash-Flow DSCR across revenue
     * growth shocks (-15% to +15%) with a dashed 1.25x banking floor line.
     */
    fun drawSensitivityBarChart(
        title: String,
        subtitle: String,
        labels: List<String>,
        dscrValues: List<Double>,
        baseIndex: Int,
        floorValue: Double = 1.25
    ) {
        if (labels.isEmpty() || dscrValues.isEmpty()) return
        val chartBoxHeight = 148f
        ensureSpace(chartBoxHeight + 10f)
        val c = canvas!!

        val boxRect = RectF(MARGIN_X, cursorY, PAGE_WIDTH - MARGIN_X, cursorY + chartBoxHeight)
        fillPaint.color = Color.WHITE
        c.drawRoundRect(boxRect, 6f, 6f, fillPaint)
        strokePaint.color = COLOR_BORDER
        c.drawRoundRect(boxRect, 6f, 6f, strokePaint)

        c.drawText(title, MARGIN_X + 12f, cursorY + 16f, boldBodyPaint)
        c.drawText(ellipsize(subtitle, CONTENT_WIDTH - 24f, footerPaint), MARGIN_X + 12f, cursorY + 27f, footerPaint)

        val plotLeft = MARGIN_X + 44f
        val plotRight = PAGE_WIDTH - MARGIN_X - 14f
        val plotTop = cursorY + 40f
        val plotBottom = cursorY + chartBoxHeight - 22f
        val plotWidth = (plotRight - plotLeft).coerceAtLeast(40f)
        val plotHeight = (plotBottom - plotTop).coerceAtLeast(36f)

        val maxVal = kotlin.math.max(
            dscrValues.maxOfOrNull { kotlin.math.max(0.0, it) } ?: 1.5,
            floorValue * 1.4
        ).coerceAtLeast(1.0) * 1.15

        val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 6.9f
            textAlign = Paint.Align.RIGHT
        }
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.5f
            color = COLOR_GRID
        }
        listOf(0f, 0.5f, 1.0f).forEach { frac ->
            val y = plotBottom - (plotHeight * frac)
            c.drawLine(plotLeft, y, plotRight, y, gridPaint)
            c.drawText(String.format(java.util.Locale.US, "%.2fx", maxVal * frac), plotLeft - 5f, y + 2.5f, axisPaint)
        }

        val slotW = plotWidth / labels.size.toFloat()
        val barW = (slotW * 0.46f).coerceIn(14f, 34f)
        val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 6.9f
            typeface = TYPEFACE_SANS_BOLD
            textAlign = Paint.Align.CENTER
        }
        val xLblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_SLATE
            textSize = 7.2f
            typeface = TYPEFACE_SANS_BOLD
            textAlign = Paint.Align.CENTER
        }

        labels.forEachIndexed { idx, lbl ->
            val cx = plotLeft + slotW * (idx + 0.5f)
            val v = dscrValues.getOrElse(idx) { 0.0 }.coerceAtLeast(0.0)
            val barH = ((v / maxVal) * plotHeight).toFloat().coerceIn(0f, plotHeight)
            val barColor = when {
                idx == baseIndex -> COLOR_NAVY
                v >= floorValue -> COLOR_EMERALD
                else -> COLOR_DANGER_RED
            }
            fillPaint.color = barColor
            c.drawRoundRect(RectF(cx - barW / 2f, plotBottom - barH, cx + barW / 2f, plotBottom), 3f, 3f, fillPaint)
            valPaint.color = barColor
            c.drawText(String.format(java.util.Locale.US, "%.2fx", v), cx, (plotBottom - barH - 3f).coerceAtLeast(plotTop - 2f), valPaint)
            c.drawText(lbl, cx, plotBottom + 12f, xLblPaint)
        }

        val floorY = plotBottom - ((floorValue / maxVal) * plotHeight).toFloat().coerceIn(0f, plotHeight)
        val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
            color = COLOR_GOLD
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(6f, 4f), 0f)
        }
        c.drawLine(plotLeft, floorY, plotRight, floorY, dashPaint)
        val floorLblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_GOLD
            textSize = 6.9f
            typeface = TYPEFACE_SANS_BOLD
            textAlign = Paint.Align.RIGHT
        }
        c.drawText("Bank Floor ${String.format(java.util.Locale.US, "%.2fx", floorValue)}", plotRight - 2f, (floorY - 3f).coerceAtLeast(plotTop + 4f), floorLblPaint)

        strokePaint.color = COLOR_BORDER
        c.drawLine(plotLeft, plotBottom, plotRight, plotBottom, strokePaint)
        cursorY += chartBoxHeight + 10f
    }

    /**
     * Draws a stacked annual Principal vs. Interest amortization breakdown bar chart
     * showing yearly Principal Paid (Navy) and Interest Paid (Gold) with exact total labels.
     */
    fun drawAmortizationBreakdownChart(
        title: String,
        subtitle: String,
        labels: List<String>,
        principalValues: List<Double>,
        interestValues: List<Double>,
        formatCompact: (Double) -> String
    ) {
        val count = min(labels.size, min(principalValues.size, interestValues.size))
        if (count == 0) return

        val chartBoxHeight = 138f
        ensureSpace(chartBoxHeight + 10f)
        val c = canvas ?: return

        val boxTop = cursorY
        val boxBottom = boxTop + chartBoxHeight
        fillPaint.color = Color.WHITE
        c.drawRect(MARGIN_X, boxTop, MARGIN_X + CONTENT_WIDTH, boxBottom, fillPaint)
        strokePaint.color = COLOR_BORDER
        strokePaint.strokeWidth = 0.7f
        c.drawRect(MARGIN_X, boxTop, MARGIN_X + CONTENT_WIDTH, boxBottom, strokePaint)

        val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_NAVY
            textSize = 8.8f
            typeface = TYPEFACE_SANS_BOLD
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 7.1f
            typeface = TYPEFACE_SANS_NORMAL
        }
        c.drawText(title, MARGIN_X + 10f, boxTop + 13.5f, headPaint)
        c.drawText(subtitle, MARGIN_X + 10f, boxTop + 23.5f, subPaint)

        // Legend (top-right)
        val legendPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_SLATE
            textSize = 7.0f
            typeface = TYPEFACE_SANS_BOLD
        }
        val rightEdge = MARGIN_X + CONTENT_WIDTH - 10f
        val intLbl = "Interest"
        val prinLbl = "Principal"
        val intW = legendPaint.measureText(intLbl)
        val prinW = legendPaint.measureText(prinLbl)
        val intX = rightEdge - intW
        fillPaint.color = COLOR_GOLD
        c.drawRect(intX - 9f, boxTop + 8.5f, intX - 3f, boxTop + 14.5f, fillPaint)
        c.drawText(intLbl, intX, boxTop + 14f, legendPaint)

        val prinX = intX - 18f - prinW
        fillPaint.color = COLOR_NAVY
        c.drawRect(prinX - 9f, boxTop + 8.5f, prinX - 3f, boxTop + 14.5f, fillPaint)
        c.drawText(prinLbl, prinX, boxTop + 14f, legendPaint)

        val plotLeft = MARGIN_X + 46f
        val plotRight = MARGIN_X + CONTENT_WIDTH - 14f
        val plotTop = boxTop + 34f
        val plotBottom = boxBottom - 20f
        val plotW = (plotRight - plotLeft).coerceAtLeast(1f)
        val plotH = (plotBottom - plotTop).coerceAtLeast(1f)

        val safePrin = (0 until count).map { idx ->
            principalValues[idx].let { if (it.isFinite() && it > 0.0) it else 0.0 }
        }
        val safeInt = (0 until count).map { idx ->
            interestValues[idx].let { if (it.isFinite() && it > 0.0) it else 0.0 }
        }
        val totals = (0 until count).map { idx -> safePrin[idx] + safeInt[idx] }
        val maxTotal = (totals.maxOrNull() ?: 1.0).coerceAtLeast(1.0) * 1.18

        val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 6.8f
            typeface = TYPEFACE_SANS_NORMAL
            textAlign = Paint.Align.RIGHT
        }
        for (i in 0..3) {
            val tickVal = maxTotal * i / 3.0
            val y = plotBottom - (plotH * (i / 3f))
            strokePaint.color = COLOR_GRID
            strokePaint.strokeWidth = 0.5f
            c.drawLine(plotLeft, y, plotRight, y, strokePaint)
            c.drawText(formatCompact(tickVal), plotLeft - 5f, y + 2.4f, axisPaint)
        }

        val xPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_NAVY
            textSize = 7.4f
            typeface = TYPEFACE_SANS_BOLD
            textAlign = Paint.Align.CENTER
        }
        val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_SLATE
            textSize = 6.7f
            typeface = TYPEFACE_SANS_BOLD
            textAlign = Paint.Align.CENTER
        }

        val slotW = plotW / count
        val barW = (slotW * 0.46f).coerceIn(14f, 40f)
        for (i in 0 until count) {
            val cx = plotLeft + slotW * (i + 0.5f)
            val left = cx - barW / 2f
            val right = cx + barW / 2f

            val prinH = ((safePrin[i] / maxTotal) * plotH).toFloat().coerceAtLeast(0f)
            val intH = ((safeInt[i] / maxTotal) * plotH).toFloat().coerceAtLeast(0f)

            val prinTop = plotBottom - prinH
            val intTop = prinTop - intH

            if (prinH > 0.5f) {
                fillPaint.color = COLOR_NAVY
                c.drawRect(left, prinTop, right, plotBottom, fillPaint)
            }
            if (intH > 0.5f) {
                fillPaint.color = COLOR_GOLD
                c.drawRect(left, intTop, right, prinTop, fillPaint)
            }

            c.drawText(
                formatCompact(totals[i]),
                cx,
                (intTop - 3f).coerceAtLeast(plotTop + 4f),
                valPaint
            )
            c.drawText(labels[i], cx, plotBottom + 11f, xPaint)
        }

        strokePaint.color = COLOR_BORDER
        c.drawLine(plotLeft, plotBottom, plotRight, plotBottom, strokePaint)
        cursorY += chartBoxHeight + 10f
    }

    fun writeTo(outputStream: OutputStream): Int {
        return try {
            finishCurrentPage()
            val count = pageNumber
            document.writeTo(outputStream)
            count
        } finally {
            runCatching { document.close() }
        }
    }

    private fun finishCurrentPage() {
        currentPage?.let {
            drawWatermarkIfConfigured()
            document.finishPage(it)
            currentPage = null
            canvas = null
        }
    }

    private fun drawWrappedTextAt(
        c: Canvas,
        text: String,
        x: Float,
        startY: Float,
        maxWidth: Float,
        paint: Paint,
        lineHeight: Float
    ) {
        var y = startY
        for (line in wrapLines(text, maxWidth, paint)) {
            c.drawText(line, x, y, paint)
            y += lineHeight
        }
    }

    private fun wrapLines(text: String, maxWidth: Float, paint: Paint): List<String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (maxWidth <= 4f) return listOf(trimmed)
        val textSize = paint.textSize.coerceAtLeast(1f)
        // Fast single-line check (guaranteed to fit without JNI measureText)
        if (trimmed.length * textSize * 0.85f <= maxWidth) return listOf(trimmed)
        // Only measure full string when it might plausibly fit on one line
        if (trimmed.length * textSize * 0.42f <= maxWidth && paint.measureText(trimmed) <= maxWidth) {
            return listOf(trimmed)
        }

        val lines = mutableListOf<String>()
        val len = trimmed.length
        var start = 0
        while (start < len) {
            while (start < len && trimmed[start].isWhitespace()) start++
            if (start >= len) break

            val count = paint.breakText(trimmed, start, len, true, maxWidth, null).coerceAtLeast(1)
            val end = start + count
            if (end >= len) {
                lines.add(trimmed.substring(start, len).trimEnd())
                break
            }
            // Prefer breaking on the last whitespace inside the measured span for crisp word wrapping
            var breakPos = end
            if (!trimmed[end].isWhitespace()) {
                var ws = end - 1
                while (ws > start && !trimmed[ws].isWhitespace()) {
                    ws--
                }
                if (ws > start) {
                    breakPos = ws
                }
            }
            lines.add(trimmed.substring(start, breakPos).trimEnd())
            start = breakPos
        }
        return lines
    }

    private fun ellipsize(text: String, maxWidth: Float, paint: Paint): String {
        if (text.isEmpty() || maxWidth <= 2f) return text
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "…"
        val availWidth = (maxWidth - paint.measureText(ellipsis)).coerceAtLeast(1f)
        val count = paint.breakText(text, true, availWidth, null).coerceIn(1, text.length)
        return text.substring(0, count).trimEnd() + ellipsis
    }

    private fun loadBitmapSafe(path: String, reqW: Int, reqH: Int): Bitmap? {
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.exists()) return null
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            var sample = 1
            while (opts.outWidth / sample > reqW * 2 || opts.outHeight / sample > reqH * 2) {
                sample *= 2
            }
            BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        } catch (_: Exception) {
            null
        }
    }
}
