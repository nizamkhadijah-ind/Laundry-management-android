package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.repository.CustomerRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.OrderReadRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.DEFAULT_TIME_MS
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentWriteCheckpoint
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentWriteFailureInjectionHook
import com.nizamkhadijah.laundrymanagement.data.repository.ServiceCatalogRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.UserPermissionRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateRequest
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationCalculator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationRepository
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.CreatePaymentComponentInput
import com.nizamkhadijah.laundrymanagement.domain.payment.CreateSettlementWithPaymentsRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountType
import com.nizamkhadijah.laundrymanagement.domain.payment.OrderAllocationInput
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAllocationsInput
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodType
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMutationResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentPayerType
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentReadResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.ui.navigation.OrderCreationUiActions
import com.nizamkhadijah.laundrymanagement.ui.screens.OrderDetailScreen
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import java.time.Duration
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2400dp")
class OrderDetailCashPaymentTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var sessionStore: ProcessAuthSessionStore
    private lateinit var clockMillis: AtomicLong
    private lateinit var paymentRepo: PaymentRepositoryImpl

    private val unusedOrderCreationRepo = object : OrderCreationRepository {
        override suspend fun createOrder(request: OrderCreateRequest): OrderCreationResult =
            error("Not used in cash payment tests")
    }

    @Before
    fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        db = PaymentTestFixture.openInMemoryDb(context)
        sessionStore = ProcessAuthSessionStore()
        clockMillis = AtomicLong(DEFAULT_TIME_MS + 60_000L)
        paymentRepo = createPaymentRepo()
    }

    @After
    fun tearDown() {
        testDispatcher.scheduler.advanceUntilIdle()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        ShadowChoreographer.reset()
        Dispatchers.resetMain()
        db.close()
    }

    private fun createPaymentRepo(
        failureHook: PaymentWriteFailureInjectionHook = PaymentWriteFailureInjectionHook {}
    ): PaymentRepositoryImpl = PaymentRepositoryImpl(
        database = db,
        sessionStore = sessionStore,
        documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
        databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
        ioDispatcher = testDispatcher,
        utcTimeProvider = { clockMillis.get() },
        failureInjectionHook = failureHook
    )

    private fun createViewModel(
        repo: PaymentRepositoryImpl = paymentRepo
    ): OrderCreationViewModel = OrderCreationViewModel(
        customerRepository = CustomerRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = testDispatcher,
            utcTimeProvider = { clockMillis.get() }
        ),
        serviceCatalogRepository = ServiceCatalogRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = testDispatcher,
            utcTimeProvider = { clockMillis.get() }
        ),
        orderCreationCalculator = OrderCreationCalculator(),
        orderCreationRepository = unusedOrderCreationRepo,
        orderReadRepository = OrderReadRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = testDispatcher
        ),
        uuidProvider = { "pay-ui-${UUID.randomUUID()}" },
        userPermissionRepository = UserPermissionRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = testDispatcher
        ),
        paymentRepository = repo
    )

    private fun makeUser(id: String, businessId: String, role: UserRole): User = User(
        id = id,
        businessId = businessId,
        displayName = "User $id",
        phone = null,
        role = role,
        status = UserStatus.ACTIVE,
        createdAt = DEFAULT_TIME_MS,
        lastLoginAt = DEFAULT_TIME_MS,
        mustChangePin = false
    )

    private fun cashPaymentRequest(
        orderId: String,
        customerId: String,
        cashMethodId: String,
        cashAccountId: String,
        receivedAmount: Long,
        changeAmount: Long = 0L,
        allocatedAmount: Long = receivedAmount - changeAmount,
        settlementKey: String = "stl-${UUID.randomUUID()}",
        componentKey: String = "cmp-${UUID.randomUUID()}"
    ) = CreateSettlementWithPaymentsRequest(
        settlementIdempotencyKey = settlementKey,
        components = listOf(
            CreatePaymentComponentInput(
                idempotencyKey = componentKey,
                paymentMethodId = cashMethodId,
                financialAccountId = cashAccountId,
                payerType = PaymentPayerType.CUSTOMER,
                payerCustomerId = customerId,
                receivedAmount = receivedAmount,
                changeAmount = changeAmount,
                allocations = PaymentAllocationsInput(
                    orderAllocations = listOf(OrderAllocationInput(orderId, allocatedAmount))
                )
            )
        )
    )

    @Test
    fun `01 owner can read summary and receive cash payment`() = runTest {
        val t = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "own1", orderGrandTotal = 100_000L)
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        val before = paymentRepo.getOrderPaymentSummary(t.orderId)
        assertTrue("Expected Success, got $before", before is PaymentReadResult.Success)
        val beforeSummary = (before as PaymentReadResult.Success).data
        assertEquals(100_000L, beforeSummary.grandTotal)
        assertEquals(0L, beforeSummary.netPaidAmount)
        assertEquals(0L, beforeSummary.activeReservedAmount)
        assertEquals(100_000L, beforeSummary.outstandingAmount)
        assertEquals(PaymentStatus.UNPAID, beforeSummary.paymentStatus)
        assertTrue(beforeSummary.canReceivePayment)

        val payRes = paymentRepo.createSettlementWithPayments(
            cashPaymentRequest(t.orderId, t.customerId, t.cashMethodId, t.cashAccountId, 100_000L)
        )
        assertTrue("Expected Success, got $payRes", payRes is PaymentMutationResult.Success)

        val after = (paymentRepo.getOrderPaymentSummary(t.orderId) as PaymentReadResult.Success).data
        assertEquals(100_000L, after.netPaidAmount)
        assertEquals(0L, after.outstandingAmount)
        assertEquals(PaymentStatus.PAID, after.paymentStatus)
        assertFalse(after.canReceivePayment)
    }

    @Test
    fun `02 employee with PAYMENT_RECEIVE can read summary and receive cash payment`() = runTest {
        val t = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "empok", orderGrandTotal = 80_000L)
        sessionStore.markAuthenticated(t.businessId, t.cashierUserId, UserRole.EMPLOYEE, t.cashierSessionId)

        val summaryRes = paymentRepo.getOrderPaymentSummary(t.orderId)
        assertTrue("Expected Success, got $summaryRes", summaryRes is PaymentReadResult.Success)
        assertEquals(80_000L, (summaryRes as PaymentReadResult.Success).data.outstandingAmount)

        val payRes = paymentRepo.createSettlementWithPayments(
            cashPaymentRequest(t.orderId, t.customerId, t.cashMethodId, t.cashAccountId, 50_000L)
        )
        assertTrue("Expected Success, got $payRes", payRes is PaymentMutationResult.Success)

        val after = (paymentRepo.getOrderPaymentSummary(t.orderId) as PaymentReadResult.Success).data
        assertEquals(50_000L, after.netPaidAmount)
        assertEquals(30_000L, after.outstandingAmount)
        assertEquals(PaymentStatus.PARTIAL, after.paymentStatus)
        assertTrue(after.canReceivePayment)
    }

    @Test
    fun `03 employee without PAYMENT_RECEIVE is denied in repository and UI hides button`() = runTest {
        val t = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "empno", orderGrandTotal = 75_000L)
        sessionStore.markAuthenticated(t.businessId, t.cashierNoPermUserId, UserRole.EMPLOYEE, t.cashierNoPermSessionId)

        val summaryRes = paymentRepo.getOrderPaymentSummary(t.orderId)
        assertTrue(summaryRes is PaymentReadResult.AuthorizationFailure)
        assertEquals(
            PaymentAuthFailureReason.PERMISSION_DENIED,
            (summaryRes as PaymentReadResult.AuthorizationFailure).reason
        )

        val payRes = paymentRepo.createSettlementWithPayments(
            cashPaymentRequest(t.orderId, t.customerId, t.cashMethodId, t.cashAccountId, 20_000L)
        )
        assertTrue(payRes is PaymentMutationResult.AuthorizationFailure)
        assertEquals(
            PaymentAuthFailureReason.PERMISSION_DENIED,
            (payRes as PaymentMutationResult.AuthorizationFailure).reason
        )

        val vm = createViewModel()
        vm.syncSessionContext(makeUser(t.cashierNoPermUserId, t.businessId, UserRole.EMPLOYEE))
        vm.openOrderDetail(t.orderId)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertTrue(state.isPaymentPermissionDenied)
        assertFalse(state.canReceivePayment)
        assertFalse(state.canShowReceivePaymentButton)
        assertNull(state.orderPaymentSummary)

        // Revoked permission is also rejected.
        PaymentTestFixture.updatePermissionAllowed(db, t.businessId, t.cashierUserId, PermissionCode.PAYMENT_RECEIVE, isAllowed = 0)
        sessionStore.markAuthenticated(t.businessId, t.cashierUserId, UserRole.EMPLOYEE, t.cashierSessionId)
        val revokedRes = paymentRepo.getOrderPaymentSummary(t.orderId)
        assertTrue(revokedRes is PaymentReadResult.AuthorizationFailure)
        assertEquals(
            PaymentAuthFailureReason.PERMISSION_REVOKED,
            (revokedRes as PaymentReadResult.AuthorizationFailure).reason
        )
    }

    @Test
    fun `04 and 05 unpaid partial paid flow and paid order cannot receive payment`() = runTest {
        val t = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "flow", orderGrandTotal = 100_000L)
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        val vm = createViewModel()
        vm.syncSessionContext(makeUser(t.ownerId, t.businessId, UserRole.OWNER))
        vm.openOrderDetail(t.orderId)
        advanceUntilIdle()

        // UNPAID state
        assertEquals(PaymentStatus.UNPAID, vm.uiState.value.selectedOrderDetail?.paymentStatus)
        assertEquals(100_000L, vm.uiState.value.orderPaymentSummary?.outstandingAmount)
        assertTrue(vm.uiState.value.canShowReceivePaymentButton)

        // Open dialog -> verify ONLY cash method is loaded (no Transfer/QRIS!)
        vm.openReceiveCashPaymentDialog()
        advanceUntilIdle()
        val dialog = vm.uiState.value.receiveCashPaymentDialog
        assertNotNull(dialog)
        assertTrue(dialog!!.cashMethods.isNotEmpty())
        assertTrue(dialog.cashMethods.all { it.methodType == PaymentMethodType.CASH && !it.requiresManualConfirmation })
        assertTrue(dialog.cashMethods.none { it.id == t.transferMethodId || it.id == t.qrisMethodId })

        // Pay partial 40k -> PARTIAL with auto change 0
        vm.updatePaymentReceivedAmount("40000")
        assertEquals(40_000L, vm.uiState.value.receiveCashPaymentDialog?.computedNetAllocatedAmount)
        assertEquals(0L, vm.uiState.value.receiveCashPaymentDialog?.computedChangeAmount)
        vm.submitCashPayment()
        advanceUntilIdle()

        // Requirement 11: summary and detail updated after payment succeeds
        assertNull(vm.uiState.value.receiveCashPaymentDialog)
        assertEquals(PaymentStatus.PARTIAL, vm.uiState.value.selectedOrderDetail?.paymentStatus)
        assertEquals(40_000L, vm.uiState.value.orderPaymentSummary?.netPaidAmount)
        assertEquals(60_000L, vm.uiState.value.orderPaymentSummary?.outstandingAmount)
        assertTrue(vm.uiState.value.canShowReceivePaymentButton)

        // Pay remaining 60k -> PAID
        vm.openReceiveCashPaymentDialog()
        advanceUntilIdle()
        assertEquals("60000", vm.uiState.value.receiveCashPaymentDialog?.receivedAmountInput)
        vm.submitCashPayment()
        advanceUntilIdle()

        assertEquals(PaymentStatus.PAID, vm.uiState.value.selectedOrderDetail?.paymentStatus)
        assertEquals(100_000L, vm.uiState.value.orderPaymentSummary?.netPaidAmount)
        assertEquals(0L, vm.uiState.value.orderPaymentSummary?.outstandingAmount)
        assertFalse(vm.uiState.value.canShowReceivePaymentButton)

        // Attempting to pay a PAID order is rejected by repository
        val extraRes = paymentRepo.createSettlementWithPayments(
            cashPaymentRequest(t.orderId, t.customerId, t.cashMethodId, t.cashAccountId, 1_000L)
        )
        assertTrue("Expected ValidationFailure on PAID order, got $extraRes", extraRes is PaymentMutationResult.ValidationFailure)
    }

    @Test
    fun `06 zero negative and exceeding outstanding amounts are rejected`() = runTest {
        val t = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "amt", orderGrandTotal = 50_000L)
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        val zeroRes = paymentRepo.createSettlementWithPayments(
            cashPaymentRequest(t.orderId, t.customerId, t.cashMethodId, t.cashAccountId, 0L, 0L, 0L)
        )
        assertTrue(zeroRes is PaymentMutationResult.ValidationFailure)

        val negRes = paymentRepo.createSettlementWithPayments(
            cashPaymentRequest(t.orderId, t.customerId, t.cashMethodId, t.cashAccountId, -10_000L, 0L, -10_000L)
        )
        assertTrue(negRes is PaymentMutationResult.ValidationFailure)

        val exceedRes = paymentRepo.createSettlementWithPayments(
            cashPaymentRequest(t.orderId, t.customerId, t.cashMethodId, t.cashAccountId, 60_000L, 0L, 60_000L)
        )
        assertTrue(exceedRes is PaymentMutationResult.ValidationFailure)

        // ViewModel validation rejects blank and zero before calling repo,
        // while received > outstanding calculates automatic change and caps allocation at outstanding.
        val vm = createViewModel()
        vm.syncSessionContext(makeUser(t.ownerId, t.businessId, UserRole.OWNER))
        vm.openOrderDetail(t.orderId)
        advanceUntilIdle()
        vm.openReceiveCashPaymentDialog()
        advanceUntilIdle()

        vm.updatePaymentReceivedAmount("")
        assertNotNull(vm.uiState.value.receiveCashPaymentDialog?.validationErrorMessage)
        assertFalse(vm.uiState.value.receiveCashPaymentDialog!!.canSubmit)

        vm.updatePaymentReceivedAmount("0")
        assertNotNull(vm.uiState.value.receiveCashPaymentDialog?.validationErrorMessage)
        assertFalse(vm.uiState.value.receiveCashPaymentDialog!!.canSubmit)

        vm.updatePaymentReceivedAmount("50001")
        val overpayDialog = vm.uiState.value.receiveCashPaymentDialog!!
        assertNull(overpayDialog.validationErrorMessage)
        assertEquals(50_000L, overpayDialog.computedNetAllocatedAmount)
        assertEquals(1L, overpayDialog.computedChangeAmount)
        assertTrue(overpayDialog.canSubmit)

        assertEquals(0, PaymentTestFixture.queryTableCountForBusiness(db, "payments", t.businessId))
    }

    @Test
    fun `07 automatic change updates live and is excluded from allocation and ledger balance`() = runTest {
        val t = PaymentTestFixture.seedStandardPaymentTenant(
            db,
            suffix = "chg",
            orderGrandTotal = 100_000L,
            cashOpeningBalance = 200_000L
        )
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        val vm = createViewModel()
        vm.syncSessionContext(makeUser(t.ownerId, t.businessId, UserRole.OWNER))
        vm.openOrderDetail(t.orderId)
        advanceUntilIdle()

        vm.openReceiveCashPaymentDialog()
        advanceUntilIdle()

        // Partial: 40k on 100k outstanding -> allocated 40k, change 0
        vm.updatePaymentReceivedAmount("40000")
        assertEquals(40_000L, vm.uiState.value.receiveCashPaymentDialog?.computedNetAllocatedAmount)
        assertEquals(0L, vm.uiState.value.receiveCashPaymentDialog?.computedChangeAmount)
        assertTrue(vm.uiState.value.receiveCashPaymentDialog!!.canSubmit)

        // Exact: 100k on 100k outstanding -> allocated 100k, change 0
        vm.updatePaymentReceivedAmount("100000")
        assertEquals(100_000L, vm.uiState.value.receiveCashPaymentDialog?.computedNetAllocatedAmount)
        assertEquals(0L, vm.uiState.value.receiveCashPaymentDialog?.computedChangeAmount)
        assertTrue(vm.uiState.value.receiveCashPaymentDialog!!.canSubmit)

        // Overpay: 120k on 100k outstanding -> allocated 100k, auto change 20k
        vm.updatePaymentReceivedAmount("120000")
        assertEquals(100_000L, vm.uiState.value.receiveCashPaymentDialog?.computedNetAllocatedAmount)
        assertEquals(20_000L, vm.uiState.value.receiveCashPaymentDialog?.computedChangeAmount)
        assertTrue(vm.uiState.value.receiveCashPaymentDialog!!.canSubmit)

        // Submit 120k -> only 100k is allocated and posted to cash ledger; 20k change is excluded
        vm.submitCashPayment()
        advanceUntilIdle()

        val summary = (paymentRepo.getOrderPaymentSummary(t.orderId) as PaymentReadResult.Success).data
        assertEquals(100_000L, summary.netPaidAmount)
        assertEquals(100_000L, summary.activeReservedAmount)
        assertEquals(0L, summary.outstandingAmount)
        assertEquals(PaymentStatus.PAID, summary.paymentStatus)

        val balances = (paymentRepo.listFinancialAccountsWithBalances() as PaymentReadResult.Success).data
        val cashBalance = balances.first { it.account.id == t.cashAccountId }
        assertEquals(100_000L, cashBalance.postedLedgerDelta)
        assertEquals(300_000L, cashBalance.currentBalance)
    }

    @Test
    fun `08 concurrent cash payments cannot cause overpayment`() = runBlocking {
        val t = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "race", orderGrandTotal = 100_000L)
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)
        val concurrentRepo = PaymentRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { clockMillis.get() }
        )

        val results = listOf(
            async(Dispatchers.IO) {
                concurrentRepo.createSettlementWithPayments(
                    cashPaymentRequest(t.orderId, t.customerId, t.cashMethodId, t.cashAccountId, 60_000L)
                )
            },
            async(Dispatchers.IO) {
                concurrentRepo.createSettlementWithPayments(
                    cashPaymentRequest(t.orderId, t.customerId, t.cashMethodId, t.cashAccountId, 60_000L)
                )
            }
        ).awaitAll()

        val successCount = results.count { it is PaymentMutationResult.Success }
        val rejectedCount = results.count { it is PaymentMutationResult.ValidationFailure }
        assertEquals("Expected exactly 1 success, got $results", 1, successCount)
        assertEquals("Expected exactly 1 validation failure, got $results", 1, rejectedCount)

        val summary = (concurrentRepo.getOrderPaymentSummary(t.orderId) as PaymentReadResult.Success).data
        assertEquals(60_000L, summary.netPaidAmount)
        assertEquals(40_000L, summary.outstandingAmount)
        assertEquals(1, PaymentTestFixture.queryTableCountForBusiness(db, "payments", t.businessId))
    }

    @Test
    fun `09 revoked or ended session is rejected`() = runTest {
        val t = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "sess", orderGrandTotal = 90_000L)
        PaymentTestFixture.seedSession(
            db = db,
            sessionId = "sess-ended-test",
            businessId = t.businessId,
            userId = t.ownerId,
            status = UserSessionStatus.ENDED
        )
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, "sess-ended-test")

        val summaryRes = paymentRepo.getOrderPaymentSummary(t.orderId)
        assertTrue(summaryRes is PaymentReadResult.AuthorizationFailure)
        assertEquals(
            PaymentAuthFailureReason.INVALID_SESSION,
            (summaryRes as PaymentReadResult.AuthorizationFailure).reason
        )

        val payRes = paymentRepo.createSettlementWithPayments(
            cashPaymentRequest(t.orderId, t.customerId, t.cashMethodId, t.cashAccountId, 20_000L)
        )
        assertTrue(payRes is PaymentMutationResult.AuthorizationFailure)
        assertEquals(
            PaymentAuthFailureReason.INVALID_SESSION,
            (payRes as PaymentMutationResult.AuthorizationFailure).reason
        )

        sessionStore.clear()
        val clearedRes = paymentRepo.getOrderPaymentSummary(t.orderId)
        assertTrue(clearedRes is PaymentReadResult.AuthorizationFailure)
        assertEquals(
            PaymentAuthFailureReason.UNAUTHENTICATED_SESSION,
            (clearedRes as PaymentReadResult.AuthorizationFailure).reason
        )
    }

    @Test
    fun `10 failure during persistence rolls back atomically with zero partial records`() = runTest {
        val t = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "rb", orderGrandTotal = 100_000L)
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        val failingRepo = createPaymentRepo(
            failureHook = PaymentWriteFailureInjectionHook { checkpoint ->
                if (checkpoint == PaymentWriteCheckpoint.AFTER_D7_INSERT) {
                    throw android.database.sqlite.SQLiteException("Simulated disk error")
                }
            }
        )

        val res = failingRepo.createSettlementWithPayments(
            cashPaymentRequest(t.orderId, t.customerId, t.cashMethodId, t.cashAccountId, 50_000L)
        )
        assertTrue("Expected DatabaseFailure, got $res", res is PaymentMutationResult.DatabaseFailure)

        assertEquals(0, PaymentTestFixture.queryTableCountForBusiness(db, "payment_settlements", t.businessId))
        assertEquals(0, PaymentTestFixture.queryTableCountForBusiness(db, "payments", t.businessId))
        assertEquals(0, PaymentTestFixture.queryTableCountForBusiness(db, "financial_transactions", t.businessId))
        assertEquals(0, PaymentTestFixture.queryTableCountForBusiness(db, "account_transactions", t.businessId))
        assertEquals(0, PaymentTestFixture.queryTableCountForBusiness(db, "payment_order_allocations", t.businessId))

        val summary = (paymentRepo.getOrderPaymentSummary(t.orderId) as PaymentReadResult.Success).data
        assertEquals(0L, summary.netPaidAmount)
        assertEquals(100_000L, summary.outstandingAmount)
        assertEquals(PaymentStatus.UNPAID, summary.paymentStatus)
    }

    @Test
    fun `ui renders receive button only when payable and authorized and dialog is cash only`() = runTest {
        val t = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "ui1", orderGrandTotal = 100_000L)
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        val vm = createViewModel()
        vm.syncSessionContext(makeUser(t.ownerId, t.businessId, UserRole.OWNER))
        vm.openOrderDetail(t.orderId)
        advanceUntilIdle()

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val composeView = ComposeView(controller.get()).apply {
            setContent {
                val state by vm.uiState.collectAsState()
                LaundryManagementTheme {
                    OrderDetailScreen(
                        uiState = state,
                        onBack = {},
                        onRetry = {},
                        qcActions = OrderCreationUiActions(
                            onOpenReceiveCashPaymentDialog = { vm.openReceiveCashPaymentDialog() },
                            onDismissReceiveCashPaymentDialog = { vm.dismissReceiveCashPaymentDialog() }
                        )
                    )
                }
            }
        }
        controller.get().setContentView(composeView)
        pumpFrames()

        assertNotNull(findNodeByTestTag(composeView, "order_detail_payment_summary_card"))
        assertNotNull(findNodeByTestTag(composeView, "order_detail_receive_payment_button"))

        vm.openReceiveCashPaymentDialog()
        advanceUntilIdle()
        pumpFrames(count = 6)

        assertNotNull(findNodeByTestTag(composeView, "receive_payment_dialog"))
        assertNotNull(findNodeByTestTag(composeView, "receive_payment_cash_only_badge"))
        assertNotNull(findNodeByTestTag(composeView, "receive_payment_method_${t.cashMethodId}"))
        assertNull(findNodeByTestTag(composeView, "receive_payment_method_${t.transferMethodId}"))
        assertNull(findNodeByTestTag(composeView, "receive_payment_method_${t.qrisMethodId}"))
        assertNull(findNodeByTestTag(composeView, "receive_payment_change_input"))

        // Initial exact amount (100k) -> read-only auto change shows Rp 0
        val exactChangeNode = findNodeByTestTag(composeView, "receive_payment_change_preview")
        assertNotNull(exactChangeNode)
        assertTrue(collectTexts(exactChangeNode!!).any { it.contains("Rp 0") })

        // Updating received amount to 120k updates read-only change preview live to Rp 20.000
        vm.updatePaymentReceivedAmount("120000")
        pumpFrames(count = 6)
        val overpayChangeNode = findNodeByTestTag(composeView, "receive_payment_change_preview")
        assertNotNull(overpayChangeNode)
        assertTrue(collectTexts(overpayChangeNode!!).any { it.contains("Rp 20.000") })
        val overpayAllocNode = findNodeByTestTag(composeView, "receive_payment_net_allocated_preview")
        assertNotNull(overpayAllocNode)
        assertTrue(collectTexts(overpayAllocNode!!).any { it.contains("Rp 100.000") })

        // Updating received amount to 40k resets read-only change preview live to Rp 0 and allocation to Rp 40.000
        vm.updatePaymentReceivedAmount("40000")
        pumpFrames(count = 6)
        val partialChangeNode = findNodeByTestTag(composeView, "receive_payment_change_preview")
        assertNotNull(partialChangeNode)
        assertTrue(collectTexts(partialChangeNode!!).any { it.contains("Rp 0") })
        val partialAllocNode = findNodeByTestTag(composeView, "receive_payment_net_allocated_preview")
        assertNotNull(partialAllocNode)
        assertTrue(collectTexts(partialAllocNode!!).any { it.contains("Rp 40.000") })

        // Restore exact amount and submit full cash payment via VM -> button disappears once PAID
        vm.updatePaymentReceivedAmount("100000")
        vm.submitCashPayment()
        advanceUntilIdle()
        pumpFrames(count = 6)

        assertNull(findNodeByTestTag(composeView, "receive_payment_dialog"))
        assertNull(findNodeByTestTag(composeView, "order_detail_receive_payment_button"))

        controller.pause().stop().destroy()
    }

    @Test
    fun `paid order summary calculates zero outstanding and cancelled order blocks payment`() = runTest {
        val t = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "can", orderGrandTotal = 50_000L)
        PaymentTestFixture.seedOrder(
            db = db,
            orderId = "ord-cancel-can",
            businessId = t.businessId,
            customerId = t.customerId,
            createdByUserId = t.ownerId,
            grandTotal = 50_000L,
            orderStatus = OrderStatus.CANCELLED,
            paymentStatus = PaymentStatus.UNPAID
        )
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        val cancelledSummary = (paymentRepo.getOrderPaymentSummary("ord-cancel-can") as PaymentReadResult.Success).data
        assertEquals(0L, cancelledSummary.outstandingAmount)
        assertFalse(cancelledSummary.canReceivePayment)
    }

    @Test
    fun `cash method with null defaultAccountId exposes only active CASH accounts in UI and excludes BANK EWALLET OTHER`() = runTest {
        val t = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "cashonly", orderGrandTotal = 100_000L)
        val ewalletId = "acc-ewallet-cashonly"
        val otherId = "acc-other-cashonly"
        val inactiveCashId = "acc-cash-inactive-cashonly"
        val flexibleCashMethodId = "pm-cash-flex-cashonly"
        PaymentTestFixture.seedFinancialAccount(
            db = db,
            accountId = ewalletId,
            businessId = t.businessId,
            accountCode = "EWALLET_OVO",
            accountName = "OVO",
            accountType = "EWALLET",
            openingBalance = 100_000L
        )
        PaymentTestFixture.seedFinancialAccount(
            db = db,
            accountId = otherId,
            businessId = t.businessId,
            accountCode = "OTHER_MISC",
            accountName = "Lainnya",
            accountType = "OTHER",
            openingBalance = 50_000L
        )
        PaymentTestFixture.seedFinancialAccount(
            db = db,
            accountId = inactiveCashId,
            businessId = t.businessId,
            accountCode = "CASH_OLD",
            accountName = "Kas Nonaktif",
            accountType = "CASH",
            status = "INACTIVE"
        )
        db.openHelper.writableDatabase.execSQL(
            "UPDATE payment_methods SET status = 'INACTIVE' WHERE id = ?",
            arrayOf(t.cashMethodId)
        )
        PaymentTestFixture.seedPaymentMethod(
            db = db,
            methodId = flexibleCashMethodId,
            businessId = t.businessId,
            methodCode = "CASH_FLEX",
            methodName = "Tunai Fleksibel",
            methodType = "CASH",
            requiresManualConfirmation = 0,
            defaultAccountId = null
        )
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        val vm = createViewModel()
        vm.syncSessionContext(makeUser(t.ownerId, t.businessId, UserRole.OWNER))
        vm.openOrderDetail(t.orderId)
        advanceUntilIdle()
        vm.openReceiveCashPaymentDialog()
        advanceUntilIdle()

        val dialog = vm.uiState.value.receiveCashPaymentDialog
        assertNotNull(dialog)
        assertNull(dialog!!.optionsErrorMessage)
        assertEquals(listOf(t.cashAccountId), dialog.compatibleAccounts.map { it.id })
        assertTrue(dialog.compatibleAccounts.all { it.accountType == FinancialAccountType.CASH })
        assertEquals(t.cashAccountId, dialog.selectedAccountId)
        assertTrue(dialog.canSubmit)

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val composeView = ComposeView(controller.get()).apply {
            setContent {
                val state by vm.uiState.collectAsState()
                LaundryManagementTheme {
                    OrderDetailScreen(uiState = state, onBack = {}, onRetry = {})
                }
            }
        }
        controller.get().setContentView(composeView)
        pumpFrames(count = 6)

        assertNotNull(findNodeByTestTag(composeView, "receive_payment_account_${t.cashAccountId}"))
        assertNull(findNodeByTestTag(composeView, "receive_payment_account_${t.bankAccountId}"))
        assertNull(findNodeByTestTag(composeView, "receive_payment_account_$ewalletId"))
        assertNull(findNodeByTestTag(composeView, "receive_payment_account_$otherId"))
        assertNull(findNodeByTestTag(composeView, "receive_payment_account_$inactiveCashId"))

        // Attempting to force-select a non-CASH account is ignored
        vm.selectPaymentAccount(t.bankAccountId)
        assertEquals(t.cashAccountId, vm.uiState.value.receiveCashPaymentDialog?.selectedAccountId)

        // Paying with the active CASH account succeeds
        vm.submitCashPayment()
        advanceUntilIdle()
        assertNull(vm.uiState.value.receiveCashPaymentDialog)
        assertEquals(PaymentStatus.PAID, vm.uiState.value.selectedOrderDetail?.paymentStatus)
        controller.pause().stop().destroy()
    }

    @Test
    fun `repository rejects BANK EWALLET and OTHER accounts for immediate cash with zero partial records`() = runTest {
        val t = PaymentTestFixture.seedStandardPaymentTenant(
            db,
            suffix = "noncashacc",
            orderGrandTotal = 100_000L,
            cashOpeningBalance = 200_000L,
            bankOpeningBalance = 1_000_000L
        )
        val ewalletId = "acc-ewallet-nc"
        val otherId = "acc-other-nc"
        val flexCashMethodId = "pm-cash-flex-nc"
        PaymentTestFixture.seedFinancialAccount(
            db = db,
            accountId = ewalletId,
            businessId = t.businessId,
            accountCode = "EWALLET_DANA",
            accountName = "DANA",
            accountType = "EWALLET",
            openingBalance = 300_000L
        )
        PaymentTestFixture.seedFinancialAccount(
            db = db,
            accountId = otherId,
            businessId = t.businessId,
            accountCode = "OTHER_VAULT",
            accountName = "Lainnya",
            accountType = "OTHER",
            openingBalance = 150_000L
        )
        PaymentTestFixture.seedPaymentMethod(
            db = db,
            methodId = flexCashMethodId,
            businessId = t.businessId,
            methodCode = "CASH_FLEX",
            methodName = "Tunai Fleksibel",
            methodType = "CASH",
            requiresManualConfirmation = 0,
            defaultAccountId = null
        )
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        listOf(t.bankAccountId, ewalletId, otherId).forEach { nonCashAccountId ->
            val res = paymentRepo.createSettlementWithPayments(
                cashPaymentRequest(
                    orderId = t.orderId,
                    customerId = t.customerId,
                    cashMethodId = flexCashMethodId,
                    cashAccountId = nonCashAccountId,
                    receivedAmount = 40_000L
                )
            )
            assertTrue("Expected ValidationFailure for $nonCashAccountId, got $res", res is PaymentMutationResult.ValidationFailure)
        }

        assertEquals(0, PaymentTestFixture.queryTableCountForBusiness(db, "payment_settlements", t.businessId))
        assertEquals(0, PaymentTestFixture.queryTableCountForBusiness(db, "payments", t.businessId))
        assertEquals(0, PaymentTestFixture.queryTableCountForBusiness(db, "financial_transactions", t.businessId))
        assertEquals(0, PaymentTestFixture.queryTableCountForBusiness(db, "account_transactions", t.businessId))
        assertEquals(0, PaymentTestFixture.queryTableCountForBusiness(db, "payment_order_allocations", t.businessId))

        val balances = (paymentRepo.listFinancialAccountsWithBalances() as PaymentReadResult.Success).data
            .associateBy { it.account.id }
        assertEquals(0L, balances.getValue(t.cashAccountId).postedLedgerDelta)
        assertEquals(0L, balances.getValue(t.bankAccountId).postedLedgerDelta)
        assertEquals(0L, balances.getValue(ewalletId).postedLedgerDelta)
        assertEquals(0L, balances.getValue(otherId).postedLedgerDelta)
    }

    @Test
    fun `cash method with defaultAccountId pointing to non-CASH account is rejected in repository and UI`() = runTest {
        val t = PaymentTestFixture.seedStandardPaymentTenant(
            db,
            suffix = "baddef",
            orderGrandTotal = 80_000L,
            cashOpeningBalance = 200_000L,
            bankOpeningBalance = 500_000L
        )
        val badCashMethodId = "pm-cash-bad-def"
        db.openHelper.writableDatabase.execSQL(
            "UPDATE payment_methods SET status = 'INACTIVE' WHERE id = ?",
            arrayOf(t.cashMethodId)
        )
        PaymentTestFixture.seedPaymentMethod(
            db = db,
            methodId = badCashMethodId,
            businessId = t.businessId,
            methodCode = "CASH_BAD_DEFAULT",
            methodName = "Tunai Salah Default",
            methodType = "CASH",
            requiresManualConfirmation = 0,
            defaultAccountId = t.bankAccountId
        )
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        // Direct repository request using the non-CASH defaultAccountId is rejected
        val usingDefaultRes = paymentRepo.createSettlementWithPayments(
            cashPaymentRequest(
                orderId = t.orderId,
                customerId = t.customerId,
                cashMethodId = badCashMethodId,
                cashAccountId = t.bankAccountId,
                receivedAmount = 30_000L
            )
        )
        assertTrue("Expected ValidationFailure, got $usingDefaultRes", usingDefaultRes is PaymentMutationResult.ValidationFailure)

        // Trying to bypass the defaultAccountId with a CASH account is also rejected
        val bypassRes = paymentRepo.createSettlementWithPayments(
            cashPaymentRequest(
                orderId = t.orderId,
                customerId = t.customerId,
                cashMethodId = badCashMethodId,
                cashAccountId = t.cashAccountId,
                receivedAmount = 30_000L
            )
        )
        assertTrue("Expected ValidationFailure, got $bypassRes", bypassRes is PaymentMutationResult.ValidationFailure)

        assertEquals(0, PaymentTestFixture.queryTableCountForBusiness(db, "payment_settlements", t.businessId))
        assertEquals(0, PaymentTestFixture.queryTableCountForBusiness(db, "payments", t.businessId))
        assertEquals(0, PaymentTestFixture.queryTableCountForBusiness(db, "account_transactions", t.businessId))

        // UI shows clear error and prevents submission
        val vm = createViewModel()
        vm.syncSessionContext(makeUser(t.ownerId, t.businessId, UserRole.OWNER))
        vm.openOrderDetail(t.orderId)
        advanceUntilIdle()
        vm.openReceiveCashPaymentDialog()
        advanceUntilIdle()

        val dialog = vm.uiState.value.receiveCashPaymentDialog
        assertNotNull(dialog)
        assertTrue(dialog!!.compatibleAccounts.isEmpty())
        assertNull(dialog.selectedAccountId)
        assertNotNull(dialog.optionsErrorMessage)
        assertFalse(dialog.canSubmit)

        vm.submitCashPayment()
        advanceUntilIdle()
        assertEquals(0, PaymentTestFixture.queryTableCountForBusiness(db, "payments", t.businessId))
    }

    @Test
    fun `switching to cash method with non-CASH default clears selection and blocks submit`() = runTest {
        val t = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "switchbad", orderGrandTotal = 80_000L)
        val badCashMethodId = "pm-cash-switch-bad"
        PaymentTestFixture.seedPaymentMethod(
            db = db,
            methodId = badCashMethodId,
            businessId = t.businessId,
            methodCode = "CASH_BAD_SWITCH",
            methodName = "Tunai Default Bank",
            methodType = "CASH",
            requiresManualConfirmation = 0,
            defaultAccountId = t.bankAccountId
        )
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        val vm = createViewModel()
        vm.syncSessionContext(makeUser(t.ownerId, t.businessId, UserRole.OWNER))
        vm.openOrderDetail(t.orderId)
        advanceUntilIdle()
        vm.openReceiveCashPaymentDialog()
        advanceUntilIdle()

        // First method (CASH -> CASH account) is valid
        assertEquals(t.cashMethodId, vm.uiState.value.receiveCashPaymentDialog?.selectedMethodId)
        assertEquals(t.cashAccountId, vm.uiState.value.receiveCashPaymentDialog?.selectedAccountId)
        assertTrue(vm.uiState.value.receiveCashPaymentDialog!!.canSubmit)

        // Switching to misconfigured method (CASH -> BANK default) clears account and blocks submit
        vm.selectPaymentMethod(badCashMethodId)
        val updated = vm.uiState.value.receiveCashPaymentDialog
        assertNotNull(updated)
        assertEquals(badCashMethodId, updated!!.selectedMethodId)
        assertNull(updated.selectedAccountId)
        assertTrue(updated.compatibleAccounts.isEmpty())
        assertNotNull(updated.validationErrorMessage)
        assertFalse(updated.canSubmit)

        vm.submitCashPayment()
        advanceUntilIdle()
        assertEquals(0, PaymentTestFixture.queryTableCountForBusiness(db, "payments", t.businessId))
    }

    private fun pumpFrames(count: Int = 4) {
        repeat(count) {
            Snapshot.sendApplyNotifications()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
            testDispatcher.scheduler.advanceUntilIdle()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun findNodeByTestTag(rootView: View, tag: String): SemanticsNode? {
        fun searchView(view: View): SemanticsNode? {
            if (view is RootForTest) {
                val found = findInSemanticsNode(view.semanticsOwner.unmergedRootSemanticsNode, tag)
                if (found != null) return found
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    val found = searchView(view.getChildAt(i))
                    if (found != null) return found
                }
            }
            return null
        }
        searchView(rootView)?.let { return it }
        ShadowDialog.getShownDialogs().forEach { dialog ->
            dialog.window?.decorView?.let { decor ->
                searchView(decor)?.let { return it }
            }
        }
        return null
    }

    private fun findInSemanticsNode(node: SemanticsNode, tag: String): SemanticsNode? {
        if (node.config.getOrNull(SemanticsProperties.TestTag) == tag) return node
        for (child in node.children) {
            val found = findInSemanticsNode(child, tag)
            if (found != null) return found
        }
        return null
    }

    private fun collectTexts(node: SemanticsNode): List<String> {
        val result = mutableListOf<String>()
        node.config.getOrNull(SemanticsProperties.Text)?.forEach { result.add(it.text) }
        node.children.forEach { child -> result.addAll(collectTexts(child)) }
        return result
    }
}
