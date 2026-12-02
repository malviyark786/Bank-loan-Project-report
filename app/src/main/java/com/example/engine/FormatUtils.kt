package com.example.engine

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

object FormatUtils {

    private val twoDecFormat = DecimalFormat("0.00", DecimalFormatSymbols(Locale.US))
    private val oneDecFormat = DecimalFormat("0.0", DecimalFormatSymbols(Locale.US))

    /**
     * Formats an amount in Indian numbering system (e.g., ₹12,50,000 or -₹1,25,000).
     */
    fun formatInr(amount: Double, showSymbol: Boolean = true): String {
        val rounded = amount.roundToLong()
        val isNegative = rounded < 0
        val absStr = abs(rounded).toString()
        val formatted = if (absStr.length <= 3) {
            absStr
        } else {
            val lastThree = absStr.takeLast(3)
            val rest = absStr.dropLast(3)
            val groupedRest = rest.reversed().chunked(2).joinToString(",").reversed()
            "$groupedRest,$lastThree"
        }
        val prefix = if (showSymbol) "₹" else ""
        return if (isNegative) "-$prefix$formatted" else "$prefix$formatted"
    }

    /**
     * Compact Indian currency representation (e.g. ₹12.50 L, ₹1.20 Cr).
     */
    fun formatInrCompact(amount: Double): String {
        val absVal = abs(amount)
        val sign = if (amount < 0) "-" else ""
        return when {
            absVal >= 10_000_000.0 -> "${sign}₹${twoDecFormat.format(absVal / 10_000_000.0)} Cr"
            absVal >= 100_000.0 -> "${sign}₹${twoDecFormat.format(absVal / 100_000.0)} L"
            absVal >= 1_000.0 -> "${sign}₹${oneDecFormat.format(absVal / 1_000.0)} K"
            else -> formatInr(amount)
        }
    }

    /**
     * Formats in Lakhs (₹ in Lakhs) for compact banking CMA tables if needed.
     */
    fun formatLakhs(amount: Double): String = twoDecFormat.format(amount / 100_000.0)

    fun formatPercent(value: Double, decimals: Int = 1): String {
        val fmt = if (decimals == 2) twoDecFormat else oneDecFormat
        return "${fmt.format(value)}%"
    }

    fun formatRatio(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "N/A"
        return "${twoDecFormat.format(value)}x"
    }

    fun formatDecimal(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "N/A"
        return twoDecFormat.format(value)
    }

    fun sanitizeFileName(name: String): String {
        val cleaned = name.trim().replace(Regex("[^A-Za-z0-9_\\-]"), "_")
        return cleaned.ifBlank { "LoanReport_Pro" }.take(40)
    }
}
