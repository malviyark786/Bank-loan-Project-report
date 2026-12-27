package com.example.engine

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

object FormatUtils {

    private val twoDecFormat = object : ThreadLocal<DecimalFormat>() {
        override fun initialValue(): DecimalFormat =
            DecimalFormat("0.00", DecimalFormatSymbols(Locale.US))
    }

    private val oneDecFormat = object : ThreadLocal<DecimalFormat>() {
        override fun initialValue(): DecimalFormat =
            DecimalFormat("0.0", DecimalFormatSymbols(Locale.US))
    }

    private val shortDateFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("dd MMM yyyy", Locale.US)
    }

    private val fileNameSanitizeRegex = Regex("[^A-Za-z0-9_\\-]")

    fun formatTodayDate(): String = shortDateFormat.get()!!.format(Date())

    /**
     * Formats an amount in Indian numbering system (e.g., ₹12,50,000 or -₹1,25,000)
     * using a single-pass StringBuilder to avoid intermediate collection allocations.
     */
    fun formatInr(amount: Double, showSymbol: Boolean = true): String {
        if (!amount.isFinite()) return if (showSymbol) "₹0" else "0"
        val rounded = amount.roundToLong()
        val isNegative = rounded < 0L
        val digits = abs(rounded).toString()
        val len = digits.length

        val sb = StringBuilder(len + 6)
        if (isNegative) sb.append('-')
        if (showSymbol) sb.append('₹')

        if (len <= 3) {
            sb.append(digits)
            return sb.toString()
        }

        val restLen = len - 3
        val firstGroup = if (restLen % 2 == 1) 1 else 2
        var idx = 0
        sb.append(digits, 0, firstGroup)
        idx += firstGroup
        while (idx < restLen) {
            sb.append(',')
            sb.append(digits, idx, idx + 2)
            idx += 2
        }
        sb.append(',')
        sb.append(digits, restLen, len)
        return sb.toString()
    }

    /**
     * Compact Indian currency representation (e.g. ₹12.50 L, ₹1.20 Cr).
     */
    fun formatInrCompact(amount: Double): String {
        if (!amount.isFinite()) return "₹0"
        val absVal = abs(amount)
        val sign = if (amount < 0) "-" else ""
        return when {
            absVal >= 10_000_000.0 -> "${sign}₹${twoDecFormat.get()!!.format(absVal / 10_000_000.0)} Cr"
            absVal >= 100_000.0 -> "${sign}₹${twoDecFormat.get()!!.format(absVal / 100_000.0)} L"
            absVal >= 1_000.0 -> "${sign}₹${oneDecFormat.get()!!.format(absVal / 1_000.0)} K"
            else -> formatInr(amount)
        }
    }

    /**
     * Formats in Lakhs (₹ in Lakhs) for compact banking CMA tables if needed.
     */
    fun formatLakhs(amount: Double): String = twoDecFormat.get()!!.format(amount / 100_000.0)

    fun formatPercent(value: Double, decimals: Int = 1): String {
        val fmt = if (decimals == 2) twoDecFormat.get()!! else oneDecFormat.get()!!
        return "${fmt.format(value)}%"
    }

    fun formatRatio(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "N/A"
        return "${twoDecFormat.get()!!.format(value)}x"
    }

    fun formatDecimal(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "N/A"
        return twoDecFormat.get()!!.format(value)
    }

    fun sanitizeFileName(name: String): String {
        val cleaned = name.trim().replace(fileNameSanitizeRegex, "_")
        return cleaned.ifBlank { "Project_Report_Pro" }.take(40)
    }
}
