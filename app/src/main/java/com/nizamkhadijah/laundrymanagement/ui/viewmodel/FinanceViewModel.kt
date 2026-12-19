package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountType
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentHistoryQuery
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentReadResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRecordStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRepository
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

    data class Validation(
        val message: String
    ) : FinanceMetricFailure

    data class NotFound(
        val message: String
    ) : FinanceMetricFailure

    data class Database(
        val message: String
    ) : FinanceMetricFailure
}

sealed interface CashBalanceMetricState {
    data object Loading : CashBalanceMetricState

    data class Success(
        val totalCashBalance: Long,
        val activeCashAccountCount: Int
    ) : CashBalanceMetricState

    data class Error(
        val failure: FinanceMetricFailure
    ) : CashBalanceMetricState
}

sealed interface PendingPaymentsMetricState {
    data object Loading : PendingPaymentsMetricState

    data class Success(
        val totalCount: Int
    ) : PendingPaymentsMetricState

    data class Error(
        val failure: FinanceMetricFailure
    ) : PendingPaymentsMetricState
}

data class FinanceUiState(
    val cashBalanceState: CashBalanceMetricState = CashBalanceMetricState.Loading,
    val pendingPaymentsState: PendingPaymentsMetricState = PendingPaymentsMetricState.Loading
)

/**
 * Strictly read-only ViewModel for the Finance Dashboard (M5-UI-03B).
 *
 * Reads only through [PaymentRepository], which remains the authoritative OWNER_ONLY
 * and tenant-scoping boundary. Never logs balances or payment details.
 */
class FinanceViewModel(
    private val paymentRepository: PaymentRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(FinanceUiState())
    val uiState: StateFlow<FinanceUiState> = _uiState.asStateFlow()

    private val cashLoadVersion = AtomicLong(0L)
    private val pendingLoadVersion = AtomicLong(0L)

    private var cashLoadJob: Job? = null
    private var pendingLoadJob: Job? = null
    private var hasRequestedInitialLoad: Boolean = false

    fun ensureLoaded() {
        if (hasRequestedInitialLoad) return
        hasRequestedInitialLoad = true
        loadAllMetrics()
    }

    fun loadAllMetrics() {
        loadCashBalance()
        loadPendingPaymentsCount()
    }

    fun retryCashBalance() {
        hasRequestedInitialLoad = true
        loadCashBalance()
    }

    fun retryPendingPayments() {
        hasRequestedInitialLoad = true
        loadPendingPaymentsCount()
    }

    fun resetForSessionChange() {
        hasRequestedInitialLoad = false
        cashLoadVersion.incrementAndGet()
        pendingLoadVersion.incrementAndGet()
        cashLoadJob?.cancel()
        pendingLoadJob?.cancel()
        cashLoadJob = null
        pendingLoadJob = null
        _uiState.value = FinanceUiState()
    }

    private fun loadCashBalance() {
        val version = cashLoadVersion.incrementAndGet()
        cashLoadJob?.cancel()
        _uiState.update { it.copy(cashBalanceState = CashBalanceMetricState.Loading) }

        cashLoadJob = viewModelScope.launch {
            val nextState = try {
                when (val result = paymentRepository.listFinancialAccountsWithBalances()) {
                    is PaymentReadResult.Success -> {
                        val activeCashAccounts = result.data.filter { balance ->
                            balance.account.accountType == FinancialAccountType.CASH &&
                                balance.account.status == FinancialAccountStatus.ACTIVE
                        }
                        CashBalanceMetricState.Success(
                            totalCashBalance = activeCashAccounts.sumOf { it.currentBalance },
                            activeCashAccountCount = activeCashAccounts.size
                        )
                    }
                    is PaymentReadResult.AuthorizationFailure -> CashBalanceMetricState.Error(
                        FinanceMetricFailure.Authorization(
                            reason = result.reason,
                            message = result.message
                        )
                    )
                    is PaymentReadResult.ValidationFailure -> CashBalanceMetricState.Error(
                        FinanceMetricFailure.Validation(message = result.message)
                    )
                    is PaymentReadResult.NotFound -> CashBalanceMetricState.Error(
                        FinanceMetricFailure.NotFound(message = result.message)
                    )
                    is PaymentReadResult.DatabaseFailure -> CashBalanceMetricState.Error(
                        FinanceMetricFailure.Database(message = result.message)
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                CashBalanceMetricState.Error(
                    FinanceMetricFailure.Database(
                        message = "Gagal membaca saldo kas dari database lokal."
                    )
                )
            }

            if (cashLoadVersion.get() != version) return@launch
            _uiState.update { it.copy(cashBalanceState = nextState) }
        }
    }

    private fun loadPendingPaymentsCount() {
        val version = pendingLoadVersion.incrementAndGet()
        pendingLoadJob?.cancel()
        _uiState.update { it.copy(pendingPaymentsState = PendingPaymentsMetricState.Loading) }

        pendingLoadJob = viewModelScope.launch {
            val nextState = try {
                val query = PaymentHistoryQuery(
                    statusFilter = PaymentRecordStatus.PENDING,
                    limit = 1,
                    offset = 0
                )
                when (val result = paymentRepository.getPaymentHistory(query)) {
                    is PaymentReadResult.Success -> PendingPaymentsMetricState.Success(
                        totalCount = result.data.totalCount
                    )
                    is PaymentReadResult.AuthorizationFailure -> PendingPaymentsMetricState.Error(
                        FinanceMetricFailure.Authorization(
                            reason = result.reason,
                            message = result.message
                        )
                    )
                    is PaymentReadResult.ValidationFailure -> PendingPaymentsMetricState.Error(
                        FinanceMetricFailure.Validation(message = result.message)
                    )
                    is PaymentReadResult.NotFound -> PendingPaymentsMetricState.Error(
                        FinanceMetricFailure.NotFound(message = result.message)
                    )
                    is PaymentReadResult.DatabaseFailure -> PendingPaymentsMetricState.Error(
                        FinanceMetricFailure.Database(message = result.message)
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                PendingPaymentsMetricState.Error(
                    FinanceMetricFailure.Database(
                        message = "Gagal membaca jumlah pembayaran menunggu konfirmasi dari database lokal."
                    )
                )
            }

            if (pendingLoadVersion.get() != version) return@launch
            _uiState.update { it.copy(pendingPaymentsState = nextState) }
        }
    }

    override fun onCleared() {
        cashLoadJob?.cancel()
        pendingLoadJob?.cancel()
        super.onCleared()
    }

    class Factory(
        private val paymentRepositoryProvider: () -> PaymentRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(FinanceViewModel::class.java)) {
                return FinanceViewModel(paymentRepositoryProvider()) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
