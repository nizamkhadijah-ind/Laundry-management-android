package com.nizamkhadijah.laundrymanagement.ui.util

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object M2Formatting {

    private val indonesianLocale = Locale.forLanguageTag("id-ID")
    private val PERCENT_REGEX = Regex("^\\d+(?:[.,]\\d{1,2})?$")

    fun formatRupiah(amount: Long): String {
        val formatted = NumberFormat.getNumberInstance(indonesianLocale).format(amount)
        return "Rp $formatted"
    }

    fun formatSignedRupiah(amount: Long): String {
        return when {
            amount > 0L -> "+${formatRupiah(amount)}"
            amount < 0L -> "-${formatRupiah(-amount)}"
            else -> formatRupiah(0L)
        }
    }

    fun formatBasisPointsPercent(bps: Long): String {
        val absBps = kotlin.math.abs(bps)
        val whole = absBps / 100L
        val frac = (absBps % 100L).toInt()
        val sign = if (bps < 0L) "-" else ""
        return if (frac == 0) {
            "$sign$whole%"
        } else {
            val fracText = frac.toString().padStart(2, '0').trimEnd('0')
            "$sign$whole,$fracText%"
        }
    }

    /**
     * Parses a user-entered percentage like "10" or "2,5" or "-15" (for adjustment)
     * into basis points (1% = 100 bps) using exact integer arithmetic.
     */
    fun parsePercentToBasisPointsOrNull(raw: String, allowNegative: Boolean = false): Long? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val isNegative = trimmed.startsWith('-')
        if (isNegative && !allowNegative) return null
        val unsigned = if (isNegative || trimmed.startsWith('+')) trimmed.substring(1).trim() else trimmed
        if (!PERCENT_REGEX.matches(unsigned)) return null
        val normalized = unsigned.replace(',', '.')
        val parts = normalized.split('.')
        val whole = parts[0].toLongOrNull() ?: return null
        val fracStr = parts.getOrNull(1).orEmpty().padEnd(2, '0')
        val frac = fracStr.toLongOrNull() ?: return null
        val mag = runCatching {
            Math.addExact(Math.multiplyExact(whole, 100L), frac)
        }.getOrNull() ?: return null
        return if (isNegative) -mag else mag
    }

    fun formatBasisPointsInput(bps: Long): String {
        val absBps = kotlin.math.abs(bps)
        val whole = absBps / 100L
        val frac = (absBps % 100L).toInt()
        val sign = if (bps < 0L) "-" else ""
        return if (frac == 0) {
            "$sign$whole"
        } else {
            val fracText = frac.toString().padStart(2, '0').trimEnd('0')
            "$sign$whole,$fracText"
        }
    }

    fun formatTimestamp(epochMillis: Long): String {
        val formatter = SimpleDateFormat("dd MMM yyyy, HH:mm", indonesianLocale)
        return formatter.format(Date(epochMillis))
    }

    fun formatShortDate(epochMillis: Long): String {
        val formatter = SimpleDateFormat("dd MMM yyyy", indonesianLocale)
        return formatter.format(Date(epochMillis))
    }
}
