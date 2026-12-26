package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import com.nizamkhadijah.laundrymanagement.data.repository.CustomerRepository
import com.nizamkhadijah.laundrymanagement.data.repository.ReceiptTemplateRepository
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerBalanceRepository
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceManagementRepository
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceReadResult
import com.nizamkhadijah.laundrymanagement.domain.finance.ReceivableRepository
import com.nizamkhadijah.laundrymanagement.domain.finance.RefundRepository
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPageResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatusFilter
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateListResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateMutationResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentHistoryQuery
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMutationResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentReadResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRecordStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRepository
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptTemplateConfigJsonCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Handles loading and mutation actions for the expanded M5 Finance workspace tabs
 * so [FinanceViewModel] stays compact and strictly preserves its summary metrics contract.
 */
internal class FinanceActionsHandler(
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<FinanceUiState>,
    private val paymentRepository: PaymentRepository,
    private val refundRepository: RefundRepository?,
    private val receivableRepository: ReceivableRepository?,
    private val customerBalanceRepository: CustomerBalanceRepository?,
    private val financeManagementRepository: FinanceManagementRepository?,
    private val receiptTemplateRepository: ReceiptTemplateRepository?,
    private val customerRepository: CustomerRepository?,
    private val onAfterMutation: () -> Unit
) {

    fun loadWorkspace(businessId: String? = null) {
        val activeBiz = businessId?.trim()?.takeIf { it.isNotEmpty() }
            ?: uiState.value.workspaceState.activeBusinessId.takeIf { it.isNotEmpty() }
        uiState.update {
            it.copy(
                workspaceState = it.workspaceState.copy(
                    activeBusinessId = activeBiz.orEmpty(),
                    isLoading = true,
                    errorMessage = null
                )
            )
        }

        scope.launch {
            try {
                val pendingRes = paymentRepository.getPaymentHistory(
                    PaymentHistoryQuery(statusFilter = PaymentRecordStatus.PENDING, limit = 50, offset = 0)
                )
                val historyRes = paymentRepository.getPaymentHistory(
                    PaymentHistoryQuery(limit = 40, offset = 0)
                )
                val refunds = (refundRepository?.listRefunds(requestedBusinessId = activeBiz)
                    as? FinanceReadResult.Success)?.data.orEmpty()
                val recOverview = (receivableRepository?.getReceivableOverview(requestedBusinessId = activeBiz)
                    as? FinanceReadResult.Success)?.data
                val deposits = (customerBalanceRepository?.listDepositAccounts(requestedBusinessId = activeBiz)
                    as? FinanceReadResult.Success)?.data.orEmpty()
                val credits = (customerBalanceRepository?.listCreditAccounts(requestedBusinessId = activeBiz)
                    as? FinanceReadResult.Success)?.data.orEmpty()
                val accounts = (financeManagementRepository?.listAllFinancialAccounts(activeBiz)
                    as? FinanceReadResult.Success)?.data.orEmpty()
                val methods = (financeManagementRepository?.listAllPaymentMethods(activeBiz)
                    as? FinanceReadResult.Success)?.data.orEmpty()
                val categories = (financeManagementRepository?.listExpenseCategories(activeBiz)
                    as? FinanceReadResult.Success)?.data.orEmpty()
                val expenses = (financeManagementRepository?.listExpenses(requestedBusinessId = activeBiz)
                    as? FinanceReadResult.Success)?.data.orEmpty()
                val transfers = (financeManagementRepository?.listAccountTransfers(activeBiz)
                    as? FinanceReadResult.Success)?.data.orEmpty()
                val adjustments = (financeManagementRepository?.listAccountAdjustments(activeBiz)
                    as? FinanceReadResult.Success)?.data.orEmpty()
                val funding = (financeManagementRepository?.listOwnerFunding(activeBiz)
                    as? FinanceReadResult.Success)?.data.orEmpty()
                val cashCounts = (financeManagementRepository?.listCashCounts(activeBiz)
                    as? FinanceReadResult.Success)?.data.orEmpty()
                val ledger = (financeManagementRepository?.listLedgerEntries(requestedBusinessId = activeBiz, limit = 50)
                    as? FinanceReadResult.Success)?.data.orEmpty()
                val recon = (financeManagementRepository?.getReconciliationSummary(activeBiz)
                    as? FinanceReadResult.Success)?.data
                val customers = if (activeBiz != null && customerRepository != null) {
                    (customerRepository.listCustomers(
                        statusFilter = CustomerStatusFilter.ACTIVE,
                        page = 0,
                        pageSize = 100
                    ) as? CustomerPageResult.Success)?.page?.items.orEmpty()
                } else {
                    emptyList()
                }
                val templates = if (activeBiz != null && receiptTemplateRepository != null) {
                    (receiptTemplateRepository.listTemplates(activeBiz)
                        as? ReceiptTemplateListResult.Success)?.templates.orEmpty()
                } else {
                    emptyList()
                }

                uiState.update { state ->
                    state.copy(
                        workspaceState = state.workspaceState.copy(
                            activeBusinessId = activeBiz.orEmpty(),
                            isLoading = false,
                            pendingPayments = (pendingRes as? PaymentReadResult.Success)?.data?.items.orEmpty(),
                            recentPayments = (historyRes as? PaymentReadResult.Success)?.data?.items.orEmpty(),
                            refunds = refunds,
                            receivableOverview = recOverview,
                            depositAccounts = deposits,
                            creditAccounts = credits,
                            customers = customers,
                            financialAccounts = accounts,
                            paymentMethods = methods,
                            expenseCategories = categories,
                            expenses = expenses,
                            accountTransfers = transfers,
                            accountAdjustments = adjustments,
                            ownerFunding = funding,
                            cashCounts = cashCounts,
                            ledgerEntries = ledger,
                            reconciliation = recon,
                            receiptTemplates = templates,
                            errorMessage = null
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                uiState.update { state ->
                    state.copy(
                        workspaceState = state.workspaceState.copy(
                            isLoading = false,
                            errorMessage = "Gagal memuat sebagian data manajemen keuangan."
                        )
                    )
                }
            }
        }
    }

    fun runFinanceMutation(
        successMessage: String,
        action: suspend () -> FinanceMutationResult<*>
    ) {
        if (uiState.value.isBusy) return
        uiState.update { it.copy(isBusy = true, actionFeedback = null) }
        scope.launch {
            try {
                when (val res = action()) {
                    is FinanceMutationResult.Success -> {
                        uiState.update {
                            it.copy(
                                isBusy = false,
                                actionFeedback = FinanceActionFeedback(successMessage, isError = false)
                            )
                        }
                        onAfterMutation()
                    }
                    is FinanceMutationResult.AuthorizationFailure -> fail(res.message)
                    is FinanceMutationResult.ValidationFailure -> fail(res.message)
                    is FinanceMutationResult.NotFound -> fail(res.message)
                    is FinanceMutationResult.NotEligible -> fail(res.message)
                    is FinanceMutationResult.IdempotencyConflict -> fail(res.message)
                    is FinanceMutationResult.LifecycleRejected -> fail(res.message)
                    is FinanceMutationResult.DatabaseFailure -> fail(res.message)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                fail("Terjadi kesalahan saat memproses aksi keuangan.")
            }
        }
    }

    fun runPaymentMutation(
        successMessage: String,
        action: suspend () -> PaymentMutationResult<*>
    ) {
        if (uiState.value.isBusy) return
        uiState.update { it.copy(isBusy = true, actionFeedback = null) }
        scope.launch {
            try {
                when (val res = action()) {
                    is PaymentMutationResult.Success -> {
                        uiState.update {
                            it.copy(
                                isBusy = false,
                                actionFeedback = FinanceActionFeedback(successMessage, isError = false)
                            )
                        }
                        onAfterMutation()
                    }
                    is PaymentMutationResult.AuthorizationFailure -> fail(res.message)
                    is PaymentMutationResult.ValidationFailure -> fail(res.message)
                    is PaymentMutationResult.NotFound -> fail(res.message)
                    is PaymentMutationResult.NotEligible -> fail(res.message)
                    is PaymentMutationResult.IdempotencyConflict -> fail(res.message)
                    is PaymentMutationResult.LifecycleRejected -> fail(res.message)
                    is PaymentMutationResult.DatabaseFailure -> fail(res.message)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                fail("Terjadi kesalahan saat memproses pembayaran.")
            }
        }
    }

    fun runTemplateMutation(
        successMessage: String,
        action: suspend () -> ReceiptTemplateMutationResult
    ) {
        if (uiState.value.isBusy) return
        uiState.update { it.copy(isBusy = true, actionFeedback = null) }
        scope.launch {
            try {
                when (val res = action()) {
                    is ReceiptTemplateMutationResult.Success -> {
                        uiState.update {
                            it.copy(
                                isBusy = false,
                                actionFeedback = FinanceActionFeedback(successMessage, isError = false)
                            )
                        }
                        onAfterMutation()
                    }
                    is ReceiptTemplateMutationResult.ValidationError -> fail(res.message)
                    ReceiptTemplateMutationResult.NotFound -> fail("Template nota tidak ditemukan.")
                    ReceiptTemplateMutationResult.LastActiveTemplateCannotBeDeactivated ->
                        fail("Minimal harus ada satu template aktif untuk setiap jenis nota.")
                    ReceiptTemplateMutationResult.UnauthenticatedSession,
                    ReceiptTemplateMutationResult.InvalidSession -> fail("Sesi login tidak aktif.")
                    ReceiptTemplateMutationResult.ActorNotActiveOwner ->
                        fail("Hanya Owner aktif yang dapat mengelola template nota.")
                    ReceiptTemplateMutationResult.TenantMismatch ->
                        fail("Usaha tidak sesuai dengan sesi aktif.")
                    is ReceiptTemplateMutationResult.DatabaseError -> fail(res.message)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                fail("Gagal memperbarui template nota.")
            }
        }
    }

    fun encodeTemplateConfig(
        config: com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateConfig
    ): String = when (val parsed = ReceiptTemplateConfigJsonCodec.validateAndSerialize(config)) {
        is com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptTemplateConfigParseResult.Valid ->
            parsed.canonicalJson
        is com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptTemplateConfigParseResult.Invalid ->
            throw IllegalArgumentException(parsed.message)
    }

    private fun fail(message: String) {
        uiState.update {
            it.copy(
                isBusy = false,
                actionFeedback = FinanceActionFeedback(
                    message.ifBlank { "Operasi gagal diproses." },
                    isError = true
                )
            )
        }
    }
}
