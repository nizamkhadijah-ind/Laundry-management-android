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

data class ThermalPrinterDevice(
    val name: String,
    val address: String
)

sealed interface ThermalPrinterDiscoveryResult {
    data class Success(val devices: List<ThermalPrinterDevice>) : ThermalPrinterDiscoveryResult
    data object PermissionRequired : ThermalPrinterDiscoveryResult
    data object BluetoothDisabled : ThermalPrinterDiscoveryResult
    data object BluetoothUnavailable : ThermalPrinterDiscoveryResult
    data class Failed(val message: String) : ThermalPrinterDiscoveryResult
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

    fun listPairedThermalPrinters(): ThermalPrinterDiscoveryResult =
        ThermalPrinterDiscoveryResult.BluetoothUnavailable

    suspend fun printToThermalPrinter(
        deviceAddress: String,
        document: ReceiptDocument
    ): ReceiptOutputResult = dispatch(ReceiptOutputChannel.THERMAL_PRINTER, document)
}

/**
 * Default safe adapter when platform integrations are not attached (for example
 * in isolated unit tests). Never simulates success or mutates persisted records.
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
            message = "$label: Belum tersedia pada konfigurasi ini."
        )
    }
}
