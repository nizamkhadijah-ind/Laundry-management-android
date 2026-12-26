package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerBalanceAccountStatus
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerBalanceRepository
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerCreditAccountSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerDepositAccountSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceReadResult
import com.nizamkhadijah.laundrymanagement.domain.finance.PayOrderWithBalanceInput
import com.nizamkhadijah.laundrymanagement.domain.finance.RefundRepository
import com.nizamkhadijah.laundrymanagement.domain.finance.RequestRefundInput
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.payment.CreatePaymentComponentInput
import com.nizamkhadijah.laundrymanagement.domain.payment.CreateSettlementWithPaymentsRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.OrderAllocationInput
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAllocationsInput
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodType
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMutationResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentPayerType
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentReadResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRepository
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentComponentDetail
import com.nizamkhadijah.laundrymanagement.domain.payment.ReverseConfirmedPaymentRequest
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OrderExtendedPaymentUiState(
    val orderId: String? = null,
    val customerId: String? = null,
    val activeRole: UserRole? = null,
    val isAvailable: Boolean = false,
    val isBusy: Boolean = false,
    val orderPayments: List<PaymentComponentDetail> = emptyList(),
    val nonCashMethods: List<PaymentMethodSummary> = emptyList(),
    val allActiveMethods: List<PaymentMethodSummary> = emptyList(),
    val activeAccounts: List<FinancialAccountSummary> = emptyList(),
    val customerDeposits: List<CustomerDepositAccountSummary> = emptyList(),
    val customerCredits: List<CustomerCreditAccountSummary> = emptyList(),
    val feedbackMessage: String? = null,
    val isFeedbackError: Boolean = false
)

@Immutable
data class OrderExtendedPaymentActions(
    val onRefresh: () -> Unit = {},
    val onDismissFeedback: () -> Unit = {},
    val onSubmitNonCashPending: (methodId: String, accountId: String, amount: Long, reference: String?, notes: String?) -> Unit = { _, _, _, _, _ -> },
    val onPayWithDeposit: (depositId: String, amount: Long, notes: String?) -> Unit = { _, _, _ -> },
    val onPayWithCredit: (creditId: String, amount: Long, notes: String?) -> Unit = { _, _, _ -> },
    val onRequestRefund: (paymentId: String, amount: Long, methodId: String, accountId: String, reason: String) -> Unit = { _, _, _, _, _ -> },
    val onReversePayment: (paymentId: String, reason: String) -> Unit = { _, _ -> }
)

class OrderExtendedPaymentViewModel(
    private val paymentRepository: PaymentRepository,
    private val refundRepository: RefundRepository,
    private val customerBalanceRepository: CustomerBalanceRepository,
    private val onOrderPaymentMutated: () -> Unit = {}
) : ViewModel() {

    private val _uiState = MutableStateFlow(OrderExtendedPaymentUiState())
    val uiState: StateFlow<OrderExtendedPaymentUiState> = _uiState.asStateFlow()

    fun bindOrderContext(orderId: String?, customerId: String?, role: UserRole?) {
        val cleanOrder = orderId?.trim()?.takeIf { it.isNotEmpty() }
        val cleanCustomer = customerId?.trim()?.takeIf { it.isNotEmpty() }
        val cur = _uiState.value
        if (cur.orderId == cleanOrder && cur.customerId == cleanCustomer && cur.activeRole == role) return
        _uiState.value = OrderExtendedPaymentUiState(
            orderId = cleanOrder,
            customerId = cleanCustomer,
            activeRole = role,
            isAvailable = cleanOrder != null && role != null
        )
        if (cleanOrder != null && role != null) {
            refresh()
        }
    }

    fun resetForSessionChange() {
        _uiState.value = OrderExtendedPaymentUiState()
    }

    fun dismissFeedback() {
        _uiState.update { it.copy(feedbackMessage = null, isFeedbackError = false) }
    }

    fun refresh() {
        val orderId = _uiState.value.orderId ?: return
        val customerId = _uiState.value.customerId
        viewModelScope.launch {
            try {
                val paymentsRes = paymentRepository.listPaymentsForOrder(orderId = orderId)
                val methodsRes = paymentRepository.observeActivePaymentMethods().first()
                val accountsRes = paymentRepository.observeActivePaymentAccounts().first()
                val depositsRes = if (customerId != null) {
                    customerBalanceRepository.listDepositAccounts(customerId = customerId)
                } else null
                val creditsRes = if (customerId != null) {
                    customerBalanceRepository.listCreditAccounts(customerId = customerId)
                } else null

                val allMethods = (methodsRes as? PaymentReadResult.Success)?.data.orEmpty()
                val activeAccounts = (accountsRes as? PaymentReadResult.Success)?.data
                    ?.filter { it.status == FinancialAccountStatus.ACTIVE }.orEmpty()
                val deposits = (depositsRes as? FinanceReadResult.Success)?.data
                    ?.filter { it.status == CustomerBalanceAccountStatus.ACTIVE && it.balance > 0L }.orEmpty()
                val credits = (creditsRes as? FinanceReadResult.Success)?.data
                    ?.filter { it.status == CustomerBalanceAccountStatus.ACTIVE && it.balance > 0L }.orEmpty()

                _uiState.update { state ->
                    if (state.orderId != orderId) return@update state
                    state.copy(
                        orderPayments = (paymentsRes as? PaymentReadResult.Success)?.data.orEmpty(),
                        allActiveMethods = allMethods,
                        nonCashMethods = allMethods.filter { it.methodType != PaymentMethodType.CASH },
                        activeAccounts = activeAccounts,
                        customerDeposits = deposits,
                        customerCredits = credits
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep UI safe without exposing internal error details
            }
        }
    }

    fun submitNonCashPending(
        methodId: String,
        accountId: String,
        amount: Long,
        reference: String?,
        notes: String?
    ) {
        val state = _uiState.value
        val orderId = state.orderId ?: return
        val customerId = state.customerId ?: return
        if (state.isBusy || amount <= 0L) return
        _uiState.update { it.copy(isBusy = true, feedbackMessage = null) }
        viewModelScope.launch {
            try {
                val request = CreateSettlementWithPaymentsRequest(
                    settlementIdempotencyKey = "nc-settle-${UUID.randomUUID()}",
                    notes = notes?.trim()?.takeIf { it.isNotEmpty() },
                    components = listOf(
                        CreatePaymentComponentInput(
                            idempotencyKey = "nc-comp-${UUID.randomUUID()}",
                            paymentMethodId = methodId,
                            financialAccountId = accountId,
                            payerType = PaymentPayerType.CUSTOMER,
                            payerCustomerId = customerId,
                            receivedAmount = amount,
                            changeAmount = 0L,
                            referenceNumber = reference?.trim()?.takeIf { it.isNotEmpty() },
                            notes = notes?.trim()?.takeIf { it.isNotEmpty() },
                            allocations = PaymentAllocationsInput()
                        )
                    )
                )
                when (val res = paymentRepository.createSettlementWithPayments(request)) {
                    is PaymentMutationResult.Success -> {
                        finish("Pembayaran non-tunai dicatat sebagai PENDING (menunggu konfirmasi Owner).", false)
                        onOrderPaymentMutated()
                        refresh()
                    }
                    is PaymentMutationResult.AuthorizationFailure -> finish(res.message, true)
                    is PaymentMutationResult.ValidationFailure -> finish(res.message, true)
                    is PaymentMutationResult.NotFound -> finish(res.message, true)
                    is PaymentMutationResult.NotEligible -> finish(res.message, true)
                    is PaymentMutationResult.IdempotencyConflict -> finish(res.message, true)
                    is PaymentMutationResult.LifecycleRejected -> finish(res.message, true)
                    is PaymentMutationResult.DatabaseFailure -> finish(res.message, true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                finish("Gagal mencatat pembayaran non-tunai.", true)
            }
        }
    }

    fun payWithDeposit(depositId: String, amount: Long, notes: String?) {
        val state = _uiState.value
        val orderId = state.orderId ?: return
        if (state.isBusy || amount <= 0L) return
        _uiState.update { it.copy(isBusy = true, feedbackMessage = null) }
        viewModelScope.launch {
            handleFinanceMutation(
                "Pembayaran menggunakan saldo deposit berhasil.",
                customerBalanceRepository.payOrderWithDeposit(
                    PayOrderWithBalanceInput(
                        accountId = depositId,
                        orderId = orderId,
                        amount = amount,
                        settlementIdempotencyKey = "dep-pay-${UUID.randomUUID()}",
                        notes = notes?.trim()?.takeIf { it.isNotEmpty() }
                    )
                )
            )
        }
    }

    fun payWithCredit(creditId: String, amount: Long, notes: String?) {
        val state = _uiState.value
        val orderId = state.orderId ?: return
        if (state.isBusy || amount <= 0L) return
        _uiState.update { it.copy(isBusy = true, feedbackMessage = null) }
        viewModelScope.launch {
            handleFinanceMutation(
                "Pembayaran menggunakan saldo kredit berhasil.",
                customerBalanceRepository.payOrderWithCredit(
                    PayOrderWithBalanceInput(
                        accountId = creditId,
                        orderId = orderId,
                        amount = amount,
                        settlementIdempotencyKey = "crd-pay-${UUID.randomUUID()}",
                        notes = notes?.trim()?.takeIf { it.isNotEmpty() }
                    )
                )
            )
        }
    }

    fun requestRefund(paymentId: String, amount: Long, methodId: String, accountId: String, reason: String) {
        val state = _uiState.value
        val orderId = state.orderId ?: return
        if (state.isBusy || amount <= 0L || reason.trim().isEmpty()) return
        _uiState.update { it.copy(isBusy = true, feedbackMessage = null) }
        viewModelScope.launch {
            handleFinanceMutation(
                "Pengajuan refund berhasil dikirim (menunggu persetujuan Owner).",
                refundRepository.requestRefund(
                    RequestRefundInput(
                        paymentId = paymentId,
                        orderId = orderId,
                        refundAmount = amount,
                        refundMethodId = methodId,
                        refundAccountId = accountId,
                        reason = reason.trim()
                    )
                )
            )
        }
    }

    fun reversePayment(paymentId: String, reason: String) {
        val state = _uiState.value
        if (state.isBusy || reason.trim().isEmpty()) return
        _uiState.update { it.copy(isBusy = true, feedbackMessage = null) }
        viewModelScope.launch {
            try {
                when (val res = paymentRepository.reverseConfirmedPayment(
                    ReverseConfirmedPaymentRequest(paymentId = paymentId, reason = reason.trim())
                )) {
                    is PaymentMutationResult.Success -> {
                        finish("Pembayaran berhasil di-reversal.", false)
                        onOrderPaymentMutated()
                        refresh()
                    }
                    is PaymentMutationResult.AuthorizationFailure -> finish(res.message, true)
                    is PaymentMutationResult.ValidationFailure -> finish(res.message, true)
                    is PaymentMutationResult.NotFound -> finish(res.message, true)
                    is PaymentMutationResult.NotEligible -> finish(res.message, true)
                    is PaymentMutationResult.IdempotencyConflict -> finish(res.message, true)
                    is PaymentMutationResult.LifecycleRejected -> finish(res.message, true)
                    is PaymentMutationResult.DatabaseFailure -> finish(res.message, true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                finish("Gagal melakukan reversal pembayaran.", true)
            }
        }
    }

    private fun handleFinanceMutation(successMsg: String, result: FinanceMutationResult<*>) {
        when (result) {
            is FinanceMutationResult.Success -> {
                finish(successMsg, false)
                onOrderPaymentMutated()
                refresh()
            }
            is FinanceMutationResult.AuthorizationFailure -> finish(result.message, true)
            is FinanceMutationResult.ValidationFailure -> finish(result.message, true)
            is FinanceMutationResult.NotFound -> finish(result.message, true)
            is FinanceMutationResult.NotEligible -> finish(result.message, true)
            is FinanceMutationResult.IdempotencyConflict -> finish(result.message, true)
            is FinanceMutationResult.LifecycleRejected -> finish(result.message, true)
            is FinanceMutationResult.DatabaseFailure -> finish(result.message, true)
        }
    }

    private fun finish(msg: String, isError: Boolean) {
        _uiState.update { it.copy(isBusy = false, feedbackMessage = msg, isFeedbackError = isError) }
    }

    class Factory(
        private val paymentRepositoryProvider: () -> PaymentRepository,
        private val refundRepositoryProvider: () -> RefundRepository,
        private val customerBalanceRepositoryProvider: () -> CustomerBalanceRepository,
        private val onOrderPaymentMutated: () -> Unit = {}
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(OrderExtendedPaymentViewModel::class.java)) {
                "Unknown ViewModel class: ${modelClass.name}"
            }
            return OrderExtendedPaymentViewModel(
                paymentRepository = paymentRepositoryProvider(),
                refundRepository = refundRepositoryProvider(),
                customerBalanceRepository = customerBalanceRepositoryProvider(),
                onOrderPaymentMutated = onOrderPaymentMutated
            ) as T
        }
    }
}
