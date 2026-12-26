package com.nizamkhadijah.laundrymanagement.domain.finance

import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountBalance
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountType
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodType

enum class ExpensePaymentStatus {
    UNPAID,
    PARTIAL,
    PAID;

    companion object {
        fun fromStorage(value: String): ExpensePaymentStatus =
            entries.firstOrNull { it.name == value } ?: UNPAID
    }
}

enum class AccountAdjustmentCategory {
    OPENING_BALANCE,
    CASH_VARIANCE,
    DATA_CORRECTION,
    OTHER;

    companion object {
        fun fromStorage(value: String): AccountAdjustmentCategory =
            entries.firstOrNull { it.name == value } ?: OTHER
    }
}

enum class AccountAdjustmentStatus {
    PENDING,
    APPROVED,
    POSTED,
    REJECTED;

    companion object {
        fun fromStorage(value: String): AccountAdjustmentStatus =
            entries.firstOrNull { it.name == value } ?: PENDING
    }
}

enum class AccountTransferStatus {
    PENDING,
    COMPLETED,
    CANCELLED;

    companion object {
        fun fromStorage(value: String): AccountTransferStatus =
            entries.firstOrNull { it.name == value } ?: PENDING
    }
}

enum class OwnerFundingType {
    CAPITAL_CONTRIBUTION,
    CAPITAL_RETURN,
    OWNER_DRAWING,
    OWNER_LOAN_RECEIVED,
    OWNER_LOAN_REPAYMENT;

    val isInflow: Boolean
        get() = this == CAPITAL_CONTRIBUTION || this == OWNER_LOAN_RECEIVED

    companion object {
        fun fromStorage(value: String): OwnerFundingType =
            entries.firstOrNull { it.name == value } ?: CAPITAL_CONTRIBUTION
    }
}

enum class OwnerFundingStatus {
    PENDING,
    APPROVED,
    POSTED,
    REJECTED;

    companion object {
        fun fromStorage(value: String): OwnerFundingStatus =
            entries.firstOrNull { it.name == value } ?: PENDING
    }
}

enum class CashCountStatus {
    RECORDED,
    PENDING_APPROVAL,
    ADJUSTED,
    REJECTED;

    companion object {
        fun fromStorage(value: String): CashCountStatus =
            entries.firstOrNull { it.name == value } ?: RECORDED
    }
}

data class ExpenseCategorySummary(
    val id: String,
    val categoryCode: String,
    val categoryName: String,
    val description: String?,
    val status: String
)

data class ExpensePaymentSummary(
    val id: String,
    val financialAccountId: String,
    val financialAccountName: String,
    val paymentMethodId: String,
    val paymentMethodName: String,
    val paidAmount: Long,
    val paymentReference: String?,
    val paidAt: Long,
    val paymentStatus: String
)

data class ExpenseSummary(
    val id: String,
    val expenseNumber: String,
    val categoryId: String,
    val categoryName: String,
    val description: String,
    val totalAmount: Long,
    val paidAmount: Long,
    val expenseDate: Long,
    val dueDate: Long?,
    val paymentStatus: ExpensePaymentStatus,
    val allocations: List<ExpensePaymentSummary>,
    val createdAt: Long
)

data class AccountAdjustmentSummary(
    val id: String,
    val adjustmentNumber: String,
    val financialAccountId: String,
    val financialAccountName: String,
    val direction: CustomerBalanceTxDirection,
    val category: AccountAdjustmentCategory,
    val amount: Long,
    val reason: String,
    val evidenceReference: String?,
    val status: AccountAdjustmentStatus,
    val requestedByUserId: String,
    val approvedByUserId: String?,
    val approvedAt: Long?,
    val createdAt: Long
)

data class AccountTransferSummary(
    val id: String,
    val transferNumber: String,
    val fromAccountId: String,
    val fromAccountName: String,
    val toAccountId: String,
    val toAccountName: String,
    val transferAmount: Long,
    val transferFee: Long,
    val status: AccountTransferStatus,
    val transferReference: String?,
    val transferReason: String?,
    val completedAt: Long?,
    val createdAt: Long
)

data class OwnerFundingSummary(
    val id: String,
    val transactionNumber: String,
    val ownerUserId: String,
    val ownerName: String,
    val financialAccountId: String,
    val financialAccountName: String,
    val type: OwnerFundingType,
    val amount: Long,
    val transactionDate: Long,
    val description: String,
    val evidenceReference: String?,
    val status: OwnerFundingStatus,
    val approvedByUserId: String?,
    val approvedAt: Long?,
    val createdAt: Long
)

data class CashCountSummary(
    val id: String,
    val cashCountNumber: String,
    val financialAccountId: String,
    val financialAccountName: String,
    val ledgerBalanceSnapshot: Long,
    val physicalAmount: Long,
    val varianceAmount: Long,
    val countedByUserId: String,
    val countedAt: Long,
    val reason: String,
    val evidenceReference: String?,
    val status: CashCountStatus,
    val accountAdjustmentId: String?,
    val approvedByUserId: String?,
    val approvedAt: Long?,
    val createdAt: Long
)

data class LedgerEntrySummary(
    val id: String,
    val transactionType: String,
    val direction: String,
    val amount: Long,
    val status: String,
    val referenceId: String?,
    val accountLegsSummary: String,
    val createdAt: Long
)

data class LedgerReconciliationSummary(
    val accountBalances: List<FinancialAccountBalance>,
    val totalCashAndBankBalance: Long,
    val postedTransactionsWithoutAccountLegs: Int,
    val reversedTransactionsCount: Int,
    val isConsistent: Boolean
)

data class SaveFinancialAccountInput(
    val businessId: String? = null,
    val accountId: String? = null,
    val accountCode: String,
    val accountName: String,
    val accountType: FinancialAccountType,
    val providerName: String? = null,
    val accountNumberMasked: String? = null,
    val openingBalance: Long = 0L,
    val isDefault: Boolean = false,
    val status: FinancialAccountStatus = FinancialAccountStatus.ACTIVE
)

data class SavePaymentMethodInput(
    val businessId: String? = null,
    val methodId: String? = null,
    val methodCode: String,
    val methodName: String,
    val methodType: PaymentMethodType,
    val requiresManualConfirmation: Boolean = false,
    val defaultAccountId: String? = null,
    val status: PaymentMethodStatus = PaymentMethodStatus.ACTIVE
)

data class SaveExpenseCategoryInput(
    val businessId: String? = null,
    val categoryId: String? = null,
    val categoryCode: String,
    val categoryName: String,
    val description: String? = null,
    val status: String = "ACTIVE"
)

data class CreateExpenseInput(
    val businessId: String? = null,
    val categoryId: String,
    val description: String,
    val totalAmount: Long,
    val expenseDate: Long? = null,
    val dueDate: Long? = null,
    val payImmediately: Boolean = false,
    val paymentAccountId: String? = null,
    val paymentMethodId: String? = null,
    val paymentReference: String? = null
)

data class PayExpenseInput(
    val businessId: String? = null,
    val expenseId: String,
    val financialAccountId: String,
    val paymentMethodId: String,
    val paidAmount: Long,
    val paymentReference: String? = null
)

data class CreateAccountTransferInput(
    val businessId: String? = null,
    val fromAccountId: String,
    val toAccountId: String,
    val transferAmount: Long,
    val transferFee: Long = 0L,
    val transferReference: String? = null,
    val transferReason: String? = null,
    val idempotencyKey: String,
    val feeExpenseCategoryId: String? = null,
    val feePaymentMethodId: String? = null
)

data class CreateAccountAdjustmentInput(
    val businessId: String? = null,
    val financialAccountId: String,
    val direction: CustomerBalanceTxDirection,
    val category: AccountAdjustmentCategory,
    val amount: Long,
    val reason: String,
    val evidenceReference: String? = null,
    val postImmediately: Boolean = false
)

data class CreateOwnerFundingInput(
    val businessId: String? = null,
    val ownerUserId: String? = null,
    val financialAccountId: String,
    val type: OwnerFundingType,
    val amount: Long,
    val description: String,
    val evidenceReference: String? = null,
    val idempotencyKey: String,
    val postImmediately: Boolean = false
)

data class RecordCashCountInput(
    val businessId: String? = null,
    val financialAccountId: String,
    val physicalAmount: Long,
    val reason: String,
    val evidenceReference: String? = null
)

interface FinanceManagementRepository {
    suspend fun listAllFinancialAccounts(requestedBusinessId: String? = null): FinanceReadResult<List<FinancialAccountBalance>>
    suspend fun saveFinancialAccount(input: SaveFinancialAccountInput): FinanceMutationResult<FinancialAccountBalance>

    suspend fun listAllPaymentMethods(requestedBusinessId: String? = null): FinanceReadResult<List<PaymentMethodSummary>>
    suspend fun savePaymentMethod(input: SavePaymentMethodInput): FinanceMutationResult<PaymentMethodSummary>

    suspend fun listExpenseCategories(requestedBusinessId: String? = null): FinanceReadResult<List<ExpenseCategorySummary>>
    suspend fun saveExpenseCategory(input: SaveExpenseCategoryInput): FinanceMutationResult<ExpenseCategorySummary>

    suspend fun listExpenses(
        statusFilter: ExpensePaymentStatus? = null,
        requestedBusinessId: String? = null
    ): FinanceReadResult<List<ExpenseSummary>>
    suspend fun createExpense(input: CreateExpenseInput): FinanceMutationResult<ExpenseSummary>
    suspend fun payExpense(input: PayExpenseInput): FinanceMutationResult<ExpenseSummary>

    suspend fun listAccountTransfers(requestedBusinessId: String? = null): FinanceReadResult<List<AccountTransferSummary>>
    suspend fun createAndCompleteAccountTransfer(input: CreateAccountTransferInput): FinanceMutationResult<AccountTransferSummary>

    suspend fun listAccountAdjustments(requestedBusinessId: String? = null): FinanceReadResult<List<AccountAdjustmentSummary>>
    suspend fun createAccountAdjustment(input: CreateAccountAdjustmentInput): FinanceMutationResult<AccountAdjustmentSummary>
    suspend fun postAccountAdjustment(adjustmentId: String, requestedBusinessId: String? = null): FinanceMutationResult<AccountAdjustmentSummary>
    suspend fun rejectAccountAdjustment(adjustmentId: String, requestedBusinessId: String? = null): FinanceMutationResult<AccountAdjustmentSummary>

    suspend fun listOwnerFunding(requestedBusinessId: String? = null): FinanceReadResult<List<OwnerFundingSummary>>
    suspend fun createOwnerFunding(input: CreateOwnerFundingInput): FinanceMutationResult<OwnerFundingSummary>
    suspend fun postOwnerFunding(transactionId: String, requestedBusinessId: String? = null): FinanceMutationResult<OwnerFundingSummary>
    suspend fun rejectOwnerFunding(transactionId: String, requestedBusinessId: String? = null): FinanceMutationResult<OwnerFundingSummary>

    suspend fun listCashCounts(requestedBusinessId: String? = null): FinanceReadResult<List<CashCountSummary>>
    suspend fun recordCashCount(input: RecordCashCountInput): FinanceMutationResult<CashCountSummary>
    suspend fun approveAndAdjustCashCount(cashCountId: String, requestedBusinessId: String? = null): FinanceMutationResult<CashCountSummary>
    suspend fun rejectCashCount(cashCountId: String, requestedBusinessId: String? = null): FinanceMutationResult<CashCountSummary>

    suspend fun listLedgerEntries(
        typeFilter: String? = null,
        statusFilter: String? = null,
        requestedBusinessId: String? = null,
        limit: Int = 100,
        offset: Int = 0
    ): FinanceReadResult<List<LedgerEntrySummary>>

    suspend fun getReconciliationSummary(requestedBusinessId: String? = null): FinanceReadResult<LedgerReconciliationSummary>
}
