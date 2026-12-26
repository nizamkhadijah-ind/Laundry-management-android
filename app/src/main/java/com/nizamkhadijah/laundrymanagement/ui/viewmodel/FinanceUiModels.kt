package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import androidx.compose.runtime.Immutable
import com.nizamkhadijah.laundrymanagement.domain.finance.AccountAdjustmentCategory
import com.nizamkhadijah.laundrymanagement.domain.finance.AccountAdjustmentSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.AccountTransferSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.CashCountSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateAccountAdjustmentInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateAccountTransferInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateCustomerBalanceAccountInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateExpenseInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateOwnerFundingInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerBalanceAccountStatus
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerBalanceTxDirection
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerCreditAccountSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerDepositAccountSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.ExpenseCategorySummary
import com.nizamkhadijah.laundrymanagement.domain.finance.ExpenseSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.LedgerEntrySummary
import com.nizamkhadijah.laundrymanagement.domain.finance.LedgerReconciliationSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.OwnerFundingSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.PayExpenseInput
import com.nizamkhadijah.laundrymanagement.domain.finance.ReceivableOverview
import com.nizamkhadijah.laundrymanagement.domain.finance.RecordCashCountInput
import com.nizamkhadijah.laundrymanagement.domain.finance.RefundSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.SaveExpenseCategoryInput
import com.nizamkhadijah.laundrymanagement.domain.finance.SaveFinancialAccountInput
import com.nizamkhadijah.laundrymanagement.domain.finance.SavePaymentMethodInput
import com.nizamkhadijah.laundrymanagement.domain.finance.WriteOffReceivableInput
import com.nizamkhadijah.laundrymanagement.domain.model.Customer
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateConfig
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateWithCurrentVersion
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountBalance
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentComponentDetail

enum class FinanceTab(val labelResId: Int? = null, val defaultLabel: String) {
    SUMMARY(defaultLabel = "Ringkasan"),
    PAYMENTS(defaultLabel = "Pembayaran"),
    RECEIVABLES_BALANCES(defaultLabel = "Piutang & Saldo"),
    ACCOUNTS_EXPENSES(defaultLabel = "Akun & Biaya"),
    CONTROL(defaultLabel = "Kontrol Kas"),
    RECEIPT_TEMPLATES(defaultLabel = "Template Nota")
}

data class FinanceActionFeedback(
    val message: String,
    val isError: Boolean
)

data class FinanceWorkspaceState(
    val activeBusinessId: String = "",
    val isLoading: Boolean = false,
    val pendingPayments: List<PaymentComponentDetail> = emptyList(),
    val recentPayments: List<PaymentComponentDetail> = emptyList(),
    val refunds: List<RefundSummary> = emptyList(),
    val receivableOverview: ReceivableOverview? = null,
    val depositAccounts: List<CustomerDepositAccountSummary> = emptyList(),
    val creditAccounts: List<CustomerCreditAccountSummary> = emptyList(),
    val customers: List<Customer> = emptyList(),
    val financialAccounts: List<FinancialAccountBalance> = emptyList(),
    val paymentMethods: List<PaymentMethodSummary> = emptyList(),
    val expenseCategories: List<ExpenseCategorySummary> = emptyList(),
    val expenses: List<ExpenseSummary> = emptyList(),
    val accountTransfers: List<AccountTransferSummary> = emptyList(),
    val accountAdjustments: List<AccountAdjustmentSummary> = emptyList(),
    val ownerFunding: List<OwnerFundingSummary> = emptyList(),
    val cashCounts: List<CashCountSummary> = emptyList(),
    val ledgerEntries: List<LedgerEntrySummary> = emptyList(),
    val reconciliation: LedgerReconciliationSummary? = null,
    val receiptTemplates: List<ReceiptTemplateWithCurrentVersion> = emptyList(),
    val errorMessage: String? = null
)

@Immutable
data class FinanceUiActions(
    val onSelectTab: (FinanceTab) -> Unit = {},
    val onRefreshWorkspace: () -> Unit = {},
    val onDismissFeedback: () -> Unit = {},
    val onConfirmPendingPayment: (paymentId: String, reference: String?, notes: String?) -> Unit = { _, _, _ -> },
    val onRejectPendingPayment: (paymentId: String, reason: String) -> Unit = { _, _ -> },
    val onReversePayment: (paymentId: String, reason: String) -> Unit = { _, _ -> },
    val onApproveRefund: (refundId: String) -> Unit = {},
    val onRejectRefund: (refundId: String, reason: String) -> Unit = { _, _ -> },
    val onPayRefund: (refundId: String) -> Unit = {},
    val onWriteOffReceivable: (WriteOffReceivableInput) -> Unit = {},
    val onCreateDepositAccount: (CreateCustomerBalanceAccountInput) -> Unit = {},
    val onAdjustDeposit: (accountId: String, direction: CustomerBalanceTxDirection, amount: Long, reason: String) -> Unit = { _, _, _, _ -> },
    val onSetDepositStatus: (depositId: String, status: CustomerBalanceAccountStatus) -> Unit = { _, _ -> },
    val onCreateCreditAccount: (CreateCustomerBalanceAccountInput) -> Unit = {},
    val onAdjustCredit: (accountId: String, direction: CustomerBalanceTxDirection, amount: Long, reason: String) -> Unit = { _, _, _, _ -> },
    val onSetCreditStatus: (creditId: String, status: CustomerBalanceAccountStatus) -> Unit = { _, _ -> },
    val onSaveFinancialAccount: (SaveFinancialAccountInput) -> Unit = {},
    val onSavePaymentMethod: (SavePaymentMethodInput) -> Unit = {},
    val onSaveExpenseCategory: (SaveExpenseCategoryInput) -> Unit = {},
    val onCreateExpense: (CreateExpenseInput) -> Unit = {},
    val onPayExpense: (PayExpenseInput) -> Unit = {},
    val onCreateAccountTransfer: (CreateAccountTransferInput) -> Unit = {},
    val onCreateAccountAdjustment: (CreateAccountAdjustmentInput) -> Unit = {},
    val onPostAccountAdjustment: (String) -> Unit = {},
    val onRejectAccountAdjustment: (String) -> Unit = {},
    val onCreateOwnerFunding: (CreateOwnerFundingInput) -> Unit = {},
    val onPostOwnerFunding: (String) -> Unit = {},
    val onRejectOwnerFunding: (String) -> Unit = {},
    val onRecordCashCount: (RecordCashCountInput) -> Unit = {},
    val onApproveCashCount: (String) -> Unit = {},
    val onRejectCashCount: (String) -> Unit = {},
    val onCreateReceiptTemplate: (name: String, type: ReceiptDocumentType, config: ReceiptTemplateConfig, setDefault: Boolean) -> Unit = { _, _, _, _ -> },
    val onPublishReceiptTemplateVersion: (templateId: String, config: ReceiptTemplateConfig) -> Unit = { _, _ -> },
    val onSetDefaultReceiptTemplate: (String) -> Unit = {},
    val onSetReceiptTemplateStatus: (String, ReceiptTemplateStatus) -> Unit = { _, _ -> }
)

internal fun defaultAdjustmentCategoryForVariance(): AccountAdjustmentCategory =
    AccountAdjustmentCategory.CASH_VARIANCE
