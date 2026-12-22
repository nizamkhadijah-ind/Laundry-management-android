package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSession
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.payment.CreatePaymentComponentInput
import com.nizamkhadijah.laundrymanagement.domain.payment.CreateSettlementWithPaymentsRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.OrderAllocationInput
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAllocationsInput
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMutationResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentPayerType
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.ui.navigation.LaundryAppShell
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.screens.FinanceScreen
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
class FinanceDashboardUiTest {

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
    fun `loading state shows loading indicators without fake zero amounts`() {
        val rendered = renderContent {
            FinanceScreen(uiState = FinanceUiState())
        }

        assertTrue(rendered.tags.contains("finance_cash_balance_loading"))
        assertTrue(rendered.tags.contains("finance_pending_payments_loading"))
        assertTrue(rendered.texts.contains(context.getString(R.string.finance_metric_cash_balance_label)))
        assertTrue(rendered.texts.contains(context.getString(R.string.finance_metric_pending_payments_label)))
        assertFalse(rendered.texts.contains("Rp 0"))
        assertFalse(rendered.texts.contains("0"))
    }

    @Test
    fun `success state renders formatted cash balance pending count and factual info card without misleading empty state`() {
        val rendered = renderContent {
            FinanceScreen(
                uiState = FinanceUiState(
                    cashBalanceState = CashBalanceMetricState.Success(
                        totalCashBalance = 1_250_000L,
                        activeCashAccountCount = 2
                    ),
                    pendingPaymentsState = PendingPaymentsMetricState.Success(totalCount = 235)
                )
            )
        }

        assertTrue(rendered.texts.contains("Rp 1.250.000"))
        assertTrue(rendered.texts.contains("Total saldo 2 akun kas aktif"))
        assertTrue(rendered.texts.contains("235"))
        assertTrue(rendered.texts.contains(context.getString(R.string.finance_metric_pending_payments_supporting_count)))
        assertTrue(rendered.tags.contains("finance_metrics_info_card"))
        assertTrue(rendered.texts.contains(context.getString(R.string.finance_info_summary_title)))
        assertFalse(rendered.texts.contains("Fitur Transaksi Keuangan Belum Aktif"))
        assertFalse(rendered.texts.contains(context.getString(R.string.finance_empty_title)))
    }

    @Test
    fun `zero active cash accounts negative balance and zero pending payments render accurate copy`() {
        val emptyRendered = renderContent {
            FinanceScreen(
                uiState = FinanceUiState(
                    cashBalanceState = CashBalanceMetricState.Success(
                        totalCashBalance = 0L,
                        activeCashAccountCount = 0
                    ),
                    pendingPaymentsState = PendingPaymentsMetricState.Success(totalCount = 0)
                )
            )
        }

        assertTrue(emptyRendered.texts.contains("Rp 0"))
        assertTrue(emptyRendered.texts.contains(context.getString(R.string.finance_metric_cash_balance_supporting_empty)))
        assertTrue(emptyRendered.texts.contains("0"))
        assertTrue(emptyRendered.texts.contains(context.getString(R.string.finance_metric_pending_payments_supporting_empty)))

        val negativeRendered = renderContent {
            FinanceScreen(
                uiState = FinanceUiState(
                    cashBalanceState = CashBalanceMetricState.Success(
                        totalCashBalance = -50_000L,
                        activeCashAccountCount = 1
                    ),
                    pendingPaymentsState = PendingPaymentsMetricState.Success(totalCount = 1)
                )
            )
        }
        assertTrue(negativeRendered.texts.contains("-Rp 50.000"))
    }

    @Test
    fun `partial failure preserves successful metric and triggers retry callback on failed metric`() {
        var cashRetryCount = 0
        var pendingRetryCount = 0

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            composeView.setContent {
                LaundryManagementTheme {
                    FinanceScreen(
                        uiState = FinanceUiState(
                            cashBalanceState = CashBalanceMetricState.Success(
                                totalCashBalance = 450_000L,
                                activeCashAccountCount = 1
                            ),
                            pendingPaymentsState = PendingPaymentsMetricState.Error(
                                FinanceMetricFailure.Database("Gagal baca pending")
                            )
                        ),
                        onRetryCashBalance = { cashRetryCount += 1 },
                        onRetryPendingPayments = { pendingRetryCount += 1 }
                    )
                }
            }
            activity.setContentView(composeView)
            pumpFrames()

            val root = findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode
            val tags = mutableSetOf<String>()
            val texts = mutableSetOf<String>()
            collectTagsAndTexts(root, tags, texts)

            assertTrue(texts.contains("Rp 450.000"))
            assertTrue(tags.contains("finance_pending_payments_error"))
            assertFalse(texts.contains("0"))

            val retryNode = findNodeByTag(root, "finance_pending_payments_retry_button")
            assertNotNull(retryNode)
            retryNode!!.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            pumpFrames()

            assertEquals(0, cashRetryCount)
            assertEquals(1, pendingRetryCount)
        } finally {
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun `authorization failure renders access denied error card without fake zeros`() {
        val rendered = renderContent {
            FinanceScreen(
                uiState = FinanceUiState(
                    cashBalanceState = CashBalanceMetricState.Error(
                        FinanceMetricFailure.Authorization(
                            reason = PaymentAuthFailureReason.OWNER_ONLY_REQUIRED,
                            message = "Hanya Owner aktif."
                        )
                    ),
                    pendingPaymentsState = PendingPaymentsMetricState.Error(
                        FinanceMetricFailure.Authorization(
                            reason = PaymentAuthFailureReason.OWNER_ONLY_REQUIRED,
                            message = "Hanya Owner aktif."
                        )
                    )
                )
            )
        }

        assertTrue(rendered.tags.contains("finance_cash_balance_error"))
        assertTrue(rendered.tags.contains("finance_pending_payments_error"))
        assertTrue(rendered.texts.contains(context.getString(R.string.finance_metric_auth_error_title)))
        assertFalse(rendered.texts.contains("Rp 0"))
        assertFalse(rendered.texts.contains("0"))
    }

    @Test
    fun `recomposition does not invoke onRefresh repeatedly`() {
        var loadCalls = 0
        val tick = mutableIntStateOf(0)

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            composeView.setContent {
                val ignored = tick.intValue
                LaundryManagementTheme {
                    FinanceScreen(
                        uiState = FinanceUiState(
                            cashBalanceState = CashBalanceMetricState.Success(
                                totalCashBalance = ignored.toLong(),
                                activeCashAccountCount = 1
                            ),
                            pendingPaymentsState = PendingPaymentsMetricState.Success(totalCount = 1)
                        ),
                        onRefresh = { loadCalls += 1 }
                    )
                }
            }
            activity.setContentView(composeView)
            pumpFrames()
            assertEquals(1, loadCalls)

            tick.intValue = 1
            pumpFrames()
            tick.intValue = 2
            pumpFrames()

            assertEquals(1, loadCalls)
        } finally {
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun `returning from background triggers refresh without double fetching on initial resume`() {
        var refreshCalls = 0
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            composeView.setContent {
                LaundryManagementTheme {
                    FinanceScreen(
                        uiState = FinanceUiState(
                            cashBalanceState = CashBalanceMetricState.Success(
                                totalCashBalance = 200_000L,
                                activeCashAccountCount = 1
                            ),
                            pendingPaymentsState = PendingPaymentsMetricState.Success(totalCount = 0)
                        ),
                        onRefresh = { refreshCalls += 1 }
                    )
                }
            }
            activity.setContentView(composeView)
            pumpFrames()
            assertEquals(1, refreshCalls)

            controller.pause().stop()
            pumpFrames()
            assertEquals(1, refreshCalls)

            controller.start().resume()
            pumpFrames()
            assertEquals(2, refreshCalls)
        } finally {
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun `leaving Finance destination and returning triggers refresh again`() {
        val owner = User(
            id = "usr-owner-nav",
            businessId = "biz-1",
            displayName = "Owner",
            phone = null,
            role = UserRole.OWNER,
            status = UserStatus.ACTIVE,
            createdAt = 1_000L,
            lastLoginAt = 1_000L
        )
        val ownerSession = UserSession(
            id = "sess-owner-nav",
            businessId = "biz-1",
            userId = owner.id,
            deviceId = "dev-1",
            startedAt = 1_000L,
            lastActivityAt = 1_000L,
            lockedAt = null,
            endedAt = null,
            status = UserSessionStatus.ACTIVE
        )
        val destinationState = mutableStateOf(MainDestination.KEUANGAN)
        var financeRefreshCalls = 0

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            composeView.setContent {
                LaundryManagementTheme {
                    LaundryAppShell(
                        selectedDestination = destinationState.value,
                        onSelectDestination = { destinationState.value = it },
                        homeUiState = HomeUiState(),
                        selectedOrderFilter = OrderFilter.ALL,
                        onSelectOrderFilter = {},
                        onOpenOrdersWithFilter = {},
                        customerSearchQuery = "",
                        onCustomerSearchQueryChange = {},
                        activeUser = owner,
                        activeSession = ownerSession,
                        financeUiState = FinanceUiState(
                            cashBalanceState = CashBalanceMetricState.Success(500_000L, 1),
                            pendingPaymentsState = PendingPaymentsMetricState.Success(2)
                        ),
                        onRefreshFinance = { financeRefreshCalls += 1 }
                    )
                }
            }
            activity.setContentView(composeView)
            pumpFrames(6)
            assertEquals(1, financeRefreshCalls)

            destinationState.value = MainDestination.PESANAN
            // Wait past AnimatedContent fadeOut (140ms) so FinanceScreen leaves composition.
            pumpFrames(20)
            assertEquals(1, financeRefreshCalls)

            destinationState.value = MainDestination.KEUANGAN
            pumpFrames(20)
            assertEquals(2, financeRefreshCalls)
        } finally {
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `cash payment recorded in Room DB updates FinanceViewModel balance when Finance reopens`() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        val db = PaymentTestFixture.openInMemoryDb(context)
        try {
            val sessionStore = ProcessAuthSessionStore()
            val tenant = PaymentTestFixture.seedStandardPaymentTenant(
                db = db,
                suffix = "finref",
                orderGrandTotal = 100_000L
            )
            sessionStore.markAuthenticated(
                businessId = tenant.businessId,
                userId = tenant.ownerId,
                role = UserRole.OWNER,
                userSessionId = tenant.ownerSessionId
            )
            val paymentRepo = PaymentRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                ioDispatcher = testDispatcher,
                utcTimeProvider = { PaymentTestFixture.DEFAULT_TIME_MS + 60_000L }
            )
            val viewModel = FinanceViewModel(paymentRepo)

            // Initial Finance open.
            viewModel.refresh()
            advanceUntilIdle()
            val initialState = viewModel.uiState.value.cashBalanceState
            assertTrue("Expected initial Success, got $initialState", initialState is CashBalanceMetricState.Success)
            val initialBalance = (initialState as CashBalanceMetricState.Success).totalCashBalance

            // User navigates to Orders and receives a cash payment.
            val payResult = paymentRepo.createSettlementWithPayments(
                CreateSettlementWithPaymentsRequest(
                    settlementIdempotencyKey = "stl-finref-1",
                    components = listOf(
                        CreatePaymentComponentInput(
                            idempotencyKey = "cmp-finref-1",
                            paymentMethodId = tenant.cashMethodId,
                            financialAccountId = tenant.cashAccountId,
                            payerType = PaymentPayerType.CUSTOMER,
                            payerCustomerId = tenant.customerId,
                            receivedAmount = 75_000L,
                            changeAmount = 0L,
                            allocations = PaymentAllocationsInput(
                                orderAllocations = listOf(OrderAllocationInput(tenant.orderId, 75_000L))
                            )
                        )
                    )
                )
            )
            assertTrue("Expected cash payment Success, got $payResult", payResult is PaymentMutationResult.Success)

            // User navigates back to Finance — ViewModel stays alive (no force-stop) and refreshes.
            viewModel.refresh()
            advanceUntilIdle()
            val updatedState = viewModel.uiState.value.cashBalanceState
            assertTrue("Expected updated Success, got $updatedState", updatedState is CashBalanceMetricState.Success)
            assertEquals(
                initialBalance + 75_000L,
                (updatedState as CashBalanceMetricState.Success).totalCashBalance
            )
        } finally {
            Dispatchers.resetMain()
            db.close()
        }
    }

    @Test
    fun `LaundryAppShell blocks employee from FinanceScreen and allows active owner`() {
        val employee = User(
            id = "usr-emp",
            businessId = "biz-1",
            displayName = "Kasir",
            phone = null,
            role = UserRole.EMPLOYEE,
            status = UserStatus.ACTIVE,
            createdAt = 1_000L,
            lastLoginAt = 1_000L
        )
        val employeeSession = UserSession(
            id = "sess-emp",
            businessId = "biz-1",
            userId = employee.id,
            deviceId = "dev-1",
            startedAt = 1_000L,
            lastActivityAt = 1_000L,
            lockedAt = null,
            endedAt = null,
            status = UserSessionStatus.ACTIVE
        )
        var employeeEnsureCalls = 0
        val employeeRendered = renderContent {
            LaundryAppShell(
                selectedDestination = MainDestination.KEUANGAN,
                onSelectDestination = {},
                homeUiState = HomeUiState(),
                selectedOrderFilter = OrderFilter.ALL,
                onSelectOrderFilter = {},
                onOpenOrdersWithFilter = {},
                customerSearchQuery = "",
                onCustomerSearchQueryChange = {},
                activeUser = employee,
                activeSession = employeeSession,
                financeUiState = FinanceUiState(
                    cashBalanceState = CashBalanceMetricState.Success(900_000L, 1),
                    pendingPaymentsState = PendingPaymentsMetricState.Success(12)
                ),
                onRefreshFinance = { employeeEnsureCalls += 1 }
            )
        }
        assertTrue(employeeRendered.tags.contains("finance_access_denied"))
        assertFalse(employeeRendered.tags.contains("finance_summary_card"))
        assertEquals(0, employeeEnsureCalls)

        val owner = employee.copy(id = "usr-owner", displayName = "Owner", role = UserRole.OWNER)
        val ownerSession = employeeSession.copy(id = "sess-owner", userId = owner.id)
        var ownerEnsureCalls = 0
        val ownerRendered = renderContent {
            LaundryAppShell(
                selectedDestination = MainDestination.KEUANGAN,
                onSelectDestination = {},
                homeUiState = HomeUiState(),
                selectedOrderFilter = OrderFilter.ALL,
                onSelectOrderFilter = {},
                onOpenOrdersWithFilter = {},
                customerSearchQuery = "",
                onCustomerSearchQueryChange = {},
                activeUser = owner,
                activeSession = ownerSession,
                financeUiState = FinanceUiState(
                    cashBalanceState = CashBalanceMetricState.Success(900_000L, 1),
                    pendingPaymentsState = PendingPaymentsMetricState.Success(12)
                ),
                onRefreshFinance = { ownerEnsureCalls += 1 }
            )
        }
        assertTrue(ownerRendered.tags.contains("finance_summary_card"))
        assertTrue(ownerRendered.texts.contains("Rp 900.000"))
        assertTrue(ownerRendered.texts.contains("12"))
        assertEquals(1, ownerEnsureCalls)
    }

    private data class RenderedTree(
        val tags: Set<String>,
        val texts: Set<String>
    )

    private fun renderContent(content: @androidx.compose.runtime.Composable () -> Unit): RenderedTree {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            composeView.setContent {
                LaundryManagementTheme {
                    content()
                }
            }
            activity.setContentView(composeView)
            pumpFrames()
            val root = findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode
            val tags = mutableSetOf<String>()
            val texts = mutableSetOf<String>()
            collectTagsAndTexts(root, tags, texts)
            return RenderedTree(tags = tags, texts = texts)
        } finally {
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun pumpFrames(count: Int = 4) {
        repeat(count) {
            Snapshot.sendApplyNotifications()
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

    private fun findNodeByTag(node: SemanticsNode, tag: String): SemanticsNode? {
        if (node.config.getOrNull(SemanticsProperties.TestTag) == tag) return node
        node.children.forEach { child ->
            val found = findNodeByTag(child, tag)
            if (found != null) return found
        }
        return null
    }
}
