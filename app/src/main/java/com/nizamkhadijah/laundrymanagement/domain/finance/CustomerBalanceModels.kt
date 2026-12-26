package com.nizamkhadijah.laundrymanagement.domain.finance

enum class CustomerBalanceAccountStatus {
    ACTIVE,
    INACTIVE;

    companion object {
        fun fromStorage(value: String): CustomerBalanceAccountStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status akun saldo pelanggan tidak dikenali: $value")
    }
}

enum class CustomerBalanceTxDirection {
    IN,
    OUT;

    companion object {
        fun fromStorage(value: String): CustomerBalanceTxDirection =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Arah transaksi saldo tidak dikenali: $value")
    }
}

enum class CustomerBalanceTransferStatus {
    PENDING,
    COMPLETED,
    CANCELLED;

    companion object {
        fun fromStorage(value: String): CustomerBalanceTransferStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status transfer saldo tidak dikenali: $value")
    }
}

data class CustomerDepositAccountSummary(
    val id: String,
    val customerId: String,
    val customerName: String,
    val depositNumber: String,
    val status: CustomerBalanceAccountStatus,
    val balance: Long,
    val createdAt: Long,
    val updatedAt: Long
)

data class CustomerDepositLedgerEntry(
    val id: String,
    val depositId: String,
    val transactionType: String,
    val direction: CustomerBalanceTxDirection,
    val amount: Long,
    val sourcePaymentId: String?,
    val sourceOrderId: String?,
    val settlementId: String?,
    val depositTransferId: String?,
    val referenceTransactionId: String?,
    val reason: String?,
    val createdByUserId: String?,
    val createdAt: Long
)

data class CustomerCreditAccountSummary(
    val id: String,
    val customerId: String,
    val customerName: String,
    val creditNumber: String,
    val status: CustomerBalanceAccountStatus,
    val balance: Long,
    val createdAt: Long,
    val updatedAt: Long
)

data class CustomerCreditLedgerEntry(
    val id: String,
    val creditId: String,
    val transactionType: String,
    val direction: CustomerBalanceTxDirection,
    val amount: Long,
    val sourcePaymentId: String?,
    val sourceOrderId: String?,
    val settlementId: String?,
    val creditTransferId: String?,
    val referenceTransactionId: String?,
    val reason: String?,
    val createdByUserId: String?,
    val createdAt: Long
)

data class BalanceTransferSummary(
    val id: String,
    val transferNumber: String,
    val sourceAccountId: String,
    val sourceAccountNumber: String,
    val destinationAccountId: String,
    val destinationAccountNumber: String,
    val amount: Long,
    val reason: String,
    val status: CustomerBalanceTransferStatus,
    val requestedByUserId: String,
    val approvedByUserId: String?,
    val completedAt: Long?,
    val createdAt: Long
)

data class CreateCustomerBalanceAccountInput(
    val businessId: String? = null,
    val customerId: String
)

data class PayOrderWithBalanceInput(
    val businessId: String? = null,
    val accountId: String,
    val orderId: String,
    val amount: Long,
    val settlementIdempotencyKey: String,
    val notes: String? = null
)

data class RefundToDepositInput(
    val businessId: String? = null,
    val depositId: String,
    val orderId: String,
    val amount: Long,
    val reason: String
)

data class AdjustCustomerBalanceInput(
    val businessId: String? = null,
    val accountId: String,
    val direction: CustomerBalanceTxDirection,
    val amount: Long,
    val reason: String
)

data class ReverseCustomerBalanceTxInput(
    val businessId: String? = null,
    val transactionId: String,
    val reason: String
)

data class CreateCreditTransferInput(
    val businessId: String? = null,
    val sourceCreditId: String,
    val destinationCreditId: String,
    val amount: Long,
    val reason: String,
    val idempotencyKey: String
)

data class BalanceOrderPaymentResult(
    val ledgerEntryId: String,
    val settlementId: String,
    val orderId: String,
    val amountApplied: Long,
    val newBalance: Long
)

interface CustomerBalanceRepository {
    suspend fun listDepositAccounts(
        customerId: String? = null,
        requestedBusinessId: String? = null
    ): FinanceReadResult<List<CustomerDepositAccountSummary>>

    suspend fun listDepositLedger(
        depositId: String,
        requestedBusinessId: String? = null
    ): FinanceReadResult<List<CustomerDepositLedgerEntry>>

    suspend fun listDepositTransfers(
        requestedBusinessId: String? = null
    ): FinanceReadResult<List<BalanceTransferSummary>>

    suspend fun createDepositAccount(
        input: CreateCustomerBalanceAccountInput
    ): FinanceMutationResult<CustomerDepositAccountSummary>

    suspend fun setDepositAccountStatus(
        depositId: String,
        status: CustomerBalanceAccountStatus,
        requestedBusinessId: String? = null
    ): FinanceMutationResult<CustomerDepositAccountSummary>

    suspend fun payOrderWithDeposit(
        input: PayOrderWithBalanceInput
    ): FinanceMutationResult<BalanceOrderPaymentResult>

    suspend fun refundOrderToDeposit(
        input: RefundToDepositInput
    ): FinanceMutationResult<CustomerDepositLedgerEntry>

    suspend fun adjustDeposit(
        input: AdjustCustomerBalanceInput
    ): FinanceMutationResult<CustomerDepositLedgerEntry>

    suspend fun reverseDepositTransaction(
        input: ReverseCustomerBalanceTxInput
    ): FinanceMutationResult<CustomerDepositLedgerEntry>

    suspend fun completeDepositTransfer(
        transferId: String,
        requestedBusinessId: String? = null
    ): FinanceMutationResult<BalanceTransferSummary>

    suspend fun cancelDepositTransfer(
        transferId: String,
        requestedBusinessId: String? = null
    ): FinanceMutationResult<BalanceTransferSummary>

    suspend fun listCreditAccounts(
        customerId: String? = null,
        requestedBusinessId: String? = null
    ): FinanceReadResult<List<CustomerCreditAccountSummary>>

    suspend fun listCreditLedger(
        creditId: String,
        requestedBusinessId: String? = null
    ): FinanceReadResult<List<CustomerCreditLedgerEntry>>

    suspend fun listCreditTransfers(
        requestedBusinessId: String? = null
    ): FinanceReadResult<List<BalanceTransferSummary>>

    suspend fun createCreditAccount(
        input: CreateCustomerBalanceAccountInput
    ): FinanceMutationResult<CustomerCreditAccountSummary>

    suspend fun setCreditAccountStatus(
        creditId: String,
        status: CustomerBalanceAccountStatus,
        requestedBusinessId: String? = null
    ): FinanceMutationResult<CustomerCreditAccountSummary>

    suspend fun payOrderWithCredit(
        input: PayOrderWithBalanceInput
    ): FinanceMutationResult<BalanceOrderPaymentResult>

    suspend fun adjustCredit(
        input: AdjustCustomerBalanceInput
    ): FinanceMutationResult<CustomerCreditLedgerEntry>

    suspend fun reverseCreditTransaction(
        input: ReverseCustomerBalanceTxInput
    ): FinanceMutationResult<CustomerCreditLedgerEntry>

    suspend fun createCreditTransfer(
        input: CreateCreditTransferInput
    ): FinanceMutationResult<BalanceTransferSummary>

    suspend fun completeCreditTransfer(
        transferId: String,
        requestedBusinessId: String? = null
    ): FinanceMutationResult<BalanceTransferSummary>

    suspend fun cancelCreditTransfer(
        transferId: String,
        requestedBusinessId: String? = null
    ): FinanceMutationResult<BalanceTransferSummary>
}
