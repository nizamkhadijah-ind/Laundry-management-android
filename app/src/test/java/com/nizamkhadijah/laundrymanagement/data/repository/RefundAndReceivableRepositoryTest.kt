package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.DEFAULT_TIME_MS
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.openInMemoryDb
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedStandardPaymentTenant
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateReceivableInput
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceReadResult
import com.nizamkhadijah.laundrymanagement.domain.finance.ProcessRefundDecisionInput
import com.nizamkhadijah.laundrymanagement.domain.finance.ReceivableStatus
import com.nizamkhadijah.laundrymanagement.domain.finance.RefundStatus
import com.nizamkhadijah.laundrymanagement.domain.finance.RequestRefundInput
import com.nizamkhadijah.laundrymanagement.domain.finance.WriteOffReceivableInput
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.CreatePaymentComponentInput
import com.nizamkhadijah.laundrymanagement.domain.payment.CreateSettlementWithPaymentsRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.OrderAllocationInput
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAllocationsInput
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMutationResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentPayerType
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentReadResult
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
class RefundAndReceivableRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var sessionStore: ProcessAuthSessionStore
    private lateinit var paymentRepo: PaymentRepositoryImpl
    private lateinit var refundRepo: RefundRepositoryImpl
    private lateinit var receivableRepo: ReceivableRepositoryImpl

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = openInMemoryDb(context)
        sessionStore = ProcessAuthSessionStore()
        val allocator = DocumentNumberSequenceAllocator(db)
        val coord = DatabaseOperationCoordinator(isMainThread = { false })
        paymentRepo = PaymentRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            documentNumberSequenceAllocator = allocator,
            databaseOperationCoordinator = coord,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { DEFAULT_TIME_MS + 60_000L }
        )
        refundRepo = RefundRepositoryImpl(db, sessionStore, allocator, coord, Dispatchers.IO, { DEFAULT_TIME_MS + 60_000L })
        receivableRepo = ReceivableRepositoryImpl(db, sessionStore, allocator, coord, Dispatchers.IO, { DEFAULT_TIME_MS + 60_000L })
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `refund lifecycle request approve pay updates order net paid and payment status`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "ref1", orderGrandTotal = 100_000L, cashOpeningBalance = 200_000L)
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        val payRes = paymentRepo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-ref-pay",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "pay-ref-1",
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
        val paymentId = (payRes as PaymentMutationResult.Success).data.payments.single().id

        val reqRes = refundRepo.requestRefund(
            RequestRefundInput(
                paymentId = paymentId,
                orderId = t.orderId,
                refundAmount = 40_000L,
                refundMethodId = t.cashMethodId,
                refundAccountId = t.cashAccountId,
                reason = "Pakaian batal sebagian"
            )
        )
        assertTrue("Expected Success, got $reqRes", reqRes is FinanceMutationResult.Success)
        val refundId = (reqRes as FinanceMutationResult.Success).data.id
        assertEquals(RefundStatus.REQUESTED, reqRes.data.refundStatus)

        // Employee cannot approve/pay refund
        sessionStore.markAuthenticated(t.businessId, t.cashierUserId, UserRole.EMPLOYEE, t.cashierSessionId)
        val empApprove = refundRepo.approveRefund(ProcessRefundDecisionInput(refundId = refundId))
        assertTrue(empApprove is FinanceMutationResult.AuthorizationFailure)

        // Owner approves and pays refund
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)
        val appRes = refundRepo.approveRefund(ProcessRefundDecisionInput(refundId = refundId))
        assertTrue("Expected Success, got $appRes", appRes is FinanceMutationResult.Success)
        assertEquals(RefundStatus.APPROVED, (appRes as FinanceMutationResult.Success).data.refundStatus)

        val paidRes = refundRepo.payRefund(ProcessRefundDecisionInput(refundId = refundId))
        assertTrue("Expected Success, got $paidRes", paidRes is FinanceMutationResult.Success)
        assertEquals(RefundStatus.PAID, (paidRes as FinanceMutationResult.Success).data.refundStatus)

        val summary = (paymentRepo.getOrderPaymentSummary(t.orderId) as PaymentReadResult.Success).data
        assertEquals(60_000L, summary.netPaidAmount)
        assertEquals(40_000L, summary.paidRefundsAmount)
        assertEquals(PaymentStatus.PARTIAL, summary.paymentStatus)
    }

    @Test
    fun `receivable enforces DEC-082 credit limit semantics and owner write-off settles balance`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "rec1", orderGrandTotal = 100_000L, cashOpeningBalance = 0L)
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        // Default credit limit = 0L (NO_FACILITY) -> rejected
        val noFacility = receivableRepo.createReceivable(
            CreateReceivableInput(customerId = t.customerId, orderId = t.orderId, originalAmount = 50_000L)
        )
        assertTrue("Expected NotEligible for 0L limit, got $noFacility", noFacility is FinanceMutationResult.NotEligible)

        // Custom limit = 60_000L -> 80k rejected, 50k allowed
        db.openHelper.writableDatabase.execSQL(
            "UPDATE customers SET credit_limit_amount = 60000 WHERE id = ?",
            arrayOf(t.customerId)
        )
        val overLimit = receivableRepo.createReceivable(
            CreateReceivableInput(customerId = t.customerId, orderId = t.orderId, originalAmount = 80_000L)
        )
        assertTrue(overLimit is FinanceMutationResult.NotEligible)

        val created = receivableRepo.createReceivable(
            CreateReceivableInput(customerId = t.customerId, orderId = t.orderId, originalAmount = 50_000L)
        )
        assertTrue("Expected Success, got $created", created is FinanceMutationResult.Success)
        val receivableId = (created as FinanceMutationResult.Success).data.id

        // Unlimited (NULL) allows additional receivable
        db.openHelper.writableDatabase.execSQL(
            "UPDATE customers SET credit_limit_amount = NULL WHERE id = ?",
            arrayOf(t.customerId)
        )
        val unlimited = receivableRepo.createReceivable(
            CreateReceivableInput(customerId = t.customerId, originalAmount = 200_000L)
        )
        assertTrue("Expected Success for NULL unlimited, got $unlimited", unlimited is FinanceMutationResult.Success)

        // Owner writes off the first receivable in full
        val wo = receivableRepo.writeOffReceivable(
            WriteOffReceivableInput(receivableId = receivableId, amount = 50_000L, reason = "Pelanggan pindah kota")
        )
        assertTrue("Expected Success, got $wo", wo is FinanceMutationResult.Success)
        assertEquals(ReceivableStatus.WRITTEN_OFF, (wo as FinanceMutationResult.Success).data.status)
        assertEquals(0L, wo.data.outstandingAmount)

        val overview = (receivableRepo.getReceivableOverview() as FinanceReadResult.Success).data
        assertEquals(200_000L, overview.totalOpenOutstanding)
    }
}
