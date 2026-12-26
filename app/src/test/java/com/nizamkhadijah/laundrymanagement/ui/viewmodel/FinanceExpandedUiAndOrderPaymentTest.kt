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
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountType
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodType
import com.nizamkhadijah.laundrymanagement.ui.screens.FinanceScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.OrderExtendedPaymentSection
import com.nizamkhadijah.laundrymanagement.ui.screens.ReceiptPrinterPickerDialog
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2400dp")
class FinanceExpandedUiAndOrderPaymentTest {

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

    @Test
    fun `finance screen renders all expanded tabs without fake zero while loading`() {
        val summary = renderContent {
            FinanceScreen(uiState = FinanceUiState(activeTab = FinanceTab.SUMMARY))
        }
        assertTrue(summary.tags.contains("finance_tab_row"))
        assertTrue(summary.tags.contains("finance_tab_button_summary"))
        assertTrue(summary.tags.contains("finance_tab_button_payments"))
        assertTrue(summary.tags.contains("finance_tab_button_receivables_balances"))
        assertTrue(summary.tags.contains("finance_tab_button_accounts_expenses"))
        assertTrue(summary.tags.contains("finance_tab_button_control"))
        assertTrue(summary.tags.contains("finance_tab_button_receipt_templates"))
        assertFalse(summary.texts.contains("Rp 0"))

        val payments = renderContent {
            FinanceScreen(uiState = FinanceUiState(activeTab = FinanceTab.PAYMENTS))
        }
        assertTrue(payments.tags.contains("finance_tab_payments"))

        val control = renderContent {
            FinanceScreen(uiState = FinanceUiState(activeTab = FinanceTab.CONTROL))
        }
        assertTrue(control.tags.contains("finance_tab_control"))

        val templates = renderContent {
            FinanceScreen(uiState = FinanceUiState(activeTab = FinanceTab.RECEIPT_TEMPLATES))
        }
        assertTrue(templates.tags.contains("finance_tab_receipt_templates"))
    }

    @Test
    fun `order extended payment section renders non-cash button and empty history safely`() {
        val extState = OrderExtendedPaymentUiState(
            orderId = "ord-1",
            customerId = "cust-1",
            activeRole = UserRole.OWNER,
            isAvailable = true,
            nonCashMethods = listOf(
                PaymentMethodSummary(
                    id = "m-trf",
                    businessId = "biz-1",
                    methodCode = "TRF",
                    methodName = "Transfer BCA",
                    methodType = PaymentMethodType.TRANSFER,
                    requiresManualConfirmation = true,
                    defaultAccountId = "a-bca",
                    status = PaymentMethodStatus.ACTIVE
                )
            ),
            activeAccounts = listOf(
                FinancialAccountSummary(
                    id = "a-bca",
                    businessId = "biz-1",
                    accountCode = "BCA",
                    accountName = "Bank BCA",
                    accountType = FinancialAccountType.BANK,
                    providerName = "BCA",
                    accountNumberMasked = null,
                    isDefault = false,
                    status = FinancialAccountStatus.ACTIVE
                )
            )
        )
        val rendered = renderContent {
            OrderExtendedPaymentSection(
                outstandingAmount = 50_000L,
                canRecordPayment = true,
                extState = extState,
                actions = OrderExtendedPaymentActions()
            )
        }
        assertTrue(rendered.tags.contains("order_detail_extended_payment_card"))
        assertTrue(rendered.tags.contains("order_detail_noncash_button"))
    }

    @Test
    fun `printer picker dialog renders empty state safely`() {
        val rendered = renderContent {
            ReceiptPrinterPickerDialog(
                devices = emptyList(),
                message = null,
                isBusy = false,
                onRefresh = {},
                onSelectDevice = {},
                onDismiss = {}
            )
        }
        assertTrue(rendered.texts.any { it.contains("Printer", ignoreCase = true) })
    }

    private data class Rendered(val texts: Set<String>, val tags: Set<String>)

    private fun renderContent(content: @androidx.compose.runtime.Composable () -> Unit): Rendered {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            composeView.setContent { LaundryManagementTheme { content() } }
            activity.setContentView(composeView)
            repeat(4) {
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
                Shadows.shadowOf(Looper.getMainLooper()).idle()
            }

            val texts = mutableSetOf<String>()
            val tags = mutableSetOf<String>()
            val roots = mutableListOf<RootForTest>()
            collectRoots(activity.window.decorView, roots)
            org.robolectric.shadows.ShadowDialog.getLatestDialog()?.window?.decorView?.let { dialogView ->
                collectRoots(dialogView, roots)
            }
            roots.forEach { root ->
                collectSemantics(root.semanticsOwner.unmergedRootSemanticsNode, texts, tags)
            }
            return Rendered(texts, tags)
        } finally {
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun collectRoots(view: View, out: MutableList<RootForTest>) {
        if (view is RootForTest) out.add(view)
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) collectRoots(view.getChildAt(i), out)
        }
    }

    private fun collectSemantics(node: SemanticsNode, texts: MutableSet<String>, tags: MutableSet<String>) {
        node.config.getOrNull(SemanticsProperties.TestTag)?.let { tags.add(it) }
        node.config.getOrNull(SemanticsProperties.Text)?.forEach { texts.add(it.text) }
        node.children.forEach { collectSemantics(it, texts, tags) }
    }
}
