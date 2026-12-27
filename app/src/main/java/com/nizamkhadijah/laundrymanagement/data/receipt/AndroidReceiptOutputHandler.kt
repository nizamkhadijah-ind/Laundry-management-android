package com.nizamkhadijah.laundrymanagement.data.receipt

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocument
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptPaperWidth
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptOutputChannel
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptOutputHandler
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptOutputResult
import com.nizamkhadijah.laundrymanagement.domain.receipt.ThermalPrinterDevice
import com.nizamkhadijah.laundrymanagement.domain.receipt.ThermalPrinterDiscoveryResult
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Android platform implementation of [ReceiptOutputHandler] strictly separated from
 * G6 receipt issuance and Domain D payment mutations.
 *
 * - PDF: renders 58mm/80mm thermal PDF into `cacheDir/receipts/` and shares via `FileProvider`.
 * - WhatsApp/Share: builds formatted text from the immutable snapshot and launches WhatsApp
 *   (or standard Android share chooser fallback).
 * - Thermal Printer: discovers paired Bluetooth devices (using `BLUETOOTH_CONNECT` on API 31+)
 *   and sends ESC/POS commands over standard RFCOMM SPP UUID.
 */
class AndroidReceiptOutputHandler internal constructor(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val launcher: (Intent) -> Unit = { intent ->
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    },
    private val pdfFileWriter: ((ReceiptDocument, File) -> Unit)? = null
) : ReceiptOutputHandler {

    constructor(
        context: Context,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        launcher: (Intent) -> Unit = { intent ->
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    ) : this(
        context = context,
        ioDispatcher = ioDispatcher,
        launcher = launcher,
        pdfFileWriter = null
    )

    override suspend fun dispatch(
        channel: ReceiptOutputChannel,
        document: ReceiptDocument
    ): ReceiptOutputResult = when (channel) {
        ReceiptOutputChannel.PDF -> exportAndSharePdf(document)
        ReceiptOutputChannel.WHATSAPP_SHARE -> shareViaWhatsAppOrChooser(document)
        ReceiptOutputChannel.THERMAL_PRINTER -> {
            when (val discovery = listPairedThermalPrinters()) {
                is ThermalPrinterDiscoveryResult.PermissionRequired -> ReceiptOutputResult.Failed(
                    channel = ReceiptOutputChannel.THERMAL_PRINTER,
                    message = "Izin Bluetooth diperlukan untuk mencari dan mencetak ke printer thermal."
                )
                is ThermalPrinterDiscoveryResult.BluetoothDisabled -> ReceiptOutputResult.Failed(
                    channel = ReceiptOutputChannel.THERMAL_PRINTER,
                    message = "Bluetooth sedang nonaktif. Aktifkan Bluetooth terlebih dahulu."
                )
                is ThermalPrinterDiscoveryResult.BluetoothUnavailable -> ReceiptOutputResult.Unavailable(
                    channel = ReceiptOutputChannel.THERMAL_PRINTER,
                    message = "Perangkat ini tidak mendukung Bluetooth untuk printer thermal."
                )
                is ThermalPrinterDiscoveryResult.Failed -> ReceiptOutputResult.Failed(
                    channel = ReceiptOutputChannel.THERMAL_PRINTER,
                    message = discovery.message
                )
                is ThermalPrinterDiscoveryResult.Success -> {
                    val first = discovery.devices.firstOrNull()
                    if (first == null) {
                        ReceiptOutputResult.Failed(
                            channel = ReceiptOutputChannel.THERMAL_PRINTER,
                            message = "Belum ada printer Bluetooth yang dipasangkan (paired) di pengaturan perangkat."
                        )
                    } else {
                        printToThermalPrinter(first.address, document)
                    }
                }
            }
        }
    }

    /**
     * Renders the immutable receipt snapshot to a thermal-width PDF in `cacheDir/receipts/`.
     */
    fun renderPdfToFile(document: ReceiptDocument): File {
        val targetFile = resolvePdfOutputFile(document)
        val writer = pdfFileWriter
        if (writer != null) {
            writer(document, targetFile)
            return targetFile
        }
        writePdfDocument(document, targetFile)
        return targetFile
    }

    private fun resolvePdfOutputFile(document: ReceiptDocument): File {
        val receiptsDir = File(context.cacheDir, RECEIPTS_CACHE_SUBDIR).apply { mkdirs() }
        val targetFile = File(receiptsDir, buildPdfFileName(document))
        check(targetFile.canonicalFile.parentFile == receiptsDir.canonicalFile) {
            "Path file PDF berada di luar direktori cache receipts."
        }
        return targetFile
    }

    private fun writePdfDocument(document: ReceiptDocument, targetFile: File) {

        val lines = ReceiptTextFormatter.buildPlainTextLines(document)
        val paperWidth = document.parsedSnapshot.templateConfig.paperWidth
        // 1 mm = 2.8346 pt; 58mm ≈ 164pt, 80mm ≈ 226pt
        val pageWidthPt = when (paperWidth) {
            ReceiptPaperWidth.THERMAL_58MM -> 164
            ReceiptPaperWidth.THERMAL_80MM -> 226
        }
        val horizontalMargin = 8f
        val lineHeight = 10.5f
        val topMargin = 14f
        val bottomMargin = 16f
        val pageHeightPt = (topMargin + bottomMargin + (lines.size.coerceAtLeast(1) * lineHeight))
            .toInt()
            .coerceAtLeast(120)

        val pdfDocument = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidthPt, pageHeightPt, 1).create()
            val page = pdfDocument.startPage(pageInfo)
            val canvas = page.canvas
            canvas.drawColor(Color.WHITE)

            val normalPaint = Paint().apply {
                color = Color.BLACK
                textSize = when (paperWidth) {
                    ReceiptPaperWidth.THERMAL_58MM -> 6.8f
                    ReceiptPaperWidth.THERMAL_80MM -> 7.0f
                }
                typeface = Typeface.MONOSPACE
                isAntiAlias = true
            }
            val boldPaint = Paint(normalPaint).apply {
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }

            var y = topMargin + normalPaint.textSize
            lines.forEach { line ->
                val useBold = line.startsWith("TOTAL") || line.startsWith("Bersih")
                canvas.drawText(line, horizontalMargin, y, if (useBold) boldPaint else normalPaint)
                y += lineHeight
            }
            pdfDocument.finishPage(page)

            FileOutputStream(targetFile).use { fos ->
                pdfDocument.writeTo(fos)
                fos.flush()
            }
        } finally {
            pdfDocument.close()
        }
    }

    private fun buildPdfFileName(document: ReceiptDocument): String {
        val safeDocNo = sanitizeFileNameComponent(document.documentNumber, maxLength = 48)
            .ifBlank { "receipt" }
        val safeDocId = sanitizeFileNameComponent(document.id, maxLength = 48)
            .ifBlank { "doc" }
        val identityHash = sha256ShortHex("${document.businessId}\u0000${document.id}")
        return "${safeDocNo}_${safeDocId}_$identityHash.pdf"
    }

    private fun sanitizeFileNameComponent(raw: String, maxLength: Int): String =
        raw.replace(Regex("[^A-Za-z0-9_-]"), "_")
            .trim('_')
            .take(maxLength)

    private fun sha256ShortHex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
        return buildString(12) {
            for (i in 0 until 6) {
                val value = digest[i].toInt() and 0xFF
                append(HEX_CHARS[value ushr 4])
                append(HEX_CHARS[value and 0x0F])
            }
        }
    }

    private suspend fun exportAndSharePdf(document: ReceiptDocument): ReceiptOutputResult =
        withContext(ioDispatcher) {
            val pdfFile: File
            val chooser: Intent
            try {
                pdfFile = renderPdfToFile(document)
                val uri: Uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    pdfFile
                )
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "Nota ${document.documentNumber}")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                chooser = Intent.createChooser(shareIntent, "Bagikan PDF Nota")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@withContext ReceiptOutputResult.Failed(
                    channel = ReceiptOutputChannel.PDF,
                    message = "Gagal membuat PDF nota: ${e.message ?: "kesalahan tidak dikenal"}."
                )
            }

            try {
                withContext(Dispatchers.Main.immediate) {
                    launcher(chooser)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@withContext ReceiptOutputResult.Failed(
                    channel = ReceiptOutputChannel.PDF,
                    message = "PDF ${pdfFile.name} berhasil dibuat, tetapi gagal membuka dialog berbagi: ${e.message ?: "kesalahan tidak dikenal"}."
                )
            }

            ReceiptOutputResult.Dispatched(
                channel = ReceiptOutputChannel.PDF,
                message = "PDF ${pdfFile.name} berhasil dibuat dan siap dibagikan."
            )
        }

    private suspend fun shareViaWhatsAppOrChooser(document: ReceiptDocument): ReceiptOutputResult =
        withContext(ioDispatcher) {
            val text = ReceiptTextFormatter.buildShareText(document)
            val rawPhone = document.parsedSnapshot.customerPhone
                ?.filter { it.isDigit() }
                ?.let { digits ->
                    when {
                        digits.startsWith("0") -> "62" + digits.drop(1)
                        digits.startsWith("62") -> digits
                        else -> digits
                    }
                }
                ?.takeIf { it.length >= 8 }

            val launchedDirectWa = if (rawPhone != null) {
                val encoded = URLEncoder.encode(text, StandardCharsets.UTF_8.name())
                val waIntent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://wa.me/$rawPhone?text=$encoded")
                )
                withContext(Dispatchers.Main.immediate) {
                    runCatching {
                        launcher(waIntent)
                        true
                    }.getOrElse { false }
                }
            } else {
                false
            }

            if (launchedDirectWa) {
                return@withContext ReceiptOutputResult.Dispatched(
                    channel = ReceiptOutputChannel.WHATSAPP_SHARE,
                    message = "Nota dibuka di WhatsApp untuk dikirim ke pelanggan."
                )
            }

            val fallbackIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Nota ${document.documentNumber}")
                putExtra(Intent.EXTRA_TEXT, text)
            }
            val chooser = Intent.createChooser(fallbackIntent, "Bagikan Nota")
            val launchedChooser = withContext(Dispatchers.Main.immediate) {
                runCatching {
                    launcher(chooser)
                    true
                }.getOrElse { e ->
                    if (e is ActivityNotFoundException) false else false
                }
            }
            if (launchedChooser) {
                ReceiptOutputResult.Dispatched(
                    channel = ReceiptOutputChannel.WHATSAPP_SHARE,
                    message = "Teks nota siap dibagikan melalui aplikasi pilihan."
                )
            } else {
                ReceiptOutputResult.Failed(
                    channel = ReceiptOutputChannel.WHATSAPP_SHARE,
                    message = "Tidak ditemukan aplikasi WhatsApp atau aplikasi berbagi pada perangkat."
                )
            }
        }

    @SuppressLint("MissingPermission")
    override fun listPairedThermalPrinters(): ThermalPrinterDiscoveryResult {
        if (!hasBluetoothConnectPermission()) {
            return ThermalPrinterDiscoveryResult.PermissionRequired
        }
        val manager = context.getSystemService(BluetoothManager::class.java)
            ?: return ThermalPrinterDiscoveryResult.BluetoothUnavailable
        val adapter = manager.adapter ?: return ThermalPrinterDiscoveryResult.BluetoothUnavailable
        if (!adapter.isEnabled) {
            return ThermalPrinterDiscoveryResult.BluetoothDisabled
        }
        return runCatching {
            val devices = adapter.bondedDevices
                .orEmpty()
                .map { device ->
                    ThermalPrinterDevice(
                        name = device.name?.takeIf { it.isNotBlank() } ?: device.address,
                        address = device.address
                    )
                }
                .sortedBy { it.name.lowercase() }
            ThermalPrinterDiscoveryResult.Success(devices)
        }.getOrElse { error ->
            ThermalPrinterDiscoveryResult.Failed(
                "Gagal membaca daftar printer Bluetooth: ${error.message ?: "kesalahan izin/perangkat"}."
            )
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun printToThermalPrinter(
        deviceAddress: String,
        document: ReceiptDocument
    ): ReceiptOutputResult = withContext(ioDispatcher) {
        if (deviceAddress.isBlank()) {
            return@withContext ReceiptOutputResult.Failed(
                channel = ReceiptOutputChannel.THERMAL_PRINTER,
                message = "Alamat printer Bluetooth tidak valid."
            )
        }
        if (!hasBluetoothConnectPermission()) {
            return@withContext ReceiptOutputResult.Failed(
                channel = ReceiptOutputChannel.THERMAL_PRINTER,
                message = "Izin Bluetooth diperlukan untuk mencetak ke printer thermal."
            )
        }
        val manager = context.getSystemService(BluetoothManager::class.java)
            ?: return@withContext ReceiptOutputResult.Unavailable(
                channel = ReceiptOutputChannel.THERMAL_PRINTER,
                message = "Layanan Bluetooth tidak tersedia pada perangkat ini."
            )
        val adapter = manager.adapter
            ?: return@withContext ReceiptOutputResult.Unavailable(
                channel = ReceiptOutputChannel.THERMAL_PRINTER,
                message = "Perangkat ini tidak memiliki adaptor Bluetooth."
            )
        if (!adapter.isEnabled) {
            return@withContext ReceiptOutputResult.Failed(
                channel = ReceiptOutputChannel.THERMAL_PRINTER,
                message = "Bluetooth sedang nonaktif. Aktifkan Bluetooth terlebih dahulu."
            )
        }

        val payload = ReceiptTextFormatter.buildEscPosBytes(document)
        var socket: BluetoothSocket? = null
        try {
            val device = adapter.getRemoteDevice(deviceAddress)
            runCatching { adapter.cancelDiscovery() }
            socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            socket.connect()
            socket.outputStream.use { stream ->
                stream.write(payload)
                stream.flush()
            }
            val label = device.name?.takeIf { it.isNotBlank() } ?: deviceAddress
            ReceiptOutputResult.Dispatched(
                channel = ReceiptOutputChannel.THERMAL_PRINTER,
                message = "Nota ${document.documentNumber} berhasil dikirim ke printer $label."
            )
        } catch (e: IOException) {
            ReceiptOutputResult.Failed(
                channel = ReceiptOutputChannel.THERMAL_PRINTER,
                message = "Gagal terhubung ke printer thermal: ${e.message ?: "pastikan printer menyala dan dalam jangkauan"}."
            )
        } catch (e: IllegalArgumentException) {
            ReceiptOutputResult.Failed(
                channel = ReceiptOutputChannel.THERMAL_PRINTER,
                message = "Alamat MAC printer Bluetooth tidak valid."
            )
        } catch (e: SecurityException) {
            ReceiptOutputResult.Failed(
                channel = ReceiptOutputChannel.THERMAL_PRINTER,
                message = "Izin Bluetooth ditolak oleh sistem."
            )
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun hasBluetoothConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    companion object {
        const val RECEIPTS_CACHE_SUBDIR = "receipts"
        private const val HEX_CHARS = "0123456789abcdef"
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}
