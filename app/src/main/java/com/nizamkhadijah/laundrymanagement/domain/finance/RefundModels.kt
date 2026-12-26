package com.nizamkhadijah.laundrymanagement.domain.finance

enum class RefundStatus {
    REQUESTED,
    APPROVED,
    REJECTED,
    PAID;

    companion object {
        fun fromStorage(value: String): RefundStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status refund tidak dikenali: $value")
    }
}

data class RefundSummary(
    val id: String,
    val businessId: String,
    val refundNumber: String,
    val paymentId: String,
    val paymentNumber: String?,
    val orderId: String?,
    val orderNumber: String?,
    val refundAmount: Long,
    val refundMethodId: String,
    val refundMethodName: String,
    val refundAccountId: String,
    val refundAccountName: String,
    val reason: String,
    val refundStatus: RefundStatus,
    val requestedByUserId: String,
    val approvedByUserId: String?,
    val paidAt: Long?,
    val createdAt: Long
)

data class RequestRefundInput(
    val businessId: String? = null,
    val paymentId: String,
    val orderId: String? = null,
    val refundAmount: Long,
    val refundMethodId: String,
    val refundAccountId: String,
    val reason: String
)

data class ProcessRefundDecisionInput(
    val businessId: String? = null,
    val refundId: String,
    val reason: String? = null
)

interface RefundRepository {
    suspend fun listRefunds(
        statusFilter: RefundStatus? = null,
        requestedBusinessId: String? = null,
        limit: Int = 100,
        offset: Int = 0
    ): FinanceReadResult<List<RefundSummary>>

    suspend fun listRefundsForOrder(
        orderId: String,
        requestedBusinessId: String? = null
    ): FinanceReadResult<List<RefundSummary>>

    suspend fun requestRefund(input: RequestRefundInput): FinanceMutationResult<RefundSummary>

    suspend fun approveRefund(input: ProcessRefundDecisionInput): FinanceMutationResult<RefundSummary>

    suspend fun rejectRefund(input: ProcessRefundDecisionInput): FinanceMutationResult<RefundSummary>

    suspend fun payRefund(input: ProcessRefundDecisionInput): FinanceMutationResult<RefundSummary>
}
