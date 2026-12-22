package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.ReceiptDocumentRepository
import com.nizamkhadijah.laundrymanagement.data.repository.ReceiptDocumentRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupResult
import com.nizamkhadijah.laundrymanagement.domain.model.IssueReceiptResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocument
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentListResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentReadResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptSnapshot
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateDefaults
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.AddPaymentToSettlementRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.ApproveOrRejectOrderAllocationRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.CancelSettlementRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.ConfirmNonCashPaymentRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.CreateSettlementWithPaymentsRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountBalance
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.OrderAllocationStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.OrderPaymentSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentComponentDetail
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentHistoryPage
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentHistoryQuery
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMutationResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentOrderAllocationModel
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentPayerType
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentReadResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRecordStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRepository
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentSettlementDetail
import com.nizamkhadijah.laundrymanagement.domain.payment.RejectPendingPaymentRequest
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Targeted tests for M5-UI-03C-FIX-02:
 * Ensures reloads from `PaymentRepository.listPaymentsForOrder` replace stale targets
 * rather than merging them, revalidate `selectedPaymentIdForHistory`, preserve newly created
 * payment target merging, and guard stale jobs/session switches/error branches cleanly.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReceiptPaymentTargetRefreshSyncTest {

    private val testDispatcher = StandardTestDispatcher()
    private val validSha = "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789"
    private lateinit var context: Context

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun sampleOwner(businessId: String = "b1", userId: String = "u1"): User = User(
        id = userId,
        businessId = businessId,
        displayName = "Owner",
        phone = null,
        role = UserRole.OWNER,
        status = UserStatus.ACTIVE,
        createdAt = 1L,
        lastLoginAt = 1L,
        mustChangePin = false
    )

    private fun paymentDetail(
        paymentId: String,
        orderId: String = "o1",
        businessId: String = "b1",
        status: PaymentRecordStatus = PaymentRecordStatus.CONFIRMED,
        amount: Long = 25_000L,
        receivedAt: Long = 1_000L
    ): PaymentComponentDetail = PaymentComponentDetail(
        id = paymentId,
        businessId = businessId,
        paymentNumber = "PAY-${paymentId.uppercase()}",
        idempotencyKey = "idem-$paymentId",
        payloadHash = validSha,
        settlementId = "stl-1",
        payerCustomerId = "c1",
        paymentMethodId = "pm-1",
        paymentMethodLabel = "Tunai",
        financialAccountId = "acc-1",
        payerName = "Budi",
        payerType = PaymentPayerType.CUSTOMER,
        receivedAmount = amount,
        changeAmount = 0L,
        netReceivedAmount = amount,
        paymentStatus = status,
        referenceNumber = null,
        confirmedByUserId = "u1",
        confirmedAt = receivedAt,
        receivedByUserId = "u1",
        receivedAt = receivedAt,
        notes = null,
        orderAllocations = listOf(
            PaymentOrderAllocationModel(
                id = "alloc-$paymentId",
                businessId = businessId,
                paymentId = paymentId,
                orderId = orderId,
                allocatedAmount = amount,
                allocationStatus = OrderAllocationStatus.CONFIRMED,
                approvalRequired = false,
                requestedByUserId = "u1",
                approvedByUserId = null,
                approvedAt = null,
                approvalReason = null,
                reversalReason = null,
                createdAt = receivedAt
            )
        ),
        depositAllocations = emptyList(),
        creditAllocations = emptyList(),
        financialTransaction = null,
        accountTransaction = null
    )

    private class FakePaymentRepo(
        private val handler: suspend (orderId: String, businessId: String?, status: PaymentRecordStatus?) -> PaymentReadResult<List<PaymentComponentDetail>>
    ) : PaymentRepository {
        override suspend fun listPaymentsForOrder(
            orderId: String,
            requestedBusinessId: String?,
            statusFilter: PaymentRecordStatus?
        ): PaymentReadResult<List<PaymentComponentDetail>> = handler(orderId, requestedBusinessId, statusFilter)

        override fun observeActivePaymentMethods(requestedBusinessId: String?): Flow<PaymentReadResult<List<PaymentMethodSummary>>> = emptyFlow()
        override suspend fun listActivePaymentMethods(requestedBusinessId: String?): PaymentReadResult<List<PaymentMethodSummary>> = error("Unused")
        override fun observeActivePaymentAccounts(requestedBusinessId: String?): Flow<PaymentReadResult<List<FinancialAccountSummary>>> = emptyFlow()
        override suspend fun listActivePaymentAccounts(requestedBusinessId: String?): PaymentReadResult<List<FinancialAccountSummary>> = error("Unused")
        override suspend fun listFinancialAccountsWithBalances(requestedBusinessId: String?): PaymentReadResult<List<FinancialAccountBalance>> = error("Unused")
        override suspend fun getOrderPaymentSummary(orderId: String, requestedBusinessId: String?): PaymentReadResult<OrderPaymentSummary> = error("Unused")
        override suspend fun createSettlementWithPayments(request: CreateSettlementWithPaymentsRequest): PaymentMutationResult<PaymentSettlementDetail> = error("Unused")
        override suspend fun addPaymentToSettlement(request: AddPaymentToSettlementRequest): PaymentMutationResult<PaymentSettlementDetail> = error("Unused")
        override suspend fun confirmNonCashPayment(request: ConfirmNonCashPaymentRequest): PaymentMutationResult<PaymentSettlementDetail> = error("Unused")
        override suspend fun rejectPendingPayment(request: RejectPendingPaymentRequest): PaymentMutationResult<PaymentSettlementDetail> = error("Unused")
        override suspend fun cancelSettlement(request: CancelSettlementRequest): PaymentMutationResult<PaymentSettlementDetail> = error("Unused")
        override suspend fun approveOrRejectOrderAllocation(request: ApproveOrRejectOrderAllocationRequest): PaymentMutationResult<PaymentSettlementDetail> = error("Unused")
        override suspend fun getSettlementDetail(settlementId: String, requestedBusinessId: String?): PaymentReadResult<PaymentSettlementDetail> = error("Unused")
        override suspend fun getPaymentHistory(query: PaymentHistoryQuery): PaymentReadResult<PaymentHistoryPage> = error("Unused")
    }

    private val emptyDocRepo = object : ReceiptDocumentRepository {
        override suspend fun issueOrderReceipt(businessId: String, orderId: String, templateId: String?, fileAttachmentId: String?): IssueReceiptResult =
            IssueReceiptResult.SourceNotFound
        override suspend fun issuePaymentReceipt(businessId: String, paymentId: String, templateId: String?, fileAttachmentId: String?): IssueReceiptResult =
            IssueReceiptResult.PaymentNotConfirmed
        override suspend fun getReceiptForReprint(businessId: String, documentId: String): ReceiptDocumentReadResult =
            ReceiptDocumentReadResult.NotFound
        override suspend fun listOrderReceipts(businessId: String, orderId: String): ReceiptDocumentListResult =
            ReceiptDocumentListResult.Success(emptyList())
        override suspend fun listPaymentReceipts(businessId: String, paymentId: String): ReceiptDocumentListResult =
            ReceiptDocumentListResult.Success(emptyList())
    }

    @Test
    fun `reversing selected payment removes it on refresh switches selection to remaining confirmed payment then clears when none left`() = runTest {
        val dbName = "m5_ui_03c_fix02_${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
        try {
            val clock = AtomicLong(1_760_950_000_000L)
            val now = clock.get()
            val hasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
            val setup = OnboardingRepositoryImpl(
                database = db,
                pinHasher = hasher,
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = { clock.get() },
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            ).submitInitialSetup(
                InitialSetupInput(
                    businessName = "Zamira Refresh",
                    businessAddress = "Jl. Uji",
                    ownerName = "Owner Uji",
                    ownerPhone = "08123456789",
                    pin = "123456",
                    confirmPin = "123456"
                )
            ) as InitialSetupResult.Success

            val bizId = setup.outcome.business.id
            val ownerId = setup.outcome.owner.id
            val devId = "dev-${UUID.randomUUID()}"
            val sessId = "sess-${UUID.randomUUID()}"
            val custId = "cust-${UUID.randomUUID()}"
            val orderId = "ord-${UUID.randomUUID()}"
            val accId = "acc-${UUID.randomUUID()}"
            val pmId = "pm-${UUID.randomUUID()}"
            val stlId = "stl-${UUID.randomUUID()}"

            db.withTransaction {
                db.registeredDeviceDao().insertSync(
                    RegisteredDeviceEntity(
                        id = devId,
                        businessId = bizId,
                        deviceName = "Tablet",
                        deviceType = DeviceType.TABLET.name,
                        appInstallationId = "inst-$devId",
                        centralDeviceId = null,
                        isPrimary = 1,
                        status = DeviceStatus.ACTIVE.name,
                        registeredAt = now,
                        lastSeenAt = now
                    )
                )
                db.userSessionDao().insertSync(
                    UserSessionEntity(
                        id = sessId,
                        businessId = bizId,
                        userId = ownerId,
                        deviceId = devId,
                        startedAt = now,
                        lastActivityAt = now,
                        lockedAt = null,
                        endedAt = null,
                        status = UserSessionStatus.ACTIVE.name
                    )
                )
            }

            val sqlite = db.openHelper.writableDatabase
            sqlite.execSQL(
                """
                INSERT INTO customers (
                    id, business_id, customer_number, name, normalized_name,
                    phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
                ) VALUES (?, ?, 'PEL-1', 'Budi', 'budi', '081111111', '081111111', NULL, NULL, 'ACTIVE', 0, ?, ?)
                """.trimIndent(),
                arrayOf<Any?>(custId, bizId, now, now)
            )
            sqlite.execSQL(
                """
                INSERT INTO orders (
                    id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                    order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                    estimated_completion_at, actual_completed_at, handed_over_at, notes,
                    created_by_user_id, created_at, updated_at
                ) VALUES (?, ?, ?, 'ORD-REF-001', ?, ?, ?, 'PAID', 80000, 0, 0, 80000, NULL, NULL, NULL, NULL, ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any?>(orderId, bizId, custId, "idem-$orderId", validSha, OrderStatus.RECEIVED.name, ownerId, now, now)
            )
            sqlite.execSQL(
                """
                INSERT INTO financial_accounts (
                    id, business_id, account_code, account_name, account_type,
                    provider_name, account_number_masked, opening_balance, is_default, status, created_at, updated_at
                ) VALUES (?, ?, 'CASH', 'Kas', 'CASH', NULL, NULL, 0, 1, 'ACTIVE', ?, ?)
                """.trimIndent(),
                arrayOf<Any?>(accId, bizId, now, now)
            )
            sqlite.execSQL(
                """
                INSERT INTO payment_methods (
                    id, business_id, method_code, method_name, method_type,
                    requires_manual_confirmation, default_account_id, status, created_at, updated_at
                ) VALUES (?, ?, 'CASH', 'Tunai', 'CASH', 0, ?, 'ACTIVE', ?, ?)
                """.trimIndent(),
                arrayOf<Any?>(pmId, bizId, accId, now, now)
            )
            sqlite.execSQL(
                """
                INSERT INTO payment_settlements (
                    id, business_id, settlement_number, idempotency_key, payload_hash,
                    settlement_status, created_by_user_id, completed_by_user_id, completed_at, notes, created_at
                ) VALUES (?, ?, 'STL-1', ?, ?, 'OPEN', ?, NULL, NULL, NULL, ?)
                """.trimIndent(),
                arrayOf<Any?>(stlId, bizId, "idem-$stlId", validSha, ownerId, now)
            )

            fun seedConfirmed(payId: String, payNum: String, amount: Long, ts: Long) {
                sqlite.execSQL(
                    """
                    INSERT INTO payments (
                        id, business_id, payment_number, idempotency_key, payload_hash,
                        settlement_id, payer_customer_id, payment_method_id, financial_account_id,
                        payer_name, payer_type, received_amount, change_amount, net_received_amount,
                        payment_status, reference_number, confirmed_by_user_id, confirmed_at,
                        received_by_user_id, received_at, notes
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'Budi', 'CUSTOMER', ?, 0, ?, 'PENDING', NULL, NULL, NULL, ?, ?, NULL)
                    """.trimIndent(),
                    arrayOf<Any?>(payId, bizId, payNum, "idem-$payId", validSha, stlId, custId, pmId, accId, amount, amount, ownerId, ts)
                )
                sqlite.execSQL(
                    """
                    INSERT INTO financial_transactions (
                        id, business_id, transaction_type, payment_id, expense_payment_allocation_id,
                        refund_id, supplier_payment_id, account_transfer_id, account_adjustment_id,
                        owner_funding_transaction_id, amount, direction, status, idempotency_key, created_at
                    ) VALUES (?, ?, 'PAYMENT', ?, NULL, NULL, NULL, NULL, NULL, NULL, ?, 'IN', 'POSTED', ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>("ft-$payId", bizId, payId, amount, "idem-ft-$payId", ts)
                )
                sqlite.execSQL(
                    """
                    INSERT INTO account_transactions (
                        id, business_id, financial_transaction_id, financial_account_id,
                        direction, amount, balance_after, created_at
                    ) VALUES (?, ?, ?, ?, 'IN', ?, NULL, ?)
                    """.trimIndent(),
                    arrayOf<Any?>("at-$payId", bizId, "ft-$payId", accId, amount, ts)
                )
                sqlite.execSQL(
                    "UPDATE payments SET payment_status = 'CONFIRMED', confirmed_by_user_id = ?, confirmed_at = ? WHERE id = ?",
                    arrayOf<Any?>(ownerId, ts, payId)
                )
                sqlite.execSQL(
                    """
                    INSERT INTO payment_order_allocations (
                        id, business_id, payment_id, order_id, allocated_amount,
                        allocation_status, approval_required, requested_by_user_id,
                        approved_by_user_id, approved_at, approval_reason, reversal_reason, created_at
                    ) VALUES (?, ?, ?, ?, ?, 'CONFIRMED', 0, ?, NULL, NULL, NULL, NULL, ?)
                    """.trimIndent(),
                    arrayOf<Any?>("alloc-$payId", bizId, payId, orderId, amount, ownerId, ts)
                )
            }

            fun reversePayment(payId: String) {
                sqlite.execSQL(
                    "UPDATE financial_transactions SET status = 'REVERSED' WHERE business_id = ? AND payment_id = ?",
                    arrayOf<Any?>(bizId, payId)
                )
                sqlite.execSQL(
                    "UPDATE payment_order_allocations SET allocation_status = 'REVERSED', reversal_reason = 'Koreksi uji' WHERE business_id = ? AND payment_id = ?",
                    arrayOf<Any?>(bizId, payId)
                )
                sqlite.execSQL(
                    "UPDATE payments SET payment_status = 'REVERSED' WHERE business_id = ? AND id = ?",
                    arrayOf<Any?>(bizId, payId)
                )
            }

            seedConfirmed("pay-a", "PAY-A", 30_000L, now)
            seedConfirmed("pay-b", "PAY-B", 50_000L, now + 1_000L)

            val sessionStore = ProcessAuthSessionStore()
            sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, sessId, devId)
            val allocator = DocumentNumberSequenceAllocator(db)
            val paymentRepo = PaymentRepositoryImpl(db, sessionStore, allocator, DatabaseOperationCoordinator(isMainThread = { false }), ioDispatcher = Dispatchers.Unconfined, utcTimeProvider = { clock.get() })
            val docRepo = ReceiptDocumentRepositoryImpl(db, sessionStore, allocator, DatabaseOperationCoordinator(isMainThread = { false }), ioDispatcher = Dispatchers.Unconfined, utcTimeProvider = { clock.get() })
            val owner = sampleOwner(bizId, ownerId)

            val vm = ReceiptViewModel(receiptDocumentRepository = docRepo, paymentRepository = paymentRepo)
            vm.syncSessionAndOrderContext(owner, orderId)
            advanceUntilIdle()

            // Both confirmed targets loaded (newest first: pay-b, pay-a)
            assertEquals(listOf("pay-b", "pay-a"), vm.uiState.value.confirmedPaymentTargets.map { it.paymentId })

            // Select pay-a and issue receipt for pay-a so its history is Success
            vm.loadPaymentReceiptHistory("pay-a")
            advanceUntilIdle()
            vm.issuePaymentReceipt("pay-a")
            advanceUntilIdle()
            assertNotNull(vm.uiState.value.previewDocument)
            assertEquals("pay-a", vm.uiState.value.selectedPaymentIdForHistory)
            assertTrue(vm.uiState.value.paymentReceiptHistoryState is ReceiptHistoryUiState.Success)

            // Reverse pay-a and refresh -> pay-a disappears, pay-b stays, selection shifts to pay-b
            reversePayment("pay-a")
            vm.refreshAllHistory()
            advanceUntilIdle()
            assertEquals(listOf("pay-b"), vm.uiState.value.paymentTargets.map { it.paymentId })
            assertEquals(listOf("pay-b"), vm.uiState.value.confirmedPaymentTargets.map { it.paymentId })
            assertEquals("pay-b", vm.uiState.value.selectedPaymentIdForHistory)
            assertEquals(ReceiptHistoryUiState.Empty, vm.uiState.value.paymentReceiptHistoryState)

            // Reverse pay-b and refresh -> targets empty, selection cleared, history reset to Idle
            reversePayment("pay-b")
            vm.refreshAllHistory()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.paymentTargets.isEmpty())
            assertTrue(vm.uiState.value.confirmedPaymentTargets.isEmpty())
            assertNull(vm.uiState.value.selectedPaymentIdForHistory)
            assertEquals(ReceiptHistoryUiState.Idle, vm.uiState.value.paymentReceiptHistoryState)
        } finally {
            db.close()
            val dbFile = context.getDatabasePath(dbName)
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
            File("${dbFile.absolutePath}-journal").delete()
        }
    }

    @Test
    fun `rejected or filtered out targets are removed on refresh while newly created payments still appear via existing flow`() = runTest {
        var repoResponse: List<PaymentComponentDetail> = listOf(
            paymentDetail("pay-1", receivedAt = 2_000L),
            paymentDetail("pay-2", receivedAt = 1_000L)
        )
        val payRepo = FakePaymentRepo { _, _, _ -> PaymentReadResult.Success(repoResponse) }
        val vm = ReceiptViewModel(receiptDocumentRepository = emptyDocRepo, paymentRepository = payRepo)
        val owner = sampleOwner()

        vm.syncSessionAndOrderContext(owner, "o1")
        advanceUntilIdle()
        assertEquals(listOf("pay-1", "pay-2"), vm.uiState.value.confirmedPaymentTargets.map { it.paymentId })
        assertEquals("pay-1", vm.uiState.value.selectedPaymentIdForHistory)

        // pay-1 becomes REJECTED (not returned / non-CONFIRMED) -> removed on refresh, selection shifts to pay-2
        repoResponse = listOf(
            paymentDetail("pay-1", status = PaymentRecordStatus.REJECTED, receivedAt = 2_000L),
            paymentDetail("pay-2", status = PaymentRecordStatus.CONFIRMED, receivedAt = 1_000L)
        )
        vm.refreshAllHistory()
        advanceUntilIdle()
        assertEquals(listOf("pay-2"), vm.uiState.value.paymentTargets.map { it.paymentId })
        assertEquals("pay-2", vm.uiState.value.selectedPaymentIdForHistory)

        // Existing newly created payment flow adds both CONFIRMED and PENDING targets immediately
        vm.syncSessionAndOrderContext(
            activeUser = owner,
            orderId = "o1",
            createdPaymentsForOrder = listOf(
                CreatedOrderPaymentRef("o1", "pay-new-ok", "PAY-NEW-OK", PaymentRecordStatus.CONFIRMED, 40_000L),
                CreatedOrderPaymentRef("o1", "pay-new-wait", "PAY-NEW-WAIT", PaymentRecordStatus.PENDING, 15_000L)
            )
        )
        assertEquals(setOf("pay-new-ok", "pay-2"), vm.uiState.value.confirmedPaymentTargets.map { it.paymentId }.toSet())
        assertEquals(listOf("pay-new-wait"), vm.uiState.value.pendingPaymentTargets.map { it.paymentId })

        // Subsequent authoritative refresh removes any entry not in the fresh CONFIRMED query result
        repoResponse = listOf(
            paymentDetail("pay-new-ok", receivedAt = 3_000L),
            paymentDetail("pay-2", receivedAt = 1_000L)
        )
        vm.refreshAllHistory()
        advanceUntilIdle()
        assertEquals(listOf("pay-new-ok", "pay-2"), vm.uiState.value.paymentTargets.map { it.paymentId })
        assertTrue(vm.uiState.value.pendingPaymentTargets.isEmpty())
    }

    @Test
    fun `stale load is ignored error states are explicit and authorization failure clears owner targets`() = runTest {
        val callCount = AtomicInteger(0)
        val firstGate = CompletableDeferred<Unit>()
        var mode = 0
        val payRepo = FakePaymentRepo { _, _, _ ->
            val call = callCount.incrementAndGet()
            when {
                mode == 0 && call == 1 -> {
                    firstGate.await()
                    PaymentReadResult.Success(listOf(paymentDetail("pay-stale")))
                }
                mode == 0 && call == 2 -> {
                    PaymentReadResult.Success(listOf(paymentDetail("pay-fresh")))
                }
                mode == 1 -> PaymentReadResult.DatabaseFailure("DB offline")
                else -> PaymentReadResult.AuthorizationFailure(
                    PaymentAuthFailureReason.OWNER_ONLY_REQUIRED,
                    "Ditolak"
                )
            }
        }
        val vm = ReceiptViewModel(receiptDocumentRepository = emptyDocRepo, paymentRepository = payRepo)
        val owner = sampleOwner()

        // Start call #1 (hangs), then trigger call #2 (succeeds immediately)
        vm.syncSessionAndOrderContext(owner, "o1")
        runCurrent()
        assertTrue(vm.uiState.value.isLoadingPaymentTargets)

        vm.refreshAllHistory()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoadingPaymentTargets)
        assertEquals(listOf("pay-fresh"), vm.uiState.value.confirmedPaymentTargets.map { it.paymentId })

        // Release stale call #1 -> must NOT overwrite pay-fresh
        firstGate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("pay-fresh"), vm.uiState.value.confirmedPaymentTargets.map { it.paymentId })

        // DatabaseFailure surfaces explicit error message
        mode = 1
        vm.refreshAllHistory()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoadingPaymentTargets)
        assertNotNull(vm.uiState.value.paymentTargetsError)

        // AuthorizationFailure clears stale owner targets and selection
        mode = 2
        vm.refreshAllHistory()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoadingPaymentTargets)
        assertNull(vm.uiState.value.paymentTargetsError)
        assertTrue(vm.uiState.value.paymentTargets.isEmpty())
        assertNull(vm.uiState.value.selectedPaymentIdForHistory)
        assertEquals(ReceiptHistoryUiState.Idle, vm.uiState.value.paymentReceiptHistoryState)

        // Switching session clears all state cleanly
        vm.syncSessionAndOrderContext(sampleOwner(businessId = "b2", userId = "u2"), "o2")
        advanceUntilIdle()
        assertEquals("b2", vm.uiState.value.activeBusinessId)
        assertEquals("o2", vm.uiState.value.currentOrderId)
        assertTrue(vm.uiState.value.paymentTargets.isEmpty())
    }

    private fun samplePaymentReceipt(
        docId: String,
        paymentId: String,
        businessId: String = "b1",
        orderId: String = "o1"
    ): ReceiptDocument = ReceiptDocument(
        id = docId,
        businessId = businessId,
        documentNumber = "RCP-${docId.uppercase()}",
        documentType = ReceiptDocumentType.PAYMENT_RECEIPT,
        templateVersionId = "tpl-v1",
        orderId = orderId,
        paymentId = paymentId,
        documentSnapshotJson = "{}",
        parsedSnapshot = ReceiptSnapshot(
            documentType = ReceiptDocumentType.PAYMENT_RECEIPT,
            documentNumber = "RCP-${docId.uppercase()}",
            sourceId = paymentId,
            sourceNumber = "PAY-${paymentId.uppercase()}",
            templateId = "tpl-1",
            templateVersionId = "tpl-v1",
            templateVersionNumber = 1L,
            businessId = businessId,
            businessName = "Zamira",
            businessAddress = null,
            businessPhone = null,
            customerId = "c1",
            customerName = "Budi",
            customerPhone = null,
            subtotalAmount = 25_000L,
            discountAmount = 0L,
            additionalFeeAmount = 0L,
            grandTotalAmount = 25_000L,
            receivedAmount = 25_000L,
            changeAmount = 0L,
            netReceivedAmount = 25_000L,
            paymentMethodName = "Tunai",
            cashierUserId = "u1",
            cashierDisplayName = "Owner",
            issuedAtUtcMillis = 1_000L,
            templateConfig = ReceiptTemplateDefaults.DEFAULT_PAYMENT_CONFIG
        ),
        fileAttachmentId = null,
        issuedAt = 1_000L,
        createdByUserId = "u1"
    )

    @Test
    fun `notFound and validationFailure clear stale payment targets selection and history while databaseFailure stays explicit`() = runTest {
        var nextReadResult: PaymentReadResult<List<PaymentComponentDetail>> =
            PaymentReadResult.Success(listOf(paymentDetail("pay-1")))
        val doc1 = samplePaymentReceipt("doc-1", "pay-1")
        val doc2 = samplePaymentReceipt("doc-2", "pay-2")
        val docRepo = object : ReceiptDocumentRepository {
            override suspend fun issueOrderReceipt(businessId: String, orderId: String, templateId: String?, fileAttachmentId: String?): IssueReceiptResult =
                IssueReceiptResult.SourceNotFound
            override suspend fun issuePaymentReceipt(businessId: String, paymentId: String, templateId: String?, fileAttachmentId: String?): IssueReceiptResult =
                IssueReceiptResult.PaymentNotConfirmed
            override suspend fun getReceiptForReprint(businessId: String, documentId: String): ReceiptDocumentReadResult =
                ReceiptDocumentReadResult.NotFound
            override suspend fun listOrderReceipts(businessId: String, orderId: String): ReceiptDocumentListResult =
                ReceiptDocumentListResult.Success(emptyList())
            override suspend fun listPaymentReceipts(businessId: String, paymentId: String): ReceiptDocumentListResult =
                when (paymentId) {
                    "pay-1" -> ReceiptDocumentListResult.Success(listOf(doc1))
                    "pay-2" -> ReceiptDocumentListResult.Success(listOf(doc2))
                    else -> ReceiptDocumentListResult.Success(emptyList())
                }
        }
        val payRepo = FakePaymentRepo { _, _, _ -> nextReadResult }
        val vm = ReceiptViewModel(receiptDocumentRepository = docRepo, paymentRepository = payRepo)
        val owner = sampleOwner()

        // 1. Success loads valid target and its payment receipt history
        vm.syncSessionAndOrderContext(owner, "o1")
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoadingPaymentTargets)
        assertNull(vm.uiState.value.paymentTargetsError)
        assertEquals(listOf("pay-1"), vm.uiState.value.paymentTargets.map { it.paymentId })
        assertEquals("pay-1", vm.uiState.value.selectedPaymentIdForHistory)
        assertEquals(ReceiptHistoryUiState.Success(listOf(doc1)), vm.uiState.value.paymentReceiptHistoryState)

        // 2. NotFound clears all stale targets, selection, and payment history
        nextReadResult = PaymentReadResult.NotFound("ORDER", "o1", "Pesanan tidak ditemukan")
        vm.refreshAllHistory()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoadingPaymentTargets)
        assertNull(vm.uiState.value.paymentTargetsError)
        assertTrue(vm.uiState.value.paymentTargets.isEmpty())
        assertNull(vm.uiState.value.selectedPaymentIdForHistory)
        assertEquals(ReceiptHistoryUiState.Idle, vm.uiState.value.paymentReceiptHistoryState)

        // 3. Success still loads valid confirmed payments after NotFound
        nextReadResult = PaymentReadResult.Success(listOf(paymentDetail("pay-2")))
        vm.refreshAllHistory()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoadingPaymentTargets)
        assertNull(vm.uiState.value.paymentTargetsError)
        assertEquals(listOf("pay-2"), vm.uiState.value.paymentTargets.map { it.paymentId })
        assertEquals("pay-2", vm.uiState.value.selectedPaymentIdForHistory)
        assertEquals(ReceiptHistoryUiState.Success(listOf(doc2)), vm.uiState.value.paymentReceiptHistoryState)

        // 4. ValidationFailure clears all stale targets, selection, and payment history
        nextReadResult = PaymentReadResult.ValidationFailure("orderId", "orderId tidak valid")
        vm.refreshAllHistory()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoadingPaymentTargets)
        assertNull(vm.uiState.value.paymentTargetsError)
        assertTrue(vm.uiState.value.paymentTargets.isEmpty())
        assertNull(vm.uiState.value.selectedPaymentIdForHistory)
        assertEquals(ReceiptHistoryUiState.Idle, vm.uiState.value.paymentReceiptHistoryState)

        // 5. DatabaseFailure keeps explicit error message (never masked as success/empty)
        nextReadResult = PaymentReadResult.DatabaseFailure("SQLite unavailable")
        vm.refreshAllHistory()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoadingPaymentTargets)
        assertEquals("Gagal memuat daftar pembayaran terkonfirmasi.", vm.uiState.value.paymentTargetsError)
    }

    @Test
    fun `stale in-flight payment history cannot overwrite cleared state after notFound or validationFailure`() = runTest {
        var nextReadResult: PaymentReadResult<List<PaymentComponentDetail>> =
            PaymentReadResult.Success(listOf(paymentDetail("pay-1")))
        var targetGate: CompletableDeferred<Unit>? = null
        var historyGate: CompletableDeferred<Unit>? = null
        var holdHistoryWithNonCancellable = false
        val historyStarted = AtomicInteger(0)
        val doc1 = samplePaymentReceipt("doc-1", "pay-1")
        val docRepo = object : ReceiptDocumentRepository {
            override suspend fun issueOrderReceipt(businessId: String, orderId: String, templateId: String?, fileAttachmentId: String?): IssueReceiptResult =
                IssueReceiptResult.SourceNotFound
            override suspend fun issuePaymentReceipt(businessId: String, paymentId: String, templateId: String?, fileAttachmentId: String?): IssueReceiptResult =
                IssueReceiptResult.PaymentNotConfirmed
            override suspend fun getReceiptForReprint(businessId: String, documentId: String): ReceiptDocumentReadResult =
                ReceiptDocumentReadResult.NotFound
            override suspend fun listOrderReceipts(businessId: String, orderId: String): ReceiptDocumentListResult =
                ReceiptDocumentListResult.Success(emptyList())
            override suspend fun listPaymentReceipts(businessId: String, paymentId: String): ReceiptDocumentListResult {
                historyStarted.incrementAndGet()
                val gate = historyGate
                if (gate != null) {
                    if (holdHistoryWithNonCancellable) {
                        withContext(NonCancellable) { gate.await() }
                    } else {
                        gate.await()
                    }
                }
                return ReceiptDocumentListResult.Success(listOf(doc1))
            }
        }
        val payRepo = FakePaymentRepo { _, _, _ ->
            targetGate?.await()
            nextReadResult
        }
        val vm = ReceiptViewModel(receiptDocumentRepository = docRepo, paymentRepository = payRepo)
        val owner = sampleOwner()

        // Seed valid target and history
        vm.syncSessionAndOrderContext(owner, "o1")
        advanceUntilIdle()
        assertEquals(listOf("pay-1"), vm.uiState.value.paymentTargets.map { it.paymentId })
        assertEquals(ReceiptHistoryUiState.Success(listOf(doc1)), vm.uiState.value.paymentReceiptHistoryState)

        // Start refresh with BOTH target read and payment history actively in-flight
        val notFoundTargetGate = CompletableDeferred<Unit>()
        val notFoundHistoryGate = CompletableDeferred<Unit>()
        targetGate = notFoundTargetGate
        historyGate = notFoundHistoryGate
        holdHistoryWithNonCancellable = true
        nextReadResult = PaymentReadResult.NotFound("ORDER", "o1", "Order hilang")
        vm.refreshAllHistory()
        runCurrent()
        assertTrue(historyStarted.get() >= 2)
        assertTrue(vm.uiState.value.isLoadingPaymentTargets)
        assertEquals(ReceiptHistoryUiState.Loading, vm.uiState.value.paymentReceiptHistoryState)

        // Resolve NotFound while payment history is still suspended -> clears state immediately
        notFoundTargetGate.complete(Unit)
        runCurrent()
        assertTrue(vm.uiState.value.paymentTargets.isEmpty())
        assertNull(vm.uiState.value.selectedPaymentIdForHistory)
        assertEquals(ReceiptHistoryUiState.Idle, vm.uiState.value.paymentReceiptHistoryState)

        // Even when the suspended history ignores cancellation and returns Success, version guard blocks overwrite
        notFoundHistoryGate.complete(Unit)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.paymentTargets.isEmpty())
        assertNull(vm.uiState.value.selectedPaymentIdForHistory)
        assertEquals(ReceiptHistoryUiState.Idle, vm.uiState.value.paymentReceiptHistoryState)

        // Repeat the same check with ValidationFailure
        targetGate = null
        historyGate = null
        nextReadResult = PaymentReadResult.Success(listOf(paymentDetail("pay-1")))
        vm.refreshAllHistory()
        advanceUntilIdle()
        assertEquals(ReceiptHistoryUiState.Success(listOf(doc1)), vm.uiState.value.paymentReceiptHistoryState)

        val validationTargetGate = CompletableDeferred<Unit>()
        val validationHistoryGate = CompletableDeferred<Unit>()
        val startedBeforeValidation = historyStarted.get()
        targetGate = validationTargetGate
        historyGate = validationHistoryGate
        holdHistoryWithNonCancellable = true
        nextReadResult = PaymentReadResult.ValidationFailure("orderId", "ID pesanan tidak valid")
        vm.refreshAllHistory()
        runCurrent()
        assertTrue(historyStarted.get() > startedBeforeValidation)

        validationTargetGate.complete(Unit)
        runCurrent()
        assertTrue(vm.uiState.value.paymentTargets.isEmpty())
        assertNull(vm.uiState.value.selectedPaymentIdForHistory)
        assertEquals(ReceiptHistoryUiState.Idle, vm.uiState.value.paymentReceiptHistoryState)

        validationHistoryGate.complete(Unit)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.paymentTargets.isEmpty())
        assertNull(vm.uiState.value.selectedPaymentIdForHistory)
        assertEquals(ReceiptHistoryUiState.Idle, vm.uiState.value.paymentReceiptHistoryState)
    }

    @Test
    fun `stale notFound and validationFailure from previous order session or earlier request do not alter active state`() = runTest {
        val oldOrderNotFoundGate = CompletableDeferred<Unit>()
        val oldSessionValidationGate = CompletableDeferred<Unit>()
        val sameOrderStaleNotFoundGate = CompletableDeferred<Unit>()
        val docO2 = samplePaymentReceipt("doc-o2", "pay-o2", businessId = "b1", orderId = "o2")
        val docB2 = samplePaymentReceipt("doc-b2", "pay-b2", businessId = "b2", orderId = "o3")
        val o3CallCount = AtomicInteger(0)

        val docRepo = object : ReceiptDocumentRepository {
            override suspend fun issueOrderReceipt(businessId: String, orderId: String, templateId: String?, fileAttachmentId: String?): IssueReceiptResult =
                IssueReceiptResult.SourceNotFound
            override suspend fun issuePaymentReceipt(businessId: String, paymentId: String, templateId: String?, fileAttachmentId: String?): IssueReceiptResult =
                IssueReceiptResult.PaymentNotConfirmed
            override suspend fun getReceiptForReprint(businessId: String, documentId: String): ReceiptDocumentReadResult =
                ReceiptDocumentReadResult.NotFound
            override suspend fun listOrderReceipts(businessId: String, orderId: String): ReceiptDocumentListResult =
                ReceiptDocumentListResult.Success(emptyList())
            override suspend fun listPaymentReceipts(businessId: String, paymentId: String): ReceiptDocumentListResult =
                when (paymentId) {
                    "pay-o2" -> ReceiptDocumentListResult.Success(listOf(docO2))
                    "pay-b2" -> ReceiptDocumentListResult.Success(listOf(docB2))
                    else -> ReceiptDocumentListResult.Success(emptyList())
                }
        }
        val payRepo = FakePaymentRepo { orderId, businessId, _ ->
            when {
                businessId == "b1" && orderId == "o1" -> {
                    withContext(NonCancellable) { oldOrderNotFoundGate.await() }
                    PaymentReadResult.NotFound("ORDER", "o1", "o1 tidak ditemukan")
                }
                businessId == "b1" && orderId == "o2" -> {
                    withContext(NonCancellable) { oldSessionValidationGate.await() }
                    PaymentReadResult.Success(listOf(paymentDetail("pay-o2", orderId = "o2", businessId = "b1")))
                }
                businessId == "b2" && orderId == "o3" -> {
                    if (o3CallCount.incrementAndGet() == 1) {
                        withContext(NonCancellable) { sameOrderStaleNotFoundGate.await() }
                        PaymentReadResult.NotFound("ORDER", "o3", "stale o3 not found")
                    } else {
                        PaymentReadResult.Success(listOf(paymentDetail("pay-b2", orderId = "o3", businessId = "b2")))
                    }
                }
                else -> PaymentReadResult.ValidationFailure("orderId", "unexpected")
            }
        }
        val vm = ReceiptViewModel(receiptDocumentRepository = docRepo, paymentRepository = payRepo)
        val ownerB1 = sampleOwner(businessId = "b1", userId = "u1")
        val ownerB2 = sampleOwner(businessId = "b2", userId = "u2")

        // Start slow NotFound for (b1, o1), then switch to (b1, o2) which succeeds
        vm.syncSessionAndOrderContext(ownerB1, "o1")
        runCurrent()
        vm.syncSessionAndOrderContext(ownerB1, "o2")
        oldSessionValidationGate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("pay-o2"), vm.uiState.value.paymentTargets.map { it.paymentId })
        assertEquals("pay-o2", vm.uiState.value.selectedPaymentIdForHistory)
        assertEquals(ReceiptHistoryUiState.Success(listOf(docO2)), vm.uiState.value.paymentReceiptHistoryState)

        // Release stale NotFound for (b1, o1) -> must NOT clear (b1, o2)
        oldOrderNotFoundGate.complete(Unit)
        advanceUntilIdle()
        assertEquals("o2", vm.uiState.value.currentOrderId)
        assertEquals(listOf("pay-o2"), vm.uiState.value.paymentTargets.map { it.paymentId })
        assertEquals("pay-o2", vm.uiState.value.selectedPaymentIdForHistory)
        assertEquals(ReceiptHistoryUiState.Success(listOf(docO2)), vm.uiState.value.paymentReceiptHistoryState)

        // Start slow stale NotFound for (b2, o3), then trigger newer refresh returning Success
        vm.syncSessionAndOrderContext(ownerB2, "o3")
        runCurrent()
        vm.refreshAllHistory()
        advanceUntilIdle()
        assertEquals("b2", vm.uiState.value.activeBusinessId)
        assertEquals("o3", vm.uiState.value.currentOrderId)
        assertEquals(listOf("pay-b2"), vm.uiState.value.paymentTargets.map { it.paymentId })
        assertEquals("pay-b2", vm.uiState.value.selectedPaymentIdForHistory)
        assertEquals(ReceiptHistoryUiState.Success(listOf(docB2)), vm.uiState.value.paymentReceiptHistoryState)

        // Release stale NotFound from first (b2, o3) request -> must NOT clear newer Success
        sameOrderStaleNotFoundGate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("pay-b2"), vm.uiState.value.paymentTargets.map { it.paymentId })
        assertEquals("pay-b2", vm.uiState.value.selectedPaymentIdForHistory)
        assertEquals(ReceiptHistoryUiState.Success(listOf(docB2)), vm.uiState.value.paymentReceiptHistoryState)
    }

    @Test
    fun `stale validationFailure from previous session does not clear active session state`() = runTest {
        val oldSessionValidationGate = CompletableDeferred<Unit>()
        val docB2 = samplePaymentReceipt("doc-b2", "pay-b2", businessId = "b2", orderId = "o2")
        val docRepo = object : ReceiptDocumentRepository {
            override suspend fun issueOrderReceipt(businessId: String, orderId: String, templateId: String?, fileAttachmentId: String?): IssueReceiptResult =
                IssueReceiptResult.SourceNotFound
            override suspend fun issuePaymentReceipt(businessId: String, paymentId: String, templateId: String?, fileAttachmentId: String?): IssueReceiptResult =
                IssueReceiptResult.PaymentNotConfirmed
            override suspend fun getReceiptForReprint(businessId: String, documentId: String): ReceiptDocumentReadResult =
                ReceiptDocumentReadResult.NotFound
            override suspend fun listOrderReceipts(businessId: String, orderId: String): ReceiptDocumentListResult =
                ReceiptDocumentListResult.Success(emptyList())
            override suspend fun listPaymentReceipts(businessId: String, paymentId: String): ReceiptDocumentListResult =
                if (paymentId == "pay-b2") ReceiptDocumentListResult.Success(listOf(docB2))
                else ReceiptDocumentListResult.Success(emptyList())
        }
        val payRepo = FakePaymentRepo { orderId, businessId, _ ->
            if (businessId == "b1" && orderId == "o1") {
                withContext(NonCancellable) { oldSessionValidationGate.await() }
                PaymentReadResult.ValidationFailure("session", "Sesi lama tidak valid")
            } else {
                PaymentReadResult.Success(listOf(paymentDetail("pay-b2", orderId = "o2", businessId = "b2")))
            }
        }
        val vm = ReceiptViewModel(receiptDocumentRepository = docRepo, paymentRepository = payRepo)

        // Start delayed ValidationFailure for (b1, o1)
        vm.syncSessionAndOrderContext(sampleOwner(businessId = "b1", userId = "u1"), "o1")
        runCurrent()

        // Switch session to (b2, o2) which succeeds
        vm.syncSessionAndOrderContext(sampleOwner(businessId = "b2", userId = "u2"), "o2")
        advanceUntilIdle()
        assertEquals("b2", vm.uiState.value.activeBusinessId)
        assertEquals("o2", vm.uiState.value.currentOrderId)
        assertEquals(listOf("pay-b2"), vm.uiState.value.paymentTargets.map { it.paymentId })
        assertEquals("pay-b2", vm.uiState.value.selectedPaymentIdForHistory)
        assertEquals(ReceiptHistoryUiState.Success(listOf(docB2)), vm.uiState.value.paymentReceiptHistoryState)

        // Release old ValidationFailure -> must NOT clear active session (b2, o2)
        oldSessionValidationGate.complete(Unit)
        advanceUntilIdle()
        assertEquals("b2", vm.uiState.value.activeBusinessId)
        assertEquals("o2", vm.uiState.value.currentOrderId)
        assertEquals(listOf("pay-b2"), vm.uiState.value.paymentTargets.map { it.paymentId })
        assertEquals("pay-b2", vm.uiState.value.selectedPaymentIdForHistory)
        assertEquals(ReceiptHistoryUiState.Success(listOf(docB2)), vm.uiState.value.paymentReceiptHistoryState)
    }
}
