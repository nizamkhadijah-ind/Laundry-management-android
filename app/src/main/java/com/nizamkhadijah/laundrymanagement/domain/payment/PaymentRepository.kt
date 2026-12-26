package com.nizamkhadijah.laundrymanagement.domain.payment

import kotlinx.coroutines.flow.Flow

/**
 * Domain repository boundary for M5-PAY-02 payment operations.
 *
 * All operations resolve authority from the active authenticated session store,
 * enforce `M5_FINANCE_PERMISSION_CONTRACT.md`, keep one atomic Room transaction
 * per state-changing operation, and never leak Room entities.
 */
interface PaymentRepository {

    fun observeActivePaymentMethods(
        requestedBusinessId: String? = null
    ): Flow<PaymentReadResult<List<PaymentMethodSummary>>>

    suspend fun listActivePaymentMethods(
        requestedBusinessId: String? = null
    ): PaymentReadResult<List<PaymentMethodSummary>>

    fun observeActivePaymentAccounts(
        requestedBusinessId: String? = null
    ): Flow<PaymentReadResult<List<FinancialAccountSummary>>>

    suspend fun listActivePaymentAccounts(
        requestedBusinessId: String? = null
    ): PaymentReadResult<List<FinancialAccountSummary>>

    suspend fun listFinancialAccountsWithBalances(
        requestedBusinessId: String? = null
    ): PaymentReadResult<List<FinancialAccountBalance>>

    suspend fun getOrderPaymentSummary(
        orderId: String,
        requestedBusinessId: String? = null
    ): PaymentReadResult<OrderPaymentSummary>

    suspend fun createSettlementWithPayments(
        request: CreateSettlementWithPaymentsRequest
    ): PaymentMutationResult<PaymentSettlementDetail>

    suspend fun addPaymentToSettlement(
        request: AddPaymentToSettlementRequest
    ): PaymentMutationResult<PaymentSettlementDetail>

    suspend fun confirmNonCashPayment(
        request: ConfirmNonCashPaymentRequest
    ): PaymentMutationResult<PaymentSettlementDetail>

    suspend fun rejectPendingPayment(
        request: RejectPendingPaymentRequest
    ): PaymentMutationResult<PaymentSettlementDetail>

    suspend fun cancelSettlement(
        request: CancelSettlementRequest
    ): PaymentMutationResult<PaymentSettlementDetail>

    suspend fun approveOrRejectOrderAllocation(
        request: ApproveOrRejectOrderAllocationRequest
    ): PaymentMutationResult<PaymentSettlementDetail>

    suspend fun reverseConfirmedPayment(
        request: ReverseConfirmedPaymentRequest
    ): PaymentMutationResult<PaymentSettlementDetail> =
        PaymentMutationResult.LifecycleRejected("Reversal pembayaran belum diimplementasikan.")

    suspend fun listPendingApprovalAllocations(
        requestedBusinessId: String? = null
    ): PaymentReadResult<List<PendingApprovalAllocationSummary>> =
        PaymentReadResult.Success(emptyList())

    suspend fun getSettlementDetail(
        settlementId: String,
        requestedBusinessId: String? = null
    ): PaymentReadResult<PaymentSettlementDetail>

    suspend fun getPaymentHistory(
        query: PaymentHistoryQuery = PaymentHistoryQuery()
    ): PaymentReadResult<PaymentHistoryPage>

    suspend fun listPaymentsForOrder(
        orderId: String,
        requestedBusinessId: String? = null,
        statusFilter: PaymentRecordStatus? = null
    ): PaymentReadResult<List<PaymentComponentDetail>>
}
