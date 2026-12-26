package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.DEFAULT_TIME_MS
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.openInMemoryDb
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedCustomer
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedStandardPaymentTenant
import com.nizamkhadijah.laundrymanagement.domain.finance.AdjustCustomerBalanceInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateCreditTransferInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateCustomerBalanceAccountInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerBalanceTxDirection
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceReadResult
import com.nizamkhadijah.laundrymanagement.domain.finance.PayOrderWithBalanceInput
import com.nizamkhadijah.laundrymanagement.domain.finance.RefundToDepositInput
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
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
class CustomerBalanceRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var sessionStore: ProcessAuthSessionStore
    private lateinit var balanceRepo: CustomerBalanceRepositoryImpl
    private lateinit var paymentRepo: PaymentRepositoryImpl

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = openInMemoryDb(context)
        sessionStore = ProcessAuthSessionStore()
        val allocator = DocumentNumberSequenceAllocator(db)
        val coord = DatabaseOperationCoordinator(isMainThread = { false })
        balanceRepo = CustomerBalanceRepositoryImpl(db, sessionStore, allocator, coord, Dispatchers.IO, { DEFAULT_TIME_MS + 60_000L })
        paymentRepo = PaymentRepositoryImpl(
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
    fun `deposit and credit accounts adjust, pay orders atomically, refund to deposit, and transfer credit`() = runBlocking {
        val t = seedStandardPaymentTenant(db, suffix = "bal1", orderGrandTotal = 100_000L, cashOpeningBalance = 0L)
        val cust2 = "cust-bal-2"
        seedCustomer(db, customerId = cust2, businessId = t.businessId, name = "Pelanggan Dua")
        sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

        // Create & fund deposit account
        val depRes = balanceRepo.createDepositAccount(CreateCustomerBalanceAccountInput(customerId = t.customerId))
        assertTrue("Expected Success, got $depRes", depRes is FinanceMutationResult.Success)
        val depositId = (depRes as FinanceMutationResult.Success).data.id

        val adjDep = balanceRepo.adjustDeposit(
            AdjustCustomerBalanceInput(
                accountId = depositId,
                direction = CustomerBalanceTxDirection.IN,
                amount = 70_000L,
                reason = "Saldo awal migrasi"
            )
        )
        assertTrue("Expected Success, got $adjDep", adjDep is FinanceMutationResult.Success)

        // Pay order partially with deposit
        val payDep = balanceRepo.payOrderWithDeposit(
            PayOrderWithBalanceInput(
                accountId = depositId,
                orderId = t.orderId,
                amount = 60_000L,
                settlementIdempotencyKey = "dep-pay-1"
            )
        )
        assertTrue("Expected Success, got $payDep", payDep is FinanceMutationResult.Success)
        assertEquals(10_000L, (payDep as FinanceMutationResult.Success).data.newBalance)

        // Create & fund credit account, pay remaining 40k
        val crd1 = (balanceRepo.createCreditAccount(CreateCustomerBalanceAccountInput(customerId = t.customerId)) as FinanceMutationResult.Success).data.id
        val crd2 = (balanceRepo.createCreditAccount(CreateCustomerBalanceAccountInput(customerId = cust2)) as FinanceMutationResult.Success).data.id
        balanceRepo.adjustCredit(
            AdjustCustomerBalanceInput(
                accountId = crd1,
                direction = CustomerBalanceTxDirection.IN,
                amount = 60_000L,
                reason = "Kompensasi promo"
            )
        )
        val payCrd = balanceRepo.payOrderWithCredit(
            PayOrderWithBalanceInput(
                accountId = crd1,
                orderId = t.orderId,
                amount = 40_000L,
                settlementIdempotencyKey = "crd-pay-1"
            )
        )
        assertTrue("Expected Success, got $payCrd", payCrd is FinanceMutationResult.Success)

        val summary = (paymentRepo.getOrderPaymentSummary(t.orderId) as PaymentReadResult.Success).data
        assertEquals(100_000L, summary.netPaidAmount)
        assertEquals(PaymentStatus.PAID, summary.paymentStatus)

        // Refund to deposit
        val refDep = balanceRepo.refundOrderToDeposit(
            RefundToDepositInput(depositId = depositId, orderId = t.orderId, amount = 15_000L, reason = "Kelebihan bayar")
        )
        assertTrue("Expected Success, got $refDep", refDep is FinanceMutationResult.Success)
        val depListRes = balanceRepo.listDepositAccounts(customerId = t.customerId)
        assertTrue("Expected Success, got $depListRes", depListRes is FinanceReadResult.Success)
        assertEquals(25_000L, (depListRes as FinanceReadResult.Success).data.first { it.id == depositId }.balance)

        // Credit transfer between customers
        val tr = balanceRepo.createCreditTransfer(
            CreateCreditTransferInput(
                sourceCreditId = crd1,
                destinationCreditId = crd2,
                amount = 10_000L,
                reason = "Pindah saldo keluarga",
                idempotencyKey = "crd-tr-1"
            )
        )
        assertTrue("Expected Success, got $tr", tr is FinanceMutationResult.Success)
        val completeTr = balanceRepo.completeCreditTransfer((tr as FinanceMutationResult.Success).data.id)
        assertTrue("Expected Success, got $completeTr", completeTr is FinanceMutationResult.Success)

        val c2Acc = (balanceRepo.listCreditAccounts(customerId = cust2) as FinanceReadResult.Success).data.single()
        assertEquals(10_000L, c2Acc.balance)
    }
}
