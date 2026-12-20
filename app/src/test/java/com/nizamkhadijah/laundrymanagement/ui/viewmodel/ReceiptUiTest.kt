package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocument
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptPaperWidth
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptSnapshot
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateConfig
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetail
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRecordStatus
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptOutputChannel
import com.nizamkhadijah.laundrymanagement.ui.navigation.ReceiptUiActions
import com.nizamkhadijah.laundrymanagement.ui.screens.OrderDetailReceiptCard
import com.nizamkhadijah.laundrymanagement.ui.screens.ReceiptPreviewDialog
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2400dp")
class ReceiptUiTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        ShadowChoreographer.reset()
    }

    private fun sampleOrderDetail(): OrderDetail = OrderDetail(
        id = "ord-1",
        businessId = "biz-1",
        customerId = "cust-1",
        customerName = "Budi Santoso",
        customerNumber = "PEL-00001",
        orderNumber = "ORD-202612-000001",
        orderStatus = OrderStatus.RECEIVED,
        paymentStatus = PaymentStatus.PAID,
        subtotal = 50_000L,
        discountTotal = 5_000L,
        additionalFeeTotal = 2_000L,
        grandTotal = 47_000L,
        estimatedCompletionAt = null,
        actualCompletedAt = null,
        handedOverAt = null,
        notes = "Jangan pakai pemutih",
        createdAt = 1_760_950_000_000L,
        items = emptyList(),
        adjustments = emptyList()
    )

    private fun sampleDocument(
        type: ReceiptDocumentType = ReceiptDocumentType.PAYMENT_RECEIPT,
        config: ReceiptTemplateConfig = ReceiptTemplateConfig(
            paperWidth = ReceiptPaperWidth.THERMAL_58MM,
            showBusinessName = true,
            showBusinessAddress = true,
            showBusinessPhone = true,
            showCustomerName = true,
            showCustomerPhone = true,
            showCashierName = true,
            showItemDetails = true,
            showPriceBreakdown = true,
            showPaymentSummary = true,
            showPaymentMethod = true,
            showNotes = true,
            headerText = "HEADER UJI",
            footerText = "FOOTER UJI"
        )
    ): ReceiptDocument {
        val snapshot = ReceiptSnapshot(
            schemaVersion = 1,
            documentType = type,
            documentNumber = "RCP-202612-000007",
            sourceId = if (type == ReceiptDocumentType.ORDER_RECEIPT) "ord-1" else "pay-1",
            sourceNumber = if (type == ReceiptDocumentType.ORDER_RECEIPT) "ORD-202612-000001" else "PAY-202612-000001",
            templateId = "tpl-1",
            templateVersionId = "tplv-1",
            templateVersionNumber = 2L,
            businessId = "biz-1",
            businessName = "Zamira Wash",
            businessAddress = "Jl. Merdeka 10",
            businessPhone = "081234567890",
            customerId = "cust-1",
            customerName = "Budi Santoso",
            customerPhone = "089876543210",
            subtotalAmount = 50_000L,
            discountAmount = 5_000L,
            additionalFeeAmount = 2_000L,
            grandTotalAmount = 47_000L,
            receivedAmount = 50_000L,
            changeAmount = 3_000L,
            netReceivedAmount = 47_000L,
            paymentMethodName = "Tunai Kasir",
            cashierUserId = "u-1",
            cashierDisplayName = "Kasir Sari",
            issuedAtUtcMillis = 1_760_950_000_000L,
            templateConfig = config
        )
        return ReceiptDocument(
            id = "doc-7",
            businessId = "biz-1",
            documentNumber = snapshot.documentNumber,
            documentType = type,
            templateVersionId = snapshot.templateVersionId,
            orderId = if (type == ReceiptDocumentType.ORDER_RECEIPT) "ord-1" else null,
            paymentId = if (type == ReceiptDocumentType.PAYMENT_RECEIPT) "pay-1" else null,
            documentSnapshotJson = "{}",
            parsedSnapshot = snapshot,
            fileAttachmentId = null,
            issuedAt = snapshot.issuedAtUtcMillis,
            createdByUserId = "u-1"
        )
    }

    @Test
    fun `preview renders full snapshot fields and output unavailable notice`() {
        val doc = sampleDocument(type = ReceiptDocumentType.PAYMENT_RECEIPT)
        val rendered = renderContent {
            ReceiptPreviewDialog(
                uiState = ReceiptUiState(
                    isPreviewVisible = true,
                    previewDocument = doc,
                    isHistoricalPreview = true,
                    outputFeedback = ReceiptOutputFeedback(
                        channel = ReceiptOutputChannel.PDF,
                        message = "Ekspor PDF: Belum tersedia pada tahap ini.",
                        isUnavailable = true
                    )
                ),
                actions = ReceiptUiActions()
            )
        }

        assertTrue(rendered.tags.contains("receipt_snapshot_paper"))
        assertTrue(rendered.tags.contains("receipt_preview_historical_badge"))
        assertTrue(rendered.texts.contains("BUKTI PEMBAYARAN"))
        assertTrue(rendered.texts.contains("HEADER UJI"))
        assertTrue(rendered.texts.contains("FOOTER UJI"))
        assertTrue(rendered.texts.contains("Zamira Wash"))
        assertTrue(rendered.texts.contains("Jl. Merdeka 10"))
        assertTrue(rendered.texts.contains("081234567890"))
        assertTrue(rendered.texts.contains("RCP-202612-000007"))
        assertTrue(rendered.texts.contains("PAY-202612-000001"))
        assertTrue(rendered.texts.contains("Kasir Sari"))
        assertTrue(rendered.texts.contains("Budi Santoso"))
        assertTrue(rendered.texts.contains("089876543210"))
        assertTrue(rendered.texts.contains("Rp 50.000"))
        assertTrue(rendered.texts.contains("-Rp 5.000"))
        assertTrue(rendered.texts.contains("Rp 2.000"))
        assertTrue(rendered.texts.contains("Rp 47.000"))
        assertTrue(rendered.texts.contains("Rp 3.000"))
        assertTrue(rendered.texts.contains("Tunai Kasir"))
        assertTrue(rendered.tags.contains("receipt_output_section"))
        assertTrue(rendered.tags.contains("receipt_output_pdf_button"))
        assertTrue(rendered.tags.contains("receipt_output_whatsapp_button"))
        assertTrue(rendered.tags.contains("receipt_output_printer_button"))
        assertTrue(rendered.texts.contains("Ekspor PDF: Belum tersedia pada tahap ini."))
        assertTrue(rendered.tags.contains("receipt_preview_item_details_section"))
        assertTrue(rendered.tags.contains("receipt_preview_notes_section"))
    }

    @Test
    fun `preview honors disabled template config flags`() {
        val restrictedConfig = ReceiptTemplateConfig(
            paperWidth = ReceiptPaperWidth.THERMAL_80MM,
            showBusinessName = false,
            showBusinessAddress = false,
            showBusinessPhone = false,
            showCustomerName = false,
            showCustomerPhone = false,
            showCashierName = false,
            showItemDetails = false,
            showPriceBreakdown = false,
            showPaymentSummary = false,
            showPaymentMethod = false,
            showNotes = false,
            headerText = null,
            footerText = "Terima kasih"
        )
        val doc = sampleDocument(type = ReceiptDocumentType.ORDER_RECEIPT, config = restrictedConfig)
        val rendered = renderContent {
            ReceiptPreviewDialog(
                uiState = ReceiptUiState(isPreviewVisible = true, previewDocument = doc),
                actions = ReceiptUiActions()
            )
        }

        assertTrue(rendered.texts.contains("NOTA PESANAN"))
        assertFalse(rendered.tags.contains("receipt_preview_business_name"))
        assertFalse(rendered.tags.contains("receipt_preview_business_address"))
        assertFalse(rendered.tags.contains("receipt_preview_business_phone"))
        assertFalse(rendered.tags.contains("receipt_preview_customer_name"))
        assertFalse(rendered.tags.contains("receipt_preview_customer_phone"))
        assertFalse(rendered.tags.contains("receipt_preview_cashier_name"))
        assertFalse(rendered.tags.contains("receipt_preview_item_details_section"))
        assertFalse(rendered.tags.contains("receipt_preview_price_breakdown_section"))
        assertFalse(rendered.tags.contains("receipt_preview_payment_section"))
        assertFalse(rendered.tags.contains("receipt_preview_notes_section"))
        assertTrue(rendered.texts.contains("Terima kasih"))
        assertTrue(rendered.texts.contains("80 mm"))
    }

    @Test
    fun `preview error and permission denied states never display fake zero amounts`() {
        val deniedRendered = renderContent {
            ReceiptPreviewDialog(
                uiState = ReceiptUiState(
                    isPreviewVisible = true,
                    isPreviewPermissionDenied = true,
                    previewErrorMessage = "Hanya Owner yang dapat membuka riwayat nota."
                ),
                actions = ReceiptUiActions()
            )
        }
        assertTrue(deniedRendered.tags.contains("receipt_preview_permission_denied"))
        assertFalse(deniedRendered.texts.contains("Rp 0"))

        val errorRendered = renderContent {
            ReceiptPreviewDialog(
                uiState = ReceiptUiState(
                    isPreviewVisible = true,
                    previewErrorMessage = "Snapshot dokumen nota korup."
                ),
                actions = ReceiptUiActions()
            )
        }
        assertTrue(errorRendered.tags.contains("receipt_preview_error"))
        assertTrue(errorRendered.texts.contains("Snapshot dokumen nota korup."))
        assertFalse(errorRendered.texts.contains("Rp 0"))
    }

    @Test
    fun `owner sees receipt history states while employee cannot see history section and pending payment has no issue button`() {
        val detail = sampleOrderDetail()
        val doc = sampleDocument(type = ReceiptDocumentType.ORDER_RECEIPT)

        val ownerRendered = renderContent {
            OrderDetailReceiptCard(
                detail = detail,
                receiptUiState = ReceiptUiState(
                    activeActorRole = UserRole.OWNER,
                    currentOrderId = detail.id,
                    canIssueOrderReceipt = true,
                    paymentTargets = listOf(
                        ReceiptPaymentTarget(
                            orderId = detail.id,
                            paymentId = "pay-ok",
                            paymentNumber = "PAY-OK-001",
                            paymentStatus = PaymentRecordStatus.CONFIRMED,
                            netReceivedAmount = 47_000L,
                            paymentMethodLabel = "Tunai"
                        ),
                        ReceiptPaymentTarget(
                            orderId = detail.id,
                            paymentId = "pay-wait",
                            paymentNumber = "PAY-WAIT-001",
                            paymentStatus = PaymentRecordStatus.PENDING,
                            netReceivedAmount = 20_000L
                        )
                    ),
                    orderReceiptHistoryState = ReceiptHistoryUiState.Success(listOf(doc)),
                    paymentReceiptHistoryState = ReceiptHistoryUiState.Empty
                ),
                actions = ReceiptUiActions()
            )
        }

        assertTrue(ownerRendered.tags.contains("receipt_issue_order_button"))
        assertTrue(ownerRendered.tags.contains("receipt_history_section"))
        assertTrue(ownerRendered.tags.contains("receipt_order_history_list"))
        assertTrue(ownerRendered.tags.contains("receipt_history_open_doc-7"))
        assertTrue(ownerRendered.tags.contains("receipt_payment_history_empty"))
        assertTrue(ownerRendered.tags.contains("receipt_issue_payment_button_pay-ok"))
        assertFalse(ownerRendered.tags.contains("receipt_issue_payment_button_pay-wait"))
        assertTrue(ownerRendered.tags.contains("receipt_payment_pending_notice"))

        // Employee view with ORDER_CREATE: no history section by default, order receipt button visible
        val empRendered = renderContent {
            OrderDetailReceiptCard(
                detail = detail,
                receiptUiState = ReceiptUiState(
                    activeActorRole = UserRole.EMPLOYEE,
                    currentOrderId = detail.id,
                    canIssueOrderReceipt = true
                ),
                actions = ReceiptUiActions()
            )
        }
        assertFalse(empRendered.tags.contains("receipt_history_section"))
        assertTrue(empRendered.tags.contains("receipt_issue_order_button"))
        // Order PAID status alone must NOT create a payment receipt issue button
        assertTrue(empRendered.tags.contains("receipt_payment_no_confirmed_hint"))

        // Employee after denied history attempt shows explicit PermissionDenied card
        val empDeniedRendered = renderContent {
            OrderDetailReceiptCard(
                detail = detail,
                receiptUiState = ReceiptUiState(
                    activeActorRole = UserRole.EMPLOYEE,
                    currentOrderId = detail.id,
                    orderReceiptHistoryState = ReceiptHistoryUiState.PermissionDenied(
                        "Riwayat nota hanya tersedia untuk Pemilik (Owner)."
                    )
                ),
                actions = ReceiptUiActions()
            )
        }
        assertTrue(empDeniedRendered.tags.contains("receipt_order_history_permission_denied"))
    }

    @Test
    fun `order receipt button respects canIssueOrderReceipt fail-closed visibility`() {
        val detail = sampleOrderDetail()
        val confirmedTarget = ReceiptPaymentTarget(
            orderId = detail.id,
            paymentId = "pay-ok",
            paymentNumber = "PAY-OK-001",
            paymentStatus = PaymentRecordStatus.CONFIRMED,
            netReceivedAmount = 47_000L,
            paymentMethodLabel = "Tunai"
        )

        // OWNER with resolved permission sees the button
        val ownerAllowed = renderContent {
            OrderDetailReceiptCard(
                detail = detail,
                receiptUiState = ReceiptUiState(
                    activeActorRole = UserRole.OWNER,
                    currentOrderId = detail.id,
                    canIssueOrderReceipt = true
                ),
                actions = ReceiptUiActions()
            )
        }
        assertTrue(ownerAllowed.tags.contains("receipt_issue_order_button"))

        // EMPLOYEE with ORDER_CREATE sees the button
        val empAllowed = renderContent {
            OrderDetailReceiptCard(
                detail = detail,
                receiptUiState = ReceiptUiState(
                    activeActorRole = UserRole.EMPLOYEE,
                    currentOrderId = detail.id,
                    canIssueOrderReceipt = true
                ),
                actions = ReceiptUiActions()
            )
        }
        assertTrue(empAllowed.tags.contains("receipt_issue_order_button"))

        // EMPLOYEE without ORDER_CREATE does NOT see the button, but still sees confirmed payment target
        val empWithoutOrderCreate = renderContent {
            OrderDetailReceiptCard(
                detail = detail,
                receiptUiState = ReceiptUiState(
                    activeActorRole = UserRole.EMPLOYEE,
                    currentOrderId = detail.id,
                    canIssueOrderReceipt = false,
                    paymentTargets = listOf(confirmedTarget)
                ),
                actions = ReceiptUiActions()
            )
        }
        assertFalse(empWithoutOrderCreate.tags.contains("receipt_issue_order_button"))
        assertTrue(empWithoutOrderCreate.tags.contains("receipt_issue_payment_button_pay-ok"))

        // Unresolved / default permission state fails closed for EMPLOYEE
        val empUnresolved = renderContent {
            OrderDetailReceiptCard(
                detail = detail,
                receiptUiState = ReceiptUiState(
                    activeActorRole = UserRole.EMPLOYEE,
                    currentOrderId = detail.id
                ),
                actions = ReceiptUiActions()
            )
        }
        assertFalse(empUnresolved.tags.contains("receipt_issue_order_button"))
    }

    @Test
    fun `history loading and error states render explicitly`() {
        val detail = sampleOrderDetail()
        val loadingRendered = renderContent {
            OrderDetailReceiptCard(
                detail = detail,
                receiptUiState = ReceiptUiState(
                    activeActorRole = UserRole.OWNER,
                    currentOrderId = detail.id,
                    orderReceiptHistoryState = ReceiptHistoryUiState.Loading
                ),
                actions = ReceiptUiActions()
            )
        }
        assertTrue(loadingRendered.tags.contains("receipt_order_history_loading"))

        val errorRendered = renderContent {
            OrderDetailReceiptCard(
                detail = detail,
                receiptUiState = ReceiptUiState(
                    activeActorRole = UserRole.OWNER,
                    currentOrderId = detail.id,
                    orderReceiptHistoryState = ReceiptHistoryUiState.Error("Gagal membaca riwayat.")
                ),
                actions = ReceiptUiActions()
            )
        }
        assertTrue(errorRendered.tags.contains("receipt_order_history_error"))
        assertTrue(errorRendered.texts.contains("Gagal membaca riwayat."))
    }

    private data class RenderedTree(
        val tags: Set<String>,
        val texts: Set<String>
    )

    private fun renderContent(content: @androidx.compose.runtime.Composable () -> Unit): RenderedTree {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        var composeView: ComposeView? = null
        try {
            val activity = controller.get()
            val view = ComposeView(activity)
            composeView = view
            view.setContent {
                LaundryManagementTheme {
                    content()
                }
            }
            activity.setContentView(view)
            pumpFrames()
            val tags = mutableSetOf<String>()
            val texts = mutableSetOf<String>()
            findRootForTest(view)?.semanticsOwner?.unmergedRootSemanticsNode?.let {
                collectTagsAndTexts(it, tags, texts)
            }
            ShadowDialog.getShownDialogs().forEach { dialog ->
                dialog.window?.decorView?.let { decor ->
                    findRootForTest(decor)?.semanticsOwner?.unmergedRootSemanticsNode?.let {
                        collectTagsAndTexts(it, tags, texts)
                    }
                }
            }
            return RenderedTree(tags = tags, texts = texts)
        } finally {
            composeView?.disposeComposition()
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun pumpFrames(count: Int = 4) {
        repeat(count) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun findRootForTest(view: View): RootForTest? {
        if (view is RootForTest) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                val found = findRootForTest(view.getChildAt(index))
                if (found != null) return found
            }
        }
        return null
    }

    private fun collectTagsAndTexts(
        node: SemanticsNode,
        tagsOut: MutableSet<String>,
        textsOut: MutableSet<String>
    ) {
        node.config.getOrNull(SemanticsProperties.TestTag)?.let { tagsOut.add(it) }
        node.config.getOrNull(SemanticsProperties.Text)?.forEach { annotated ->
            textsOut.add(annotated.text)
        }
        node.children.forEach { child -> collectTagsAndTexts(child, tagsOut, textsOut) }
    }
}
