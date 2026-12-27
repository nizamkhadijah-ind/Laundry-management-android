package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.DEFAULT_TIME_MS
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.openInMemoryDb
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.queryTableCountForBusiness
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedOrder
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedStandardPaymentTenant
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.finance.PayOrderWithBalanceInput
import com.nizamkhadijah.laundrymanagement.domain.finance.ProcessRefundDecisionInput
import com.nizamkhadijah.laundrymanagement.domain.finance.RefundStatus
import com.nizamkhadijah.laundrymanagement.domain.finance.RequestRefundInput
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.ConfirmNonCashPaymentRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.CreatePaymentComponentInput
import com.nizamkhadijah.laundrymanagement.domain.payment.CreateSettlementWithPaymentsRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.CreditAllocationInput
import com.nizamkhadijah.laundrymanagement.domain.payment.DepositAllocationInput
import com.nizamkhadijah.laundrymanagement.domain.payment.OrderAllocationInput
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAllocationsInput
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMutationResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentPayerType
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentReadResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRecordStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.RejectPendingPaymentRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.ReverseConfirmedPaymentRequest
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PaymentNonCashAndReversalTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var sessionStore: ProcessAuthSessionStore
    private lateinit var repo: PaymentRepositoryImpl
    private lateinit var balanceRepo: CustomerBalanceRepositoryImpl
    private lateinit var refundRepo: RefundRepositoryImpl

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = openInMemoryDb(context)
        sessionStore = ProcessAuthSessionStore()
        val allocator = DocumentNumberSequenceAllocator(db)
        val coord = DatabaseOperationCoordinator(isMainThread = { false })
        repo = PaymentRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            documentNumberSequenceAllocator = allocator,
            databaseOperationCoordinator = coord,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { DEFAULT_TIME_MS + 60_000L }
        )
        balanceRepo = CustomerBalanceRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            documentNumberSequenceAllocator = allocator,
            databaseOperationCoordinator = coord,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { DEFAULT_TIME_MS + 60_000L }
        )
        refundRepo = RefundRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            documentNumberSequenceAllocator = allocator,
            databaseOperationCoordinator = coord,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { DEFAULT_TIME_MS + 60_000L }
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `employee creates pending non-cash, denied confirm, owner confirms and then reverses updating order and ledger`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "nc1", orderGrandTotal = 80_000L, cashOpeningBalance = 0L)
        sessionStore.markAuthenticated(t.businessId, t.cashierUserId, UserRole.EMPLOYEE, t.cashierSessionId)

        val createRes = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-nc-1",
                notes = "Transfer BCA",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-nc-1",
                        paymentMethodId = t.transferMethodId,
                        financialAccountId = t.bankAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 80_000L,
                        referenceNumber = "TRF-001",
                        allocations = PaymentAllocationsInput()
                    )
                )
            )
        )
        assertTrue("Expected Success, got $createRes", createRes is PaymentMutationResult.Success)
        val pendingPayment = (createRes as PaymentMutationResult.Success).data.payments.single()
        assertEquals(PaymentRecordStatus.PENDING, pendingPayment.paymentStatus)

        // Employee cannot confirm non-cash payment
        val empConfirm = repo.confirmNonCashPayment(
            ConfirmNonCashPaymentRequest(
                paymentId = pendingPayment.id,
                idempotencyKey = "cfm-emp-denied",
                allocations = PaymentAllocationsInput(
                    orderAllocations = listOf(OrderAllocationInput(t.orderId, 80_000L))
                )
            )
        )
        assertTrue(empConfirm is PaymentMutationResult.AuthorizationFailure)
        assertEquals(
            PaymentAuthFailureReason.OWNER_ONLY_REQUIRED,
            (empConfirm as PaymentMutationResult.AuthorizationFailure).reason
        )

        // Owner confirms
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)
        val ownerConfirm = repo.confirmNonCashPayment(
            ConfirmNonCashPaymentRequest(
                paymentId = pendingPayment.id,
                idempotencyKey = "cfm-owner-1",
                allocations = PaymentAllocationsInput(
                    orderAllocations = listOf(OrderAllocationInput(t.orderId, 80_000L))
                )
            )
        )
        assertTrue("Expected Success, got $ownerConfirm", ownerConfirm is PaymentMutationResult.Success)
        val confirmedSummary = (repo.getOrderPaymentSummary(t.orderId) as PaymentReadResult.Success).data
        assertEquals(PaymentStatus.PAID, confirmedSummary.paymentStatus)
        assertEquals(80_000L, confirmedSummary.netPaidAmount)

        // Employee cannot reverse confirmed payment
        sessionStore.markAuthenticated(t.businessId, t.cashierUserId, UserRole.EMPLOYEE, t.cashierSessionId)
        val empReverse = repo.reverseConfirmedPayment(
            ReverseConfirmedPaymentRequest(paymentId = pendingPayment.id, reason = "Salah input")
        )
        assertTrue(empReverse is PaymentMutationResult.AuthorizationFailure)

        // Owner reverses confirmed payment
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)
        val ownerReverse = repo.reverseConfirmedPayment(
            ReverseConfirmedPaymentRequest(paymentId = pendingPayment.id, reason = "Mutasi dibatalkan bank")
        )
        assertTrue("Expected Success, got $ownerReverse", ownerReverse is PaymentMutationResult.Success)
        val afterReverse = (ownerReverse as PaymentMutationResult.Success).data.payments.single()
        assertEquals(PaymentRecordStatus.REVERSED, afterReverse.paymentStatus)

        val orderAfter = (repo.getOrderPaymentSummary(t.orderId) as PaymentReadResult.Success).data
        assertEquals(PaymentStatus.UNPAID, orderAfter.paymentStatus)
        assertEquals(0L, orderAfter.netPaidAmount)
        assertEquals(80_000L, orderAfter.outstandingAmount)
    }

    @Test
    fun `owner rejects pending non-cash and supports multi-order allocation`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "nc2", orderGrandTotal = 50_000L, cashOpeningBalance = 0L)
        val order2Id = "ord-nc2-second"
        seedOrder(db, orderId = order2Id, businessId = t.businessId, customerId = t.customerId, createdByUserId = t.ownerId, grandTotal = 30_000L)
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        // Pending payment rejected
        val pendingRes = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-nc-rej",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-nc-rej",
                        paymentMethodId = t.transferMethodId,
                        financialAccountId = t.bankAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 20_000L,
                        allocations = PaymentAllocationsInput()
                    )
                )
            )
        )
        assertTrue("Expected Success, got $pendingRes", pendingRes is PaymentMutationResult.Success)
        val rejId = (pendingRes as PaymentMutationResult.Success).data.payments.single().id
        val rejectRes = repo.rejectPendingPayment(RejectPendingPaymentRequest(paymentId = rejId))
        assertTrue("Expected Success, got $rejectRes", rejectRes is PaymentMutationResult.Success)
        assertEquals(
            PaymentRecordStatus.REJECTED,
            (rejectRes as PaymentMutationResult.Success).data.payments.single().paymentStatus
        )

        // Multi-order cash allocation
        val multiRes = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-multi-1",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-multi-1",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 80_000L,
                        allocations = PaymentAllocationsInput(
                            orderAllocations = listOf(
                                OrderAllocationInput(t.orderId, 50_000L),
                                OrderAllocationInput(order2Id, 30_000L)
                            )
                        )
                    )
                )
            )
        )
        assertTrue("Expected Success, got $multiRes", multiRes is PaymentMutationResult.Success)
        assertEquals(PaymentStatus.PAID, (repo.getOrderPaymentSummary(t.orderId) as PaymentReadResult.Success).data.paymentStatus)
        assertEquals(PaymentStatus.PAID, (repo.getOrderPaymentSummary(order2Id) as PaymentReadResult.Success).data.paymentStatus)
    }

    @Test
    fun `owner reverses deposit top-up payment when deposit balance is sufficient`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "revdepok", orderGrandTotal = 100_000L, cashOpeningBalance = 20_000L)
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        val topUpRes = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-dep-topup-ok",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-dep-topup-ok",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 75_000L,
                        allocations = PaymentAllocationsInput(
                            depositAllocations = listOf(DepositAllocationInput(t.depositId, 75_000L))
                        )
                    )
                )
            )
        )
        assertTrue("Expected Success, got $topUpRes", topUpRes is PaymentMutationResult.Success)
        val paymentId = (topUpRes as PaymentMutationResult.Success).data.payments.single().id
        assertEquals(75_000L, db.customerDepositDao().computeBalanceSync(t.businessId, t.depositId))
        assertEquals(75_000L, db.financialAccountDao().computePostedLedgerDeltaSync(t.businessId, t.cashAccountId))
        assertEquals(1, queryTableCountForBusiness(db, "payment_deposit_allocations", t.businessId))

        val reverseRes = repo.reverseConfirmedPayment(
            ReverseConfirmedPaymentRequest(paymentId = paymentId, reason = "Salah input top-up deposit")
        )
        assertTrue("Expected Success, got $reverseRes", reverseRes is PaymentMutationResult.Success)
        val reversedPayment = (reverseRes as PaymentMutationResult.Success).data.payments.single()
        assertEquals(PaymentRecordStatus.REVERSED, reversedPayment.paymentStatus)

        assertEquals(0L, db.customerDepositDao().computeBalanceSync(t.businessId, t.depositId))
        assertEquals(0L, db.financialAccountDao().computePostedLedgerDeltaSync(t.businessId, t.cashAccountId))
        assertEquals("REVERSED", queryFtStatusForPayment(t.businessId, paymentId))
        assertEquals(1, queryTableCountForBusiness(db, "payment_deposit_allocations", t.businessId))
        assertEquals(2, queryTableCountForBusiness(db, "customer_deposit_transactions", t.businessId))
        assertEquals(1, countDepositReversalRows(t.businessId, t.depositId))
        val orderAfter = (repo.getOrderPaymentSummary(t.orderId) as PaymentReadResult.Success).data
        assertEquals(PaymentStatus.UNPAID, orderAfter.paymentStatus)
        assertEquals(0L, orderAfter.netPaidAmount)
    }

    @Test
    fun `owner reverses credit top-up payment when credit balance is sufficient`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "revcrdok", orderGrandTotal = 100_000L, cashOpeningBalance = 20_000L)
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        val topUpRes = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-crd-topup-ok",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-crd-topup-ok",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 60_000L,
                        allocations = PaymentAllocationsInput(
                            creditAllocations = listOf(CreditAllocationInput(t.creditId, 60_000L))
                        )
                    )
                )
            )
        )
        assertTrue("Expected Success, got $topUpRes", topUpRes is PaymentMutationResult.Success)
        val paymentId = (topUpRes as PaymentMutationResult.Success).data.payments.single().id
        assertEquals(60_000L, db.customerCreditDao().computeBalanceSync(t.businessId, t.creditId))
        assertEquals(60_000L, db.financialAccountDao().computePostedLedgerDeltaSync(t.businessId, t.cashAccountId))
        assertEquals(1, queryTableCountForBusiness(db, "payment_credit_allocations", t.businessId))

        val reverseRes = repo.reverseConfirmedPayment(
            ReverseConfirmedPaymentRequest(paymentId = paymentId, reason = "Salah input top-up kredit")
        )
        assertTrue("Expected Success, got $reverseRes", reverseRes is PaymentMutationResult.Success)
        val reversedPayment = (reverseRes as PaymentMutationResult.Success).data.payments.single()
        assertEquals(PaymentRecordStatus.REVERSED, reversedPayment.paymentStatus)

        assertEquals(0L, db.customerCreditDao().computeBalanceSync(t.businessId, t.creditId))
        assertEquals(0L, db.financialAccountDao().computePostedLedgerDeltaSync(t.businessId, t.cashAccountId))
        assertEquals("REVERSED", queryFtStatusForPayment(t.businessId, paymentId))
        assertEquals(1, queryTableCountForBusiness(db, "payment_credit_allocations", t.businessId))
        assertEquals(2, queryTableCountForBusiness(db, "customer_credit_transactions", t.businessId))
        assertEquals(1, countCreditReversalRows(t.businessId, t.creditId))
        val orderAfter = (repo.getOrderPaymentSummary(t.orderId) as PaymentReadResult.Success).data
        assertEquals(PaymentStatus.UNPAID, orderAfter.paymentStatus)
        assertEquals(0L, orderAfter.netPaidAmount)
    }

    @Test
    fun `owner reversal of deposit top-up is rejected without partial changes when balance is insufficient`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "revdepno", orderGrandTotal = 100_000L, cashOpeningBalance = 0L)
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        val topUpRes = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-dep-topup-used",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-dep-topup-used",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 80_000L,
                        allocations = PaymentAllocationsInput(
                            depositAllocations = listOf(DepositAllocationInput(t.depositId, 80_000L))
                        )
                    )
                )
            )
        )
        assertTrue("Expected Success, got $topUpRes", topUpRes is PaymentMutationResult.Success)
        val paymentId = (topUpRes as PaymentMutationResult.Success).data.payments.single().id

        val spendRes = balanceRepo.payOrderWithDeposit(
            PayOrderWithBalanceInput(
                accountId = t.depositId,
                orderId = t.orderId,
                amount = 50_000L,
                settlementIdempotencyKey = "dep-spend-1"
            )
        )
        assertTrue("Expected Success, got $spendRes", spendRes is FinanceMutationResult.Success)

        val depositTxCountBefore = queryTableCountForBusiness(db, "customer_deposit_transactions", t.businessId)
        val depositAllocCountBefore = queryTableCountForBusiness(db, "payment_deposit_allocations", t.businessId)
        val ftCountBefore = queryTableCountForBusiness(db, "financial_transactions", t.businessId)
        val atCountBefore = queryTableCountForBusiness(db, "account_transactions", t.businessId)

        val reverseRes = repo.reverseConfirmedPayment(
            ReverseConfirmedPaymentRequest(paymentId = paymentId, reason = "Coba reversal setelah terpakai")
        )
        assertTrue("Expected NotEligible, got $reverseRes", reverseRes is PaymentMutationResult.NotEligible)
        assertEquals("INSUFFICIENT_DEPOSIT_BALANCE", (reverseRes as PaymentMutationResult.NotEligible).reason)

        assertEquals("CONFIRMED", queryPaymentStatus(t.businessId, paymentId))
        assertEquals("POSTED", queryFtStatusForPayment(t.businessId, paymentId))
        assertEquals(depositTxCountBefore, queryTableCountForBusiness(db, "customer_deposit_transactions", t.businessId))
        assertEquals(depositAllocCountBefore, queryTableCountForBusiness(db, "payment_deposit_allocations", t.businessId))
        assertEquals(ftCountBefore, queryTableCountForBusiness(db, "financial_transactions", t.businessId))
        assertEquals(atCountBefore, queryTableCountForBusiness(db, "account_transactions", t.businessId))
        assertEquals(0, countDepositReversalRows(t.businessId, t.depositId))
        assertEquals(30_000L, db.customerDepositDao().computeBalanceSync(t.businessId, t.depositId))
        assertEquals(80_000L, db.financialAccountDao().computePostedLedgerDeltaSync(t.businessId, t.cashAccountId))
        val orderAfter = (repo.getOrderPaymentSummary(t.orderId) as PaymentReadResult.Success).data
        assertEquals(PaymentStatus.PARTIAL, orderAfter.paymentStatus)
        assertEquals(50_000L, orderAfter.netPaidAmount)
    }

    @Test
    fun `owner reversal of credit top-up is rejected without partial changes when balance is insufficient`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "revcrdno", orderGrandTotal = 100_000L, cashOpeningBalance = 0L)
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        val topUpRes = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-crd-topup-used",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-crd-topup-used",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 80_000L,
                        allocations = PaymentAllocationsInput(
                            creditAllocations = listOf(CreditAllocationInput(t.creditId, 80_000L))
                        )
                    )
                )
            )
        )
        assertTrue("Expected Success, got $topUpRes", topUpRes is PaymentMutationResult.Success)
        val paymentId = (topUpRes as PaymentMutationResult.Success).data.payments.single().id

        val spendRes = balanceRepo.payOrderWithCredit(
            PayOrderWithBalanceInput(
                accountId = t.creditId,
                orderId = t.orderId,
                amount = 50_000L,
                settlementIdempotencyKey = "crd-spend-1"
            )
        )
        assertTrue("Expected Success, got $spendRes", spendRes is FinanceMutationResult.Success)

        val creditTxCountBefore = queryTableCountForBusiness(db, "customer_credit_transactions", t.businessId)
        val creditAllocCountBefore = queryTableCountForBusiness(db, "payment_credit_allocations", t.businessId)
        val ftCountBefore = queryTableCountForBusiness(db, "financial_transactions", t.businessId)
        val atCountBefore = queryTableCountForBusiness(db, "account_transactions", t.businessId)

        val reverseRes = repo.reverseConfirmedPayment(
            ReverseConfirmedPaymentRequest(paymentId = paymentId, reason = "Coba reversal kredit setelah terpakai")
        )
        assertTrue("Expected NotEligible, got $reverseRes", reverseRes is PaymentMutationResult.NotEligible)
        assertEquals("INSUFFICIENT_CREDIT_BALANCE", (reverseRes as PaymentMutationResult.NotEligible).reason)

        assertEquals("CONFIRMED", queryPaymentStatus(t.businessId, paymentId))
        assertEquals("POSTED", queryFtStatusForPayment(t.businessId, paymentId))
        assertEquals(creditTxCountBefore, queryTableCountForBusiness(db, "customer_credit_transactions", t.businessId))
        assertEquals(creditAllocCountBefore, queryTableCountForBusiness(db, "payment_credit_allocations", t.businessId))
        assertEquals(ftCountBefore, queryTableCountForBusiness(db, "financial_transactions", t.businessId))
        assertEquals(atCountBefore, queryTableCountForBusiness(db, "account_transactions", t.businessId))
        assertEquals(0, countCreditReversalRows(t.businessId, t.creditId))
        assertEquals(30_000L, db.customerCreditDao().computeBalanceSync(t.businessId, t.creditId))
        assertEquals(80_000L, db.financialAccountDao().computePostedLedgerDeltaSync(t.businessId, t.cashAccountId))
        val orderAfter = (repo.getOrderPaymentSummary(t.orderId) as PaymentReadResult.Success).data
        assertEquals(PaymentStatus.PARTIAL, orderAfter.paymentStatus)
        assertEquals(50_000L, orderAfter.netPaidAmount)
    }

    @Test
    fun `owner reversal is rejected without partial changes when payment has a PAID refund`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "revpaidref", orderGrandTotal = 100_000L, cashOpeningBalance = 200_000L)
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        val payRes = repo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-pay-with-refund",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-with-refund",
                        paymentMethodId = t.cashMethodId,
                        financialAccountId = t.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = t.customerId,
                        receivedAmount = 100_000L,
                        allocations = PaymentAllocationsInput(
                            orderAllocations = listOf(OrderAllocationInput(t.orderId, 100_000L))
                        )
                    )
                )
            )
        )
        assertTrue("Expected Success, got $payRes", payRes is PaymentMutationResult.Success)
        val paymentId = (payRes as PaymentMutationResult.Success).data.payments.single().id

        val reqRefund = refundRepo.requestRefund(
            RequestRefundInput(
                paymentId = paymentId,
                orderId = t.orderId,
                refundAmount = 40_000L,
                refundMethodId = t.cashMethodId,
                refundAccountId = t.cashAccountId,
                reason = "Refund sebagian cucian batal"
            )
        )
        assertTrue("Expected Success, got $reqRefund", reqRefund is FinanceMutationResult.Success)
        val refundId = (reqRefund as FinanceMutationResult.Success).data.id
        val approved = refundRepo.approveRefund(ProcessRefundDecisionInput(refundId = refundId))
        assertTrue("Expected Success, got $approved", approved is FinanceMutationResult.Success)
        val paid = refundRepo.payRefund(ProcessRefundDecisionInput(refundId = refundId))
        assertTrue("Expected Success, got $paid", paid is FinanceMutationResult.Success)
        assertEquals(RefundStatus.PAID, (paid as FinanceMutationResult.Success).data.refundStatus)

        val ftCountBefore = queryTableCountForBusiness(db, "financial_transactions", t.businessId)
        val atCountBefore = queryTableCountForBusiness(db, "account_transactions", t.businessId)
        val orderAllocBefore = db.paymentOrderAllocationDao().listByPaymentSync(t.businessId, paymentId)
        val ledgerDeltaBefore = db.financialAccountDao().computePostedLedgerDeltaSync(t.businessId, t.cashAccountId)

        val reverseRes = repo.reverseConfirmedPayment(
            ReverseConfirmedPaymentRequest(paymentId = paymentId, reason = "Coba reversal setelah refund PAID")
        )
        assertTrue("Expected NotEligible, got $reverseRes", reverseRes is PaymentMutationResult.NotEligible)
        assertEquals("HAS_PAID_REFUND", (reverseRes as PaymentMutationResult.NotEligible).reason)

        assertEquals("CONFIRMED", queryPaymentStatus(t.businessId, paymentId))
        assertEquals("POSTED", queryFtStatusForPayment(t.businessId, paymentId))
        assertEquals(ftCountBefore, queryTableCountForBusiness(db, "financial_transactions", t.businessId))
        assertEquals(atCountBefore, queryTableCountForBusiness(db, "account_transactions", t.businessId))
        assertEquals(ledgerDeltaBefore, db.financialAccountDao().computePostedLedgerDeltaSync(t.businessId, t.cashAccountId))
        val orderAllocAfter = db.paymentOrderAllocationDao().listByPaymentSync(t.businessId, paymentId)
        assertEquals(orderAllocBefore.size, orderAllocAfter.size)
        assertTrue(orderAllocAfter.all { it.allocationStatus == "CONFIRMED" && it.reversalReason == null })
        val orderAfter = (repo.getOrderPaymentSummary(t.orderId) as PaymentReadResult.Success).data
        assertEquals(PaymentStatus.PARTIAL, orderAfter.paymentStatus)
        assertEquals(60_000L, orderAfter.netPaidAmount)
        assertEquals(40_000L, orderAfter.paidRefundsAmount)
    }

    private fun queryPaymentStatus(businessId: String, paymentId: String): String =
        db.openHelper.writableDatabase.query(
            "SELECT payment_status FROM payments WHERE business_id = ? AND id = ? LIMIT 1",
            arrayOf(businessId, paymentId)
        ).use { cursor ->
            assertTrue("Payment $paymentId not found", cursor.moveToFirst())
            cursor.getString(0)
        }

    private fun queryFtStatusForPayment(businessId: String, paymentId: String): String =
        db.openHelper.writableDatabase.query(
            "SELECT status FROM financial_transactions WHERE business_id = ? AND payment_id = ? LIMIT 1",
            arrayOf(businessId, paymentId)
        ).use { cursor ->
            assertTrue("Financial transaction for $paymentId not found", cursor.moveToFirst())
            cursor.getString(0)
        }

    private fun countDepositReversalRows(businessId: String, depositId: String): Int =
        db.openHelper.writableDatabase.query(
            "SELECT COUNT(*) FROM customer_deposit_transactions WHERE business_id = ? AND deposit_id = ? AND transaction_type = 'REVERSAL' AND direction = 'OUT'",
            arrayOf(businessId, depositId)
        ).use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

    private fun countCreditReversalRows(businessId: String, creditId: String): Int =
        db.openHelper.writableDatabase.query(
            "SELECT COUNT(*) FROM customer_credit_transactions WHERE business_id = ? AND credit_id = ? AND transaction_type = 'REVERSAL' AND direction = 'OUT'",
            arrayOf(businessId, creditId)
        ).use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }
}
