package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import com.nizamkhadijah.laundrymanagement.domain.payment.AddPaymentToSettlementRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.ApproveOrRejectOrderAllocationRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.CancelSettlementRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.ConfirmNonCashPaymentRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.CreateSettlementWithPaymentsRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountBalance
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountType
import com.nizamkhadijah.laundrymanagement.domain.payment.OrderPaymentSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentComponentDetail
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentHistoryPage
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentHistoryQuery
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMutationResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentPayerType
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentReadResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRecordStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRepository
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentSettlementDetail
import com.nizamkhadijah.laundrymanagement.domain.payment.RejectPendingPaymentRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FinanceViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `cash balance with single active CASH account uses currentBalance directly`() = runTest(testDispatcher) {
        val repo = FakeFinancePaymentRepository(
            accountsResult = PaymentReadResult.Success(
                listOf(
                    accountBalance(
                        id = "acc-cash-1",
                        type = FinancialAccountType.CASH,
                        openingBalance = 100_000L,
                        postedLedgerDelta = 50_000L,
                        currentBalance = 150_000L
                    )
                )
            )
        )
        val viewModel = FinanceViewModel(repo)

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(
            CashBalanceMetricState.Success(totalCashBalance = 150_000L, activeCashAccountCount = 1),
            viewModel.uiState.value.cashBalanceState
        )
    }

    @Test
    fun `cash balance sums multiple active CASH accounts`() = runTest(testDispatcher) {
        val repo = FakeFinancePaymentRepository(
            accountsResult = PaymentReadResult.Success(
                listOf(
                    accountBalance("acc-1", FinancialAccountType.CASH, currentBalance = 125_000L),
                    accountBalance("acc-2", FinancialAccountType.CASH, currentBalance = 75_000L),
                    accountBalance("acc-3", FinancialAccountType.CASH, currentBalance = 50_000L)
                )
            )
        )
        val viewModel = FinanceViewModel(repo)

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(
            CashBalanceMetricState.Success(totalCashBalance = 250_000L, activeCashAccountCount = 3),
            viewModel.uiState.value.cashBalanceState
        )
    }

    @Test
    fun `cash balance excludes BANK EWALLET PETTY_CASH and OTHER accounts`() = runTest(testDispatcher) {
        val repo = FakeFinancePaymentRepository(
            accountsResult = PaymentReadResult.Success(
                listOf(
                    accountBalance("acc-cash-1", FinancialAccountType.CASH, currentBalance = 200_000L),
                    accountBalance("acc-bank-1", FinancialAccountType.BANK, currentBalance = 1_500_000L),
                    accountBalance("acc-ewallet-1", FinancialAccountType.EWALLET, currentBalance = 300_000L),
                    accountBalance("acc-petty-1", FinancialAccountType.PETTY_CASH, currentBalance = 100_000L),
                    accountBalance("acc-other-1", FinancialAccountType.OTHER, currentBalance = 400_000L),
                    accountBalance(
                        id = "acc-cash-inactive",
                        type = FinancialAccountType.CASH,
                        status = FinancialAccountStatus.INACTIVE,
                        currentBalance = 999_000L
                    )
                )
            )
        )
        val viewModel = FinanceViewModel(repo)

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(
            CashBalanceMetricState.Success(totalCashBalance = 200_000L, activeCashAccountCount = 1),
            viewModel.uiState.value.cashBalanceState
        )
    }

    @Test
    fun `cash balance returns zero and zero account count when no active CASH account exists`() = runTest(testDispatcher) {
        val repo = FakeFinancePaymentRepository(
            accountsResult = PaymentReadResult.Success(
                listOf(
                    accountBalance("acc-bank-1", FinancialAccountType.BANK, currentBalance = 500_000L)
                )
            )
        )
        val viewModel = FinanceViewModel(repo)

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(
            CashBalanceMetricState.Success(totalCashBalance = 0L, activeCashAccountCount = 0),
            viewModel.uiState.value.cashBalanceState
        )
    }

    @Test
    fun `cash balance calculates negative balance accurately`() = runTest(testDispatcher) {
        val repo = FakeFinancePaymentRepository(
            accountsResult = PaymentReadResult.Success(
                listOf(
                    accountBalance("acc-cash-1", FinancialAccountType.CASH, currentBalance = 40_000L),
                    accountBalance("acc-cash-2", FinancialAccountType.CASH, currentBalance = -90_000L)
                )
            )
        )
        val viewModel = FinanceViewModel(repo)

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(
            CashBalanceMetricState.Success(totalCashBalance = -50_000L, activeCashAccountCount = 2),
            viewModel.uiState.value.cashBalanceState
        )
    }

    @Test
    fun `cash balance maps AuthorizationFailure and never masks as zero`() = runTest(testDispatcher) {
        val repo = FakeFinancePaymentRepository(
            accountsResult = PaymentReadResult.AuthorizationFailure(
                reason = PaymentAuthFailureReason.OWNER_ONLY_REQUIRED,
                message = "Hanya Owner aktif yang dapat melihat saldo kas."
            )
        )
        val viewModel = FinanceViewModel(repo)

        viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.uiState.value.cashBalanceState
        assertTrue(state is CashBalanceMetricState.Error)
        val failure = (state as CashBalanceMetricState.Error).failure
        assertTrue(failure is FinanceMetricFailure.Authorization)
        assertEquals(
            PaymentAuthFailureReason.OWNER_ONLY_REQUIRED,
            (failure as FinanceMetricFailure.Authorization).reason
        )
    }

    @Test
    fun `cash balance maps DatabaseFailure and never masks as zero`() = runTest(testDispatcher) {
        val repo = FakeFinancePaymentRepository(
            accountsResult = PaymentReadResult.DatabaseFailure("Gagal membaca akun keuangan.")
        )
        val viewModel = FinanceViewModel(repo)

        viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.uiState.value.cashBalanceState
        assertTrue(state is CashBalanceMetricState.Error)
        val failure = (state as CashBalanceMetricState.Error).failure
        assertTrue(failure is FinanceMetricFailure.Database)
        assertEquals("Gagal membaca akun keuangan.", (failure as FinanceMetricFailure.Database).message)
    }

    @Test
    fun `pending payments zero one many and over 200 always use totalCount with limit 1 offset 0`() = runTest(testDispatcher) {
        val cases = listOf(
            0 to emptyList(),
            1 to listOf(fakePendingPayment("p-1")),
            42 to listOf(fakePendingPayment("p-2")),
            257 to listOf(fakePendingPayment("p-3"))
        )

        cases.forEach { (expectedTotal, pageItems) ->
            val repo = FakeFinancePaymentRepository(
                historyResult = PaymentReadResult.Success(
                    PaymentHistoryPage(
                        businessId = "biz-1",
                        limit = 1,
                        offset = 0,
                        totalCount = expectedTotal,
                        items = pageItems
                    )
                )
            )
            val viewModel = FinanceViewModel(repo)

            viewModel.refresh()
            advanceUntilIdle()

            assertEquals(1, repo.historyQueries.size)
            val query = repo.historyQueries.single()
            assertEquals(PaymentRecordStatus.PENDING, query.statusFilter)
            assertEquals(1, query.limit)
            assertEquals(0, query.offset)
            assertEquals(
                PendingPaymentsMetricState.Success(totalCount = expectedTotal),
                viewModel.uiState.value.pendingPaymentsState
            )
        }
    }

    @Test
    fun `pending payments maps AuthorizationFailure and DatabaseFailure cleanly`() = runTest(testDispatcher) {
        val authRepo = FakeFinancePaymentRepository(
            historyResult = PaymentReadResult.AuthorizationFailure(
                reason = PaymentAuthFailureReason.OWNER_ONLY_REQUIRED,
                message = "Akses ditolak."
            )
        )
        val authVm = FinanceViewModel(authRepo)
        authVm.refresh()
        advanceUntilIdle()

        val authState = authVm.uiState.value.pendingPaymentsState
        assertTrue(authState is PendingPaymentsMetricState.Error)
        assertTrue((authState as PendingPaymentsMetricState.Error).failure is FinanceMetricFailure.Authorization)

        val dbRepo = FakeFinancePaymentRepository(
            historyResult = PaymentReadResult.DatabaseFailure("DB error pending")
        )
        val dbVm = FinanceViewModel(dbRepo)
        dbVm.refresh()
        advanceUntilIdle()

        val dbState = dbVm.uiState.value.pendingPaymentsState
        assertTrue(dbState is PendingPaymentsMetricState.Error)
        assertTrue((dbState as PendingPaymentsMetricState.Error).failure is FinanceMetricFailure.Database)
    }

    @Test
    fun `partial failure keeps successful metric intact and retry reloads only failed metric`() = runTest(testDispatcher) {
        val repo = FakeFinancePaymentRepository(
            accountsResult = PaymentReadResult.Success(
                listOf(accountBalance("acc-1", FinancialAccountType.CASH, currentBalance = 300_000L))
            ),
            historyResult = PaymentReadResult.DatabaseFailure("Pending read failed")
        )
        val viewModel = FinanceViewModel(repo)

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(
            CashBalanceMetricState.Success(totalCashBalance = 300_000L, activeCashAccountCount = 1),
            viewModel.uiState.value.cashBalanceState
        )
        assertTrue(viewModel.uiState.value.pendingPaymentsState is PendingPaymentsMetricState.Error)
        assertEquals(1, repo.accountsCallCount)
        assertEquals(1, repo.historyQueries.size)

        repo.historyResult = PaymentReadResult.Success(
            PaymentHistoryPage(
                businessId = "biz-1",
                limit = 1,
                offset = 0,
                totalCount = 7,
                items = listOf(fakePendingPayment("p-7"))
            )
        )
        viewModel.retryPendingPayments()
        advanceUntilIdle()

        assertEquals(1, repo.accountsCallCount)
        assertEquals(2, repo.historyQueries.size)
        assertEquals(
            CashBalanceMetricState.Success(totalCashBalance = 300_000L, activeCashAccountCount = 1),
            viewModel.uiState.value.cashBalanceState
        )
        assertEquals(
            PendingPaymentsMetricState.Success(totalCount = 7),
            viewModel.uiState.value.pendingPaymentsState
        )
    }

    @Test
    fun `retryCashBalance reloads only cash metric without touching pending metric`() = runTest(testDispatcher) {
        val repo = FakeFinancePaymentRepository(
            accountsResult = PaymentReadResult.DatabaseFailure("Cash read failed"),
            historyResult = PaymentReadResult.Success(
                PaymentHistoryPage(
                    businessId = "biz-1",
                    limit = 1,
                    offset = 0,
                    totalCount = 4,
                    items = listOf(fakePendingPayment("p-4"))
                )
            )
        )
        val viewModel = FinanceViewModel(repo)

        viewModel.refresh()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.cashBalanceState is CashBalanceMetricState.Error)
        assertEquals(
            PendingPaymentsMetricState.Success(totalCount = 4),
            viewModel.uiState.value.pendingPaymentsState
        )
        assertEquals(1, repo.accountsCallCount)
        assertEquals(1, repo.historyQueries.size)

        repo.accountsResult = PaymentReadResult.Success(
            listOf(accountBalance("acc-1", FinancialAccountType.CASH, currentBalance = 225_000L))
        )
        viewModel.retryCashBalance()
        advanceUntilIdle()

        assertEquals(2, repo.accountsCallCount)
        assertEquals(1, repo.historyQueries.size)
        assertEquals(
            CashBalanceMetricState.Success(totalCashBalance = 225_000L, activeCashAccountCount = 1),
            viewModel.uiState.value.cashBalanceState
        )
        assertEquals(
            PendingPaymentsMetricState.Success(totalCount = 4),
            viewModel.uiState.value.pendingPaymentsState
        )
    }

    @Test
    fun `refresh reloads both metrics shows Loading instead of stale values and resetForSessionChange clears state`() = runTest(testDispatcher) {
        val secondAccountsGate = CompletableDeferred<Unit>()
        val secondPendingGate = CompletableDeferred<Unit>()
        var accountsAttempt = 0
        var pendingAttempt = 0

        val repo = FakeFinancePaymentRepository(
            accountsHandler = {
                accountsAttempt += 1
                if (accountsAttempt == 2) {
                    secondAccountsGate.await()
                    PaymentReadResult.Success(
                        listOf(accountBalance("acc-1", FinancialAccountType.CASH, currentBalance = 175_000L))
                    )
                } else {
                    PaymentReadResult.Success(
                        listOf(accountBalance("acc-1", FinancialAccountType.CASH, currentBalance = 100_000L))
                    )
                }
            },
            historyHandler = {
                pendingAttempt += 1
                if (pendingAttempt == 2) {
                    secondPendingGate.await()
                    PaymentReadResult.Success(
                        PaymentHistoryPage(
                            businessId = "biz-1",
                            limit = 1,
                            offset = 0,
                            totalCount = 3,
                            items = listOf(fakePendingPayment("p-3"))
                        )
                    )
                } else {
                    PaymentReadResult.Success(
                        PaymentHistoryPage(
                            businessId = "biz-1",
                            limit = 1,
                            offset = 0,
                            totalCount = 1,
                            items = listOf(fakePendingPayment("p-1"))
                        )
                    )
                }
            }
        )
        val viewModel = FinanceViewModel(repo)

        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(
            CashBalanceMetricState.Success(totalCashBalance = 100_000L, activeCashAccountCount = 1),
            viewModel.uiState.value.cashBalanceState
        )
        assertEquals(
            PendingPaymentsMetricState.Success(totalCount = 1),
            viewModel.uiState.value.pendingPaymentsState
        )

        // Second refresh must clear stale success values to Loading while in-flight.
        viewModel.refresh()
        assertEquals(CashBalanceMetricState.Loading, viewModel.uiState.value.cashBalanceState)
        assertEquals(PendingPaymentsMetricState.Loading, viewModel.uiState.value.pendingPaymentsState)

        secondAccountsGate.complete(Unit)
        secondPendingGate.complete(Unit)
        advanceUntilIdle()
        assertEquals(2, repo.accountsCallCount)
        assertEquals(2, repo.historyQueries.size)
        assertEquals(
            CashBalanceMetricState.Success(totalCashBalance = 175_000L, activeCashAccountCount = 1),
            viewModel.uiState.value.cashBalanceState
        )
        assertEquals(
            PendingPaymentsMetricState.Success(totalCount = 3),
            viewModel.uiState.value.pendingPaymentsState
        )

        viewModel.resetForSessionChange()
        assertEquals(CashBalanceMetricState.Loading, viewModel.uiState.value.cashBalanceState)
        assertEquals(PendingPaymentsMetricState.Loading, viewModel.uiState.value.pendingPaymentsState)

        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(3, repo.accountsCallCount)
        assertEquals(3, repo.historyQueries.size)
    }

    @Test
    fun `stale slow query result never overwrites newer refresh result`() = runTest(testDispatcher) {
        val slowCashGate = CompletableDeferred<Unit>()
        val slowPendingGate = CompletableDeferred<Unit>()
        var cashCall = 0
        var pendingCall = 0

        val repo = FakeFinancePaymentRepository(
            accountsHandler = {
                val callIndex = ++cashCall
                if (callIndex == 1) {
                    slowCashGate.await()
                    PaymentReadResult.Success(
                        listOf(accountBalance("acc-1", FinancialAccountType.CASH, currentBalance = 50_000L))
                    )
                } else {
                    PaymentReadResult.Success(
                        listOf(accountBalance("acc-1", FinancialAccountType.CASH, currentBalance = 350_000L))
                    )
                }
            },
            historyHandler = {
                val callIndex = ++pendingCall
                if (callIndex == 1) {
                    slowPendingGate.await()
                    PaymentReadResult.Success(
                        PaymentHistoryPage(
                            businessId = "biz-1",
                            limit = 1,
                            offset = 0,
                            totalCount = 9,
                            items = listOf(fakePendingPayment("old-9"))
                        )
                    )
                } else {
                    PaymentReadResult.Success(
                        PaymentHistoryPage(
                            businessId = "biz-1",
                            limit = 1,
                            offset = 0,
                            totalCount = 2,
                            items = listOf(fakePendingPayment("new-2"))
                        )
                    )
                }
            }
        )
        val viewModel = FinanceViewModel(repo)

        // Start slow first request, then immediately trigger newer refresh.
        viewModel.refresh()
        testDispatcher.scheduler.runCurrent()
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(
            CashBalanceMetricState.Success(totalCashBalance = 350_000L, activeCashAccountCount = 1),
            viewModel.uiState.value.cashBalanceState
        )
        assertEquals(
            PendingPaymentsMetricState.Success(totalCount = 2),
            viewModel.uiState.value.pendingPaymentsState
        )

        // Even if the stale first call finishes afterwards, newer state must stay intact.
        slowCashGate.complete(Unit)
        slowPendingGate.complete(Unit)
        advanceUntilIdle()

        assertEquals(
            CashBalanceMetricState.Success(totalCashBalance = 350_000L, activeCashAccountCount = 1),
            viewModel.uiState.value.cashBalanceState
        )
        assertEquals(
            PendingPaymentsMetricState.Success(totalCount = 2),
            viewModel.uiState.value.pendingPaymentsState
        )
    }

    private fun accountBalance(
        id: String,
        type: FinancialAccountType,
        status: FinancialAccountStatus = FinancialAccountStatus.ACTIVE,
        openingBalance: Long = 0L,
        postedLedgerDelta: Long = 0L,
        currentBalance: Long
    ) = FinancialAccountBalance(
        account = FinancialAccountSummary(
            id = id,
            businessId = "biz-1",
            accountCode = id.uppercase(),
            accountName = "Account $id",
            accountType = type,
            providerName = null,
            accountNumberMasked = null,
            isDefault = false,
            status = status
        ),
        openingBalance = openingBalance,
        postedLedgerDelta = postedLedgerDelta,
        currentBalance = currentBalance
    )

    private fun fakePendingPayment(id: String) = PaymentComponentDetail(
        id = id,
        businessId = "biz-1",
        paymentNumber = "PAY-$id",
        idempotencyKey = "key-$id",
        payloadHash = "hash-$id",
        settlementId = "stl-1",
        payerCustomerId = "cust-1",
        paymentMethodId = "pm-1",
        paymentMethodLabel = "Transfer",
        financialAccountId = "acc-bank-1",
        payerName = "Pelanggan",
        payerType = PaymentPayerType.CUSTOMER,
        receivedAmount = 25_000L,
        changeAmount = 0L,
        netReceivedAmount = 25_000L,
        paymentStatus = PaymentRecordStatus.PENDING,
        referenceNumber = null,
        confirmedByUserId = null,
        confirmedAt = null,
        receivedByUserId = "usr-1",
        receivedAt = 1_000L,
        notes = null,
        orderAllocations = emptyList(),
        depositAllocations = emptyList(),
        creditAllocations = emptyList(),
        financialTransaction = null,
        accountTransaction = null
    )

    private class FakeFinancePaymentRepository(
        var accountsResult: PaymentReadResult<List<FinancialAccountBalance>> =
            PaymentReadResult.Success(emptyList()),
        var historyResult: PaymentReadResult<PaymentHistoryPage> =
            PaymentReadResult.Success(
                PaymentHistoryPage(
                    businessId = "biz-1",
                    limit = 1,
                    offset = 0,
                    totalCount = 0,
                    items = emptyList()
                )
            ),
        private val accountsGate: CompletableDeferred<Unit>? = null,
        private val accountsHandler: (suspend () -> PaymentReadResult<List<FinancialAccountBalance>>)? = null,
        private val historyHandler: (suspend (PaymentHistoryQuery) -> PaymentReadResult<PaymentHistoryPage>)? = null
    ) : PaymentRepository {

        var accountsCallCount: Int = 0
            private set

        val historyQueries: MutableList<PaymentHistoryQuery> = mutableListOf()

        override suspend fun listFinancialAccountsWithBalances(
            requestedBusinessId: String?
        ): PaymentReadResult<List<FinancialAccountBalance>> {
            accountsCallCount += 1
            accountsGate?.await()
            return accountsHandler?.invoke() ?: accountsResult
        }

        override suspend fun getPaymentHistory(
            query: PaymentHistoryQuery
        ): PaymentReadResult<PaymentHistoryPage> {
            historyQueries.add(query)
            return historyHandler?.invoke(query) ?: historyResult
        }

        override fun observeActivePaymentMethods(requestedBusinessId: String?): Flow<PaymentReadResult<List<PaymentMethodSummary>>> =
            emptyFlow()

        override suspend fun listActivePaymentMethods(requestedBusinessId: String?): PaymentReadResult<List<PaymentMethodSummary>> =
            error("Unused")

        override fun observeActivePaymentAccounts(requestedBusinessId: String?): Flow<PaymentReadResult<List<FinancialAccountSummary>>> =
            emptyFlow()

        override suspend fun listActivePaymentAccounts(requestedBusinessId: String?): PaymentReadResult<List<FinancialAccountSummary>> =
            error("Unused")

        override suspend fun getOrderPaymentSummary(
            orderId: String,
            requestedBusinessId: String?
        ): PaymentReadResult<OrderPaymentSummary> = error("Unused")

        override suspend fun createSettlementWithPayments(
            request: CreateSettlementWithPaymentsRequest
        ): PaymentMutationResult<PaymentSettlementDetail> = error("Unused")

        override suspend fun addPaymentToSettlement(
            request: AddPaymentToSettlementRequest
        ): PaymentMutationResult<PaymentSettlementDetail> = error("Unused")

        override suspend fun confirmNonCashPayment(
            request: ConfirmNonCashPaymentRequest
        ): PaymentMutationResult<PaymentSettlementDetail> = error("Unused")

        override suspend fun rejectPendingPayment(
            request: RejectPendingPaymentRequest
        ): PaymentMutationResult<PaymentSettlementDetail> = error("Unused")

        override suspend fun cancelSettlement(
            request: CancelSettlementRequest
        ): PaymentMutationResult<PaymentSettlementDetail> = error("Unused")

        override suspend fun approveOrRejectOrderAllocation(
            request: ApproveOrRejectOrderAllocationRequest
        ): PaymentMutationResult<PaymentSettlementDetail> = error("Unused")

        override suspend fun getSettlementDetail(
            settlementId: String,
            requestedBusinessId: String?
        ): PaymentReadResult<PaymentSettlementDetail> = error("Unused")

        override suspend fun listPaymentsForOrder(
            orderId: String,
            requestedBusinessId: String?,
            statusFilter: PaymentRecordStatus?
        ): PaymentReadResult<List<PaymentComponentDetail>> = error("Unused")
    }
}
