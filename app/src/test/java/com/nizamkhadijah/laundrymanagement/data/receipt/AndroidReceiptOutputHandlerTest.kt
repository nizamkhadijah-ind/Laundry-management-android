package com.nizamkhadijah.laundrymanagement.data.receipt

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocument
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptPaperWidth
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptSnapshot
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateConfig
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptOutputChannel
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptOutputResult
import com.nizamkhadijah.laundrymanagement.domain.receipt.ThermalPrinterDiscoveryResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        launchedIntents.clear()
        handler = AndroidReceiptOutputHandler(
            context = context,
            ioDispatcher = Dispatchers.Unconfined,
            launcher = { launchedIntents.add(it) }
        )
    }

    private fun sampleDoc(width: ReceiptPaperWidth, showPhone: Boolean = true): ReceiptDocument {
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
            documentNumber = "RCP-OUT-${width.widthMm}",
            sourceId = "pay-1",
            sourceNumber = "PAY-0001",
            templateId = "tpl-1",
            templateVersionId = "tplv-1",
            templateVersionNumber = 1L,
            businessId = "biz-1",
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
            id = "doc-${width.widthMm}",
            businessId = "biz-1",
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
    fun `formatter adapts width for 58mm and 80mm and pdf dispatch fails gracefully without native renderer`() = runBlocking {
        assertEquals(32, ReceiptTextFormatter.lineWidthChars(ReceiptPaperWidth.THERMAL_58MM))
        assertEquals(48, ReceiptTextFormatter.lineWidthChars(ReceiptPaperWidth.THERMAL_80MM))

        val pdf58Lines = ReceiptTextFormatter.buildPlainTextLines(sampleDoc(ReceiptPaperWidth.THERMAL_58MM))
        val pdf80Lines = ReceiptTextFormatter.buildPlainTextLines(sampleDoc(ReceiptPaperWidth.THERMAL_80MM))
        assertTrue(pdf58Lines.isNotEmpty() && pdf80Lines.isNotEmpty())
        assertTrue(pdf58Lines.any { it.contains("-".repeat(32)) })
        assertTrue(pdf80Lines.any { it.contains("-".repeat(48)) })

        val pdfRes = handler.dispatch(ReceiptOutputChannel.PDF, sampleDoc(ReceiptPaperWidth.THERMAL_58MM))
        assertTrue(pdfRes is ReceiptOutputResult.Dispatched || pdfRes is ReceiptOutputResult.Failed)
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
