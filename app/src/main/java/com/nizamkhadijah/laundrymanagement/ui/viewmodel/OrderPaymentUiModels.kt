package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountType
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodSummary

data class ReceiveCashPaymentDialogState(
    val orderId: String,
    val orderNumber: String,
    val customerId: String,
    val customerName: String?,
    val outstandingAmount: Long,
    val settlementIdempotencyKey: String,
    val componentIdempotencyKey: String,
    val isOptionsLoading: Boolean = false,
    val optionsErrorMessage: String? = null,
    val cashMethods: List<PaymentMethodSummary> = emptyList(),
    val activeAccounts: List<FinancialAccountSummary> = emptyList(),
    val selectedMethodId: String? = null,
    val selectedAccountId: String? = null,
    val receivedAmountInput: String = "",
    val changeAmountInput: String = "",
    val notesInput: String = "",
    val validationErrorMessage: String? = null,
    val submitErrorMessage: String? = null,
    val isIdempotencyConflict: Boolean = false
) {
    val selectedMethod: PaymentMethodSummary?
        get() = cashMethods.firstOrNull { it.id == selectedMethodId }

    val compatibleAccounts: List<FinancialAccountSummary>
        get() {
            val method = selectedMethod ?: return emptyList()
            val cashAccounts = activeAccounts.filter {
                it.status == FinancialAccountStatus.ACTIVE &&
                    it.accountType == FinancialAccountType.CASH
            }
            return if (method.defaultAccountId != null) {
                cashAccounts.filter { it.id == method.defaultAccountId }
            } else {
                cashAccounts
            }
        }

    val selectedAccount: FinancialAccountSummary?
        get() = compatibleAccounts.firstOrNull { it.id == selectedAccountId }

    val parsedReceivedAmount: Long?
        get() = receivedAmountInput.trim().takeIf { it.isNotEmpty() }?.toLongOrNull()

    val parsedChangeAmount: Long?
        get() {
            val trimmed = changeAmountInput.trim()
            return if (trimmed.isEmpty()) 0L else trimmed.toLongOrNull()
        }

    val computedNetAllocatedAmount: Long?
        get() {
            val received = parsedReceivedAmount ?: return null
            val change = parsedChangeAmount ?: return null
            if (received <= 0L || change < 0L || change >= received) return null
            return received - change
        }

    val canSubmit: Boolean
        get() = !isOptionsLoading &&
            optionsErrorMessage == null &&
            !isIdempotencyConflict &&
            selectedMethod != null &&
            selectedAccount != null &&
            selectedAccount?.status == FinancialAccountStatus.ACTIVE &&
            selectedAccount?.accountType == FinancialAccountType.CASH &&
            computedNetAllocatedAmount != null &&
            (computedNetAllocatedAmount ?: 0L) <= outstandingAmount &&
            validationErrorMessage == null
}
