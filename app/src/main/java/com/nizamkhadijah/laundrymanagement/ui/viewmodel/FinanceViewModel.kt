package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nizamkhadijah.laundrymanagement.data.repository.CustomerRepository
import com.nizamkhadijah.laundrymanagement.data.repository.ReceiptTemplateRepository
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateAccountAdjustmentInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateAccountTransferInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateCustomerBalanceAccountInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateExpenseInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateOwnerFundingInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerBalanceAccountStatus
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerBalanceRepository
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerBalanceTxDirection
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceManagementRepository
import com.nizamkhadijah.laundrymanagement.domain.finance.PayExpenseInput
import com.nizamkhadijah.laundrymanagement.domain.finance.ProcessRefundDecisionInput
import com.nizamkhadijah.laundrymanagement.domain.finance.ReceivableRepository
import com.nizamkhadijah.laundrymanagement.domain.finance.RecordCashCountInput
import com.nizamkhadijah.laundrymanagement.domain.finance.RefundRepository
import com.nizamkhadijah.laundrymanagement.domain.finance.SaveExpenseCategoryInput
import com.nizamkhadijah.laundrymanagement.domain.finance.SaveFinancialAccountInput
import com.nizamkhadijah.laundrymanagement.domain.finance.SavePaymentMethodInput
import com.nizamkhadijah.laundrymanagement.domain.finance.WriteOffReceivableInput
import com.nizamkhadijah.laundrymanagement.domain.finance.AdjustCustomerBalanceInput
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateConfig
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.ConfirmNonCashPaymentRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.CreditAllocationInput
import com.nizamkhadijah.laundrymanagement.domain.payment.DepositAllocationInput
import com.nizamkhadijah.laundrymanagement.domain.payment.OrderAllocationInput
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAllocationsInput
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountType
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentHistoryQuery
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentReadResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRecordStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRepository
import com.nizamkhadijah.laundrymanagement.domain.payment.RejectPendingPaymentRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.ReverseConfirmedPaymentRequest
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface FinanceMetricFailure {
    data class Authorization(
        val reason: PaymentAuthFailureReason,
        val message: String
    ) : FinanceMetricFailure

    data class Validation(val message: String) : FinanceMetricFailure
    data class NotFound(val message: String) : FinanceMetricFailure
    data class Database(val message: String) : FinanceMetricFailure
}

sealed interface CashBalanceMetricState {
    data object Loading : CashBalanceMetricState
    data class Success(val totalCashBalance: Long, val activeCashAccountCount: Int) : CashBalanceMetricState
    data class Error(val failure: FinanceMetricFailure) : CashBalanceMetricState
}

sealed interface PendingPaymentsMetricState {
    data object Loading : PendingPaymentsMetricState
    data class Success(val totalCount: Int) : PendingPaymentsMetricState
    data class Error(val failure: FinanceMetricFailure) : PendingPaymentsMetricState
}

data class FinanceUiState(
    val cashBalanceState: CashBalanceMetricState = CashBalanceMetricState.Loading,
    val pendingPaymentsState: PendingPaymentsMetricState = PendingPaymentsMetricState.Loading,
    val activeTab: FinanceTab = FinanceTab.SUMMARY,
    val isBusy: Boolean = false,
    val actionFeedback: FinanceActionFeedback? = null,
    val workspaceState: FinanceWorkspaceState = FinanceWorkspaceState()
)

/**
 * ViewModel for the Finance Dashboard & Domain D management tabs.
 * Preserves the original single-parameter constructor contract for M5-UI-03B unit tests
 * while adding full M5 repository actions when wired from [MainActivity].
 */
class FinanceViewModel(
    private val paymentRepository: PaymentRepository,
    private val refundRepository: RefundRepository? = null,
    private val receivableRepository: ReceivableRepository? = null,
    private val customerBalanceRepository: CustomerBalanceRepository? = null,
    private val financeManagementRepository: FinanceManagementRepository? = null,
    private val receiptTemplateRepository: ReceiptTemplateRepository? = null,
    private val customerRepository: CustomerRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(FinanceUiState())
    val uiState: StateFlow<FinanceUiState> = _uiState.asStateFlow()

    private val cashLoadVersion = AtomicLong(0L)
    private val pendingLoadVersion = AtomicLong(0L)
    private var cashLoadJob: Job? = null
    private var pendingLoadJob: Job? = null

    private val actionsHandler = FinanceActionsHandler(
        scope = viewModelScope,
        uiState = _uiState,
        paymentRepository = paymentRepository,
        refundRepository = refundRepository,
        receivableRepository = receivableRepository,
        customerBalanceRepository = customerBalanceRepository,
        financeManagementRepository = financeManagementRepository,
        receiptTemplateRepository = receiptTemplateRepository,
        customerRepository = customerRepository,
        onAfterMutation = {
            loadAllMetrics()
            loadWorkspace()
        }
    )

    private val hasWorkspaceRepos: Boolean
        get() = refundRepository != null ||
            receivableRepository != null ||
            customerBalanceRepository != null ||
            financeManagementRepository != null ||
            receiptTemplateRepository != null

    fun syncBusinessContext(businessId: String?) {
        val clean = businessId?.trim().orEmpty()
        if (clean != _uiState.value.workspaceState.activeBusinessId) {
            _uiState.update {
                it.copy(workspaceState = it.workspaceState.copy(activeBusinessId = clean))
            }
        }
    }

    fun selectTab(tab: FinanceTab) {
        _uiState.update { it.copy(activeTab = tab) }
        if (tab != FinanceTab.SUMMARY && hasWorkspaceRepos) {
            loadWorkspace()
        }
    }

    fun dismissFeedback() {
        _uiState.update { it.copy(actionFeedback = null) }
    }

    fun refresh() {
        loadAllMetrics()
        if (hasWorkspaceRepos) {
            loadWorkspace()
        }
    }

    fun loadWorkspace() {
        if (!hasWorkspaceRepos) return
        actionsHandler.loadWorkspace(_uiState.value.workspaceState.activeBusinessId)
    }

    fun loadAllMetrics() {
        loadCashBalance()
        loadPendingPaymentsCount()
    }

    fun retryCashBalance() { loadCashBalance() }
    fun retryPendingPayments() { loadPendingPaymentsCount() }

    fun resetForSessionChange() {
        cashLoadVersion.incrementAndGet()
        pendingLoadVersion.incrementAndGet()
        cashLoadJob?.cancel()
        pendingLoadJob?.cancel()
        cashLoadJob = null
        pendingLoadJob = null
        _uiState.value = FinanceUiState()
    }

    fun confirmPendingPayment(paymentId: String, reference: String?, notes: String?) {
        val pending = _uiState.value.workspaceState.pendingPayments.firstOrNull { it.id == paymentId }
        val allocations = if (pending != null) {
            PaymentAllocationsInput(
                orderAllocations = pending.orderAllocations.mapNotNull { alloc ->
                    alloc.orderId?.let { OrderAllocationInput(orderId = it, allocatedAmount = alloc.allocatedAmount) }
                },
                depositAllocations = pending.depositAllocations.mapNotNull { alloc ->
                    alloc.depositId?.let { DepositAllocationInput(depositId = it, allocatedAmount = alloc.allocatedAmount) }
                },
                creditAllocations = pending.creditAllocations.mapNotNull { alloc ->
                    alloc.creditId?.let { CreditAllocationInput(creditId = it, allocatedAmount = alloc.allocatedAmount) }
                }
            )
        } else {
            PaymentAllocationsInput()
        }
        actionsHandler.runPaymentMutation("Pembayaran non-tunai berhasil dikonfirmasi.") {
            paymentRepository.confirmNonCashPayment(
                ConfirmNonCashPaymentRequest(
                    paymentId = paymentId,
                    idempotencyKey = "cfm-${UUID.randomUUID()}",
                    allocations = allocations,
                    ownerApprovalReasonForCrossPayer = notes?.trim()?.takeIf { it.isNotEmpty() }
                )
            )
        }
    }

    fun rejectPendingPayment(paymentId: String, @Suppress("UNUSED_PARAMETER") reason: String) {
        actionsHandler.runPaymentMutation("Pembayaran non-tunai ditolak.") {
            paymentRepository.rejectPendingPayment(
                RejectPendingPaymentRequest(paymentId = paymentId)
            )
        }
    }

    fun reversePayment(paymentId: String, reason: String) {
        actionsHandler.runPaymentMutation("Pembayaran berhasil di-reversal.") {
            paymentRepository.reverseConfirmedPayment(
                ReverseConfirmedPaymentRequest(paymentId = paymentId, reason = reason)
            )
        }
    }

    fun approveRefund(refundId: String) {
        val repo = refundRepository ?: return
        actionsHandler.runFinanceMutation("Refund disetujui.") {
            repo.approveRefund(ProcessRefundDecisionInput(refundId = refundId))
        }
    }

    fun rejectRefund(refundId: String, reason: String) {
        val repo = refundRepository ?: return
        actionsHandler.runFinanceMutation("Refund ditolak.") {
            repo.rejectRefund(ProcessRefundDecisionInput(refundId = refundId, reason = reason))
        }
    }

    fun payRefund(refundId: String) {
        val repo = refundRepository ?: return
        actionsHandler.runFinanceMutation("Refund berhasil dibayarkan dan buku kas diperbarui.") {
            repo.payRefund(ProcessRefundDecisionInput(refundId = refundId))
        }
    }

    fun writeOffReceivable(input: WriteOffReceivableInput) {
        val repo = receivableRepository ?: return
        actionsHandler.runFinanceMutation("Penghapusan piutang berhasil dicatat.") {
            repo.writeOffReceivable(input)
        }
    }

    fun createDepositAccount(input: CreateCustomerBalanceAccountInput) {
        val repo = customerBalanceRepository ?: return
        actionsHandler.runFinanceMutation("Akun deposit pelanggan berhasil dibuat.") {
            repo.createDepositAccount(input)
        }
    }

    fun adjustDeposit(accountId: String, direction: CustomerBalanceTxDirection, amount: Long, reason: String) {
        val repo = customerBalanceRepository ?: return
        actionsHandler.runFinanceMutation("Saldo deposit pelanggan berhasil disesuaikan.") {
            repo.adjustDeposit(AdjustCustomerBalanceInput(accountId = accountId, direction = direction, amount = amount, reason = reason))
        }
    }

    fun setDepositStatus(depositId: String, status: CustomerBalanceAccountStatus) {
        val repo = customerBalanceRepository ?: return
        actionsHandler.runFinanceMutation("Status akun deposit diperbarui.") {
            repo.setDepositAccountStatus(depositId, status)
        }
    }

    fun createCreditAccount(input: CreateCustomerBalanceAccountInput) {
        val repo = customerBalanceRepository ?: return
        actionsHandler.runFinanceMutation("Akun kredit pelanggan berhasil dibuat.") {
            repo.createCreditAccount(input)
        }
    }

    fun adjustCredit(accountId: String, direction: CustomerBalanceTxDirection, amount: Long, reason: String) {
        val repo = customerBalanceRepository ?: return
        actionsHandler.runFinanceMutation("Saldo kredit pelanggan berhasil disesuaikan.") {
            repo.adjustCredit(AdjustCustomerBalanceInput(accountId = accountId, direction = direction, amount = amount, reason = reason))
        }
    }

    fun setCreditStatus(creditId: String, status: CustomerBalanceAccountStatus) {
        val repo = customerBalanceRepository ?: return
        actionsHandler.runFinanceMutation("Status akun kredit diperbarui.") {
            repo.setCreditAccountStatus(creditId, status)
        }
    }

    fun saveFinancialAccount(input: SaveFinancialAccountInput) {
        val repo = financeManagementRepository ?: return
        actionsHandler.runFinanceMutation("Akun keuangan berhasil disimpan.") { repo.saveFinancialAccount(input) }
    }

    fun savePaymentMethod(input: SavePaymentMethodInput) {
        val repo = financeManagementRepository ?: return
        actionsHandler.runFinanceMutation("Metode pembayaran berhasil disimpan.") { repo.savePaymentMethod(input) }
    }

    fun saveExpenseCategory(input: SaveExpenseCategoryInput) {
        val repo = financeManagementRepository ?: return
        actionsHandler.runFinanceMutation("Kategori biaya berhasil disimpan.") { repo.saveExpenseCategory(input) }
    }

    fun createExpense(input: CreateExpenseInput) {
        val repo = financeManagementRepository ?: return
        actionsHandler.runFinanceMutation("Pengeluaran berhasil dicatat.") { repo.createExpense(input) }
    }

    fun payExpense(input: PayExpenseInput) {
        val repo = financeManagementRepository ?: return
        actionsHandler.runFinanceMutation("Pembayaran pengeluaran berhasil dicatat.") { repo.payExpense(input) }
    }

    fun createAccountTransfer(input: CreateAccountTransferInput) {
        val repo = financeManagementRepository ?: return
        actionsHandler.runFinanceMutation("Transfer antar akun selesai.") { repo.createAndCompleteAccountTransfer(input) }
    }

    fun createAccountAdjustment(input: CreateAccountAdjustmentInput) {
        val repo = financeManagementRepository ?: return
        actionsHandler.runFinanceMutation("Penyesuaian saldo dicatat.") { repo.createAccountAdjustment(input) }
    }

    fun postAccountAdjustment(id: String) {
        val repo = financeManagementRepository ?: return
        actionsHandler.runFinanceMutation("Penyesuaian saldo diposting.") { repo.postAccountAdjustment(id) }
    }

    fun rejectAccountAdjustment(id: String) {
        val repo = financeManagementRepository ?: return
        actionsHandler.runFinanceMutation("Penyesuaian saldo ditolak.") { repo.rejectAccountAdjustment(id) }
    }

    fun createOwnerFunding(input: CreateOwnerFundingInput) {
        val repo = financeManagementRepository ?: return
        actionsHandler.runFinanceMutation("Transaksi pendanaan owner dicatat.") { repo.createOwnerFunding(input) }
    }

    fun postOwnerFunding(id: String) {
        val repo = financeManagementRepository ?: return
        actionsHandler.runFinanceMutation("Transaksi pendanaan owner diposting.") { repo.postOwnerFunding(id) }
    }

    fun rejectOwnerFunding(id: String) {
        val repo = financeManagementRepository ?: return
        actionsHandler.runFinanceMutation("Transaksi pendanaan owner ditolak.") { repo.rejectOwnerFunding(id) }
    }

    fun recordCashCount(input: RecordCashCountInput) {
        val repo = financeManagementRepository ?: return
        actionsHandler.runFinanceMutation("Hitung kas kecil berhasil disimpan.") { repo.recordCashCount(input) }
    }

    fun approveCashCount(id: String) {
        val repo = financeManagementRepository ?: return
        actionsHandler.runFinanceMutation("Selisih kas kecil disetujui dan disesuaikan.") { repo.approveAndAdjustCashCount(id) }
    }

    fun rejectCashCount(id: String) {
        val repo = financeManagementRepository ?: return
        actionsHandler.runFinanceMutation("Hitung kas kecil ditolak.") { repo.rejectCashCount(id) }
    }

    fun createReceiptTemplate(name: String, type: ReceiptDocumentType, config: ReceiptTemplateConfig, setDefault: Boolean) {
        val repo = receiptTemplateRepository ?: return
        val bizId = _uiState.value.workspaceState.activeBusinessId
        val json = actionsHandler.encodeTemplateConfig(config)
        actionsHandler.runTemplateMutation("Template nota baru berhasil dibuat.") {
            repo.createTemplate(bizId, name, type, json, setDefault)
        }
    }

    fun publishReceiptTemplateVersion(templateId: String, config: ReceiptTemplateConfig) {
        val repo = receiptTemplateRepository ?: return
        val bizId = _uiState.value.workspaceState.activeBusinessId
        val json = actionsHandler.encodeTemplateConfig(config)
        actionsHandler.runTemplateMutation("Versi baru template nota berhasil diterbitkan.") {
            repo.publishNewVersion(bizId, templateId, json)
        }
    }

    fun setDefaultReceiptTemplate(templateId: String) {
        val repo = receiptTemplateRepository ?: return
        val bizId = _uiState.value.workspaceState.activeBusinessId
        actionsHandler.runTemplateMutation("Template nota default berhasil diubah.") {
            repo.setDefaultTemplate(bizId, templateId)
        }
    }

    fun setReceiptTemplateStatus(templateId: String, status: ReceiptTemplateStatus) {
        val repo = receiptTemplateRepository ?: return
        val bizId = _uiState.value.workspaceState.activeBusinessId
        actionsHandler.runTemplateMutation("Status template nota berhasil diubah.") {
            repo.setTemplateStatus(bizId, templateId, status)
        }
    }

    private fun loadCashBalance() {
        val version = cashLoadVersion.incrementAndGet()
        cashLoadJob?.cancel()
        _uiState.update { it.copy(cashBalanceState = CashBalanceMetricState.Loading) }
        cashLoadJob = viewModelScope.launch {
            val nextState = try {
                when (val result = paymentRepository.listFinancialAccountsWithBalances()) {
                    is PaymentReadResult.Success -> {
                        val activeCash = result.data.filter {
                            it.account.accountType == FinancialAccountType.CASH &&
                                it.account.status == FinancialAccountStatus.ACTIVE
                        }
                        CashBalanceMetricState.Success(activeCash.sumOf { it.currentBalance }, activeCash.size)
                    }
                    is PaymentReadResult.AuthorizationFailure -> CashBalanceMetricState.Error(
                        FinanceMetricFailure.Authorization(result.reason, result.message)
                    )
                    is PaymentReadResult.ValidationFailure -> CashBalanceMetricState.Error(
                        FinanceMetricFailure.Validation(result.message)
                    )
                    is PaymentReadResult.NotFound -> CashBalanceMetricState.Error(
                        FinanceMetricFailure.NotFound(result.message)
                    )
                    is PaymentReadResult.DatabaseFailure -> CashBalanceMetricState.Error(
                        FinanceMetricFailure.Database(result.message)
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                CashBalanceMetricState.Error(FinanceMetricFailure.Database("Gagal membaca saldo kas dari database lokal."))
            }
            if (cashLoadVersion.get() == version) {
                _uiState.update { it.copy(cashBalanceState = nextState) }
            }
        }
    }

    private fun loadPendingPaymentsCount() {
        val version = pendingLoadVersion.incrementAndGet()
        pendingLoadJob?.cancel()
        _uiState.update { it.copy(pendingPaymentsState = PendingPaymentsMetricState.Loading) }
        pendingLoadJob = viewModelScope.launch {
            val nextState = try {
                when (val result = paymentRepository.getPaymentHistory(PaymentHistoryQuery(statusFilter = PaymentRecordStatus.PENDING, limit = 1, offset = 0))) {
                    is PaymentReadResult.Success -> PendingPaymentsMetricState.Success(result.data.totalCount)
                    is PaymentReadResult.AuthorizationFailure -> PendingPaymentsMetricState.Error(
                        FinanceMetricFailure.Authorization(result.reason, result.message)
                    )
                    is PaymentReadResult.ValidationFailure -> PendingPaymentsMetricState.Error(
                        FinanceMetricFailure.Validation(result.message)
                    )
                    is PaymentReadResult.NotFound -> PendingPaymentsMetricState.Error(
                        FinanceMetricFailure.NotFound(result.message)
                    )
                    is PaymentReadResult.DatabaseFailure -> PendingPaymentsMetricState.Error(
                        FinanceMetricFailure.Database(result.message)
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                PendingPaymentsMetricState.Error(FinanceMetricFailure.Database("Gagal membaca jumlah pembayaran menunggu konfirmasi dari database lokal."))
            }
            if (pendingLoadVersion.get() == version) {
                _uiState.update { it.copy(pendingPaymentsState = nextState) }
            }
        }
    }

    override fun onCleared() {
        cashLoadJob?.cancel()
        pendingLoadJob?.cancel()
        super.onCleared()
    }

    class Factory(
        private val paymentRepositoryProvider: () -> PaymentRepository,
        private val refundRepositoryProvider: (() -> RefundRepository)? = null,
        private val receivableRepositoryProvider: (() -> ReceivableRepository)? = null,
        private val customerBalanceRepositoryProvider: (() -> CustomerBalanceRepository)? = null,
        private val financeManagementRepositoryProvider: (() -> FinanceManagementRepository)? = null,
        private val receiptTemplateRepositoryProvider: (() -> ReceiptTemplateRepository)? = null,
        private val customerRepositoryProvider: (() -> CustomerRepository)? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(FinanceViewModel::class.java)) {
                return FinanceViewModel(
                    paymentRepository = paymentRepositoryProvider(),
                    refundRepository = refundRepositoryProvider?.invoke(),
                    receivableRepository = receivableRepositoryProvider?.invoke(),
                    customerBalanceRepository = customerBalanceRepositoryProvider?.invoke(),
                    financeManagementRepository = financeManagementRepositoryProvider?.invoke(),
                    receiptTemplateRepository = receiptTemplateRepositoryProvider?.invoke(),
                    customerRepository = customerRepositoryProvider?.invoke()
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
