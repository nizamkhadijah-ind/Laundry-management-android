package com.nizamkhadijah.laundrymanagement.data.receipt

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocument
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptPaperWidth
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptSnapshot
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateConfig
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptOutputChannel
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptOutputResult
import com.nizamkhadijah.laundrymanagement.domain.receipt.ThermalPrinterDiscoveryResult
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AndroidReceiptOutputHandlerTest {

    private lateinit var context: Context
    private val launchedIntents = mutableListOf<Intent>()
    private lateinit var handler: AndroidReceiptOutputHandler

    private val stubPdfWriter: (ReceiptDocument, File) -> Unit = { document, targetFile ->
        targetFile.writeBytes("%PDF-1.4\n% ${document.businessId}/${document.id}\n%%EOF\n".toByteArray())
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        clearFileProviderCache()
        launchedIntents.clear()
        File(context.cacheDir, AndroidReceiptOutputHandler.RECEIPTS_CACHE_SUBDIR).deleteRecursively()
        handler = AndroidReceiptOutputHandler(
            context = context,
            ioDispatcher = Dispatchers.Unconfined,
            launcher = { launchedIntents.add(it) },
            pdfFileWriter = stubPdfWriter
        )
    }

    private fun clearFileProviderCache() {
        // Robolectric allocates a unique temp dataDir per test method while FileProvider caches
        // its PathStrategy statically by authority name across the JVM.
        val cacheField = FileProvider::class.java.getDeclaredField("sCache")
        cacheField.isAccessible = true
        (cacheField.get(null) as? MutableMap<*, *>)?.clear()
    }

    private fun sampleDoc(
        width: ReceiptPaperWidth,
        showPhone: Boolean = true,
        businessId: String = "biz-1",
        docId: String = "doc-${width.widthMm}",
        documentNumber: String = "RCP-OUT-${width.widthMm}"
    ): ReceiptDocument {
        val config = ReceiptTemplateConfig(
            paperWidth = width,
            showBusinessName = true,
            showBusinessAddress = true,
            showBusinessPhone = showPhone,
            showCustomerName = true,
            showCustomerPhone = showPhone,
            showCashierName = true,
            showItemDetails = true,
            showPriceBreakdown = true,
            showPaymentSummary = true,
            showPaymentMethod = true,
            showNotes = true,
            headerText = "SELAMAT DATANG",
            footerText = "TERIMA KASIH"
        )
        val snapshot = ReceiptSnapshot(
            schemaVersion = 1,
            documentType = ReceiptDocumentType.PAYMENT_RECEIPT,
            documentNumber = documentNumber,
            sourceId = "pay-1",
            sourceNumber = "PAY-0001",
            templateId = "tpl-1",
            templateVersionId = "tplv-1",
            templateVersionNumber = 1L,
            businessId = businessId,
            businessName = "ZAMIRA WASH",
            businessAddress = "Jl. Melati 1",
            businessPhone = "08123456789",
            customerId = "cust-1",
            customerName = "Siti Aminah",
            customerPhone = "08998877665",
            subtotalAmount = 50_000L,
            discountAmount = 0L,
            additionalFeeAmount = 0L,
            grandTotalAmount = 50_000L,
            receivedAmount = 60_000L,
            changeAmount = 10_000L,
            netReceivedAmount = 50_000L,
            paymentMethodName = "Tunai",
            cashierUserId = "u-1",
            cashierDisplayName = "Kasir A",
            issuedAtUtcMillis = 1_767_225_600_000L,
            templateConfig = config
        )
        return ReceiptDocument(
            id = docId,
            businessId = businessId,
            documentNumber = snapshot.documentNumber,
            documentType = ReceiptDocumentType.PAYMENT_RECEIPT,
            templateVersionId = "tplv-1",
            orderId = null,
            paymentId = "pay-1",
            documentSnapshotJson = "{}",
            parsedSnapshot = snapshot,
            fileAttachmentId = null,
            issuedAt = snapshot.issuedAtUtcMillis,
            createdByUserId = "u-1"
        )
    }

    @Test
    fun `formatter honors template flags and builds ESC POS bytes`() {
        val docWithPhone = sampleDoc(ReceiptPaperWidth.THERMAL_58MM, showPhone = true)
        val linesWithPhone = ReceiptTextFormatter.buildPlainTextLines(docWithPhone).joinToString("\n")
        assertTrue(linesWithPhone.contains("SELAMAT DATANG"))
        assertTrue(linesWithPhone.contains("ZAMIRA WASH"))
        assertTrue(linesWithPhone.contains("08123456789"))
        assertTrue(linesWithPhone.contains("TERIMA KASIH"))

        val docHiddenPhone = sampleDoc(ReceiptPaperWidth.THERMAL_80MM, showPhone = false)
        val linesHiddenPhone = ReceiptTextFormatter.buildPlainTextLines(docHiddenPhone).joinToString("\n")
        assertFalse(linesHiddenPhone.contains("08123456789"))
        assertFalse(linesHiddenPhone.contains("08998877665"))

        val escPos = ReceiptTextFormatter.buildEscPosBytes(docWithPhone)
        assertTrue(escPos.isNotEmpty())
        assertEquals(0x1B.toByte(), escPos[0])
        assertEquals(0x40.toByte(), escPos[1])
        val tail = escPos.takeLast(4).toByteArray()
        assertEquals(0x1D.toByte(), tail[0])
        assertEquals(0x56.toByte(), tail[1])
    }

    @Test
    fun `formatter adapts width for 58mm and 80mm`() {
        assertEquals(32, ReceiptTextFormatter.lineWidthChars(ReceiptPaperWidth.THERMAL_58MM))
        assertEquals(48, ReceiptTextFormatter.lineWidthChars(ReceiptPaperWidth.THERMAL_80MM))

        val pdf58Lines = ReceiptTextFormatter.buildPlainTextLines(sampleDoc(ReceiptPaperWidth.THERMAL_58MM))
        val pdf80Lines = ReceiptTextFormatter.buildPlainTextLines(sampleDoc(ReceiptPaperWidth.THERMAL_80MM))
        assertTrue(pdf58Lines.isNotEmpty() && pdf80Lines.isNotEmpty())
        assertTrue(pdf58Lines.any { it.contains("-".repeat(32)) })
        assertTrue(pdf80Lines.any { it.contains("-".repeat(48)) })
    }

    @Test
    fun `pdf dispatch returns Dispatched when launcher succeeds and stores file in cache receipts`() = runBlocking {
        val receiptsDir = File(context.cacheDir, AndroidReceiptOutputHandler.RECEIPTS_CACHE_SUBDIR)
        val doc = sampleDoc(
            width = ReceiptPaperWidth.THERMAL_58MM,
            businessId = "biz-success",
            docId = "doc-success-1",
            documentNumber = "RCP-SUCCESS-01"
        )

        val pdfRes = handler.dispatch(ReceiptOutputChannel.PDF, doc)

        assertTrue("Expected Dispatched, got $pdfRes", pdfRes is ReceiptOutputResult.Dispatched)
        assertEquals(1, launchedIntents.size)
        val matchedFiles = receiptsDir.listFiles { file ->
            file.isFile && file.name.startsWith("RCP-SUCCESS-01_doc-success-1_") && file.name.endsWith(".pdf")
        }.orEmpty()
        assertEquals("Expected one generated PDF file", 1, matchedFiles.size)
        val pdfFile = matchedFiles.single()
        assertTrue(pdfFile.exists() && pdfFile.length() > 0L)
        assertEquals(receiptsDir.canonicalFile, pdfFile.canonicalFile.parentFile)
    }

    @Test
    fun `pdf dispatch returns Failed and keeps generated pdf when launcher throws exception`() = runBlocking {
        val receiptsDir = File(context.cacheDir, AndroidReceiptOutputHandler.RECEIPTS_CACHE_SUBDIR)
        val failingHandler = AndroidReceiptOutputHandler(
            context = context,
            ioDispatcher = Dispatchers.Unconfined,
            launcher = { throw ActivityNotFoundException("Tidak ada aplikasi berbagi PDF") },
            pdfFileWriter = stubPdfWriter
        )
        val doc = sampleDoc(
            width = ReceiptPaperWidth.THERMAL_58MM,
            businessId = "biz-fail-launch",
            docId = "doc-fail-launch-1",
            documentNumber = "RCP-FAILSHARE-01"
        )

        val pdfRes = failingHandler.dispatch(ReceiptOutputChannel.PDF, doc)

        assertTrue("Expected Failed, got $pdfRes", pdfRes is ReceiptOutputResult.Failed)
        val message = (pdfRes as ReceiptOutputResult.Failed).message
        assertTrue("Message should note PDF creation succeeded: $message", message.contains("berhasil dibuat"))
        assertTrue("Message should distinguish share dialog failure: $message", message.contains("gagal membuka dialog berbagi"))
        assertTrue("Message should include cause: $message", message.contains("Tidak ada aplikasi berbagi PDF"))

        val matchedFiles = receiptsDir.listFiles { file ->
            file.isFile && file.name.startsWith("RCP-FAILSHARE-01_doc-fail-launch-1_") && file.name.endsWith(".pdf")
        }.orEmpty()
        assertEquals("Generated PDF should remain for retry sharing", 1, matchedFiles.size)
        val pdfFile = matchedFiles.single()
        assertTrue(pdfFile.exists() && pdfFile.length() > 0L)
        assertEquals(receiptsDir.canonicalFile, pdfFile.canonicalFile.parentFile)
    }

    @Test
    fun `pdf dispatch returns distinct creation error and does not invoke launcher when rendering fails`() = runBlocking {
        var launcherCalled = false
        val renderFailingHandler = AndroidReceiptOutputHandler(
            context = context,
            ioDispatcher = Dispatchers.Unconfined,
            launcher = { launcherCalled = true },
            pdfFileWriter = { _, _ -> throw IllegalStateException("storage full") }
        )
        val doc = sampleDoc(
            width = ReceiptPaperWidth.THERMAL_58MM,
            businessId = "biz-fail-render",
            docId = "doc-fail-render-1",
            documentNumber = "RCP-FAILRENDER-01"
        )

        val pdfRes = renderFailingHandler.dispatch(ReceiptOutputChannel.PDF, doc)

        assertFalse("Launcher must not be invoked when PDF rendering fails", launcherCalled)
        assertTrue("Expected Failed, got $pdfRes", pdfRes is ReceiptOutputResult.Failed)
        val message = (pdfRes as ReceiptOutputResult.Failed).message
        assertTrue("Message should report PDF creation failure: $message", message.contains("Gagal membuat PDF nota"))
        assertFalse("Message must not report share failure: $message", message.contains("gagal membuka dialog berbagi"))
        assertTrue("Message should include cause: $message", message.contains("storage full"))
    }

    @Test
    fun `pdf dispatch propagates CancellationException from launcher`() = runBlocking {
        val cancellingHandler = AndroidReceiptOutputHandler(
            context = context,
            ioDispatcher = Dispatchers.Unconfined,
            launcher = { throw CancellationException("dispatch cancelled") },
            pdfFileWriter = stubPdfWriter
        )
        val doc = sampleDoc(
            width = ReceiptPaperWidth.THERMAL_58MM,
            businessId = "biz-cancel",
            docId = "doc-cancel-1",
            documentNumber = "RCP-CANCEL-01"
        )

        try {
            cancellingHandler.dispatch(ReceiptOutputChannel.PDF, doc)
            fail("Expected CancellationException to propagate")
        } catch (expected: CancellationException) {
            assertEquals("dispatch cancelled", expected.message)
        }
    }

    @Test
    fun `two documents from different businesses with same document number use distinct sanitized paths inside cache receipts`() {
        val receiptsDir = File(context.cacheDir, AndroidReceiptOutputHandler.RECEIPTS_CACHE_SUBDIR)
        val docBizA = sampleDoc(
            width = ReceiptPaperWidth.THERMAL_58MM,
            businessId = "biz-alpha",
            docId = "doc/alpha:01",
            documentNumber = "RCP/2026/0001 .."
        )
        val docBizB = sampleDoc(
            width = ReceiptPaperWidth.THERMAL_58MM,
            businessId = "biz-beta",
            docId = "doc/beta:01",
            documentNumber = "RCP/2026/0001 .."
        )

        val fileA = handler.renderPdfToFile(docBizA)
        val fileB = handler.renderPdfToFile(docBizB)

        assertTrue(fileA.exists() && fileA.length() > 0L)
        assertTrue(fileB.exists() && fileB.length() > 0L)
        assertNotEquals(fileA.canonicalPath, fileB.canonicalPath)
        assertEquals(receiptsDir.canonicalFile, fileA.canonicalFile.parentFile)
        assertEquals(receiptsDir.canonicalFile, fileB.canonicalFile.parentFile)
        assertTrue(fileA.name.contains("RCP_2026_0001"))
        assertTrue(fileB.name.contains("RCP_2026_0001"))
        assertFalse(fileA.name.contains(".."))
        assertFalse(fileB.name.contains(".."))
        assertFalse(fileA.name.contains(" "))
        assertFalse(fileB.name.contains(" "))
    }

    @Test
    fun `whatsapp share launches intent and thermal printer handles missing bluetooth safely`() = runBlocking {
        val shareRes = handler.dispatch(ReceiptOutputChannel.WHATSAPP_SHARE, sampleDoc(ReceiptPaperWidth.THERMAL_58MM))
        assertTrue("Expected Dispatched, got $shareRes", shareRes is ReceiptOutputResult.Dispatched)
        assertEquals(1, launchedIntents.size)

        val discovery = handler.listPairedThermalPrinters()
        assertTrue(
            discovery is ThermalPrinterDiscoveryResult.BluetoothUnavailable ||
                discovery is ThermalPrinterDiscoveryResult.BluetoothDisabled ||
                discovery is ThermalPrinterDiscoveryResult.PermissionRequired ||
                discovery is ThermalPrinterDiscoveryResult.Success
        )
    }
}
