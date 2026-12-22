package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.RoomDatabase
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.DEFAULT_TIME_MS
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.openInMemoryDb
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.queryTableCountForBusiness
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedBusiness
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedCustomerDeposit
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedFinancialAccount
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedOrder
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedPaymentMethod
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedPermission
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedSession
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedStandardPaymentTenant
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedUser
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.updatePermissionAllowed
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.AddPaymentToSettlementRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.ApproveOrRejectOrderAllocationRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.CancelSettlementRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.ConfirmNonCashPaymentRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.CreatePaymentComponentInput
import com.nizamkhadijah.laundrymanagement.domain.payment.CreateSettlementWithPaymentsRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.CreditAllocationInput
import com.nizamkhadijah.laundrymanagement.domain.payment.DepositAllocationInput
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.OrderAllocationInput
import com.nizamkhadijah.laundrymanagement.domain.payment.OrderAllocationStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAllocationsInput
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentHistoryQuery
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMutationResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentPayerType
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentReadResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRecordStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentSettlementDetail
import com.nizamkhadijah.laundrymanagement.domain.payment.RejectPendingPaymentRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.SettlementStatus
import com.nizamkhadijah.laundrymanagement.domain.security.AuditPayloadSerializer
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PaymentRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var sessionStore: ProcessAuthSessionStore
    private lateinit var allocator: DocumentNumberSequenceAllocator
    private lateinit var clockMillis: AtomicLong
    private lateinit var repo: PaymentRepositoryImpl

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = openInMemoryDb(context)
        sessionStore = ProcessAuthSessionStore()
        allocator = DocumentNumberSequenceAllocator(db)
        clockMillis = AtomicLong(DEFAULT_TIME_MS + 60_000L)
        repo = createRepository(failureHook = PaymentWriteFailureInjectionHook {})
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun createRepository(
        targetDb: AppDatabase = db,
        failureHook: PaymentWriteFailureInjectionHook = PaymentWriteFailureInjectionHook {},
        observationCheckpointHook: PaymentObservationCheckpointHook = PaymentObservationCheckpointHook {}
    ): PaymentRepositoryImpl {
        return PaymentRepositoryImpl(
            database = targetDb,
            sessionStore = sessionStore,
            documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(targetDb),
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { clockMillis.get() },
            failureInjectionHook = failureHook,
            observationCheckpointHook = observationCheckpointHook
        )
    }

    @Test
    fun `01 cash payment confirms settlement atomically, updates D7 D8 D4 G3 and order payment_status`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "01", orderGrandTotal = 100_000L, cashOpeningBalance = 500_000L)
        sessionStore.markAuthenticated(t.businessId, t.cashierUserId, UserRole.EMPLOYEE, t.cashierSessionId)

        // Partial cash payment with change: 70k received, 10k change -> 60k net
        val partialResult = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-cash-partial",
                notes = "Cicilan pertama",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-cash-partial",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 70_000L,
                        changeAmount = 10_000L,
                        allocations = PaymentAllocationsInput(
                            orderAllocations = listOf(OrderAllocationInput(t.orderId, 60_000L))
                        )
                    )
                )
            )
        )
        assertTrue("Expected Success, got $partialResult", partialResult is PaymentMutationResult.Success)
        val stl1 = (partialResult as PaymentMutationResult.Success).data
        assertFalse(partialResult.replayed)
        assertEquals(SettlementStatus.COMPLETED, stl1.settlementStatus)
        assertTrue(stl1.settlementNumber.startsWith("STL-"))
        assertEquals(1, stl1.payments.size)
        assertEmployeeRedaction(stl1)

        val pay1 = stl1.payments.single()
        assertEquals(PaymentRecordStatus.CONFIRMED, pay1.paymentStatus)
        assertEquals(70_000L, pay1.receivedAmount)
        assertEquals(10_000L, pay1.changeAmount)
        assertEquals(60_000L, pay1.netReceivedAmount)
        assertEquals("Tunai", pay1.paymentMethodLabel)
        assertEquals(clockMillis.get(), pay1.receivedAt)
        assertTrue(pay1.paymentNumber.startsWith("PAY-"))
        assertNull(pay1.orderAllocations.single().id)
        assertNull(pay1.orderAllocations.single().orderId)
        assertEquals("ORD-${t.orderId.take(10)}", pay1.orderAllocations.single().orderNumber)
        assertEquals(60_000L, pay1.orderAllocations.single().allocatedAmount)
        assertEquals(OrderAllocationStatus.CONFIRMED, pay1.orderAllocations.single().allocationStatus)

        // Verify settlement actor, D7 ledger, D8 balance_after, and order payment_status directly in DB/DAO
        val dbStl1 = db.paymentSettlementDao().getByIdInBusinessSync(t.businessId, stl1.id)!!
        assertEquals(t.cashierUserId, dbStl1.createdByUserId)
        assertEquals(t.cashierUserId, dbStl1.completedByUserId)
        val dbFt1 = db.financialTransactionDao().getByPaymentIdSync(t.businessId, pay1.id)!!
        assertEquals(60_000L, dbFt1.amount)
        assertEquals("POSTED", dbFt1.status)
        val dbAt1 = db.accountTransactionDao().listByFinancialTransactionSync(t.businessId, dbFt1.id).single()
        assertEquals(60_000L, dbAt1.amount)
        assertEquals(560_000L, dbAt1.balanceAfter)
        assertEquals(PaymentStatus.PARTIAL.name, db.paymentDao().getOrderByIdInBusinessSync(t.businessId, t.orderId)?.paymentStatus)

        // Second cash payment settles remaining 40k -> order becomes PAID
        clockMillis.addAndGet(5_000L)
        val finalResult = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-cash-final",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-cash-final",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 40_000L,
                        changeAmount = 0L,
                        allocations = PaymentAllocationsInput(
                            orderAllocations = listOf(OrderAllocationInput(t.orderId, 40_000L))
                        )
                    )
                )
            )
        ) as PaymentMutationResult.Success
        assertEquals(SettlementStatus.COMPLETED, finalResult.data.settlementStatus)
        assertEmployeeRedaction(finalResult.data)

        val pay2 = finalResult.data.payments.single()
        assertEquals(40_000L, pay2.netReceivedAmount)
        assertEquals("Tunai", pay2.paymentMethodLabel)
        val dbStl2 = db.paymentSettlementDao().getByIdInBusinessSync(t.businessId, finalResult.data.id)!!
        assertEquals(t.cashierUserId, dbStl2.completedByUserId)
        val dbFt2 = db.financialTransactionDao().getByPaymentIdSync(t.businessId, pay2.id)!!
        assertEquals(40_000L, dbFt2.amount)
        val dbAt2 = db.accountTransactionDao().listByFinancialTransactionSync(t.businessId, dbFt2.id).single()
        assertEquals(40_000L, dbAt2.amount)
        assertEquals(600_000L, dbAt2.balanceAfter)
        assertEquals(PaymentStatus.PAID.name, db.paymentDao().getOrderByIdInBusinessSync(t.businessId, t.orderId)?.paymentStatus)
        assertEquals(0, queryTableCountForBusiness(db, "receipt_documents", t.businessId))
        assertEquals(100_000L, db.financialAccountDao().computePostedLedgerDeltaSync(t.businessId, t.cashAccountId))

        // Verify OWNER still receives complete unredacted details for both settlements
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)
        val ownerView1 = repo.getSettlementDetail(stl1.id) as PaymentReadResult.Success
        assertOwnerFullDetail(ownerView1.data, expectedAccountId = t.cashAccountId, expectedBalanceAfter = 560_000L)
        assertEquals(t.cashierUserId, ownerView1.data.completedByUserId)

        val ownerView2 = repo.getSettlementDetail(finalResult.data.id) as PaymentReadResult.Success
        assertOwnerFullDetail(ownerView2.data, expectedAccountId = t.cashAccountId, expectedBalanceAfter = 600_000L)
        assertEquals(t.cashierUserId, ownerView2.data.completedByUserId)
    }

    @Test
    fun `02 non-cash intake remains PENDING with zero D7 D8 D4 posting, OPEN settlement, and zero receipts`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "02", orderGrandTotal = 100_000L)
        sessionStore.markAuthenticated(t.businessId, t.cashierUserId, UserRole.EMPLOYEE, t.cashierSessionId)

        val result = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-noncash-02",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-qris-02",
                        paymentMethodId = t.qrisMethodId,
                        financialAccountId = t.bankAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 100_000L,
                        referenceNumber = "QRIS-REF-8899"
                    )
                )
            )
        )
        assertTrue("Expected Success, got $result", result is PaymentMutationResult.Success)
        val detail = (result as PaymentMutationResult.Success).data
        assertEquals(SettlementStatus.OPEN, detail.settlementStatus)
        assertNull(detail.completedAt)
        val payment = detail.payments.single()
        assertEquals(PaymentRecordStatus.PENDING, payment.paymentStatus)
        assertNull(payment.confirmedByUserId)
        assertNull(payment.financialTransaction)
        assertNull(payment.accountTransaction)
        assertTrue(payment.orderAllocations.isEmpty())

        assertEquals(0, queryTableCountForBusiness(db, "financial_transactions", t.businessId))
        assertEquals(0, queryTableCountForBusiness(db, "account_transactions", t.businessId))
        assertEquals(0, queryTableCountForBusiness(db, "payment_order_allocations", t.businessId))
        assertEquals(0, queryTableCountForBusiness(db, "receipt_documents", t.businessId))
        assertEquals(PaymentStatus.UNPAID.name, db.paymentDao().getOrderByIdInBusinessSync(t.businessId, t.orderId)?.paymentStatus)
    }

    @Test
    fun `03 owner confirms PENDING non-cash payment atomically, and rejectPending or cancelSettlement works cleanly`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "03", orderGrandTotal = 80_000L, bankOpeningBalance = 1_000_000L)
        sessionStore.markAuthenticated(t.businessId, t.cashierUserId, UserRole.EMPLOYEE, t.cashierSessionId)

        val intake = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-trf-03",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-trf-03",
                        paymentMethodId = t.transferMethodId,
                        financialAccountId = t.bankAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 80_000L,
                        referenceNumber = "BCA-771122"
                    )
                )
            )
        ) as PaymentMutationResult.Success
        val pendingPaymentId = intake.data.payments.single().id

        // Switch to OWNER to confirm
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)
        clockMillis.addAndGet(30_000L)

        val confirmed = repo.confirmNonCashPayment(
            ConfirmNonCashPaymentRequest(
                paymentId = pendingPaymentId,
                idempotencyKey = "confirm-trf-03",
                allocations = PaymentAllocationsInput(
                    orderAllocations = listOf(OrderAllocationInput(t.orderId, 80_000L))
                )
            )
        )
        assertTrue("Expected Success, got $confirmed", confirmed is PaymentMutationResult.Success)
        val stlConfirmed = (confirmed as PaymentMutationResult.Success).data
        assertEquals(SettlementStatus.COMPLETED, stlConfirmed.settlementStatus)
        val pay = stlConfirmed.payments.single()
        assertEquals(PaymentRecordStatus.CONFIRMED, pay.paymentStatus)
        assertEquals(t.ownerId, pay.confirmedByUserId)
        assertEquals(t.cashierUserId, pay.receivedByUserId)
        assertEquals(80_000L, pay.financialTransaction?.amount)
        assertEquals(1_080_000L, pay.accountTransaction?.balanceAfter)
        assertEquals(PaymentStatus.PAID.name, db.paymentDao().getOrderByIdInBusinessSync(t.businessId, t.orderId)?.paymentStatus)

        // Confirming an already CONFIRMED payment with a DIFFERENT confirm key returns NotEligible
        val secondConfirm = repo.confirmNonCashPayment(
            ConfirmNonCashPaymentRequest(
                paymentId = pendingPaymentId,
                idempotencyKey = "confirm-trf-03-new",
                allocations = PaymentAllocationsInput(
                    orderAllocations = listOf(OrderAllocationInput(t.orderId, 80_000L))
                )
            )
        )
        assertTrue(secondConfirm is PaymentMutationResult.NotEligible)

        // Reject pending + cancel OPEN settlement flow
        val secondIntake = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-reject-03",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-reject-03",
                        paymentMethodId = t.transferMethodId,
                        financialAccountId = t.bankAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 25_000L
                    )
                )
            )
        ) as PaymentMutationResult.Success
        val rejected = repo.rejectPendingPayment(
            RejectPendingPaymentRequest(paymentId = secondIntake.data.payments.single().id)
        )
        assertTrue(rejected is PaymentMutationResult.Success)
        assertEquals(
            PaymentRecordStatus.REJECTED,
            (rejected as PaymentMutationResult.Success).data.payments.single().paymentStatus
        )
        val cancelled = repo.cancelSettlement(
            CancelSettlementRequest(settlementId = secondIntake.data.id)
        )
        assertTrue(cancelled is PaymentMutationResult.Success)
        assertEquals(SettlementStatus.CANCELLED, (cancelled as PaymentMutationResult.Success).data.settlementStatus)
    }

    @Test
    fun `04 employee without PAYMENT_RECEIVE is denied on reads and mutations with zero side effects`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "04")
        sessionStore.markAuthenticated(t.businessId, t.cashierNoPermUserId, UserRole.EMPLOYEE, t.cashierNoPermSessionId)

        val methodsRead = repo.listActivePaymentMethods()
        assertTrue(methodsRead is PaymentReadResult.AuthorizationFailure)
        assertEquals(
            PaymentAuthFailureReason.PERMISSION_DENIED,
            (methodsRead as PaymentReadResult.AuthorizationFailure).reason
        )

        val methodsFlow = repo.observeActivePaymentMethods().first()
        assertTrue(methodsFlow is PaymentReadResult.AuthorizationFailure)

        val accountsRead = repo.listActivePaymentAccounts()
        assertTrue(accountsRead is PaymentReadResult.AuthorizationFailure)

        val mutation = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-noperm",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-noperm",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 20_000L,
                        allocations = PaymentAllocationsInput(
                            orderAllocations = listOf(OrderAllocationInput(t.orderId, 20_000L))
                        )
                    )
                )
            )
        )
        assertTrue(mutation is PaymentMutationResult.AuthorizationFailure)
        assertEquals(
            PaymentAuthFailureReason.PERMISSION_DENIED,
            (mutation as PaymentMutationResult.AuthorizationFailure).reason
        )
        assertEquals(0, queryTableCountForBusiness(db, "payment_settlements", t.businessId))
        assertEquals(0, queryTableCountForBusiness(db, "payments", t.businessId))
        assertEquals(0, queryTableCountForBusiness(db, "financial_transactions", t.businessId))
    }

    @Test
    fun `05 employee with PAYMENT_RECEIVE can list active methods accounts and record cash or PENDING non-cash`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "05")
        sessionStore.markAuthenticated(t.businessId, t.cashierUserId, UserRole.EMPLOYEE, t.cashierSessionId)

        val methods = repo.listActivePaymentMethods() as PaymentReadResult.Success
        assertEquals(3, methods.data.size)

        val accounts = repo.listActivePaymentAccounts() as PaymentReadResult.Success
        assertEquals(2, accounts.data.size)

        // Cash confirmed OK; non-cash PENDING OK
        val nonCash = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-emp-05",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-emp-05",
                        paymentMethodId = t.transferMethodId,
                        financialAccountId = t.bankAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 50_000L
                    )
                )
            )
        )
        assertTrue(nonCash is PaymentMutationResult.Success)
        assertEquals(
            PaymentRecordStatus.PENDING,
            (nonCash as PaymentMutationResult.Success).data.payments.single().paymentStatus
        )
    }

    @Test
    fun `06 employee with PAYMENT_RECEIVE and REPORT_VIEW cannot confirm non-cash, read ledger balances, history, or settlement detail`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "06")
        seedPermission(db, t.businessId, t.cashierUserId, t.ownerId, PermissionCode.REPORT_VIEW, isAllowed = 1)
        sessionStore.markAuthenticated(t.businessId, t.cashierUserId, UserRole.EMPLOYEE, t.cashierSessionId)

        val pending = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-06",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-06",
                        paymentMethodId = t.qrisMethodId,
                        financialAccountId = t.bankAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 50_000L
                    )
                )
            )
        ) as PaymentMutationResult.Success
        val settlementId = pending.data.id
        val paymentId = pending.data.payments.single().id

        val confirmDenied = repo.confirmNonCashPayment(
            ConfirmNonCashPaymentRequest(
                paymentId = paymentId,
                idempotencyKey = "conf-06",
                allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(t.orderId, 50_000L)))
            )
        )
        assertTrue(confirmDenied is PaymentMutationResult.AuthorizationFailure)
        assertEquals(
            PaymentAuthFailureReason.OWNER_ONLY_REQUIRED,
            (confirmDenied as PaymentMutationResult.AuthorizationFailure).reason
        )

        val rejectDenied = repo.rejectPendingPayment(RejectPendingPaymentRequest(paymentId = paymentId))
        assertTrue(rejectDenied is PaymentMutationResult.AuthorizationFailure)
        assertEquals(PaymentAuthFailureReason.OWNER_ONLY_REQUIRED, (rejectDenied as PaymentMutationResult.AuthorizationFailure).reason)

        val cancelDenied = repo.cancelSettlement(CancelSettlementRequest(settlementId = settlementId))
        assertTrue(cancelDenied is PaymentMutationResult.AuthorizationFailure)
        assertEquals(PaymentAuthFailureReason.OWNER_ONLY_REQUIRED, (cancelDenied as PaymentMutationResult.AuthorizationFailure).reason)

        val balancesDenied = repo.listFinancialAccountsWithBalances()
        assertTrue(balancesDenied is PaymentReadResult.AuthorizationFailure)
        assertEquals(PaymentAuthFailureReason.OWNER_ONLY_REQUIRED, (balancesDenied as PaymentReadResult.AuthorizationFailure).reason)

        val detailDenied = repo.getSettlementDetail(settlementId)
        assertTrue(detailDenied is PaymentReadResult.AuthorizationFailure)
        assertEquals(PaymentAuthFailureReason.OWNER_ONLY_REQUIRED, (detailDenied as PaymentReadResult.AuthorizationFailure).reason)

        val historyDenied = repo.getPaymentHistory(PaymentHistoryQuery())
        assertTrue(historyDenied is PaymentReadResult.AuthorizationFailure)
        assertEquals(PaymentAuthFailureReason.OWNER_ONLY_REQUIRED, (historyDenied as PaymentReadResult.AuthorizationFailure).reason)

        // Ensure PENDING payment was not touched
        assertEquals("PENDING", db.paymentDao().getByIdInBusinessSync(t.businessId, paymentId)?.paymentStatus)
        assertEquals(0, queryTableCountForBusiness(db, "financial_transactions", t.businessId))
    }

    @Test
    fun `07 mid-session permission revocation and session invalidation reject next mutation pre-commit`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "07")
        sessionStore.markAuthenticated(t.businessId, t.cashierUserId, UserRole.EMPLOYEE, t.cashierSessionId)

        // First call succeeds
        val ok = repo.listActivePaymentMethods()
        assertTrue(ok is PaymentReadResult.Success)

        // Revoke PAYMENT_RECEIVE (is_allowed = 0) while session remains active
        updatePermissionAllowed(db, t.businessId, t.cashierUserId, PermissionCode.PAYMENT_RECEIVE, isAllowed = 0)

        val afterRevoke = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-revoked-07",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-revoked-07",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 10_000L,
                        allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(t.orderId, 10_000L)))
                    )
                )
            )
        )
        assertTrue(afterRevoke is PaymentMutationResult.AuthorizationFailure)
        assertEquals(
            PaymentAuthFailureReason.PERMISSION_REVOKED,
            (afterRevoke as PaymentMutationResult.AuthorizationFailure).reason
        )
        assertEquals(0, queryTableCountForBusiness(db, "payment_settlements", t.businessId))

        // Restore permission, then end DB user_session while in-memory store still thinks session active
        updatePermissionAllowed(db, t.businessId, t.cashierUserId, PermissionCode.PAYMENT_RECEIVE, isAllowed = 1)
        db.openHelper.writableDatabase.execSQL(
            "UPDATE user_sessions SET status = 'ENDED', ended_at = ? WHERE id = ?",
            arrayOf(DEFAULT_TIME_MS + 5_000L, t.cashierSessionId)
        )

        val endedSessionRes = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-ended-07",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-ended-07",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 10_000L,
                        allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(t.orderId, 10_000L)))
                    )
                )
            )
        )
        assertTrue(endedSessionRes is PaymentMutationResult.AuthorizationFailure)
        assertEquals(
            PaymentAuthFailureReason.INVALID_SESSION,
            (endedSessionRes as PaymentMutationResult.AuthorizationFailure).reason
        )
        assertEquals(0, queryTableCountForBusiness(db, "payment_settlements", t.businessId))

        // Test clearing ProcessAuthSessionStore mid-flight immediately before commit
        val leaseDropHook = PaymentWriteFailureInjectionHook { checkpoint ->
            if (checkpoint == PaymentWriteCheckpoint.AFTER_PAYMENT_CONFIRM) {
                sessionStore.clear()
            }
        }
        val repoWithHook = createRepository(failureHook = leaseDropHook)
        seedSession(db, "sess-drop-07", t.businessId, t.ownerId, UserSessionStatus.ACTIVE, deviceId = "dev-drop-07")
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, "sess-drop-07")

        val droppedMidFlight = repoWithHook.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-drop-07",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-drop-07",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 15_000L,
                        allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(t.orderId, 15_000L)))
                    )
                )
            )
        )
        assertTrue(droppedMidFlight is PaymentMutationResult.AuthorizationFailure)
        assertEquals(
            PaymentAuthFailureReason.UNAUTHENTICATED_SESSION,
            (droppedMidFlight as PaymentMutationResult.AuthorizationFailure).reason
        )
        assertEquals(0, queryTableCountForBusiness(db, "payment_settlements", t.businessId))
        assertEquals(0, queryTableCountForBusiness(db, "financial_transactions", t.businessId))
    }

    @Test
    fun `08 fail closed on inactive user, inactive business, unauthenticated session, unknown permission, tenant mismatch, and DB error`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "08")
        val inactiveUserId = "usr-inactive-08"
        val inactiveUserSess = "sess-inactive-08"
        seedUser(db, inactiveUserId, t.businessId, UserRole.OWNER, UserStatus.INACTIVE, "Inactive")
        seedSession(db, inactiveUserSess, t.businessId, inactiveUserId)

        // 1. Unauthenticated
        sessionStore.clear()
        val unauth = repo.listActivePaymentMethods()
        assertEquals(PaymentAuthFailureReason.UNAUTHENTICATED_SESSION, (unauth as PaymentReadResult.AuthorizationFailure).reason)

        // 2. Inactive user
        sessionStore.markAuthenticated(t.businessId, inactiveUserId, UserRole.OWNER, inactiveUserSess)
        val inactiveUserRead = repo.listActivePaymentMethods()
        assertEquals(PaymentAuthFailureReason.INACTIVE_USER, (inactiveUserRead as PaymentReadResult.AuthorizationFailure).reason)

        // 3. Inactive business
        val bizSuspended = "biz-susp-08"
        val ownerSuspended = "usr-susp-08"
        val sessSuspended = "sess-susp-08"
        seedBusiness(db, bizSuspended, status = BusinessStatus.SUSPENDED)
        seedUser(db, ownerSuspended, bizSuspended, UserRole.OWNER, UserStatus.ACTIVE)
        seedSession(db, sessSuspended, bizSuspended, ownerSuspended)
        sessionStore.markAuthenticated(bizSuspended, ownerSuspended, UserRole.OWNER, sessSuspended)
        val inactiveBizRead = repo.listActivePaymentMethods()
        assertEquals(PaymentAuthFailureReason.INVALID_SESSION, (inactiveBizRead as PaymentReadResult.AuthorizationFailure).reason)

        // 4. Tenant mismatch (requestedBusinessId differs from session)
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)
        val mismatch = repo.listActivePaymentMethods(requestedBusinessId = "biz-foreign-999")
        assertEquals(PaymentAuthFailureReason.TENANT_MISMATCH, (mismatch as PaymentReadResult.AuthorizationFailure).reason)

        // 5. Unknown permission code
        val unknownPerm = repo.verifyPermissionBoundaryForTesting("MADE_UP_PERMISSION")
        assertEquals(PaymentAuthFailureReason.UNKNOWN_PERMISSION, (unknownPerm as PaymentReadResult.AuthorizationFailure).reason)

        // 6. Database failure returns DatabaseFailure, never an empty Success list
        val closedDb = openInMemoryDb(context)
        closedDb.openHelper.writableDatabase // force open
        closedDb.close()
        val closedRepo = createRepository(targetDb = closedDb)
        val dbFailure = closedRepo.listActivePaymentMethods()
        assertTrue("Expected DatabaseFailure, got $dbFailure", dbFailure is PaymentReadResult.DatabaseFailure)
    }

    @Test
    fun `09 idempotency replay returns identical result across create, add, and confirm with unchanged row and G3 counts`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "09", orderGrandTotal = 100_000L)
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        val createReq = CreateSettlementWithPaymentsRequest(
            settlementIdempotencyKey = "idem-stl-09",
            notes = "Uji replay",
            components = listOf(
                CreatePaymentComponentInput(
                    idempotencyKey = "idem-pay-09a",
                    paymentMethodId = t.cashMethodId,
                    financialAccountId = t.cashAccountId,
                    payerType = PaymentPayerType.CUSTOMER,
                    payerCustomerId = t.customerId,
                    receivedAmount = 40_000L,
                    allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(t.orderId, 40_000L)))
                )
            )
        )
        val created = repo.createSettlementWithPayments(createReq) as PaymentMutationResult.Success
        assertFalse(created.replayed)

        clockMillis.addAndGet(10_000L)
        val replayCreate = repo.createSettlementWithPayments(createReq.copy(notes = "  Uji replay  ")) as PaymentMutationResult.Success
        assertTrue(replayCreate.replayed)
        assertEquals(created.data.id, replayCreate.data.id)
        assertEquals(created.data.settlementNumber, replayCreate.data.settlementNumber)
        assertEquals(created.data.payments.single().id, replayCreate.data.payments.single().id)
        assertEquals(created.data.payments.single().paymentNumber, replayCreate.data.payments.single().paymentNumber)

        // Start a second settlement with non-cash component and replay addPaymentToSettlement + confirmNonCashPayment
        val secondCreate = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "idem-stl-09b",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "idem-pay-09b",
                        paymentMethodId = t.transferMethodId,
                        financialAccountId = t.bankAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 30_000L
                    )
                )
            )
        ) as PaymentMutationResult.Success

        val addReq = AddPaymentToSettlementRequest(
            settlementId = secondCreate.data.id,
            component = CreatePaymentComponentInput(
                idempotencyKey = "idem-add-09c",
                paymentMethodId = t.qrisMethodId,
                financialAccountId = t.bankAccountId,
                payerType = PaymentPayerType.CUSTOMER,
                payerCustomerId = t.customerId,
                receivedAmount = 30_000L
            )
        )
        val added = repo.addPaymentToSettlement(addReq) as PaymentMutationResult.Success
        assertFalse(added.replayed)
        val replayAdd = repo.addPaymentToSettlement(addReq) as PaymentMutationResult.Success
        assertTrue(replayAdd.replayed)
        assertEquals(added.data.payments.map { it.id }, replayAdd.data.payments.map { it.id })

        val qrisId = added.data.payments.last().id
        val confirmReq = ConfirmNonCashPaymentRequest(
            paymentId = qrisId,
            idempotencyKey = "idem-conf-09",
            allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(t.orderId, 30_000L)))
        )
        val confirmed = repo.confirmNonCashPayment(confirmReq) as PaymentMutationResult.Success
        assertFalse(confirmed.replayed)
        val replayConfirm = repo.confirmNonCashPayment(confirmReq) as PaymentMutationResult.Success
        assertTrue(replayConfirm.replayed)
        assertEquals(
            confirmed.data.payments.last().financialTransaction?.id,
            replayConfirm.data.payments.last().financialTransaction?.id
        )

        // Exact DB row counts and G3 sequence numbers preserved
        assertEquals(2, queryTableCountForBusiness(db, "payment_settlements", t.businessId))
        assertEquals(3, queryTableCountForBusiness(db, "payments", t.businessId))
        assertEquals(2, queryTableCountForBusiness(db, "financial_transactions", t.businessId))
        assertEquals(2, queryTableCountForBusiness(db, "account_transactions", t.businessId))
        val stlSeq = db.documentNumberSequenceDao().getByKeySync(t.businessId, DocumentType.SETTLEMENT.name, "2026-01")
        val paySeq = db.documentNumberSequenceDao().getByKeySync(t.businessId, DocumentType.PAYMENT.name, "2026-01")
        assertEquals(3L, stlSeq?.nextNumber)
        assertEquals(4L, paySeq?.nextNumber)
    }

    @Test
    fun `10 same idempotency key with different payload returns IdempotencyConflict with zero side effects`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "10", orderGrandTotal = 100_000L)
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        val baseReq = CreateSettlementWithPaymentsRequest(
            settlementIdempotencyKey = "idem-stl-10",
            components = listOf(
                CreatePaymentComponentInput(
                    idempotencyKey = "idem-pay-10",
                    paymentMethodId = t.transferMethodId,
                    financialAccountId = t.bankAccountId,
                    payerType = PaymentPayerType.CUSTOMER,
                    payerCustomerId = t.customerId,
                    receivedAmount = 50_000L
                )
            )
        )
        val initial = repo.createSettlementWithPayments(baseReq) as PaymentMutationResult.Success

        // Conflict on settlement create (different amount)
        val conflictCreate = repo.createSettlementWithPayments(
            baseReq.copy(
                components = listOf(baseReq.components.single().copy(receivedAmount = 60_000L))
            )
        )
        assertTrue(conflictCreate is PaymentMutationResult.IdempotencyConflict)
        assertEquals(initial.data.id, (conflictCreate as PaymentMutationResult.IdempotencyConflict).existingResourceId)

        // Confirm pending payment, then retry confirm key with altered order allocation
        val paymentId = initial.data.payments.single().id
        repo.confirmNonCashPayment(
            ConfirmNonCashPaymentRequest(
                paymentId = paymentId,
                idempotencyKey = "idem-conf-10",
                allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(t.orderId, 50_000L)))
            )
        ) as PaymentMutationResult.Success

        val conflictConfirm = repo.confirmNonCashPayment(
            ConfirmNonCashPaymentRequest(
                paymentId = paymentId,
                idempotencyKey = "idem-conf-10",
                allocations = PaymentAllocationsInput(
                    orderAllocations = listOf(OrderAllocationInput(t.secondOrderId, 50_000L))
                ),
                ownerApprovalReasonForCrossPayer = "Beda"
            )
        )
        assertTrue(conflictConfirm is PaymentMutationResult.IdempotencyConflict)
        assertEquals(1, queryTableCountForBusiness(db, "payment_settlements", t.businessId))
        assertEquals(1, queryTableCountForBusiness(db, "payments", t.businessId))
        assertEquals(1, queryTableCountForBusiness(db, "financial_transactions", t.businessId))
    }

    @Test
    fun `11 concurrent duplicate requests converge to one logical transaction and identical results`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "11", orderGrandTotal = 100_000L)
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        val request = CreateSettlementWithPaymentsRequest(
            settlementIdempotencyKey = "idem-concurrent-stl-11",
            components = listOf(
                CreatePaymentComponentInput(
                    idempotencyKey = "idem-concurrent-pay-11",
                    paymentMethodId = t.cashMethodId,
                    financialAccountId = t.cashAccountId,
                    payerType = PaymentPayerType.CUSTOMER,
                    payerCustomerId = t.customerId,
                    receivedAmount = 100_000L,
                    allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(t.orderId, 100_000L)))
                )
            )
        )

        val results = (1..4).map {
            async(Dispatchers.IO) { repo.createSettlementWithPayments(request) }
        }.awaitAll()

        val successes = results.filterIsInstance<PaymentMutationResult.Success<*>>()
        assertEquals(4, successes.size)
        val firstIds = successes.map { (it.data as com.nizamkhadijah.laundrymanagement.domain.payment.PaymentSettlementDetail).id }.toSet()
        assertEquals(1, firstIds.size)
        assertEquals(1, successes.count { !it.replayed })
        assertEquals(3, successes.count { it.replayed })

        assertEquals(1, queryTableCountForBusiness(db, "payment_settlements", t.businessId))
        assertEquals(1, queryTableCountForBusiness(db, "payments", t.businessId))
        assertEquals(1, queryTableCountForBusiness(db, "financial_transactions", t.businessId))
        assertEquals(1, queryTableCountForBusiness(db, "account_transactions", t.businessId))
        assertEquals(1, queryTableCountForBusiness(db, "payment_order_allocations", t.businessId))

        // Concurrent non-cash confirmation race
        val intake = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "idem-concurrent-nc-stl",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "idem-concurrent-nc-pay",
                        paymentMethodId = t.transferMethodId,
                        financialAccountId = t.bankAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 40_000L
                    )
                )
            )
        ) as PaymentMutationResult.Success
        val secondOrderForConfirm = "ord-extra-11"
        seedOrder(db, secondOrderForConfirm, t.businessId, t.customerId, t.ownerId, 40_000L)
        val ncPayId = intake.data.payments.single().id
        val confirmReq = ConfirmNonCashPaymentRequest(
            paymentId = ncPayId,
            idempotencyKey = "idem-concurrent-confirm-11",
            allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(secondOrderForConfirm, 40_000L)))
        )

        val confirmResults = (1..3).map {
            async(Dispatchers.IO) { repo.confirmNonCashPayment(confirmReq) }
        }.awaitAll()
        val confirmSuccesses = confirmResults.filterIsInstance<PaymentMutationResult.Success<*>>()
        assertEquals(3, confirmSuccesses.size)
        assertEquals(1, confirmSuccesses.count { !it.replayed })
        assertEquals(2, confirmSuccesses.count { it.replayed })
        assertEquals(2, queryTableCountForBusiness(db, "financial_transactions", t.businessId))
    }

    @Test
    fun `12 injected failures at every write checkpoint roll back completely with zero orphans and allow clean retry`() = runBlocking {
        PaymentWriteCheckpoint.entries.forEach { checkpoint ->
            val freshDb = openInMemoryDb(context)
            try {
                val t = seedStandardPaymentTenant(freshDb, suffix = "cp-${checkpoint.name}", orderGrandTotal = 50_000L)
                sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

                var shouldFail = true
                val failingRepo = createRepository(
                    targetDb = freshDb,
                    failureHook = PaymentWriteFailureInjectionHook { cp ->
                        if (shouldFail && cp == checkpoint) {
                            throw IllegalStateException("Injected crash at $checkpoint")
                        }
                    }
                )

                val request = CreateSettlementWithPaymentsRequest(
                    settlementIdempotencyKey = "idem-cp-${checkpoint.name}",
                    components = listOf(
                        CreatePaymentComponentInput(
                            idempotencyKey = "idem-pay-cp-${checkpoint.name}",
                            paymentMethodId = t.cashMethodId,
                            financialAccountId = t.cashAccountId,
                            payerType = PaymentPayerType.CUSTOMER,
                            payerCustomerId = t.customerId,
                            receivedAmount = 50_000L,
                            allocations = PaymentAllocationsInput(
                                orderAllocations = listOf(OrderAllocationInput(t.orderId, 50_000L))
                            )
                        )
                    )
                )

                val failed = failingRepo.createSettlementWithPayments(request)
                assertTrue("Expected DatabaseFailure at $checkpoint, got $failed", failed is PaymentMutationResult.DatabaseFailure)

                // Complete rollback verified across ALL tables
                assertEquals(0, queryTableCountForBusiness(freshDb, "payment_settlements", t.businessId))
                assertEquals(0, queryTableCountForBusiness(freshDb, "payments", t.businessId))
                assertEquals(0, queryTableCountForBusiness(freshDb, "financial_transactions", t.businessId))
                assertEquals(0, queryTableCountForBusiness(freshDb, "account_transactions", t.businessId))
                assertEquals(0, queryTableCountForBusiness(freshDb, "payment_order_allocations", t.businessId))
                assertEquals(
                    PaymentStatus.UNPAID.name,
                    freshDb.paymentDao().getOrderByIdInBusinessSync(t.businessId, t.orderId)?.paymentStatus
                )

                // Clean retry succeeds cleanly
                shouldFail = false
                val recovered = failingRepo.createSettlementWithPayments(request) as PaymentMutationResult.Success
                assertFalse(recovered.replayed)
                assertEquals(SettlementStatus.COMPLETED, recovered.data.settlementStatus)
                assertEquals(1, queryTableCountForBusiness(freshDb, "payment_settlements", t.businessId))
                assertEquals(1, queryTableCountForBusiness(freshDb, "payments", t.businessId))
                assertEquals(1, queryTableCountForBusiness(freshDb, "financial_transactions", t.businessId))
                assertEquals(1, queryTableCountForBusiness(freshDb, "account_transactions", t.businessId))
                assertEquals(
                    PaymentStatus.PAID.name,
                    freshDb.paymentDao().getOrderByIdInBusinessSync(t.businessId, t.orderId)?.paymentStatus
                )
            } finally {
                freshDb.close()
            }
        }
    }

    @Test
    fun `13 allocation boundaries, cross-payer approval, deposit credit topups and limit violations behave per contract`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "13", orderGrandTotal = 50_000L, secondOrderGrandTotal = 40_000L)
        sessionStore.markAuthenticated(t.businessId, t.cashierUserId, UserRole.EMPLOYEE, t.cashierSessionId)

        // Under-allocation rejected
        val under = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-under-13",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-under-13",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 50_000L,
                        allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(t.orderId, 40_000L)))
                    )
                )
            )
        )
        assertTrue(under is PaymentMutationResult.ValidationFailure)

        // Over-allocation rejected
        val over = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-over-13",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-over-13",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 40_000L,
                        allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(t.orderId, 50_000L)))
                    )
                )
            )
        )
        assertTrue(over is PaymentMutationResult.ValidationFailure)

        // Duplicate order ID rejected
        val dupOrder = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-dup-13",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-dup-13",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 40_000L,
                        allocations = PaymentAllocationsInput(
                            orderAllocations = listOf(
                                OrderAllocationInput(t.orderId, 20_000L),
                                OrderAllocationInput(t.orderId, 20_000L)
                            )
                        )
                    )
                )
            )
        )
        assertTrue(dupOrder is PaymentMutationResult.ValidationFailure)

        // Exceeding order collectible ceiling (orderGrandTotal = 50k) rejected
        val exceedOrder = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-ceil-13",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-ceil-13",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 60_000L,
                        allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(t.orderId, 60_000L)))
                    )
                )
            )
        )
        assertTrue(exceedOrder is PaymentMutationResult.ValidationFailure)

        // Cancelled order rejected
        val cancelledOrderId = "ord-cancel-13"
        seedOrder(db, cancelledOrderId, t.businessId, t.customerId, t.ownerId, 20_000L, orderStatus = OrderStatus.CANCELLED)
        val cancelledOrderRes = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-cancord-13",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-cancord-13",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 20_000L,
                        allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(cancelledOrderId, 20_000L)))
                    )
                )
            )
        )
        assertTrue(cancelledOrderRes is PaymentMutationResult.NotEligible)

        // Inactive deposit rejected
        val inactiveDepId = "dep-inactive-13"
        seedCustomerDeposit(db, inactiveDepId, t.businessId, t.customerId, "DEP-INACT", status = "CLOSED")
        val inactiveDepRes = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-inactdep-13",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-inactdep-13",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 10_000L,
                        allocations = PaymentAllocationsInput(depositAllocations = listOf(DepositAllocationInput(inactiveDepId, 10_000L)))
                    )
                )
            )
        )
        assertTrue(inactiveDepRes is PaymentMutationResult.NotEligible)

        // Split cash payment by customerId across: cross-payer secondOrderId (40k -> PENDING approval),
        // deposit top-up (15k), and credit top-up (5k) -> total 60k
        val crossSplit = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-cross-13",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-cross-13",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 60_000L,
                        allocations = PaymentAllocationsInput(
                            orderAllocations = listOf(OrderAllocationInput(t.secondOrderId, 40_000L)),
                            depositAllocations = listOf(DepositAllocationInput(t.depositId, 15_000L)),
                            creditAllocations = listOf(CreditAllocationInput(t.creditId, 5_000L))
                        )
                    )
                )
            )
        ) as PaymentMutationResult.Success

        // Settlement remains OPEN until OWNER approves the cross-payer D4 allocation!
        assertEquals(SettlementStatus.OPEN, crossSplit.data.settlementStatus)
        val crossAlloc = crossSplit.data.payments.single().orderAllocations.single()
        assertNull(crossAlloc.id)
        assertNull(crossAlloc.orderId)
        assertEquals("ORD-${t.secondOrderId.take(10)}", crossAlloc.orderNumber)
        assertTrue(crossAlloc.approvalRequired)
        assertEquals(OrderAllocationStatus.PENDING, crossAlloc.allocationStatus)
        assertEmployeeRedaction(crossSplit.data)
        assertEquals(PaymentStatus.UNPAID.name, db.paymentDao().getOrderByIdInBusinessSync(t.businessId, t.secondOrderId)?.paymentStatus)
        assertEquals(15_000L, db.paymentDepositAllocationDao().computeDepositBalanceSync(t.businessId, t.depositId))
        assertEquals(5_000L, db.paymentCreditAllocationDao().computeCreditBalanceSync(t.businessId, t.creditId))

        // Owner fetches full detail to obtain internal allocationId; Employee still cannot approve even with real allocationId
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)
        val ownerCrossDetail = (repo.getSettlementDetail(crossSplit.data.id) as PaymentReadResult.Success).data
        val ownerCrossAllocId = ownerCrossDetail.payments.single().orderAllocations.single().id!!

        sessionStore.markAuthenticated(t.businessId, t.cashierUserId, UserRole.EMPLOYEE, t.cashierSessionId)
        val empApproveDenied = repo.approveOrRejectOrderAllocation(
            ApproveOrRejectOrderAllocationRequest(
                allocationId = ownerCrossAllocId,
                approve = true,
                reason = "Saya kasir"
            )
        )
        assertTrue(empApproveDenied is PaymentMutationResult.AuthorizationFailure)
        assertEquals(
            PaymentAuthFailureReason.OWNER_ONLY_REQUIRED,
            (empApproveDenied as PaymentMutationResult.AuthorizationFailure).reason
        )

        // Owner approves cross-payer D4 -> order becomes PAID and settlement completes!
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)
        val ownerApproved = repo.approveOrRejectOrderAllocation(
            ApproveOrRejectOrderAllocationRequest(
                allocationId = ownerCrossAllocId,
                approve = true,
                reason = "Pembayaran keluarga disetujui"
            )
        ) as PaymentMutationResult.Success
        assertEquals(SettlementStatus.COMPLETED, ownerApproved.data.settlementStatus)
        assertEquals(
            OrderAllocationStatus.CONFIRMED,
            ownerApproved.data.payments.single().orderAllocations.single().allocationStatus
        )
        assertEquals(PaymentStatus.PAID.name, db.paymentDao().getOrderByIdInBusinessSync(t.businessId, t.secondOrderId)?.paymentStatus)
    }

    @Test
    fun `14 multi-component settlement blocks completion until PENDING non-cash component is confirmed`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "14", orderGrandTotal = 100_000L)
        sessionStore.markAuthenticated(t.businessId, t.cashierUserId, UserRole.EMPLOYEE, t.cashierSessionId)

        // Component 1: 40k CASH (immediate CONFIRMED); Component 2: 60k TRANSFER (PENDING)
        val initial = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-multi-14",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-multi-cash-14",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 40_000L,
                        allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(t.orderId, 40_000L)))
                    ),
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-multi-trf-14",
                        paymentMethodId = t.transferMethodId,
                        financialAccountId = t.bankAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 60_000L
                    )
                )
            )
        ) as PaymentMutationResult.Success

        assertEquals(SettlementStatus.OPEN, initial.data.settlementStatus)
        assertEmployeeRedaction(initial.data)
        val cashComponent = initial.data.payments.single { it.paymentMethodLabel == "Tunai" }
        val transferComponent = initial.data.payments.single { it.paymentMethodLabel == "Transfer Bank" }
        assertNull(cashComponent.paymentMethodId)
        assertNull(transferComponent.paymentMethodId)
        assertEquals(PaymentRecordStatus.CONFIRMED, cashComponent.paymentStatus)
        assertEquals(PaymentRecordStatus.PENDING, transferComponent.paymentStatus)
        assertEquals(PaymentStatus.PARTIAL.name, db.paymentDao().getOrderByIdInBusinessSync(t.businessId, t.orderId)?.paymentStatus)

        // Owner confirms the PENDING transfer -> reconciles 40k + 60k = 100k -> order PAID & settlement COMPLETED
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)
        val completed = repo.confirmNonCashPayment(
            ConfirmNonCashPaymentRequest(
                paymentId = transferComponent.id,
                idempotencyKey = "conf-multi-14",
                allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(t.orderId, 60_000L)))
            )
        ) as PaymentMutationResult.Success

        assertEquals(SettlementStatus.COMPLETED, completed.data.settlementStatus)
        assertTrue(completed.data.payments.all { it.paymentStatus == PaymentRecordStatus.CONFIRMED })
        assertEquals(PaymentStatus.PAID.name, db.paymentDao().getOrderByIdInBusinessSync(t.businessId, t.orderId)?.paymentStatus)
        assertEquals(40_000L, db.financialAccountDao().computePostedLedgerDeltaSync(t.businessId, t.cashAccountId))
        assertEquals(60_000L, db.financialAccountDao().computePostedLedgerDeltaSync(t.businessId, t.bankAccountId))
    }

    @Test
    fun `15 simulated interruption rollback leaves zero records and post-commit retry replays deterministically`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "15", orderGrandTotal = 50_000L)
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        var abortFlag = true
        val flakyRepo = createRepository(
            failureHook = PaymentWriteFailureInjectionHook { cp ->
                if (abortFlag && cp == PaymentWriteCheckpoint.BEFORE_SETTLEMENT_COMPLETE) {
                    throw RuntimeException("Simulated process death before commit")
                }
            }
        )

        val request = CreateSettlementWithPaymentsRequest(
            settlementIdempotencyKey = "stl-proc-15",
            components = listOf(
                CreatePaymentComponentInput(
                    idempotencyKey = "pay-proc-15",
                    paymentMethodId = t.cashMethodId,
                    financialAccountId = t.cashAccountId,
                    payerType = PaymentPayerType.CUSTOMER,
                    payerCustomerId = t.customerId,
                    receivedAmount = 50_000L,
                    allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(t.orderId, 50_000L)))
                )
            )
        )

        // Interrupted run leaves zero committed rows
        val interrupted = flakyRepo.createSettlementWithPayments(request)
        assertTrue(interrupted is PaymentMutationResult.DatabaseFailure)
        assertEquals(0, queryTableCountForBusiness(db, "payment_settlements", t.businessId))
        assertEquals(0, queryTableCountForBusiness(db, "payments", t.businessId))

        // Process restarts and retries same request -> commits cleanly
        abortFlag = false
        val committed = repo.createSettlementWithPayments(request) as PaymentMutationResult.Success
        assertFalse(committed.replayed)

        // Client lost response after commit and retries again -> replays exact result
        val replayed = repo.createSettlementWithPayments(request) as PaymentMutationResult.Success
        assertTrue(replayed.replayed)
        assertEquals(committed.data.id, replayed.data.id)
        assertEquals(1, queryTableCountForBusiness(db, "payment_settlements", t.businessId))
        assertEquals(1, queryTableCountForBusiness(db, "financial_transactions", t.businessId))
    }

    @Test
    fun `16 payment history query preserves stable descending order, filters by status, and isolates tenants`() = runBlocking {
        val tenantA = seedStandardPaymentTenant(db, suffix = "16a", orderGrandTotal = 200_000L)
        val tenantB = seedStandardPaymentTenant(db, suffix = "16b", orderGrandTotal = 200_000L)

        // Tenant B creates a payment first
        sessionStore.markAuthenticated(tenantB.businessId, tenantB.ownerId, UserRole.OWNER, tenantB.ownerSessionId)
        repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-b-16",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-b-16",
                        paymentMethodId = tenantB.cashMethodId,
                        financialAccountId = tenantB.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = tenantB.customerId,
                        receivedAmount = 25_000L,
                        allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(tenantB.orderId, 25_000L)))
                    )
                )
            )
        ) as PaymentMutationResult.Success

        // Tenant A creates 3 payments at increasing timestamps (2 confirmed cash, 1 pending transfer)
        sessionStore.markAuthenticated(tenantA.businessId, tenantA.ownerId, UserRole.OWNER, tenantA.ownerSessionId)
        clockMillis.set(DEFAULT_TIME_MS + 10_000L)
        val p1 = (repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-a-1",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-a-1",
                        paymentMethodId = tenantA.cashMethodId,
                        financialAccountId = tenantA.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = tenantA.customerId,
                        receivedAmount = 10_000L,
                        allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(tenantA.orderId, 10_000L)))
                    )
                )
            )
        ) as PaymentMutationResult.Success).data.payments.single().id

        clockMillis.set(DEFAULT_TIME_MS + 20_000L)
        val p2 = (repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-a-2",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-a-2",
                        paymentMethodId = tenantA.transferMethodId,
                        financialAccountId = tenantA.bankAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = tenantA.customerId,
                        receivedAmount = 20_000L
                    )
                )
            )
        ) as PaymentMutationResult.Success).data.payments.single().id

        clockMillis.set(DEFAULT_TIME_MS + 30_000L)
        val p3 = (repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-a-3",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-a-3",
                        paymentMethodId = tenantA.cashMethodId,
                        financialAccountId = tenantA.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = tenantA.customerId,
                        receivedAmount = 30_000L,
                        allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(tenantA.orderId, 30_000L)))
                    )
                )
            )
        ) as PaymentMutationResult.Success).data.payments.single().id

        // Paginated all: p3, p2 then p1
        val page1 = repo.getPaymentHistory(PaymentHistoryQuery(limit = 2, offset = 0)) as PaymentReadResult.Success
        assertEquals(3, page1.data.totalCount)
        assertEquals(listOf(p3, p2), page1.data.items.map { it.id })
        assertTrue(page1.data.items.all { it.businessId == tenantA.businessId })

        val page2 = repo.getPaymentHistory(PaymentHistoryQuery(limit = 2, offset = 2)) as PaymentReadResult.Success
        assertEquals(listOf(p1), page2.data.items.map { it.id })

        // Status filter PENDING
        val pendingOnly = repo.getPaymentHistory(
            PaymentHistoryQuery(statusFilter = PaymentRecordStatus.PENDING)
        ) as PaymentReadResult.Success
        assertEquals(1, pendingOnly.data.totalCount)
        assertEquals(listOf(p2), pendingOnly.data.items.map { it.id })

        // Owner account balances include seeded opening + posted cash delta (+40k), excluding PENDING transfer (+0)
        val balances = (repo.listFinancialAccountsWithBalances() as PaymentReadResult.Success).data
            .associateBy { it.account.accountCode }
        assertEquals(540_000L, balances.getValue("CASH_MAIN").currentBalance)
        assertEquals(1_000_000L, balances.getValue("BANK_BCA").currentBalance)
    }

    @Test
    fun `17 confirmNonCashPayment idempotency fingerprint stays immutable after cross-payer approval or rejection`() = runBlocking {
        val t = seedStandardPaymentTenant(
            db,
            suffix = "17",
            orderGrandTotal = 100_000L,
            secondOrderGrandTotal = 50_000L,
            bankOpeningBalance = 1_000_000L
        )
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        // 1. Create two PENDING non-cash payments paid by customerId (one for approval test, one for rejection test)
        val intakeApprove = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-nc-17a",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-nc-17a",
                        paymentMethodId = t.transferMethodId,
                        financialAccountId = t.bankAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 50_000L
                    )
                )
            )
        ) as PaymentMutationResult.Success
        val paymentApproveId = intakeApprove.data.payments.single().id

        // Confirm with cross-payer order (t.secondOrderId belongs to t.otherCustomerId) -> allocation starts PENDING with approvalReason = null
        val confirmReqApprove = ConfirmNonCashPaymentRequest(
            paymentId = paymentApproveId,
            idempotencyKey = "idem-confirm-17a",
            allocations = PaymentAllocationsInput(
                orderAllocations = listOf(OrderAllocationInput(t.secondOrderId, 50_000L))
            ),
            ownerApprovalReasonForCrossPayer = null
        )
        val firstConfirm = repo.confirmNonCashPayment(confirmReqApprove) as PaymentMutationResult.Success
        assertFalse(firstConfirm.replayed)
        assertEquals(SettlementStatus.OPEN, firstConfirm.data.settlementStatus)
        val crossAlloc = firstConfirm.data.payments.single().orderAllocations.single()
        assertTrue(crossAlloc.approvalRequired)
        assertEquals(OrderAllocationStatus.PENDING, crossAlloc.allocationStatus)
        assertNull(crossAlloc.approvalReason)

        // Verify immutable audit fingerprint was stored with original confirm request payload
        val confirmAudits = db.auditLogDao().listByCorrelationSync(
            t.businessId,
            AuditAction.PAYMENT_CONFIRMED,
            AuditEntityType.PAYMENT,
            "ft-confirm:idem-confirm-17a"
        )
        assertEquals(1, confirmAudits.size)
        val auditEnvelope = AuditPayloadSerializer.parseEnvelope(confirmAudits.single().afterData!!)
        assertEquals(paymentApproveId, auditEnvelope.data["payment_id"])
        assertEquals("idem-confirm-17a", auditEnvelope.data["idempotency_key"])

        // Replay BEFORE approval -> replayed = true
        val replayBeforeApproval = repo.confirmNonCashPayment(confirmReqApprove) as PaymentMutationResult.Success
        assertTrue(replayBeforeApproval.replayed)

        // Owner later approves the cross-payer allocation -> mutates allocation_status = CONFIRMED, approval_reason != null, completes settlement
        val approved = repo.approveOrRejectOrderAllocation(
            ApproveOrRejectOrderAllocationRequest(
                allocationId = crossAlloc.id!!,
                approve = true,
                reason = "Disetujui pemilik untuk keluarga"
            )
        ) as PaymentMutationResult.Success
        assertEquals(SettlementStatus.COMPLETED, approved.data.settlementStatus)
        assertEquals(OrderAllocationStatus.CONFIRMED, approved.data.payments.single().orderAllocations.single().allocationStatus)
        assertEquals("Disetujui pemilik untuk keluarga", approved.data.payments.single().orderAllocations.single().approvalReason)
        assertEquals(PaymentStatus.PAID.name, db.paymentDao().getOrderByIdInBusinessSync(t.businessId, t.secondOrderId)?.paymentStatus)

        // CRITICAL REPLAY CHECK: Replay initial confirmNonCashPayment request AFTER approval mutates allocation!
        val replayAfterApproval = repo.confirmNonCashPayment(confirmReqApprove) as PaymentMutationResult.Success
        assertTrue("Expected replayed=true after cross-payer approval, got $replayAfterApproval", replayAfterApproval.replayed)
        assertEquals(SettlementStatus.COMPLETED, replayAfterApproval.data.settlementStatus)
        assertEquals(OrderAllocationStatus.CONFIRMED, replayAfterApproval.data.payments.single().orderAllocations.single().allocationStatus)

        // Same key with DIFFERENT payload (even guessing the later approvalReason) MUST return IdempotencyConflict
        val conflictWithApprovalReason = repo.confirmNonCashPayment(
            confirmReqApprove.copy(ownerApprovalReasonForCrossPayer = "Disetujui pemilik untuk keluarga")
        )
        assertTrue("Expected IdempotencyConflict, got $conflictWithApprovalReason", conflictWithApprovalReason is PaymentMutationResult.IdempotencyConflict)

        val conflictWithOtherOrder = repo.confirmNonCashPayment(
            confirmReqApprove.copy(
                allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(t.orderId, 50_000L)))
            )
        )
        assertTrue(conflictWithOtherOrder is PaymentMutationResult.IdempotencyConflict)

        // 2. Also verify replay succeeds after Owner REJECTS a cross-payer allocation
        val thirdOrderId = "ord-3-17"
        seedOrder(db, thirdOrderId, t.businessId, t.otherCustomerId, t.ownerId, 40_000L)
        val intakeReject = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-nc-17b",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-nc-17b",
                        paymentMethodId = t.qrisMethodId,
                        financialAccountId = t.bankAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 40_000L
                    )
                )
            )
        ) as PaymentMutationResult.Success
        val paymentRejectId = intakeReject.data.payments.single().id
        val confirmReqReject = ConfirmNonCashPaymentRequest(
            paymentId = paymentRejectId,
            idempotencyKey = "idem-confirm-17b",
            allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(thirdOrderId, 40_000L))),
            ownerApprovalReasonForCrossPayer = null
        )
        val confirmForReject = repo.confirmNonCashPayment(confirmReqReject) as PaymentMutationResult.Success
        val allocToRejectId = confirmForReject.data.payments.single().orderAllocations.single().id!!
        val rejectedAlloc = repo.approveOrRejectOrderAllocation(
            ApproveOrRejectOrderAllocationRequest(
                allocationId = allocToRejectId,
                approve = false,
                reason = "Salah nomor order"
            )
        ) as PaymentMutationResult.Success
        assertEquals(OrderAllocationStatus.REJECTED, rejectedAlloc.data.payments.single().orderAllocations.single().allocationStatus)

        val replayAfterReject = repo.confirmNonCashPayment(confirmReqReject) as PaymentMutationResult.Success
        assertTrue(replayAfterReject.replayed)
        assertEquals(OrderAllocationStatus.REJECTED, replayAfterReject.data.payments.single().orderAllocations.single().allocationStatus)

        // Exact D7 / D8 / D4 / balance counts preserved across all replays
        assertEquals(2, queryTableCountForBusiness(db, "financial_transactions", t.businessId))
        assertEquals(2, queryTableCountForBusiness(db, "account_transactions", t.businessId))
        assertEquals(2, queryTableCountForBusiness(db, "payment_order_allocations", t.businessId))
        assertEquals(90_000L, db.financialAccountDao().computePostedLedgerDeltaSync(t.businessId, t.bankAccountId))
    }

    @Test
    fun `18 constraint race recovery verifies auth lease, tenant, permission, and genuine duplicate replay`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "18", orderGrandTotal = 100_000L)
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        // A. Invalidated lease (CLEARED) + SQLiteConstraintException -> AuthorizationFailure (not LifecycleRejected / Success)
        val clearedConstraintRepo = createRepository(
            failureHook = PaymentWriteFailureInjectionHook { checkpoint ->
                if (checkpoint == PaymentWriteCheckpoint.AFTER_PAYMENT_CONFIRM) {
                    sessionStore.clear()
                    throw SQLiteConstraintException("Simulated constraint conflict after clear")
                }
            }
        )
        val clearedCreate = clearedConstraintRepo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-race-clear-18",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-race-clear-18",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 25_000L,
                        allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(t.orderId, 25_000L)))
                    )
                )
            )
        )
        assertTrue("Expected AuthorizationFailure, got $clearedCreate", clearedCreate is PaymentMutationResult.AuthorizationFailure)
        assertEquals(PaymentAuthFailureReason.UNAUTHENTICATED_SESSION, (clearedCreate as PaymentMutationResult.AuthorizationFailure).reason)
        assertEquals(0, queryTableCountForBusiness(db, "payment_settlements", t.businessId))
        assertEquals(0, queryTableCountForBusiness(db, "financial_transactions", t.businessId))

        // B. Invalidated lease (REPLACED) + SQLiteConstraintException on confirmNonCashPayment -> AuthorizationFailure
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)
        val pendingIntake = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-nc-race-18",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-nc-race-18",
                        paymentMethodId = t.transferMethodId,
                        financialAccountId = t.bankAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 30_000L
                    )
                )
            )
        ) as PaymentMutationResult.Success
        val pendingPaymentId = pendingIntake.data.payments.single().id

        val secondSessionId = "sess-owner-18b"
        seedSession(db, secondSessionId, t.businessId, t.ownerId)
        val replacedConstraintRepo = createRepository(
            failureHook = PaymentWriteFailureInjectionHook { checkpoint ->
                if (checkpoint == PaymentWriteCheckpoint.AFTER_D7_INSERT) {
                    sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, secondSessionId)
                    throw SQLiteConstraintException("Simulated constraint conflict after replace")
                }
            }
        )
        val replacedConfirm = replacedConstraintRepo.confirmNonCashPayment(
            ConfirmNonCashPaymentRequest(
                paymentId = pendingPaymentId,
                idempotencyKey = "idem-confirm-race-18",
                allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(t.orderId, 30_000L)))
            )
        )
        assertTrue("Expected AuthorizationFailure, got $replacedConfirm", replacedConfirm is PaymentMutationResult.AuthorizationFailure)
        assertEquals(PaymentAuthFailureReason.INVALID_SESSION, (replacedConfirm as PaymentMutationResult.AuthorizationFailure).reason)
        assertEquals("PENDING", db.paymentDao().getByIdInBusinessSync(t.businessId, pendingPaymentId)?.paymentStatus)
        assertEquals(0, queryTableCountForBusiness(db, "financial_transactions", t.businessId))

        // C. Valid lease + SQLiteConstraintException with NO duplicate -> LifecycleRejected
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, secondSessionId)
        val validConstraintNoDupRepo = createRepository(
            failureHook = PaymentWriteFailureInjectionHook { checkpoint ->
                if (checkpoint == PaymentWriteCheckpoint.AFTER_D7_INSERT) {
                    throw SQLiteConstraintException("Simulated non-idempotency constraint violation")
                }
            }
        )
        val lifecycleRejected = validConstraintNoDupRepo.confirmNonCashPayment(
            ConfirmNonCashPaymentRequest(
                paymentId = pendingPaymentId,
                idempotencyKey = "idem-confirm-nodup-18",
                allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(t.orderId, 30_000L)))
            )
        )
        assertTrue("Expected LifecycleRejected, got $lifecycleRejected", lifecycleRejected is PaymentMutationResult.LifecycleRejected)
        assertEquals(0, queryTableCountForBusiness(db, "financial_transactions", t.businessId))

        // D. Direct constraint-race recovery with a GENUINE committed duplicate in DB
        val confirmReq = ConfirmNonCashPaymentRequest(
            paymentId = pendingPaymentId,
            idempotencyKey = "idem-confirm-valid-race-18",
            allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(t.orderId, 30_000L)))
        )
        val committed = repo.confirmNonCashPayment(confirmReq) as PaymentMutationResult.Success
        assertFalse(committed.replayed)

        val confirmHash = PaymentCanonicalPayloadHasher().hashConfirmNonCash(
            businessId = t.businessId,
            paymentId = pendingPaymentId,
            allocations = PaymentInputValidator.validateAllocations(confirmReq.allocations).first!!.toCanonical(),
            ownerApprovalReasonForCrossPayer = null
        )
        val raceHandler: (com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAuthorizationActor) -> PaymentMutationResult<com.nizamkhadijah.laundrymanagement.domain.payment.PaymentSettlementDetail>? =
            { actor ->
                repo.resolveConfirmRaceSync(
                    businessId = actor.businessId,
                    paymentId = pendingPaymentId,
                    confirmKey = confirmReq.idempotencyKey,
                    scopedFtKey = "ft-confirm:${confirmReq.idempotencyKey}",
                    incomingConfirmHash = confirmHash
                )
            }

        // D1. Valid lease + authorized -> returns Success(replayed = true)
        val validLease = sessionStore.acquireMutationLease()!!
        try {
            val validRaceResult = repo.resolvePostConstraintRace(
                lease = validLease,
                requestedBusinessId = t.businessId,
                policy = PaymentAccessPolicy.OWNER_ONLY,
                handler = raceHandler
            )
            assertTrue("Expected Success(replayed=true), got $validRaceResult", validRaceResult is PaymentMutationResult.Success)
            assertTrue((validRaceResult as PaymentMutationResult.Success).replayed)
        } finally {
            validLease.close()
        }

        // D2. Invalidated lease (REPLACED) with genuine duplicate -> MUST return AuthorizationFailure (NOT Success)
        val staleReplacedLease = sessionStore.acquireMutationLease()!!
        try {
            sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)
            val rejectedRace = repo.resolvePostConstraintRace(
                lease = staleReplacedLease,
                requestedBusinessId = t.businessId,
                policy = PaymentAccessPolicy.OWNER_ONLY,
                handler = raceHandler
            )
            assertTrue("Expected AuthorizationFailure, got $rejectedRace", rejectedRace is PaymentMutationResult.AuthorizationFailure)
            assertEquals(PaymentAuthFailureReason.INVALID_SESSION, (rejectedRace as PaymentMutationResult.AuthorizationFailure).reason)
        } finally {
            staleReplacedLease.close()
        }

        // D3. Invalidated lease (CLEARED) with genuine duplicate -> MUST return AuthorizationFailure (NOT Success)
        val staleClearedLease = sessionStore.acquireMutationLease()!!
        try {
            sessionStore.clear()
            val clearedRace = repo.resolvePostConstraintRace(
                lease = staleClearedLease,
                requestedBusinessId = t.businessId,
                policy = PaymentAccessPolicy.OWNER_ONLY,
                handler = raceHandler
            )
            assertTrue("Expected AuthorizationFailure, got $clearedRace", clearedRace is PaymentMutationResult.AuthorizationFailure)
            assertEquals(PaymentAuthFailureReason.UNAUTHENTICATED_SESSION, (clearedRace as PaymentMutationResult.AuthorizationFailure).reason)
        } finally {
            staleClearedLease.close()
        }

        // D4. Tenant mismatch and permission revocation inside constraint recovery are rejected
        sessionStore.markAuthenticated(t.businessId, t.cashierUserId, UserRole.EMPLOYEE, t.cashierSessionId)
        val tenantMismatchLease = sessionStore.acquireMutationLease()!!
        try {
            val mismatchResult = repo.resolvePostConstraintRace(
                lease = tenantMismatchLease,
                requestedBusinessId = "biz-foreign-18",
                policy = PaymentAccessPolicy.RECEIVE_PAYMENT,
                handler = raceHandler
            )
            assertTrue(mismatchResult is PaymentMutationResult.AuthorizationFailure)
            assertEquals(PaymentAuthFailureReason.TENANT_MISMATCH, (mismatchResult as PaymentMutationResult.AuthorizationFailure).reason)
        } finally {
            tenantMismatchLease.close()
        }

        updatePermissionAllowed(db, t.businessId, t.cashierUserId, PermissionCode.PAYMENT_RECEIVE, isAllowed = 0)
        val revokedPermLease = sessionStore.acquireMutationLease()!!
        try {
            val revokedResult = repo.resolvePostConstraintRace(
                lease = revokedPermLease,
                requestedBusinessId = t.businessId,
                policy = PaymentAccessPolicy.RECEIVE_PAYMENT,
                handler = raceHandler
            )
            assertTrue(revokedResult is PaymentMutationResult.AuthorizationFailure)
            assertEquals(PaymentAuthFailureReason.PERMISSION_REVOKED, (revokedResult as PaymentMutationResult.AuthorizationFailure).reason)
        } finally {
            revokedPermLease.close()
        }

        assertEquals(1, queryTableCountForBusiness(db, "financial_transactions", t.businessId))
        assertEquals(1, queryTableCountForBusiness(db, "account_transactions", t.businessId))
    }

    @Test
    fun `19 employee response allowlist redaction across creation, addPaymentToSettlement, and cross-actor replay`() = runBlocking {
        val t1 = seedStandardPaymentTenant(db, suffix = "19", orderGrandTotal = 50_000L, secondOrderGrandTotal = 40_000L)

        // 1. Employee creates settlement with order + deposit + credit allocations -> strict allowlist projection
        sessionStore.markAuthenticated(t1.businessId, t1.cashierUserId, UserRole.EMPLOYEE, t1.cashierSessionId)
        val empRequest = CreateSettlementWithPaymentsRequest(
            settlementIdempotencyKey = "stl-emp-min",
            notes = "Pembayaran kasir",
            components = listOf(
                CreatePaymentComponentInput(
                    idempotencyKey = "pay-emp-min",
                    paymentMethodId = t1.cashMethodId,
                    financialAccountId = t1.cashAccountId,
                    payerType = PaymentPayerType.CUSTOMER,
                    payerCustomerId = t1.customerId,
                    receivedAmount = 85_000L,
                    changeAmount = 5_000L,
                    referenceNumber = "CASH-REF-01",
                    notes = "Komponen tunai",
                    allocations = PaymentAllocationsInput(
                        orderAllocations = listOf(OrderAllocationInput(t1.orderId, 50_000L)),
                        depositAllocations = listOf(DepositAllocationInput(t1.depositId, 20_000L)),
                        creditAllocations = listOf(CreditAllocationInput(t1.creditId, 10_000L))
                    )
                )
            )
        )
        val empResult = repo.createSettlementWithPayments(empRequest)
        assertTrue("Expected Success, got $empResult", empResult is PaymentMutationResult.Success)
        val empData = (empResult as PaymentMutationResult.Success).data
        assertFalse(empResult.replayed)
        assertEmployeeRedaction(empData)
        val empPay = empData.payments.single()
        assertEquals("Tunai", empPay.paymentMethodLabel)
        assertEquals("CASH-REF-01", empPay.referenceNumber)
        assertEquals(85_000L, empPay.receivedAmount)
        assertEquals(5_000L, empPay.changeAmount)
        assertEquals(80_000L, empPay.netReceivedAmount)
        assertEquals(clockMillis.get(), empPay.receivedAt)
        assertEquals(50_000L, empPay.orderAllocations.single().allocatedAmount)
        assertEquals("ORD-${t1.orderId.take(10)}", empPay.orderAllocations.single().orderNumber)
        assertEquals(20_000L, empPay.depositAllocations.single().allocatedAmount)
        assertEquals("DEP-19", empPay.depositAllocations.single().depositNumber)
        assertEquals(10_000L, empPay.creditAllocations.single().allocatedAmount)
        assertEquals("CRD-19", empPay.creditAllocations.single().creditNumber)
        val empProj = empData.employeeProjection!!
        assertEquals(empData.id, empProj.id)
        assertEquals(empData.settlementNumber, empProj.settlementNumber)
        assertEquals(empPay.id, empProj.payments.single().id)
        assertEquals("Tunai", empProj.payments.single().paymentMethodLabel)
        assertEquals("ORD-${t1.orderId.take(10)}", empProj.payments.single().orderAllocations.single().orderNumber)
        assertEquals("DEP-19", empProj.payments.single().depositAllocations.single().depositNumber)
        assertEquals("CRD-19", empProj.payments.single().creditAllocations.single().creditNumber)

        // 2. Employee replay of own settlement remains strictly redacted
        val empReplay = repo.createSettlementWithPayments(empRequest) as PaymentMutationResult.Success
        assertTrue(empReplay.replayed)
        assertEmployeeRedaction(empReplay.data)

        // 3. Owner replay of employee-created settlement receives full unredacted detail
        sessionStore.markAuthenticated(t1.businessId, t1.ownerId, UserRole.OWNER, t1.ownerSessionId)
        val ownerReplayOfEmp = repo.createSettlementWithPayments(empRequest) as PaymentMutationResult.Success
        assertTrue(ownerReplayOfEmp.replayed)
        assertOwnerFullDetail(ownerReplayOfEmp.data, expectedAccountId = t1.cashAccountId, expectedBalanceAfter = 580_000L)
        assertEquals(t1.cashierUserId, ownerReplayOfEmp.data.completedByUserId)

        // 4. Owner creates settlement -> receives full detail; Employee replay of OWNER settlement MUST be redacted
        val ownerRequest = CreateSettlementWithPaymentsRequest(
            settlementIdempotencyKey = "stl-owner-full",
            components = listOf(
                CreatePaymentComponentInput(
                    idempotencyKey = "pay-owner-full",
                    paymentMethodId = t1.cashMethodId,
                    financialAccountId = t1.cashAccountId,
                    payerType = PaymentPayerType.CUSTOMER,
                    payerCustomerId = t1.customerId,
                    receivedAmount = 40_000L,
                    allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(t1.secondOrderId, 40_000L)))
                )
            )
        )
        val ownerResult = repo.createSettlementWithPayments(ownerRequest) as PaymentMutationResult.Success
        assertFalse(ownerResult.replayed)
        assertOwnerFullDetail(ownerResult.data, expectedAccountId = t1.cashAccountId, expectedBalanceAfter = 620_000L)

        sessionStore.markAuthenticated(t1.businessId, t1.cashierUserId, UserRole.EMPLOYEE, t1.cashierSessionId)
        val empReplayOfOwner = repo.createSettlementWithPayments(ownerRequest) as PaymentMutationResult.Success
        assertTrue(empReplayOfOwner.replayed)
        assertEmployeeRedaction(empReplayOfOwner.data)

        // 5. addPaymentToSettlement: Employee intake & replay redacted; Owner replay full; Employee replay of Owner component redacted
        val thirdOrderId = "ord-3-19"
        seedOrder(db, thirdOrderId, t1.businessId, t1.customerId, t1.ownerId, grandTotal = 60_000L)
        sessionStore.markAuthenticated(t1.businessId, t1.ownerId, UserRole.OWNER, t1.ownerSessionId)
        val openSettlement = (repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-open-add-19",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-open-qris-19",
                        paymentMethodId = t1.qrisMethodId,
                        financialAccountId = t1.bankAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t1.customerId,
                        receivedAmount = 25_000L,
                        referenceNumber = "QRIS-19"
                    )
                )
            )
        ) as PaymentMutationResult.Success).data

        sessionStore.markAuthenticated(t1.businessId, t1.cashierUserId, UserRole.EMPLOYEE, t1.cashierSessionId)
        val empAddRequest = AddPaymentToSettlementRequest(
            settlementId = openSettlement.id,
            component = CreatePaymentComponentInput(
                idempotencyKey = "pay-add-emp-19",
                paymentMethodId = t1.cashMethodId,
                financialAccountId = t1.cashAccountId,
                payerType = PaymentPayerType.CUSTOMER,
                payerCustomerId = t1.customerId,
                receivedAmount = 30_000L,
                allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(thirdOrderId, 30_000L)))
            )
        )
        val empAddResult = repo.addPaymentToSettlement(empAddRequest) as PaymentMutationResult.Success
        assertFalse(empAddResult.replayed)
        assertEquals(2, empAddResult.data.payments.size)
        assertEmployeeRedaction(empAddResult.data)

        val empAddReplay = repo.addPaymentToSettlement(empAddRequest) as PaymentMutationResult.Success
        assertTrue(empAddReplay.replayed)
        assertEmployeeRedaction(empAddReplay.data)

        sessionStore.markAuthenticated(t1.businessId, t1.ownerId, UserRole.OWNER, t1.ownerSessionId)
        val ownerAddReplay = repo.addPaymentToSettlement(empAddRequest) as PaymentMutationResult.Success
        assertTrue(ownerAddReplay.replayed)
        assertEquals(t1.cashAccountId, ownerAddReplay.data.payments[1].financialAccountId)
        assertNotNull(ownerAddReplay.data.payments[1].financialTransaction)
        assertEquals(650_000L, ownerAddReplay.data.payments[1].accountTransaction?.balanceAfter)

        val ownerAddRequest = AddPaymentToSettlementRequest(
            settlementId = openSettlement.id,
            component = CreatePaymentComponentInput(
                idempotencyKey = "pay-add-owner-19",
                paymentMethodId = t1.cashMethodId,
                financialAccountId = t1.cashAccountId,
                payerType = PaymentPayerType.CUSTOMER,
                payerCustomerId = t1.customerId,
                receivedAmount = 30_000L,
                allocations = PaymentAllocationsInput(orderAllocations = listOf(OrderAllocationInput(thirdOrderId, 30_000L)))
            )
        )
        val ownerAddResult = repo.addPaymentToSettlement(ownerAddRequest) as PaymentMutationResult.Success
        assertEquals(3, ownerAddResult.data.payments.size)
        assertEquals(680_000L, ownerAddResult.data.payments[2].accountTransaction?.balanceAfter)

        sessionStore.markAuthenticated(t1.businessId, t1.cashierUserId, UserRole.EMPLOYEE, t1.cashierSessionId)
        val empReplayOwnerAdd = repo.addPaymentToSettlement(ownerAddRequest) as PaymentMutationResult.Success
        assertTrue(empReplayOwnerAdd.replayed)
        assertEmployeeRedaction(empReplayOwnerAdd.data)
    }

    private data class QueryGate(
        val sqlTableFragment: String,
        val entered: CountDownLatch = CountDownLatch(1),
        val release: CountDownLatch = CountDownLatch(1)
    )

    @Test
    fun `20 deterministic flow tenant and session isolation for payment methods and financial accounts`() = runBlocking {
        val activeGate = AtomicReference<QueryGate?>(null)
        val gatedDb = openInMemoryDb(
            context = context,
            queryCallback = RoomDatabase.QueryCallback { sqlQuery, _ ->
                val gate = activeGate.get() ?: return@QueryCallback
                if (sqlQuery.contains(gate.sqlTableFragment, ignoreCase = true) &&
                    sqlQuery.contains("WHERE business_id", ignoreCase = true) &&
                    activeGate.compareAndSet(gate, null)
                ) {
                    gate.entered.countDown()
                    check(gate.release.await(5, TimeUnit.SECONDS)) {
                        "Timed out waiting for QueryGate release on ${gate.sqlTableFragment}"
                    }
                }
            }
        )
        try {
            val gatedRepo = createRepository(targetDb = gatedDb)
            val t1 = seedStandardPaymentTenant(gatedDb, suffix = "flow1")
            val t2 = seedStandardPaymentTenant(gatedDb, suffix = "flow2")

            runDeterministicFlowIsolationChecks(
                flowFactory = { gatedRepo.observeActivePaymentMethods() },
                sqlTableFragment = "FROM payment_methods",
                extractBusinessIds = { list -> list.map { it.businessId } },
                triggerTenantChange = { idx ->
                    gatedDb.runInTransaction {
                        seedPaymentMethod(
                            db = gatedDb,
                            methodId = "pm-dyn-$idx",
                            businessId = t1.businessId,
                            methodCode = "EWALLET_$idx",
                            methodName = "E-Wallet $idx",
                            methodType = "EWALLET",
                            requiresManualConfirmation = 1,
                            defaultAccountId = t1.bankAccountId
                        )
                    }
                },
                gatedDb = gatedDb,
                activeGate = activeGate,
                t1 = t1,
                t2 = t2
            )

            runDeterministicFlowIsolationChecks(
                flowFactory = { gatedRepo.observeActivePaymentAccounts() },
                sqlTableFragment = "FROM financial_accounts",
                extractBusinessIds = { list -> list.map { it.businessId } },
                triggerTenantChange = { idx ->
                    gatedDb.runInTransaction {
                        seedFinancialAccount(
                            db = gatedDb,
                            accountId = "acc-dyn-$idx",
                            businessId = t1.businessId,
                            accountCode = "ACC_$idx",
                            accountName = "Rekening $idx",
                            accountType = "EWALLET",
                            openingBalance = 0L
                        )
                    }
                },
                gatedDb = gatedDb,
                activeGate = activeGate,
                t1 = t1,
                t2 = t2
            )
        } finally {
            activeGate.getAndSet(null)?.release?.countDown()
            gatedDb.close()
        }
    }

    private suspend fun <T> runDeterministicFlowIsolationChecks(
        flowFactory: () -> kotlinx.coroutines.flow.Flow<PaymentReadResult<List<T>>>,
        sqlTableFragment: String,
        extractBusinessIds: (List<T>) -> List<String>,
        triggerTenantChange: (Int) -> Unit,
        gatedDb: AppDatabase,
        activeGate: AtomicReference<QueryGate?>,
        t1: PaymentTestFixture.PaymentTenantSeed,
        t2: PaymentTestFixture.PaymentTenantSeed
    ) = kotlinx.coroutines.coroutineScope {
        // 1. Active Tenant A receives Tenant A items only
        // 2. Delayed Tenant A query finishes AFTER switch to Tenant B -> discarded, TENANT_MISMATCH emitted, flow terminates
        sessionStore.markAuthenticated(t1.businessId, t1.cashierUserId, UserRole.EMPLOYEE, t1.cashierSessionId)
        val tenantSwitchChannel = Channel<PaymentReadResult<List<T>>>(Channel.UNLIMITED)
        val tenantSwitchJob = launch(Dispatchers.IO) {
            flowFactory().collect { tenantSwitchChannel.send(it) }
        }
        val initialA = withTimeout(5_000L) { tenantSwitchChannel.receive() }
        assertTrue("Expected initial Success, got $initialA", initialA is PaymentReadResult.Success)
        val initialAIds = extractBusinessIds((initialA as PaymentReadResult.Success).data)
        assertTrue(initialAIds.isNotEmpty() && initialAIds.all { it == t1.businessId })

        val gateSwitchTenant = QueryGate(sqlTableFragment)
        activeGate.set(gateSwitchTenant)
        try {
            triggerTenantChange(1)
            assertTrue(gateSwitchTenant.entered.await(5, TimeUnit.SECONDS))
            sessionStore.markAuthenticated(t2.businessId, t2.ownerId, UserRole.OWNER, t2.ownerSessionId)
        } finally {
            gateSwitchTenant.release.countDown()
            activeGate.compareAndSet(gateSwitchTenant, null)
        }
        val afterTenantSwitch = withTimeout(5_000L) { tenantSwitchChannel.receive() }
        assertTrue("Expected TENANT_MISMATCH, got $afterTenantSwitch", afterTenantSwitch is PaymentReadResult.AuthorizationFailure)
        assertEquals(PaymentAuthFailureReason.TENANT_MISMATCH, (afterTenantSwitch as PaymentReadResult.AuthorizationFailure).reason)
        withTimeout(5_000L) { tenantSwitchJob.join() }
        assertTrue("No delayed Tenant A data may remain in channel", tenantSwitchChannel.tryReceive().isFailure)

        // 3. Delayed Tenant A query finishes AFTER session clear -> discarded, UNAUTHENTICATED_SESSION emitted, flow terminates
        sessionStore.markAuthenticated(t1.businessId, t1.cashierUserId, UserRole.EMPLOYEE, t1.cashierSessionId)
        val clearChannel = Channel<PaymentReadResult<List<T>>>(Channel.UNLIMITED)
        val clearJob = launch(Dispatchers.IO) {
            flowFactory().collect { clearChannel.send(it) }
        }
        assertTrue(withTimeout(5_000L) { clearChannel.receive() } is PaymentReadResult.Success)

        val gateClear = QueryGate(sqlTableFragment)
        activeGate.set(gateClear)
        try {
            triggerTenantChange(2)
            assertTrue(gateClear.entered.await(5, TimeUnit.SECONDS))
            sessionStore.clear()
        } finally {
            gateClear.release.countDown()
            activeGate.compareAndSet(gateClear, null)
        }
        val afterClear = withTimeout(5_000L) { clearChannel.receive() }
        assertTrue("Expected UNAUTHENTICATED_SESSION, got $afterClear", afterClear is PaymentReadResult.AuthorizationFailure)
        assertEquals(PaymentAuthFailureReason.UNAUTHENTICATED_SESSION, (afterClear as PaymentReadResult.AuthorizationFailure).reason)
        withTimeout(5_000L) { clearJob.join() }
        assertTrue(clearChannel.tryReceive().isFailure)

        // 4a. Delayed Tenant A query finishes AFTER user switch within SAME tenant -> INVALID_SESSION, flow terminates
        sessionStore.markAuthenticated(t1.businessId, t1.cashierUserId, UserRole.EMPLOYEE, t1.cashierSessionId)
        val sameTenantUserChannel = Channel<PaymentReadResult<List<T>>>(Channel.UNLIMITED)
        val sameTenantUserJob = launch(Dispatchers.IO) {
            flowFactory().collect { sameTenantUserChannel.send(it) }
        }
        assertTrue(withTimeout(5_000L) { sameTenantUserChannel.receive() } is PaymentReadResult.Success)

        val gateUserSwitch = QueryGate(sqlTableFragment)
        activeGate.set(gateUserSwitch)
        try {
            triggerTenantChange(3)
            assertTrue(gateUserSwitch.entered.await(5, TimeUnit.SECONDS))
            sessionStore.markAuthenticated(t1.businessId, t1.ownerId, UserRole.OWNER, t1.ownerSessionId)
        } finally {
            gateUserSwitch.release.countDown()
            activeGate.compareAndSet(gateUserSwitch, null)
        }
        val afterUserSwitch = withTimeout(5_000L) { sameTenantUserChannel.receive() }
        assertTrue("Expected INVALID_SESSION, got $afterUserSwitch", afterUserSwitch is PaymentReadResult.AuthorizationFailure)
        assertEquals(PaymentAuthFailureReason.INVALID_SESSION, (afterUserSwitch as PaymentReadResult.AuthorizationFailure).reason)
        withTimeout(5_000L) { sameTenantUserJob.join() }
        assertTrue(sameTenantUserChannel.tryReceive().isFailure)

        // 4b. Delayed Tenant A query finishes AFTER sessionId rotation for SAME user & tenant -> INVALID_SESSION, flow terminates
        val rotatedCashierSessionId = "sess-cashier-rot-${t1.businessId}-$sqlTableFragment"
        seedSession(gatedDb, rotatedCashierSessionId, t1.businessId, t1.cashierUserId)
        sessionStore.markAuthenticated(t1.businessId, t1.cashierUserId, UserRole.EMPLOYEE, t1.cashierSessionId)
        val rotatedSessChannel = Channel<PaymentReadResult<List<T>>>(Channel.UNLIMITED)
        val rotatedSessJob = launch(Dispatchers.IO) {
            flowFactory().collect { rotatedSessChannel.send(it) }
        }
        assertTrue(withTimeout(5_000L) { rotatedSessChannel.receive() } is PaymentReadResult.Success)

        val gateSessionRotate = QueryGate(sqlTableFragment)
        activeGate.set(gateSessionRotate)
        try {
            triggerTenantChange(4)
            assertTrue(gateSessionRotate.entered.await(5, TimeUnit.SECONDS))
            sessionStore.markAuthenticated(t1.businessId, t1.cashierUserId, UserRole.EMPLOYEE, rotatedCashierSessionId)
        } finally {
            gateSessionRotate.release.countDown()
            activeGate.compareAndSet(gateSessionRotate, null)
        }
        val afterSessionRotate = withTimeout(5_000L) { rotatedSessChannel.receive() }
        assertTrue("Expected INVALID_SESSION, got $afterSessionRotate", afterSessionRotate is PaymentReadResult.AuthorizationFailure)
        assertEquals(PaymentAuthFailureReason.INVALID_SESSION, (afterSessionRotate as PaymentReadResult.AuthorizationFailure).reason)
        withTimeout(5_000L) { rotatedSessJob.join() }
        assertTrue(rotatedSessChannel.tryReceive().isFailure)

        // 5. User deactivated while Flow is active -> rejected with INACTIVE_USER and terminates
        sessionStore.markAuthenticated(t1.businessId, t1.cashierUserId, UserRole.EMPLOYEE, rotatedCashierSessionId)
        val inactiveChannel = Channel<PaymentReadResult<List<T>>>(Channel.UNLIMITED)
        val inactiveJob = launch(Dispatchers.IO) {
            flowFactory().collect { inactiveChannel.send(it) }
        }
        assertTrue(withTimeout(5_000L) { inactiveChannel.receive() } is PaymentReadResult.Success)
        gatedDb.openHelper.writableDatabase.execSQL(
            "UPDATE users SET status = 'INACTIVE' WHERE business_id = ? AND id = ?",
            arrayOf<Any?>(t1.businessId, t1.cashierUserId)
        )
        triggerTenantChange(5)
        val afterDeactivate = withTimeout(5_000L) { inactiveChannel.receive() }
        assertTrue("Expected INACTIVE_USER, got $afterDeactivate", afterDeactivate is PaymentReadResult.AuthorizationFailure)
        assertEquals(PaymentAuthFailureReason.INACTIVE_USER, (afterDeactivate as PaymentReadResult.AuthorizationFailure).reason)
        withTimeout(5_000L) { inactiveJob.join() }
        assertTrue(inactiveChannel.tryReceive().isFailure)
        gatedDb.openHelper.writableDatabase.execSQL(
            "UPDATE users SET status = 'ACTIVE' WHERE business_id = ? AND id = ?",
            arrayOf<Any?>(t1.businessId, t1.cashierUserId)
        )

        // 6. PAYMENT_RECEIVE revoked while Flow is active -> rejected with PERMISSION_REVOKED and terminates
        sessionStore.markAuthenticated(t1.businessId, t1.cashierUserId, UserRole.EMPLOYEE, rotatedCashierSessionId)
        val revokedPermChannel = Channel<PaymentReadResult<List<T>>>(Channel.UNLIMITED)
        val revokedPermJob = launch(Dispatchers.IO) {
            flowFactory().collect { revokedPermChannel.send(it) }
        }
        assertTrue(withTimeout(5_000L) { revokedPermChannel.receive() } is PaymentReadResult.Success)
        updatePermissionAllowed(gatedDb, t1.businessId, t1.cashierUserId, PermissionCode.PAYMENT_RECEIVE, isAllowed = 0)
        triggerTenantChange(6)
        val afterPermRevoke = withTimeout(5_000L) { revokedPermChannel.receive() }
        assertTrue("Expected PERMISSION_REVOKED, got $afterPermRevoke", afterPermRevoke is PaymentReadResult.AuthorizationFailure)
        assertEquals(PaymentAuthFailureReason.PERMISSION_REVOKED, (afterPermRevoke as PaymentReadResult.AuthorizationFailure).reason)
        withTimeout(5_000L) { revokedPermJob.join() }
        assertTrue(revokedPermChannel.tryReceive().isFailure)
        updatePermissionAllowed(gatedDb, t1.businessId, t1.cashierUserId, PermissionCode.PAYMENT_RECEIVE, isAllowed = 1)

        // 7. Re-login with valid new session (Tenant B and restored Tenant A) receives only current tenant's data
        sessionStore.markAuthenticated(t2.businessId, t2.ownerId, UserRole.OWNER, t2.ownerSessionId)
        val tenantBResult = withTimeout(5_000L) { flowFactory().first() }
        assertTrue("Expected Tenant B Success, got $tenantBResult", tenantBResult is PaymentReadResult.Success)
        val tenantBIds = extractBusinessIds((tenantBResult as PaymentReadResult.Success).data)
        assertTrue(tenantBIds.isNotEmpty() && tenantBIds.all { it == t2.businessId })

        sessionStore.markAuthenticated(t1.businessId, t1.cashierUserId, UserRole.EMPLOYEE, rotatedCashierSessionId)
        val restoredTenantAResult = withTimeout(5_000L) { flowFactory().first() }
        assertTrue("Expected restored Tenant A Success, got $restoredTenantAResult", restoredTenantAResult is PaymentReadResult.Success)
        val restoredAIds = extractBusinessIds((restoredTenantAResult as PaymentReadResult.Success).data)
        assertTrue(restoredAIds.isNotEmpty() && restoredAIds.all { it == t1.businessId })
    }

    @Test
    fun `21 employee IdempotencyConflict responses redact internal metadata across settlement key, component key, and constraint races`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "21", orderGrandTotal = 120_000L)

        // Seed existing settlement & component as EMPLOYEE
        sessionStore.markAuthenticated(t.businessId, t.cashierUserId, UserRole.EMPLOYEE, t.cashierSessionId)
        val baseReq = CreateSettlementWithPaymentsRequest(
            settlementIdempotencyKey = "stl-conflict-21",
            notes = "Pembayaran awal",
            components = listOf(
                CreatePaymentComponentInput(
                    idempotencyKey = "pay-conflict-21",
                    paymentMethodId = t.transferMethodId,
                    financialAccountId = t.bankAccountId,
                    payerType = PaymentPayerType.CUSTOMER,
                    payerCustomerId = t.customerId,
                    receivedAmount = 40_000L,
                    referenceNumber = "TRF-21"
                )
            )
        )
        val created = repo.createSettlementWithPayments(baseReq) as PaymentMutationResult.Success
        val createdSettlementId = created.data.id
        val createdPaymentId = created.data.payments.single().id

        // 1. Settlement key reused with different payload by EMPLOYEE -> redacted IdempotencyConflict
        val empSettlementConflict = repo.createSettlementWithPayments(
            baseReq.copy(
                components = listOf(baseReq.components.single().copy(receivedAmount = 50_000L))
            )
        )
        assertTrue("Expected IdempotencyConflict, got $empSettlementConflict", empSettlementConflict is PaymentMutationResult.IdempotencyConflict)
        val stlConflict = empSettlementConflict as PaymentMutationResult.IdempotencyConflict
        assertNull(stlConflict.businessId)
        assertNull(stlConflict.idempotencyKey)
        assertNull(stlConflict.existingResourceId)
        assertTrue(stlConflict.message.isNotBlank())

        // Verify OWNER on the exact same settlement conflict retains full internal metadata
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)
        val ownerSettlementConflict = repo.createSettlementWithPayments(
            baseReq.copy(
                components = listOf(baseReq.components.single().copy(receivedAmount = 50_000L))
            )
        ) as PaymentMutationResult.IdempotencyConflict
        assertEquals(t.businessId, ownerSettlementConflict.businessId)
        assertEquals("stl-conflict-21", ownerSettlementConflict.idempotencyKey)
        assertEquals(createdSettlementId, ownerSettlementConflict.existingResourceId)

        // 2. Payment component key reused inside createSettlementWithPayments with different settlement key & payload by EMPLOYEE -> redacted IdempotencyConflict
        sessionStore.markAuthenticated(t.businessId, t.cashierUserId, UserRole.EMPLOYEE, t.cashierSessionId)
        val empComponentInCreateConflict = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-new-21b",
                components = listOf(
                    baseReq.components.single().copy(receivedAmount = 45_000L)
                )
            )
        )
        assertTrue("Expected IdempotencyConflict, got $empComponentInCreateConflict", empComponentInCreateConflict is PaymentMutationResult.IdempotencyConflict)
        val compCreateConflict = empComponentInCreateConflict as PaymentMutationResult.IdempotencyConflict
        assertNull(compCreateConflict.businessId)
        assertNull(compCreateConflict.idempotencyKey)
        assertNull(compCreateConflict.existingResourceId)
        assertTrue(compCreateConflict.message.isNotBlank())

        // 3. Payment component key reused via addPaymentToSettlement with altered payload by EMPLOYEE -> redacted IdempotencyConflict
        val empAddConflict = repo.addPaymentToSettlement(
            AddPaymentToSettlementRequest(
                settlementId = createdSettlementId,
                component = baseReq.components.single().copy(receivedAmount = 55_000L)
            )
        )
        assertTrue("Expected IdempotencyConflict, got $empAddConflict", empAddConflict is PaymentMutationResult.IdempotencyConflict)
        val addConflict = empAddConflict as PaymentMutationResult.IdempotencyConflict
        assertNull(addConflict.businessId)
        assertNull(addConflict.idempotencyKey)
        assertNull(addConflict.existingResourceId)
        assertTrue(addConflict.message.isNotBlank())

        // Verify OWNER still receives full metadata on addPaymentToSettlement conflict
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)
        val ownerAddConflict = repo.addPaymentToSettlement(
            AddPaymentToSettlementRequest(
                settlementId = createdSettlementId,
                component = baseReq.components.single().copy(receivedAmount = 55_000L)
            )
        ) as PaymentMutationResult.IdempotencyConflict
        assertEquals(t.businessId, ownerAddConflict.businessId)
        assertEquals("pay-conflict-21", ownerAddConflict.idempotencyKey)
        assertEquals(createdPaymentId, ownerAddConflict.existingResourceId)

        // 4. Constraint race resulting in conflict MUST redact for EMPLOYEE, retain full detail for OWNER, and obey auth boundaries
        sessionStore.markAuthenticated(t.businessId, t.cashierUserId, UserRole.EMPLOYEE, t.cashierSessionId)
        val conflictingValidatedComp = PaymentInputValidator.validateComponent(
            baseReq.components.single().copy(receivedAmount = 60_000L),
            0
        ).first!!

        val empSettlementRaceLease = sessionStore.acquireMutationLease()!!
        try {
            val empRaceConflict = repo.resolvePostConstraintRace(
                lease = empSettlementRaceLease,
                requestedBusinessId = t.businessId,
                policy = PaymentAccessPolicy.RECEIVE_PAYMENT,
                handler = { actor ->
                    repo.resolveCreateSettlementConstraintRaceSync(
                        actor = actor,
                        settlementKey = "stl-conflict-21",
                        trimmedNotes = "Race",
                        validatedComponents = listOf(conflictingValidatedComp)
                    )
                }
            )
            assertTrue("Expected IdempotencyConflict, got $empRaceConflict", empRaceConflict is PaymentMutationResult.IdempotencyConflict)
            val raceConflict = empRaceConflict as PaymentMutationResult.IdempotencyConflict
            assertNull(raceConflict.businessId)
            assertNull(raceConflict.idempotencyKey)
            assertNull(raceConflict.existingResourceId)
            assertTrue(raceConflict.message.isNotBlank())
        } finally {
            empSettlementRaceLease.close()
        }

        val empComponentRaceLease = sessionStore.acquireMutationLease()!!
        try {
            val empCompRaceConflict = repo.resolvePostConstraintRace(
                lease = empComponentRaceLease,
                requestedBusinessId = t.businessId,
                policy = PaymentAccessPolicy.RECEIVE_PAYMENT,
                handler = { actor ->
                    repo.resolveCreateSettlementConstraintRaceSync(
                        actor = actor,
                        settlementKey = "stl-unseen-race-21",
                        trimmedNotes = null,
                        validatedComponents = listOf(conflictingValidatedComp)
                    )
                }
            ) as PaymentMutationResult.IdempotencyConflict
            assertNull(empCompRaceConflict.businessId)
            assertNull(empCompRaceConflict.idempotencyKey)
            assertNull(empCompRaceConflict.existingResourceId)
            assertTrue(empCompRaceConflict.message.isNotBlank())
        } finally {
            empComponentRaceLease.close()
        }

        val empAddRaceLease = sessionStore.acquireMutationLease()!!
        try {
            val empAddRaceConflict = repo.resolvePostConstraintRace(
                lease = empAddRaceLease,
                requestedBusinessId = t.businessId,
                policy = PaymentAccessPolicy.RECEIVE_PAYMENT,
                handler = { actor ->
                    repo.resolveAddPaymentConstraintRaceSync(
                        actor = actor,
                        targetSettlementId = createdSettlementId,
                        validatedComponent = conflictingValidatedComp
                    )
                }
            ) as PaymentMutationResult.IdempotencyConflict
            assertNull(empAddRaceConflict.businessId)
            assertNull(empAddRaceConflict.idempotencyKey)
            assertNull(empAddRaceConflict.existingResourceId)
            assertTrue(empAddRaceConflict.message.isNotBlank())
        } finally {
            empAddRaceLease.close()
        }

        // OWNER constraint-race recovery retains full metadata
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)
        val ownerRaceLease = sessionStore.acquireMutationLease()!!
        try {
            val ownerRaceConflict = repo.resolvePostConstraintRace(
                lease = ownerRaceLease,
                requestedBusinessId = t.businessId,
                policy = PaymentAccessPolicy.RECEIVE_PAYMENT,
                handler = { actor ->
                    repo.resolveAddPaymentConstraintRaceSync(
                        actor = actor,
                        targetSettlementId = createdSettlementId,
                        validatedComponent = conflictingValidatedComp
                    )
                }
            ) as PaymentMutationResult.IdempotencyConflict
            assertEquals(t.businessId, ownerRaceConflict.businessId)
            assertEquals("pay-conflict-21", ownerRaceConflict.idempotencyKey)
            assertEquals(createdPaymentId, ownerRaceConflict.existingResourceId)
        } finally {
            ownerRaceLease.close()
        }

        // Real SQLiteConstraintException injection on EMPLOYEE mutation rolls back cleanly and honors invalidated lease
        val raceConstraintRepo = createRepository(
            failureHook = PaymentWriteFailureInjectionHook { cp ->
                if (cp == PaymentWriteCheckpoint.AFTER_PAYMENT_INSERT) {
                    throw SQLiteConstraintException("Injected constraint race")
                }
            }
        )
        sessionStore.markAuthenticated(t.businessId, t.cashierUserId, UserRole.EMPLOYEE, t.cashierSessionId)
        val injectedConflict = raceConstraintRepo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-conflict-21",
                components = listOf(baseReq.components.single().copy(idempotencyKey = "pay-new-race-21", receivedAmount = 30_000L))
            )
        )
        assertTrue(injectedConflict is PaymentMutationResult.IdempotencyConflict)
        val injectedConflictObj = injectedConflict as PaymentMutationResult.IdempotencyConflict
        assertNull(injectedConflictObj.businessId)
        assertNull(injectedConflictObj.idempotencyKey)
        assertNull(injectedConflictObj.existingResourceId)

        assertEquals(1, queryTableCountForBusiness(db, "payment_settlements", t.businessId))
        assertEquals(1, queryTableCountForBusiness(db, "payments", t.businessId))
    }

    private data class ObservationGate(
        val entered: CountDownLatch = CountDownLatch(1),
        val release: CountDownLatch = CountDownLatch(1)
    )

    @Test
    fun `22 deterministic flow re-validates authorization immediately before emission across revocation, deactivation, session replacement, and tenant change`() = runBlocking {
        val activeObsGate = AtomicReference<ObservationGate?>(null)
        val hookedRepo = createRepository(
            observationCheckpointHook = PaymentObservationCheckpointHook { checkpoint ->
                if (checkpoint == PaymentObservationCheckpoint.AFTER_MAP_AUTH_CHECK) {
                    val gate = activeObsGate.get()
                    if (gate != null && activeObsGate.compareAndSet(gate, null)) {
                        gate.entered.countDown()
                        check(gate.release.await(5, TimeUnit.SECONDS)) {
                            "Timed out waiting for ObservationGate release"
                        }
                    }
                }
            }
        )
        val t1 = seedStandardPaymentTenant(db, suffix = "22a")
        val t2 = seedStandardPaymentTenant(db, suffix = "22b")

        try {
            runPreEmitWindowChecks(
                flowFactory = { hookedRepo.observeActivePaymentMethods() },
                triggerTenantChange = { idx ->
                    db.runInTransaction {
                        seedPaymentMethod(
                            db = db,
                            methodId = "pm-preemit-$idx",
                            businessId = t1.businessId,
                            methodCode = "EWALLET_PE_$idx",
                            methodName = "PreEmit Wallet $idx",
                            methodType = "EWALLET",
                            requiresManualConfirmation = 1,
                            defaultAccountId = t1.bankAccountId
                        )
                    }
                },
                activeObsGate = activeObsGate,
                t1 = t1,
                t2 = t2,
                suiteTag = "methods"
            )

            runPreEmitWindowChecks(
                flowFactory = { hookedRepo.observeActivePaymentAccounts() },
                triggerTenantChange = { idx ->
                    db.runInTransaction {
                        seedFinancialAccount(
                            db = db,
                            accountId = "acc-preemit-$idx",
                            businessId = t1.businessId,
                            accountCode = "ACC_PE_$idx",
                            accountName = "PreEmit Acc $idx",
                            accountType = "EWALLET",
                            openingBalance = 0L
                        )
                    }
                },
                activeObsGate = activeObsGate,
                t1 = t1,
                t2 = t2,
                suiteTag = "accounts"
            )
        } finally {
            activeObsGate.getAndSet(null)?.release?.countDown()
        }
    }

    private suspend fun <T> runPreEmitWindowChecks(
        flowFactory: () -> kotlinx.coroutines.flow.Flow<PaymentReadResult<List<T>>>,
        triggerTenantChange: (Int) -> Unit,
        activeObsGate: AtomicReference<ObservationGate?>,
        t1: PaymentTestFixture.PaymentTenantSeed,
        t2: PaymentTestFixture.PaymentTenantSeed,
        suiteTag: String
    ) = kotlinx.coroutines.coroutineScope {
        // Case 1: Permission PAYMENT_RECEIVE revoked in DB between map() auth check and transformWhile pre-emit check
        updatePermissionAllowed(db, t1.businessId, t1.cashierUserId, PermissionCode.PAYMENT_RECEIVE, isAllowed = 1)
        sessionStore.markAuthenticated(t1.businessId, t1.cashierUserId, UserRole.EMPLOYEE, t1.cashierSessionId)
        val permChannel = Channel<PaymentReadResult<List<T>>>(Channel.UNLIMITED)
        val permJob = launch(Dispatchers.IO) {
            flowFactory().collect { permChannel.send(it) }
        }
        assertTrue(withTimeout(5_000L) { permChannel.receive() } is PaymentReadResult.Success)

        val permGate = ObservationGate()
        activeObsGate.set(permGate)
        try {
            triggerTenantChange(10)
            assertTrue(permGate.entered.await(5, TimeUnit.SECONDS))
            // Revoke permission AFTER map() authorized & mapped, BEFORE transformWhile emits!
            updatePermissionAllowed(db, t1.businessId, t1.cashierUserId, PermissionCode.PAYMENT_RECEIVE, isAllowed = 0)
        } finally {
            permGate.release.countDown()
            activeObsGate.compareAndSet(permGate, null)
        }
        val afterPermRevoke = withTimeout(5_000L) { permChannel.receive() }
        assertTrue("Expected PERMISSION_REVOKED, got $afterPermRevoke", afterPermRevoke is PaymentReadResult.AuthorizationFailure)
        assertEquals(PaymentAuthFailureReason.PERMISSION_REVOKED, (afterPermRevoke as PaymentReadResult.AuthorizationFailure).reason)
        withTimeout(5_000L) { permJob.join() }
        triggerTenantChange(11)
        assertTrue("Flow must emit zero items after termination", permChannel.tryReceive().isFailure)
        updatePermissionAllowed(db, t1.businessId, t1.cashierUserId, PermissionCode.PAYMENT_RECEIVE, isAllowed = 1)

        // Case 2: User deactivated in DB between map() auth check and transformWhile pre-emit check
        sessionStore.markAuthenticated(t1.businessId, t1.cashierUserId, UserRole.EMPLOYEE, t1.cashierSessionId)
        val userChannel = Channel<PaymentReadResult<List<T>>>(Channel.UNLIMITED)
        val userJob = launch(Dispatchers.IO) {
            flowFactory().collect { userChannel.send(it) }
        }
        assertTrue(withTimeout(5_000L) { userChannel.receive() } is PaymentReadResult.Success)

        val userGate = ObservationGate()
        activeObsGate.set(userGate)
        try {
            triggerTenantChange(20)
            assertTrue(userGate.entered.await(5, TimeUnit.SECONDS))
            db.openHelper.writableDatabase.execSQL(
                "UPDATE users SET status = 'INACTIVE' WHERE business_id = ? AND id = ?",
                arrayOf<Any?>(t1.businessId, t1.cashierUserId)
            )
        } finally {
            userGate.release.countDown()
            activeObsGate.compareAndSet(userGate, null)
        }
        val afterUserDeactivate = withTimeout(5_000L) { userChannel.receive() }
        assertTrue("Expected INACTIVE_USER, got $afterUserDeactivate", afterUserDeactivate is PaymentReadResult.AuthorizationFailure)
        assertEquals(PaymentAuthFailureReason.INACTIVE_USER, (afterUserDeactivate as PaymentReadResult.AuthorizationFailure).reason)
        withTimeout(5_000L) { userJob.join() }
        assertTrue(userChannel.tryReceive().isFailure)
        db.openHelper.writableDatabase.execSQL(
            "UPDATE users SET status = 'ACTIVE' WHERE business_id = ? AND id = ?",
            arrayOf<Any?>(t1.businessId, t1.cashierUserId)
        )

        // Case 3: Session invalidated / replaced between map() auth check and transformWhile pre-emit check
        val freshSessionId = "sess-22-rot-$suiteTag"
        seedSession(db, freshSessionId, t1.businessId, t1.cashierUserId)
        sessionStore.markAuthenticated(t1.businessId, t1.cashierUserId, UserRole.EMPLOYEE, freshSessionId)
        val sessionChannel = Channel<PaymentReadResult<List<T>>>(Channel.UNLIMITED)
        val sessionJob = launch(Dispatchers.IO) {
            flowFactory().collect { sessionChannel.send(it) }
        }
        assertTrue(withTimeout(5_000L) { sessionChannel.receive() } is PaymentReadResult.Success)

        val sessionGate = ObservationGate()
        activeObsGate.set(sessionGate)
        try {
            triggerTenantChange(30)
            assertTrue(sessionGate.entered.await(5, TimeUnit.SECONDS))
            db.openHelper.writableDatabase.execSQL(
                "UPDATE user_sessions SET status = 'ENDED', ended_at = ? WHERE id = ?",
                arrayOf<Any?>(DEFAULT_TIME_MS + 9_000L, freshSessionId)
            )
        } finally {
            sessionGate.release.countDown()
            activeObsGate.compareAndSet(sessionGate, null)
        }
        val afterSessionEnd = withTimeout(5_000L) { sessionChannel.receive() }
        assertTrue("Expected INVALID_SESSION, got $afterSessionEnd", afterSessionEnd is PaymentReadResult.AuthorizationFailure)
        assertEquals(PaymentAuthFailureReason.INVALID_SESSION, (afterSessionEnd as PaymentReadResult.AuthorizationFailure).reason)
        withTimeout(5_000L) { sessionJob.join() }
        assertTrue(sessionChannel.tryReceive().isFailure)

        // Case 4: Tenant changed between map() auth check and transformWhile pre-emit check
        sessionStore.markAuthenticated(t1.businessId, t1.cashierUserId, UserRole.EMPLOYEE, t1.cashierSessionId)
        val tenantChannel = Channel<PaymentReadResult<List<T>>>(Channel.UNLIMITED)
        val tenantJob = launch(Dispatchers.IO) {
            flowFactory().collect { tenantChannel.send(it) }
        }
        assertTrue(withTimeout(5_000L) { tenantChannel.receive() } is PaymentReadResult.Success)

        val tenantGate = ObservationGate()
        activeObsGate.set(tenantGate)
        try {
            triggerTenantChange(40)
            assertTrue(tenantGate.entered.await(5, TimeUnit.SECONDS))
            sessionStore.markAuthenticated(t2.businessId, t2.ownerId, UserRole.OWNER, t2.ownerSessionId)
        } finally {
            tenantGate.release.countDown()
            activeObsGate.compareAndSet(tenantGate, null)
        }
        val afterTenantChange = withTimeout(5_000L) { tenantChannel.receive() }
        assertTrue("Expected TENANT_MISMATCH, got $afterTenantChange", afterTenantChange is PaymentReadResult.AuthorizationFailure)
        assertEquals(PaymentAuthFailureReason.TENANT_MISMATCH, (afterTenantChange as PaymentReadResult.AuthorizationFailure).reason)
        withTimeout(5_000L) { tenantJob.join() }
        triggerTenantChange(41)
        assertTrue("No stale tenant data may be emitted after Flow terminates", tenantChannel.tryReceive().isFailure)
    }

    private fun assertEmployeeRedaction(detail: PaymentSettlementDetail) {
        assertTrue(detail.id.isNotBlank())
        assertNull(detail.businessId)
        assertNull(detail.idempotencyKey)
        assertNull(detail.payloadHash)
        assertNull(detail.createdByUserId)
        assertNull(detail.completedByUserId)
        assertNull(detail.completedAt)
        assertNull(detail.createdAt)
        assertTrue(detail.settlementNumber.startsWith("STL-"))
        assertNotNull(detail.employeeProjection)
        assertEquals(detail.id, detail.employeeProjection!!.id)
        assertEquals(detail.settlementNumber, detail.employeeProjection!!.settlementNumber)
        assertEquals(detail.settlementStatus, detail.employeeProjection!!.settlementStatus)
        assertEquals(detail.payments.size, detail.employeeProjection!!.payments.size)
        assertTrue(detail.payments.isNotEmpty())
        detail.payments.forEach { pay ->
            assertTrue(pay.id.isNotBlank())
            assertNull(pay.businessId)
            assertNull(pay.idempotencyKey)
            assertNull(pay.payloadHash)
            assertNull(pay.settlementId)
            assertNull(pay.payerCustomerId)
            assertNull(pay.paymentMethodId)
            assertNull(pay.financialAccountId)
            assertNull(pay.confirmedByUserId)
            assertNull(pay.confirmedAt)
            assertNull(pay.receivedByUserId)
            assertNull(pay.financialTransaction)
            assertNull(pay.accountTransaction)
            assertTrue(pay.paymentNumber.startsWith("PAY-"))
            assertTrue(pay.paymentMethodLabel.isNotBlank())
            pay.orderAllocations.forEach { alloc ->
                assertNull(alloc.id)
                assertNull(alloc.businessId)
                assertNull(alloc.paymentId)
                assertNull(alloc.orderId)
                assertTrue(alloc.orderNumber?.startsWith("ORD-") == true)
                assertNull(alloc.requestedByUserId)
                assertNull(alloc.approvedByUserId)
                assertNull(alloc.approvedAt)
                assertNull(alloc.approvalReason)
                assertNull(alloc.reversalReason)
                assertNull(alloc.createdAt)
            }
            pay.depositAllocations.forEach { alloc ->
                assertNull(alloc.id)
                assertNull(alloc.businessId)
                assertNull(alloc.paymentId)
                assertNull(alloc.depositTransactionId)
                assertNull(alloc.depositId)
                assertTrue(alloc.depositNumber?.startsWith("DEP-") == true)
                assertNull(alloc.createdAt)
            }
            pay.creditAllocations.forEach { alloc ->
                assertNull(alloc.id)
                assertNull(alloc.businessId)
                assertNull(alloc.paymentId)
                assertNull(alloc.creditTransactionId)
                assertNull(alloc.creditId)
                assertTrue(alloc.creditNumber?.startsWith("CRD-") == true)
                assertNull(alloc.createdAt)
            }
        }
    }

    private fun assertOwnerFullDetail(
        detail: PaymentSettlementDetail,
        expectedAccountId: String,
        expectedBalanceAfter: Long
    ) {
        assertNull(detail.employeeProjection)
        assertFalse(detail.businessId.isNullOrBlank())
        assertFalse(detail.idempotencyKey.isNullOrBlank())
        assertFalse(detail.payloadHash.isNullOrBlank())
        assertFalse(detail.createdByUserId.isNullOrBlank())
        assertNotNull(detail.createdAt)
        val pay = detail.payments.single()
        assertFalse(pay.businessId.isNullOrBlank())
        assertFalse(pay.idempotencyKey.isNullOrBlank())
        assertFalse(pay.payloadHash.isNullOrBlank())
        assertEquals(detail.id, pay.settlementId)
        assertFalse(pay.paymentMethodId.isNullOrBlank())
        if (pay.payerType == PaymentPayerType.CUSTOMER) {
            assertFalse(pay.payerCustomerId.isNullOrBlank())
        }
        assertEquals(expectedAccountId, pay.financialAccountId)
        assertFalse(pay.receivedByUserId.isNullOrBlank())
        assertNotNull(pay.financialTransaction)
        assertNotNull(pay.accountTransaction)
        assertEquals(expectedBalanceAfter, pay.accountTransaction?.balanceAfter)
        pay.orderAllocations.forEach { alloc ->
            assertFalse(alloc.id.isNullOrBlank())
            assertFalse(alloc.orderId.isNullOrBlank())
            assertFalse(alloc.orderNumber.isNullOrBlank())
        }
        pay.depositAllocations.forEach { alloc ->
            assertFalse(alloc.id.isNullOrBlank())
            assertFalse(alloc.depositId.isNullOrBlank())
            assertFalse(alloc.depositNumber.isNullOrBlank())
            assertFalse(alloc.depositTransactionId.isNullOrBlank())
        }
        pay.creditAllocations.forEach { alloc ->
            assertFalse(alloc.id.isNullOrBlank())
            assertFalse(alloc.creditId.isNullOrBlank())
            assertFalse(alloc.creditNumber.isNullOrBlank())
            assertFalse(alloc.creditTransactionId.isNullOrBlank())
        }
    }
}
