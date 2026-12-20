package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetailResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderReadRepository
import com.nizamkhadijah.laundrymanagement.domain.payment.CreatePaymentComponentInput
import com.nizamkhadijah.laundrymanagement.domain.payment.CreateSettlementWithPaymentsRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountType
import com.nizamkhadijah.laundrymanagement.domain.payment.OrderAllocationInput
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAllocationsInput
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMutationResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentPayerType
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentReadResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRepository
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentSettlementDetail
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class OrderPaymentCoordinator(
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<OrderCreationUiState>,
    private val paymentRepository: PaymentRepository?,
    private val orderReadRepository: OrderReadRepository?,
    private val uuidProvider: () -> String,
    private val onOrdersListRefreshNeeded: () -> Unit
) {
    private val summaryLoadVersion = AtomicLong(0L)
    private val optionsLoadVersion = AtomicLong(0L)
    private val submitVersion = AtomicLong(0L)

    private var summaryLoadJob: Job? = null
    private var optionsLoadJob: Job? = null
    private var submitJob: Job? = null

    @Volatile
    private var submitInFlight: Boolean = false

    fun loadPaymentSummaryForOrder(orderId: String) {
        val normalizedOrderId = orderId.trim()
        val repo = paymentRepository
        if (repo == null) {
            uiState.update {
                it.copy(
                    isPaymentAvailable = false,
                    orderPaymentSummary = null,
                    isPaymentSummaryLoading = false,
                    paymentSummaryLoadError = null,
                    isPaymentPermissionDenied = false,
                    canReceivePayment = false,
                    paymentSummaryLoadedForOrderId = null
                )
            }
            return
        }

        val version = summaryLoadVersion.incrementAndGet()
        summaryLoadJob?.cancel()
        uiState.update { current ->
            val preserveExisting = current.paymentSummaryLoadedForOrderId == normalizedOrderId &&
                current.orderPaymentSummary?.orderId == normalizedOrderId
            current.copy(
                isPaymentAvailable = true,
                orderPaymentSummary = if (preserveExisting) current.orderPaymentSummary else null,
                isPaymentSummaryLoading = true,
                paymentSummaryLoadError = null,
                isPaymentPermissionDenied = false,
                canReceivePayment = if (preserveExisting) current.canReceivePayment else false
            )
        }

        summaryLoadJob = scope.launch {
            try {
                val result = repo.getOrderPaymentSummary(orderId = normalizedOrderId)
                if (summaryLoadVersion.get() != version) return@launch
                applySummaryResult(targetOrderId = normalizedOrderId, result = result)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (summaryLoadVersion.get() == version) {
                    uiState.update { current ->
                        if (!current.isOrderDetailVisible || current.selectedOrderId != normalizedOrderId) {
                            return@update current
                        }
                        current.copy(
                            isPaymentSummaryLoading = false,
                            paymentSummaryLoadError = "Gagal memuat ringkasan pembayaran. Silakan coba lagi.",
                            canReceivePayment = false
                        )
                    }
                }
            }
        }
    }

    fun openReceiveCashPaymentDialog() {
        val current = uiState.value
        val detail = current.selectedOrderDetail ?: return
        val summary = current.orderPaymentSummary ?: return
        if (!current.canShowReceivePaymentButton) return
        if (paymentRepository == null || submitInFlight) return

        val dialogState = ReceiveCashPaymentDialogState(
            orderId = detail.id,
            orderNumber = detail.orderNumber,
            customerId = detail.customerId,
            customerName = detail.customerName,
            outstandingAmount = summary.outstandingAmount,
            settlementIdempotencyKey = "pay-settle-${uuidProvider()}",
            componentIdempotencyKey = "pay-comp-${uuidProvider()}",
            receivedAmountInput = summary.outstandingAmount.toString()
        )
        uiState.update {
            it.copy(
                receiveCashPaymentDialog = dialogState,
                paymentActionError = null,
                paymentActionSuccessMessage = null
            )
        }
        loadCashPaymentOptions(detail.id)
    }

    fun retryLoadCashPaymentOptions() {
        val dialog = uiState.value.receiveCashPaymentDialog ?: return
        if (submitInFlight) return
        loadCashPaymentOptions(dialog.orderId)
    }

    fun dismissReceiveCashPaymentDialog() {
        if (submitInFlight) return
        optionsLoadVersion.incrementAndGet()
        optionsLoadJob?.cancel()
        uiState.update {
            it.copy(receiveCashPaymentDialog = null)
        }
    }

    fun selectPaymentMethod(methodId: String) {
        if (submitInFlight) return
        uiState.update { current ->
            val dialog = current.receiveCashPaymentDialog ?: return@update current
            val selectedMethod = dialog.cashMethods.firstOrNull { it.id == methodId } ?: return@update current
            val compatible = compatibleCashAccountsFor(selectedMethod, dialog.activeAccounts)
            val nextAccountId = compatible.firstOrNull { it.id == dialog.selectedAccountId }?.id
                ?: compatible.firstOrNull()?.id
            val updated = dialog.copy(
                selectedMethodId = selectedMethod.id,
                selectedAccountId = nextAccountId,
                submitErrorMessage = null,
                isIdempotencyConflict = false
            )
            current.copy(receiveCashPaymentDialog = updated.withComputedValidation())
        }
    }

    fun selectPaymentAccount(accountId: String) {
        if (submitInFlight) return
        uiState.update { current ->
            val dialog = current.receiveCashPaymentDialog ?: return@update current
            if (dialog.compatibleAccounts.none { it.id == accountId }) return@update current
            val updated = dialog.copy(
                selectedAccountId = accountId,
                submitErrorMessage = null,
                isIdempotencyConflict = false
            )
            current.copy(receiveCashPaymentDialog = updated.withComputedValidation())
        }
    }

    fun updateReceivedAmount(raw: String) {
        if (submitInFlight) return
        val digitsOnly = raw.filter { it.isDigit() }
        uiState.update { current ->
            val dialog = current.receiveCashPaymentDialog ?: return@update current
            val updated = dialog.copy(
                receivedAmountInput = digitsOnly,
                submitErrorMessage = null,
                isIdempotencyConflict = false
            )
            current.copy(receiveCashPaymentDialog = updated.withComputedValidation())
        }
    }

    fun updatePaymentNotes(raw: String) {
        if (submitInFlight) return
        uiState.update { current ->
            val dialog = current.receiveCashPaymentDialog ?: return@update current
            current.copy(
                receiveCashPaymentDialog = dialog.copy(
                    notesInput = raw,
                    submitErrorMessage = null
                )
            )
        }
    }

    fun regeneratePaymentIdempotencyKey() {
        if (submitInFlight) return
        uiState.update { current ->
            val dialog = current.receiveCashPaymentDialog ?: return@update current
            current.copy(
                receiveCashPaymentDialog = dialog.copy(
                    settlementIdempotencyKey = "pay-settle-${uuidProvider()}",
                    componentIdempotencyKey = "pay-comp-${uuidProvider()}",
                    isIdempotencyConflict = false,
                    submitErrorMessage = null
                )
            )
        }
    }

    fun dismissPaymentFeedback() {
        uiState.update {
            it.copy(
                paymentActionError = null,
                paymentActionSuccessMessage = null
            )
        }
    }

    fun submitCashPayment() {
        val repo = paymentRepository ?: return
        if (submitInFlight) return

        val current = uiState.value
        val dialog = current.receiveCashPaymentDialog ?: return
        if (dialog.isOptionsLoading || dialog.optionsErrorMessage != null || dialog.isIdempotencyConflict) {
            return
        }
        val validatedDialog = dialog.withComputedValidation()
        val method = validatedDialog.selectedMethod
        val account = validatedDialog.selectedAccount
        val receivedAmount = validatedDialog.parsedReceivedAmount
        val changeAmount = validatedDialog.computedChangeAmount
        val netAllocated = validatedDialog.computedNetAllocatedAmount
        if (validatedDialog.validationErrorMessage != null ||
            method == null ||
            !method.isImmediateCash ||
            account == null ||
            account.status != FinancialAccountStatus.ACTIVE ||
            account.accountType != FinancialAccountType.CASH ||
            receivedAmount == null ||
            changeAmount == null ||
            netAllocated == null
        ) {
            uiState.update { it.copy(receiveCashPaymentDialog = validatedDialog) }
            return
        }

        val targetOrderId = dialog.orderId
        val notes = dialog.notesInput.trim().takeIf { it.isNotEmpty() }
        val request = CreateSettlementWithPaymentsRequest(
            businessId = null,
            settlementIdempotencyKey = dialog.settlementIdempotencyKey,
            notes = notes,
            components = listOf(
                CreatePaymentComponentInput(
                    idempotencyKey = dialog.componentIdempotencyKey,
                    paymentMethodId = method.id,
                    financialAccountId = account.id,
                    payerType = PaymentPayerType.CUSTOMER,
                    payerCustomerId = dialog.customerId,
                    receivedAmount = receivedAmount,
                    changeAmount = changeAmount,
                    referenceNumber = null,
                    notes = notes,
                    allocations = PaymentAllocationsInput(
                        orderAllocations = listOf(
                            OrderAllocationInput(
                                orderId = targetOrderId,
                                allocatedAmount = netAllocated
                            )
                        )
                    )
                )
            )
        )

        submitInFlight = true
        val version = submitVersion.incrementAndGet()
        uiState.update {
            it.copy(
                isSubmittingPayment = true,
                paymentActionError = null,
                paymentActionSuccessMessage = null,
                receiveCashPaymentDialog = validatedDialog.copy(
                    submitErrorMessage = null,
                    isIdempotencyConflict = false
                )
            )
        }

        submitJob = scope.launch {
            try {
                val result = repo.createSettlementWithPayments(request)
                if (submitVersion.get() != version) return@launch
                handleSubmitResult(
                    targetOrderId = targetOrderId,
                    changeAmount = changeAmount,
                    netAllocated = netAllocated,
                    result = result
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (submitVersion.get() == version) {
                    uiState.update { state ->
                        val activeDialog = state.receiveCashPaymentDialog
                        state.copy(
                            isSubmittingPayment = false,
                            receiveCashPaymentDialog = activeDialog?.copy(
                                submitErrorMessage = "Terjadi kesalahan saat menyimpan pembayaran. Silakan coba lagi."
                            ),
                            paymentActionError = if (activeDialog == null) {
                                "Terjadi kesalahan saat menyimpan pembayaran."
                            } else {
                                null
                            }
                        )
                    }
                }
            } finally {
                if (submitVersion.get() == version) {
                    submitInFlight = false
                }
            }
        }
    }

    fun cancelMutationsForOrderSwitch() {
        summaryLoadVersion.incrementAndGet()
        optionsLoadVersion.incrementAndGet()
        submitVersion.incrementAndGet()
        summaryLoadJob?.cancel()
        optionsLoadJob?.cancel()
        submitJob?.cancel()
        submitInFlight = false
        uiState.update {
            it.copy(
                receiveCashPaymentDialog = null,
                isSubmittingPayment = false,
                paymentActionError = null,
                paymentActionSuccessMessage = null,
                createdOrderPayments = emptyList()
            )
        }
    }

    fun cancelAndResetAll() {
        summaryLoadVersion.incrementAndGet()
        optionsLoadVersion.incrementAndGet()
        submitVersion.incrementAndGet()
        summaryLoadJob?.cancel()
        optionsLoadJob?.cancel()
        submitJob?.cancel()
        submitInFlight = false
    }

    private fun loadCashPaymentOptions(orderId: String) {
        val repo = paymentRepository ?: return
        val version = optionsLoadVersion.incrementAndGet()
        optionsLoadJob?.cancel()
        uiState.update { current ->
            val dialog = current.receiveCashPaymentDialog ?: return@update current
            if (dialog.orderId != orderId) return@update current
            current.copy(
                receiveCashPaymentDialog = dialog.copy(
                    isOptionsLoading = true,
                    optionsErrorMessage = null
                )
            )
        }

        optionsLoadJob = scope.launch {
            try {
                val methodsResult = repo.listActivePaymentMethods()
                val accountsResult = repo.listActivePaymentAccounts()
                if (optionsLoadVersion.get() != version) return@launch

                when {
                    methodsResult is PaymentReadResult.AuthorizationFailure -> {
                        handleOptionsAuthFailure(orderId, methodsResult.reason)
                    }
                    accountsResult is PaymentReadResult.AuthorizationFailure -> {
                        handleOptionsAuthFailure(orderId, accountsResult.reason)
                    }
                    methodsResult is PaymentReadResult.Success && accountsResult is PaymentReadResult.Success -> {
                        val cashOnlyMethods = methodsResult.data.filter { it.isImmediateCash }
                        val activeCashAccounts = accountsResult.data.filter {
                            it.status == FinancialAccountStatus.ACTIVE &&
                                it.accountType == FinancialAccountType.CASH
                        }
                        if (cashOnlyMethods.isEmpty()) {
                            uiState.update { current ->
                                val dialog = current.receiveCashPaymentDialog?.takeIf { it.orderId == orderId }
                                    ?: return@update current
                                current.copy(
                                    receiveCashPaymentDialog = dialog.copy(
                                        isOptionsLoading = false,
                                        cashMethods = emptyList(),
                                        activeAccounts = activeCashAccounts,
                                        selectedMethodId = null,
                                        selectedAccountId = null,
                                        optionsErrorMessage = "Metode pembayaran tunai aktif belum tersedia."
                                    )
                                )
                            }
                            return@launch
                        }
                        val firstMethod = cashOnlyMethods.first()
                        uiState.update { current ->
                            val dialog = current.receiveCashPaymentDialog?.takeIf { it.orderId == orderId }
                                ?: return@update current
                            val chosenMethod = cashOnlyMethods.firstOrNull { it.id == dialog.selectedMethodId }
                                ?: firstMethod
                            val chosenCompatible = compatibleCashAccountsFor(chosenMethod, activeCashAccounts)
                            val chosenAccount = chosenCompatible.firstOrNull { it.id == dialog.selectedAccountId }
                                ?: chosenCompatible.firstOrNull()
                            current.copy(
                                receiveCashPaymentDialog = dialog.copy(
                                    isOptionsLoading = false,
                                    cashMethods = cashOnlyMethods,
                                    activeAccounts = activeCashAccounts,
                                    selectedMethodId = chosenMethod.id,
                                    selectedAccountId = chosenAccount?.id,
                                    optionsErrorMessage = if (chosenCompatible.isEmpty()) {
                                        NO_COMPATIBLE_CASH_ACCOUNT_MESSAGE
                                    } else {
                                        null
                                    }
                                ).withComputedValidation()
                            )
                        }
                    }
                    else -> {
                        val message = when {
                            methodsResult is PaymentReadResult.DatabaseFailure -> methodsResult.message
                            methodsResult is PaymentReadResult.ValidationFailure -> methodsResult.message
                            accountsResult is PaymentReadResult.DatabaseFailure -> accountsResult.message
                            accountsResult is PaymentReadResult.ValidationFailure -> accountsResult.message
                            else -> "Gagal memuat metode dan akun kas aktif."
                        }
                        uiState.update { current ->
                            val dialog = current.receiveCashPaymentDialog?.takeIf { it.orderId == orderId }
                                ?: return@update current
                            current.copy(
                                receiveCashPaymentDialog = dialog.copy(
                                    isOptionsLoading = false,
                                    optionsErrorMessage = sanitizeMessage(
                                        raw = message,
                                        fallback = "Gagal memuat metode dan akun kas aktif."
                                    )
                                )
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (optionsLoadVersion.get() == version) {
                    uiState.update { current ->
                        val dialog = current.receiveCashPaymentDialog?.takeIf { it.orderId == orderId }
                            ?: return@update current
                        current.copy(
                            receiveCashPaymentDialog = dialog.copy(
                                isOptionsLoading = false,
                                optionsErrorMessage = "Gagal memuat metode dan akun kas aktif."
                            )
                        )
                    }
                }
            }
        }
    }

    private fun handleOptionsAuthFailure(orderId: String, reason: PaymentAuthFailureReason) {
        val isPermissionIssue = reason == PaymentAuthFailureReason.PERMISSION_DENIED ||
            reason == PaymentAuthFailureReason.PERMISSION_REVOKED ||
            reason == PaymentAuthFailureReason.OWNER_ONLY_REQUIRED ||
            reason == PaymentAuthFailureReason.UNKNOWN_PERMISSION
        val safeMsg = authFailureMessage(reason)
        uiState.update { current ->
            if (!current.isOrderDetailVisible || current.selectedOrderId != orderId) {
                return@update current
            }
            current.copy(
                receiveCashPaymentDialog = null,
                canReceivePayment = false,
                isPaymentPermissionDenied = isPermissionIssue,
                orderPaymentSummary = if (isPermissionIssue) null else current.orderPaymentSummary,
                paymentActionError = safeMsg
            )
        }
    }

    private fun applySummaryResult(
        targetOrderId: String,
        result: PaymentReadResult<com.nizamkhadijah.laundrymanagement.domain.payment.OrderPaymentSummary>
    ) {
        when (result) {
            is PaymentReadResult.Success -> {
                uiState.update { current ->
                    if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                        return@update current
                    }
                    if (current.activeBusinessId.isNotEmpty() && result.data.businessId != current.activeBusinessId) {
                        return@update current
                    }
                    val dialogUpdated = current.receiveCashPaymentDialog
                        ?.takeIf { it.orderId == targetOrderId }
                        ?.copy(outstandingAmount = result.data.outstandingAmount)
                        ?.withComputedValidation()
                    current.copy(
                        isPaymentAvailable = true,
                        orderPaymentSummary = result.data,
                        isPaymentSummaryLoading = false,
                        paymentSummaryLoadError = null,
                        isPaymentPermissionDenied = false,
                        canReceivePayment = true,
                        paymentSummaryLoadedForOrderId = targetOrderId,
                        receiveCashPaymentDialog = if (dialogUpdated != null) dialogUpdated else current.receiveCashPaymentDialog
                    )
                }
            }
            is PaymentReadResult.AuthorizationFailure -> {
                val isPermissionDenied =
                    result.reason == PaymentAuthFailureReason.PERMISSION_DENIED ||
                        result.reason == PaymentAuthFailureReason.PERMISSION_REVOKED ||
                        result.reason == PaymentAuthFailureReason.OWNER_ONLY_REQUIRED ||
                        result.reason == PaymentAuthFailureReason.UNKNOWN_PERMISSION
                uiState.update { current ->
                    if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                        return@update current
                    }
                    current.copy(
                        isPaymentAvailable = true,
                        orderPaymentSummary = null,
                        isPaymentSummaryLoading = false,
                        isPaymentPermissionDenied = isPermissionDenied,
                        paymentSummaryLoadError = if (isPermissionDenied) null else authFailureMessage(result.reason),
                        canReceivePayment = false,
                        paymentSummaryLoadedForOrderId = if (isPermissionDenied) targetOrderId else null,
                        receiveCashPaymentDialog = null
                    )
                }
            }
            is PaymentReadResult.NotFound -> {
                uiState.update { current ->
                    if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                        return@update current
                    }
                    current.copy(
                        isPaymentAvailable = true,
                        orderPaymentSummary = null,
                        isPaymentSummaryLoading = false,
                        paymentSummaryLoadError = null,
                        isPaymentPermissionDenied = false,
                        canReceivePayment = false,
                        paymentSummaryLoadedForOrderId = null
                    )
                }
            }
            is PaymentReadResult.ValidationFailure -> {
                uiState.update { current ->
                    if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                        return@update current
                    }
                    current.copy(
                        isPaymentAvailable = true,
                        orderPaymentSummary = null,
                        isPaymentSummaryLoading = false,
                        paymentSummaryLoadError = sanitizeMessage(result.message, "Gagal memuat ringkasan pembayaran."),
                        canReceivePayment = false
                    )
                }
            }
            is PaymentReadResult.DatabaseFailure -> {
                uiState.update { current ->
                    if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                        return@update current
                    }
                    current.copy(
                        isPaymentAvailable = true,
                        orderPaymentSummary = null,
                        isPaymentSummaryLoading = false,
                        paymentSummaryLoadError = sanitizeMessage(result.message, "Gagal memuat ringkasan pembayaran."),
                        canReceivePayment = false
                    )
                }
            }
        }
    }

    private suspend fun handleSubmitResult(
        targetOrderId: String,
        changeAmount: Long,
        netAllocated: Long,
        result: PaymentMutationResult<PaymentSettlementDetail>
    ) {
        when (result) {
            is PaymentMutationResult.Success -> {
                val createdRefs = result.data.payments
                    .filter { payment ->
                        payment.orderAllocations.any { it.orderId == targetOrderId }
                    }
                    .map { payment ->
                        CreatedOrderPaymentRef(
                            orderId = targetOrderId,
                            paymentId = payment.id,
                            paymentNumber = payment.paymentNumber,
                            paymentStatus = payment.paymentStatus,
                            netReceivedAmount = payment.netReceivedAmount,
                            paymentMethodLabel = payment.paymentMethodLabel,
                            receivedAt = payment.receivedAt
                        )
                    }
                val baseMsg = if (result.replayed) {
                    "Pembayaran tunai sudah tercatat sebelumnya (${M2Formatting.formatRupiah(netAllocated)})."
                } else if (changeAmount > 0L) {
                    "Pembayaran tunai ${M2Formatting.formatRupiah(netAllocated)} berhasil dicatat. Kembalian: ${M2Formatting.formatRupiah(changeAmount)}."
                } else {
                    "Pembayaran tunai ${M2Formatting.formatRupiah(netAllocated)} berhasil dicatat."
                }
                uiState.update { current ->
                    if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                        return@update current.copy(
                            isSubmittingPayment = false,
                            receiveCashPaymentDialog = null
                        )
                    }
                    val mergedById = LinkedHashMap<String, CreatedOrderPaymentRef>()
                    for (ref in current.createdOrderPayments.filter { it.orderId == targetOrderId }) {
                        mergedById[ref.paymentId] = ref
                    }
                    for (ref in createdRefs) {
                        mergedById[ref.paymentId] = ref
                    }
                    current.copy(
                        isSubmittingPayment = false,
                        receiveCashPaymentDialog = null,
                        paymentActionError = null,
                        paymentActionSuccessMessage = baseMsg,
                        createdOrderPayments = mergedById.values.toList()
                    )
                }
                reloadOrderAndSummary(targetOrderId)
                onOrdersListRefreshNeeded()
            }
            is PaymentMutationResult.AuthorizationFailure -> {
                val isPermissionIssue = result.reason == PaymentAuthFailureReason.PERMISSION_DENIED ||
                    result.reason == PaymentAuthFailureReason.PERMISSION_REVOKED ||
                    result.reason == PaymentAuthFailureReason.OWNER_ONLY_REQUIRED ||
                    result.reason == PaymentAuthFailureReason.UNKNOWN_PERMISSION
                uiState.update { current ->
                    if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                        return@update current.copy(
                            isSubmittingPayment = false,
                            receiveCashPaymentDialog = null
                        )
                    }
                    current.copy(
                        isSubmittingPayment = false,
                        receiveCashPaymentDialog = null,
                        canReceivePayment = false,
                        isPaymentPermissionDenied = isPermissionIssue,
                        orderPaymentSummary = if (isPermissionIssue) null else current.orderPaymentSummary,
                        paymentActionError = authFailureMessage(result.reason),
                        paymentActionSuccessMessage = null
                    )
                }
            }
            is PaymentMutationResult.IdempotencyConflict -> {
                uiState.update { current ->
                    val activeDialog = current.receiveCashPaymentDialog?.takeIf { it.orderId == targetOrderId }
                    current.copy(
                        isSubmittingPayment = false,
                        receiveCashPaymentDialog = activeDialog?.copy(
                            isIdempotencyConflict = true,
                            submitErrorMessage = sanitizeMessage(
                                result.message,
                                "Terjadi konflik kunci transaksi. Gunakan kunci baru untuk mencoba kembali."
                            )
                        ),
                        paymentActionError = if (activeDialog == null) result.message else null
                    )
                }
            }
            is PaymentMutationResult.ValidationFailure -> {
                showSubmitErrorAndRefreshSummary(
                    targetOrderId = targetOrderId,
                    message = sanitizeMessage(result.message, "Data pembayaran tidak valid.")
                )
            }
            is PaymentMutationResult.NotEligible -> {
                showSubmitErrorAndRefreshSummary(
                    targetOrderId = targetOrderId,
                    message = sanitizeMessage(result.message, "Pesanan tidak memenuhi syarat untuk menerima pembayaran.")
                )
            }
            is PaymentMutationResult.NotFound -> {
                showSubmitErrorAndRefreshSummary(
                    targetOrderId = targetOrderId,
                    message = sanitizeMessage(result.message, "Data pembayaran atau pesanan tidak ditemukan.")
                )
            }
            is PaymentMutationResult.LifecycleRejected -> {
                showSubmitErrorAndRefreshSummary(
                    targetOrderId = targetOrderId,
                    message = sanitizeMessage(result.message, "Pembayaran ditolak oleh aturan transaksi.")
                )
            }
            is PaymentMutationResult.DatabaseFailure -> {
                uiState.update { current ->
                    val activeDialog = current.receiveCashPaymentDialog?.takeIf { it.orderId == targetOrderId }
                    current.copy(
                        isSubmittingPayment = false,
                        receiveCashPaymentDialog = activeDialog?.copy(
                            submitErrorMessage = sanitizeMessage(
                                result.message,
                                "Gagal menyimpan pembayaran. Tidak ada data yang berubah."
                            )
                        ),
                        paymentActionError = if (activeDialog == null) result.message else null
                    )
                }
            }
        }
    }

    private suspend fun showSubmitErrorAndRefreshSummary(
        targetOrderId: String,
        message: String
    ) {
        uiState.update { current ->
            val activeDialog = current.receiveCashPaymentDialog?.takeIf { it.orderId == targetOrderId }
            current.copy(
                isSubmittingPayment = false,
                receiveCashPaymentDialog = activeDialog?.copy(submitErrorMessage = message),
                paymentActionError = if (activeDialog == null) message else null
            )
        }
        val repo = paymentRepository ?: return
        val refreshResult = try {
            repo.getOrderPaymentSummary(orderId = targetOrderId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (refreshResult != null) {
            applySummaryResult(targetOrderId = targetOrderId, result = refreshResult)
        }
    }

    private suspend fun reloadOrderAndSummary(targetOrderId: String) {
        val readRepo = orderReadRepository
        if (readRepo != null) {
            val detailResult = try {
                readRepo.getOrderDetail(targetOrderId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (detailResult is OrderDetailResult.Success) {
                uiState.update { current ->
                    if (!current.isOrderDetailVisible || current.selectedOrderId != targetOrderId) {
                        return@update current
                    }
                    if (current.activeBusinessId.isNotEmpty() &&
                        detailResult.detail.businessId != current.activeBusinessId
                    ) {
                        return@update current
                    }
                    current.copy(
                        selectedOrderDetail = detailResult.detail,
                        isOrderDetailLoading = false,
                        orderDetailError = null,
                        isOrderDetailNotFound = false
                    )
                }
            }
        }

        val payRepo = paymentRepository ?: return
        val summaryResult = try {
            payRepo.getOrderPaymentSummary(orderId = targetOrderId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (summaryResult != null) {
            applySummaryResult(targetOrderId = targetOrderId, result = summaryResult)
        }
    }

    private fun compatibleCashAccountsFor(
        method: PaymentMethodSummary,
        accounts: List<FinancialAccountSummary>
    ): List<FinancialAccountSummary> {
        val activeCash = accounts.filter {
            it.status == FinancialAccountStatus.ACTIVE &&
                it.accountType == FinancialAccountType.CASH
        }
        return if (method.defaultAccountId != null) {
            activeCash.filter { it.id == method.defaultAccountId }
        } else {
            activeCash
        }
    }

    private fun ReceiveCashPaymentDialogState.withComputedValidation(): ReceiveCashPaymentDialogState {
        val error = when {
            selectedMethod != null && compatibleAccounts.isEmpty() ->
                NO_COMPATIBLE_CASH_ACCOUNT_MESSAGE
            outstandingAmount <= 0L ->
                "Pesanan sudah lunas atau tidak memiliki sisa tagihan."
            receivedAmountInput.isBlank() -> "Nominal yang diterima wajib diisi."
            parsedReceivedAmount == null || parsedReceivedAmount!! <= 0L ->
                "Nominal yang diterima harus lebih besar dari nol."
            computedNetAllocatedAmount == null || computedChangeAmount == null ->
                "Nominal pembayaran tidak valid."
            computedNetAllocatedAmount!! > outstandingAmount ->
                "Nominal bersih tidak boleh melebihi sisa tagihan (${M2Formatting.formatRupiah(outstandingAmount)})."
            else -> null
        }
        return copy(validationErrorMessage = error)
    }

    private fun authFailureMessage(reason: PaymentAuthFailureReason): String = when (reason) {
        PaymentAuthFailureReason.UNAUTHENTICATED_SESSION,
        PaymentAuthFailureReason.INVALID_SESSION ->
            "Sesi login tidak aktif atau sudah berakhir. Silakan masuk ulang."
        PaymentAuthFailureReason.TENANT_MISMATCH ->
            "Akses pembayaran ditolak karena tidak sesuai dengan bisnis aktif."
        PaymentAuthFailureReason.INACTIVE_USER ->
            "Akun pengguna tidak aktif."
        PaymentAuthFailureReason.OWNER_ONLY_REQUIRED,
        PaymentAuthFailureReason.PERMISSION_DENIED,
        PaymentAuthFailureReason.PERMISSION_REVOKED,
        PaymentAuthFailureReason.UNKNOWN_PERMISSION ->
            "Anda tidak memiliki izin menerima pembayaran."
    }

    private fun sanitizeMessage(raw: String, fallback: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return fallback
        val lower = trimmed.lowercase()
        val hasInternalDetail = lower.contains("sqlite") ||
            lower.contains("exception") ||
            lower.contains("stack") ||
            lower.contains("error (code")
        return if (hasInternalDetail) fallback else trimmed
    }

    private companion object {
        const val NO_COMPATIBLE_CASH_ACCOUNT_MESSAGE =
            "Akun kas aktif bertipe CASH yang sesuai metode tunai belum tersedia."
    }
}
