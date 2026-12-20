package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountType
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRecordStatus

data class CreatedOrderPaymentRef(
    val orderId: String,
    val paymentId: String,
    val paymentNumber: String,
    val paymentStatus: PaymentRecordStatus,
    val netReceivedAmount: Long,
    val paymentMethodLabel: String = "",
    val receivedAt: Long? = null
)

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

    val computedNetAllocatedAmount: Long?
        get() {
            val received = parsedReceivedAmount ?: return null
            if (received <= 0L || outstandingAmount <= 0L) return null
            return minOf(received, outstandingAmount)
        }

    val computedChangeAmount: Long?
        get() {
            val received = parsedReceivedAmount ?: return null
            if (received <= 0L || outstandingAmount <= 0L) return null
            return (received - outstandingAmount).coerceAtLeast(0L)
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
            computedChangeAmount != null &&
            (computedNetAllocatedAmount ?: 0L) <= outstandingAmount &&
            validationErrorMessage == null
}
