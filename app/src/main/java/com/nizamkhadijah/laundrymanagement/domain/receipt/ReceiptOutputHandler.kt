package com.nizamkhadijah.laundrymanagement.domain.receipt

import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocument

/**
 * Output channels separated strictly from receipt issuance and persistence.
 *
 * Issuing a receipt stores an immutable G6 snapshot inside `receipt_documents`.
 * Dispatching that snapshot to PDF, WhatsApp/share, or thermal printers happens
 * exclusively behind this boundary so output failures cannot mutate issued
 * documents or payment records.
 */
enum class ReceiptOutputChannel {
    PDF,
    WHATSAPP_SHARE,
    THERMAL_PRINTER
}

sealed interface ReceiptOutputResult {
    val channel: ReceiptOutputChannel
    val message: String

    data class Unavailable(
        override val channel: ReceiptOutputChannel,
        override val message: String
    ) : ReceiptOutputResult

    data class Failed(
        override val channel: ReceiptOutputChannel,
        override val message: String
    ) : ReceiptOutputResult

    data class Dispatched(
        override val channel: ReceiptOutputChannel,
        override val message: String
    ) : ReceiptOutputResult
}

interface ReceiptOutputHandler {
    suspend fun dispatch(
        channel: ReceiptOutputChannel,
        document: ReceiptDocument
    ): ReceiptOutputResult
}

/**
 * Default safe adapter for M5-UI-03C: reports that PDF, WhatsApp/share, and
 * thermal printer integrations are not yet available, without simulating success
 * or mutating any persisted receipt or payment state.
 */
class UnavailableReceiptOutputHandler : ReceiptOutputHandler {
    override suspend fun dispatch(
        channel: ReceiptOutputChannel,
        document: ReceiptDocument
    ): ReceiptOutputResult {
        val label = when (channel) {
            ReceiptOutputChannel.PDF -> "Ekspor PDF"
            ReceiptOutputChannel.WHATSAPP_SHARE -> "Kirim WhatsApp"
            ReceiptOutputChannel.THERMAL_PRINTER -> "Cetak Printer"
        }
        return ReceiptOutputResult.Unavailable(
            channel = channel,
            message = "$label: Belum tersedia pada tahap ini."
        )
    }
}
