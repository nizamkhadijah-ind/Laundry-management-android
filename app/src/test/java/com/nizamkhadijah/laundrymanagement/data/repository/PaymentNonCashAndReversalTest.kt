package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.DEFAULT_TIME_MS
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.openInMemoryDb
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedOrder
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedStandardPaymentTenant
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.ConfirmNonCashPaymentRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.CreatePaymentComponentInput
import com.nizamkhadijah.laundrymanagement.domain.payment.CreateSettlementWithPaymentsRequest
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

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = openInMemoryDb(context)
        sessionStore = ProcessAuthSessionStore()
        repo = PaymentRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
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
}
