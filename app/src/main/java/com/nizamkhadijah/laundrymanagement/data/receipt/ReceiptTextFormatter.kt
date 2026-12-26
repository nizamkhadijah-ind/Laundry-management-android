package com.nizamkhadijah.laundrymanagement.data.receipt

import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocument
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptPaperWidth
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptSnapshot
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Formats immutable G6 [ReceiptSnapshot] records for PDF lines, WhatsApp/share text,
 * and ESC/POS thermal printers while strictly honoring [ReceiptTemplateConfig] flags.
 */
object ReceiptTextFormatter {

    private val idLocale = Locale("in", "ID")
    private val currencyFormat: NumberFormat
        get() = NumberFormat.getNumberInstance(idLocale).apply {
            maximumFractionDigits = 0
            minimumFractionDigits = 0
        }

    fun lineWidthChars(paperWidth: ReceiptPaperWidth): Int = when (paperWidth) {
        ReceiptPaperWidth.THERMAL_58MM -> 32
        ReceiptPaperWidth.THERMAL_80MM -> 48
    }

    fun formatRupiah(amount: Long): String {
        return if (amount < 0L) "-Rp ${currencyFormat.format(-amount)}"
        else "Rp ${currencyFormat.format(amount)}"
    }

    fun formatTimestamp(utcMillis: Long): String {
        val formatter = SimpleDateFormat("dd/MM/yyyy HH:mm", idLocale)
        return formatter.format(Date(utcMillis))
    }

    fun buildPlainTextLines(document: ReceiptDocument): List<String> {
        val snapshot = document.parsedSnapshot
        val config = snapshot.templateConfig
        val width = lineWidthChars(config.paperWidth)
        val divider = "-".repeat(width)
        val lines = mutableListOf<String>()

        config.headerText?.trim()?.takeIf { it.isNotEmpty() }?.let {
            lines.addAll(wrapCentered(it, width))
        }
        if (config.showBusinessName && snapshot.businessName.isNotBlank()) {
            lines.addAll(wrapCentered(snapshot.businessName.trim(), width))
        }
        if (config.showBusinessAddress && !snapshot.businessAddress.isNullOrBlank()) {
            lines.addAll(wrapCentered(snapshot.businessAddress.trim(), width))
        }
        if (config.showBusinessPhone && !snapshot.businessPhone.isNullOrBlank()) {
            lines.addAll(wrapCentered(snapshot.businessPhone.trim(), width))
        }

        lines.add(divider)
        val typeTitle = when (snapshot.documentType) {
            ReceiptDocumentType.ORDER_RECEIPT -> "NOTA PESANAN"
            ReceiptDocumentType.PAYMENT_RECEIPT -> "BUKTI PEMBAYARAN"
        }
        lines.add(formatPair("Jenis", typeTitle, width))
        lines.add(formatPair("No. Dok", snapshot.documentNumber, width))
        lines.add(formatPair("Sumber", snapshot.sourceNumber, width))
        lines.add(formatPair("Tanggal", formatTimestamp(snapshot.issuedAtUtcMillis), width))
        lines.add(formatPair("Versi Tpl", "v${snapshot.templateVersionNumber}", width))

        if (config.showCashierName && !snapshot.cashierDisplayName.isNullOrBlank()) {
            lines.add(formatPair("Kasir", snapshot.cashierDisplayName.trim(), width))
        }

        val showCustomer = (config.showCustomerName && !snapshot.customerName.isNullOrBlank()) ||
            (config.showCustomerPhone && !snapshot.customerPhone.isNullOrBlank())
        if (showCustomer) {
            lines.add(divider)
            if (config.showCustomerName && !snapshot.customerName.isNullOrBlank()) {
                lines.add(formatPair("Pelanggan", snapshot.customerName.trim(), width))
            }
            if (config.showCustomerPhone && !snapshot.customerPhone.isNullOrBlank()) {
                lines.add(formatPair("Telepon", snapshot.customerPhone.trim(), width))
            }
        }

        if (config.showPriceBreakdown) {
            lines.add(divider)
            lines.add(formatPair("Subtotal", formatRupiah(snapshot.subtotalAmount), width))
            val discountText = if (snapshot.discountAmount > 0L) {
                "-${formatRupiah(snapshot.discountAmount)}"
            } else {
                formatRupiah(0L)
            }
            lines.add(formatPair("Diskon", discountText, width))
            lines.add(formatPair("Biaya Tambahan", formatRupiah(snapshot.additionalFeeAmount), width))
            lines.add(formatPair("TOTAL", formatRupiah(snapshot.grandTotalAmount), width))
        }

        val showPaymentSection = config.showPaymentSummary ||
            (config.showPaymentMethod && !snapshot.paymentMethodName.isNullOrBlank())
        if (showPaymentSection) {
            lines.add(divider)
            if (config.showPaymentMethod && !snapshot.paymentMethodName.isNullOrBlank()) {
                lines.add(formatPair("Metode", snapshot.paymentMethodName.trim(), width))
            }
            if (config.showPaymentSummary) {
                lines.add(formatPair("Diterima", formatRupiah(snapshot.receivedAmount), width))
                lines.add(formatPair("Kembali", formatRupiah(snapshot.changeAmount), width))
                lines.add(formatPair("Bersih", formatRupiah(snapshot.netReceivedAmount), width))
            }
        }

        if (config.footerText.isNotBlank()) {
            lines.add(divider)
            lines.addAll(wrapCentered(config.footerText.trim(), width))
        }
        return lines
    }

    fun buildShareText(document: ReceiptDocument): String {
        val snapshot: ReceiptSnapshot = document.parsedSnapshot
        return buildPlainTextLines(document).joinToString(separator = "\n").ifBlank {
            "${snapshot.businessName}\n${snapshot.documentNumber}\nTotal: ${formatRupiah(snapshot.grandTotalAmount)}"
        }
    }

    /**
     * Generates standard ESC/POS command bytes compatible with 58mm and 80mm BT thermal printers.
     */
    fun buildEscPosBytes(document: ReceiptDocument): ByteArray {
        val out = ByteArrayOutputStream()
        val charset = Charset.forName("ISO-8859-1")
        // ESC @ (Initialize printer)
        out.write(byteArrayOf(0x1B, 0x40))
        // ESC a 0 (Left align — lines are already formatted to paper width)
        out.write(byteArrayOf(0x1B, 0x61, 0x00))

        buildPlainTextLines(document).forEach { line ->
            val sanitized = sanitizeAscii(line)
            if (line.startsWith("TOTAL") || line.startsWith("Bersih")) {
                // ESC E 1 (Bold on)
                out.write(byteArrayOf(0x1B, 0x45, 0x01))
                out.write(sanitized.toByteArray(charset))
                out.write(byteArrayOf(0x0A))
                // ESC E 0 (Bold off)
                out.write(byteArrayOf(0x1B, 0x45, 0x00))
            } else {
                out.write(sanitized.toByteArray(charset))
                out.write(byteArrayOf(0x0A))
            }
        }
        // Feed 3 lines and partial cut (safe for printers with or without cutter)
        out.write(byteArrayOf(0x0A, 0x0A, 0x0A))
        out.write(byteArrayOf(0x1D, 0x56, 0x41, 0x03))
        return out.toByteArray()
    }

    private fun formatPair(label: String, value: String, width: Int): String {
        val cleanLabel = label.trim()
        val cleanValue = value.trim()
        val spaces = width - cleanLabel.length - cleanValue.length
        return if (spaces >= 1) {
            cleanLabel + " ".repeat(spaces) + cleanValue
        } else {
            val truncatedLabel = cleanLabel.take((width - cleanValue.length - 1).coerceAtLeast(1))
            val gap = (width - truncatedLabel.length - cleanValue.length).coerceAtLeast(1)
            truncatedLabel + " ".repeat(gap) + cleanValue
        }
    }

    private fun wrapCentered(text: String, width: Int): List<String> {
        val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val wrapped = mutableListOf<String>()
        val line = StringBuilder()
        words.forEach { word ->
            if (line.isEmpty()) {
                line.append(word.take(width))
            } else if (line.length + 1 + word.length <= width) {
                line.append(' ').append(word)
            } else {
                wrapped.add(centerLine(line.toString(), width))
                line.clear()
                line.append(word.take(width))
            }
        }
        if (line.isNotEmpty()) {
            wrapped.add(centerLine(line.toString(), width))
        }
        return wrapped
    }

    private fun centerLine(text: String, width: Int): String {
        if (text.length >= width) return text.take(width)
        val leftPad = (width - text.length) / 2
        return " ".repeat(leftPad) + text
    }

    private fun sanitizeAscii(value: String): String =
        value.map { ch -> if (ch.code in 0x20..0x7E) ch else ' ' }.joinToString("")
}
