package com.nizamkhadijah.laundrymanagement.domain.finance

enum class ReceivableStatus {
    OPEN,
    PARTIAL,
    PAID,
    WRITTEN_OFF;

    companion object {
        fun fromStorage(value: String): ReceivableStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status piutang tidak dikenali: $value")
    }
}

data class ReceivableWriteOffSummary(
    val id: String,
    val receivableId: String,
    val amount: Long,
    val reason: String,
    val approvedByUserId: String,
    val createdAt: Long
)

data class ReceivableSummary(
    val id: String,
    val businessId: String,
    val customerId: String,
    val customerName: String,
    val orderId: String?,
    val orderNumber: String?,
    val receivableNumber: String,
    val originalAmount: Long,
    val outstandingAmount: Long,
    val writtenOffTotal: Long,
    val dueDate: Long?,
    val status: ReceivableStatus,
    val customerCreditLimitAmount: Long?,
    val writeOffs: List<ReceivableWriteOffSummary>,
    val createdAt: Long,
    val updatedAt: Long
)

data class CreateReceivableInput(
    val businessId: String? = null,
    val customerId: String,
    val orderId: String? = null,
    val originalAmount: Long,
    val dueDate: Long? = null,
    val reason: String? = null
)

data class WriteOffReceivableInput(
    val businessId: String? = null,
    val receivableId: String,
    val amount: Long,
    val reason: String
)

data class ReceivableOverview(
    val totalOpenOutstanding: Long,
    val openCount: Int,
    val overdueCount: Int,
    val items: List<ReceivableSummary>
)

interface ReceivableRepository {
    suspend fun getReceivableOverview(
        statusFilter: ReceivableStatus? = null,
        customerId: String? = null,
        requestedBusinessId: String? = null,
        limit: Int = 100,
        offset: Int = 0
    ): FinanceReadResult<ReceivableOverview>

    suspend fun createReceivable(input: CreateReceivableInput): FinanceMutationResult<ReceivableSummary>

    suspend fun writeOffReceivable(input: WriteOffReceivableInput): FinanceMutationResult<ReceivableSummary>

    suspend fun syncOrderReceivable(
        orderId: String,
        requestedBusinessId: String? = null
    ): FinanceMutationResult<ReceivableSummary?>
}
