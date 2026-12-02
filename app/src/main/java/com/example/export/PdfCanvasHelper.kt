package com.example.export

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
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
    private val generatedDate: String
) {
    companion object {
        const val PAGE_WIDTH = 595 // A4 at 72 DPI
        const val PAGE_HEIGHT = 842
        const val MARGIN_X = 36f
        const val MARGIN_TOP = 46f
        const val MARGIN_BOTTOM = 44f
        val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN_X * 2)

        val COLOR_NAVY = Color.parseColor("#0D2B4E")
        val COLOR_EMERALD = Color.parseColor("#0D6E52")
        val COLOR_GOLD = Color.parseColor("#B8860B")
        val COLOR_SLATE = Color.parseColor("#334155")
        val COLOR_MUTED = Color.parseColor("#64748B")
        val COLOR_ROW_ALT = Color.parseColor("#F4F6F9")
        val COLOR_ROW_TOTAL = Color.parseColor("#E6EEF7")
        val COLOR_BORDER = Color.parseColor("#CBD5E1")
        val COLOR_WARN_BG = Color.parseColor("#FEF3C7")
        val COLOR_WARN_TEXT = Color.parseColor("#92400E")
        val COLOR_OK_BG = Color.parseColor("#DCFCE7")
        val COLOR_OK_TEXT = Color.parseColor("#166534")
    }

    private val document = PdfDocument()
    private var currentPage: PdfDocument.Page? = null
    private var canvas: Canvas? = null
    private var pageNumber = 0
    var cursorY = MARGIN_TOP
        private set

    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_NAVY
        textSize = 13f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_SLATE
        textSize = 9.2f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    private val boldBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_NAVY
        textSize = 9.2f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val tableHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 8.2f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val tableCellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_SLATE
        textSize = 8.0f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    private val tableTotalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_NAVY
        textSize = 8.2f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_MUTED
        textSize = 7.5f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.6f
        color = COLOR_BORDER
    }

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

    private fun drawRunningHeaderFooter() {
        val c = canvas ?: return
        // Top thin navy bar + running header
        val headerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 7.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        c.drawText(headerTitle.uppercase(), MARGIN_X, 24f, headerTextPaint)
        val rightLabel = "$applicantName  |  ESTIMATED PROJECTIONS"
        val rw = footerPaint.measureText(rightLabel)
        c.drawText(rightLabel, PAGE_WIDTH - MARGIN_X - rw, 24f, footerPaint)

        strokePaint.color = COLOR_GOLD
        strokePaint.strokeWidth = 1.0f
        c.drawLine(MARGIN_X, 30f, PAGE_WIDTH - MARGIN_X, 30f, strokePaint)
        strokePaint.color = COLOR_BORDER
        strokePaint.strokeWidth = 0.6f

        // Bottom footer
        val footerY = PAGE_HEIGHT - 22f
        c.drawLine(MARGIN_X, footerY - 10f, PAGE_WIDTH - MARGIN_X, footerY - 10f, strokePaint)
        c.drawText("Generated by LoanReport Pro • $generatedDate • Indicative Projections Only", MARGIN_X, footerY, footerPaint)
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
        consultant: ConsultantProfile
    ) {
        startNewPage(isCover = true)
        val c = canvas!!

        // Deep Navy top hero band
        fillPaint.color = COLOR_NAVY
        c.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 250f, fillPaint)

        // Burnished Gold accent stripe
        fillPaint.color = COLOR_GOLD
        c.drawRect(0f, 250f, PAGE_WIDTH.toFloat(), 256f, fillPaint)

        // Optional consultant logo top-right on cover
        val logoBitmap = loadBitmapSafe(consultant.logoFilePath, 140, 140)
        if (logoBitmap != null) {
            val logoBox = RectF(PAGE_WIDTH - MARGIN_X - 82f, 36f, PAGE_WIDTH - MARGIN_X, 118f)
            fillPaint.color = Color.WHITE
            c.drawRoundRect(logoBox, 8f, 8f, fillPaint)
            val pad = 6f
            val dst = RectF(logoBox.left + pad, logoBox.top + pad, logoBox.right - pad, logoBox.bottom - pad)
            c.drawBitmap(logoBitmap, null, dst, null)
            logoBitmap.recycle()
        }

        // Badge pill
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#EAB308")
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.08f
        }
        c.drawText(documentBadge.uppercase(), MARGIN_X, 66f, badgePaint)

        val heroTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 24f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        c.drawText(mainTitle, MARGIN_X, 108f, heroTitlePaint)

        val bizPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E2E8F0")
            textSize = 15f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        drawWrappedTextAt(c, businessName, MARGIN_X, 146f, CONTENT_WIDTH - 96f, bizPaint, 20f)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            textSize = 10.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        c.drawText("Industry: $industryName  •  Date: $generatedDate", MARGIN_X, 212f, subPaint)
        c.drawText("ALL FINANCIAL FIGURES ARE ESTIMATED PROJECTIONS FOR BANK APPRAISAL", MARGIN_X, 232f, badgePaint)

        // Facility Highlight Card
        cursorY = 286f
        fillPaint.color = COLOR_ROW_ALT
        val facRect = RectF(MARGIN_X, cursorY, PAGE_WIDTH - MARGIN_X, cursorY + 72f)
        c.drawRoundRect(facRect, 6f, 6f, fillPaint)
        strokePaint.color = COLOR_BORDER
        c.drawRoundRect(facRect, 6f, 6f, strokePaint)

        c.drawText("PROPOSED CREDIT FACILITY SUMMARY", MARGIN_X + 14f, cursorY + 20f, boldBodyPaint)
        drawWrappedTextAt(c, facilitySummary, MARGIN_X + 14f, cursorY + 38f, CONTENT_WIDTH - 28f, bodyPaint, 13f)
        cursorY += 94f

        // 2x3 KPI Grid
        val cardW = (CONTENT_WIDTH - 16f) / 2f
        val cardH = 54f
        kpis.take(6).forEachIndexed { idx, (label, value) ->
            val col = idx % 2
            val row = idx / 2
            val left = MARGIN_X + col * (cardW + 16f)
            val top = cursorY + row * (cardH + 12f)
            val rect = RectF(left, top, left + cardW, top + cardH)
            fillPaint.color = Color.WHITE
            c.drawRoundRect(rect, 6f, 6f, fillPaint)
            strokePaint.color = COLOR_BORDER
            c.drawRoundRect(rect, 6f, 6f, strokePaint)
            // Left gold accent bar
            fillPaint.color = if (idx % 2 == 0) COLOR_NAVY else COLOR_EMERALD
            c.drawRect(left, top, left + 4f, top + cardH, fillPaint)

            val lblP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_MUTED
                textSize = 8.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val valP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_NAVY
                textSize = 13.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            c.drawText(label.uppercase(), left + 14f, top + 20f, lblP)
            c.drawText(value, left + 14f, top + 41f, valP)
        }
        cursorY += ((kpis.take(6).size + 1) / 2) * (cardH + 12f) + 20f

        // Consultant Branding Footer on Cover
        val boxTop = PAGE_HEIGHT - 190f
        val boxRect = RectF(MARGIN_X, boxTop, PAGE_WIDTH - MARGIN_X, PAGE_HEIGHT - 84f)
        fillPaint.color = COLOR_ROW_ALT
        c.drawRoundRect(boxRect, 6f, 6f, fillPaint)
        strokePaint.color = COLOR_BORDER
        c.drawRoundRect(boxRect, 6f, 6f, strokePaint)

        c.drawText("PREPARED BY / PROJECT CONSULTANT", MARGIN_X + 14f, boxTop + 20f, boldBodyPaint)
        val firmLine = listOf(consultant.firmName, consultant.consultantName).filter { it.isNotBlank() }.joinToString(" — ")
            .ifBlank { "LoanReport Pro Financial Advisory" }
        val qualLine = consultant.qualification.ifBlank { "Bank Loan Project Report & CMA Specialist" }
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
        ensureSpace(36f)
        val c = canvas!!
        cursorY += 6f
        val prefix = if (sectionNum != null) "$sectionNum. " else ""
        fillPaint.color = COLOR_NAVY
        c.drawRect(MARGIN_X, cursorY, PAGE_WIDTH - MARGIN_X, cursorY + 20f, fillPaint)
        val hdrPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 10.2f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        c.drawText("$prefix${title.uppercase()}", MARGIN_X + 8f, cursorY + 13.5f, hdrPaint)
        fillPaint.color = COLOR_GOLD
        c.drawRect(MARGIN_X, cursorY + 20f, PAGE_WIDTH - MARGIN_X, cursorY + 22f, fillPaint)
        cursorY += 30f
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

        val tPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isWarning) COLOR_WARN_TEXT else COLOR_OK_TEXT
            textSize = 8.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        c.drawText(title, MARGIN_X + 10f, cursorY + 14f, tPaint)
        var y = cursorY + 27f
        for (line in lines) {
            c.drawText(line, MARGIN_X + 10f, y, bodyPaint)
            y += 12f
        }
        cursorY += height + 8f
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
        boldRows: Set<Int> = emptySet()
    ) {
        val totalWeight = colWeights.sum().coerceAtLeast(0.01f)
        val colWidths = colWeights.map { (it / totalWeight) * CONTENT_WIDTH }
        val headerHeight = 19f
        val rowHeight = 16f

        fun renderHeaderRow() {
            val c = canvas!!
            fillPaint.color = COLOR_NAVY
            c.drawRect(MARGIN_X, cursorY, PAGE_WIDTH - MARGIN_X, cursorY + headerHeight, fillPaint)
            var x = MARGIN_X
            headers.forEachIndexed { colIdx, text ->
                val w = colWidths.getOrElse(colIdx) { 60f }
                val clipped = ellipsize(text, w - 8f, tableHeaderPaint)
                val tx = if (colIdx in rightAlignCols) {
                    x + w - 4f - tableHeaderPaint.measureText(clipped)
                } else {
                    x + 4f
                }
                c.drawText(clipped, tx, cursorY + 12.5f, tableHeaderPaint)
                x += w
            }
            cursorY += headerHeight
        }

        ensureSpace(headerHeight + rowHeight * min(3, rows.size.coerceAtLeast(1)))
        renderHeaderRow()

        rows.forEachIndexed { rowIdx, cells ->
            if (cursorY + rowHeight > PAGE_HEIGHT - MARGIN_BOTTOM) {
                startNewPage(false)
                renderHeaderRow()
            }
            val c = canvas!!
            val isBold = rowIdx in boldRows
            if (isBold) {
                fillPaint.color = COLOR_ROW_TOTAL
                c.drawRect(MARGIN_X, cursorY, PAGE_WIDTH - MARGIN_X, cursorY + rowHeight, fillPaint)
            } else if (rowIdx % 2 == 1) {
                fillPaint.color = COLOR_ROW_ALT
                c.drawRect(MARGIN_X, cursorY, PAGE_WIDTH - MARGIN_X, cursorY + rowHeight, fillPaint)
            }

            val cellPaint = if (isBold) tableTotalPaint else tableCellPaint
            var x = MARGIN_X
            cells.forEachIndexed { colIdx, value ->
                val w = colWidths.getOrElse(colIdx) { 60f }
                val clipped = ellipsize(value, w - 8f, cellPaint)
                val tx = if (colIdx in rightAlignCols) {
                    x + w - 4f - cellPaint.measureText(clipped)
                } else {
                    x + 4f
                }
                c.drawText(clipped, tx, cursorY + 11.2f, cellPaint)
                x += w
            }
            strokePaint.color = COLOR_BORDER
            c.drawLine(MARGIN_X, cursorY + rowHeight, PAGE_WIDTH - MARGIN_X, cursorY + rowHeight, strokePaint)
            cursorY += rowHeight
        }
        cursorY += 10f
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

        c.drawText("CERTIFIED & PREPARED BY", MARGIN_X + 12f, cursorY + 18f, boldBodyPaint)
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

    fun writeTo(outputStream: OutputStream) {
        finishCurrentPage()
        document.writeTo(outputStream)
        document.close()
    }

    private fun finishCurrentPage() {
        currentPage?.let {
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
        val words = text.split(Regex("\\s+"))
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = StringBuilder(candidate)
            } else {
                if (current.isNotEmpty()) lines.add(current.toString())
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return lines
    }

    private fun ellipsize(text: String, maxWidth: Float, paint: Paint): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end) + "…"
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
