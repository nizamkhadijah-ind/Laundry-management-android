package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nizamkhadijah.laundrymanagement.domain.dashboard.HomeDashboardReadResult
import com.nizamkhadijah.laundrymanagement.domain.dashboard.HomeDashboardRepository
import com.nizamkhadijah.laundrymanagement.domain.model.DashboardMetricType
import com.nizamkhadijah.laundrymanagement.domain.model.DashboardSummaryItem
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface HomeCashInMetricState {
    data object Loading : HomeCashInMetricState
    data class Success(val totalNetReceived: Long) : HomeCashInMetricState
    data class Error(
        val message: String,
        val isAuthorizationError: Boolean = false
    ) : HomeCashInMetricState
}

sealed interface HomeOrdersTodayMetricState {
    data object Loading : HomeOrdersTodayMetricState
    data class Success(val totalCount: Int) : HomeOrdersTodayMetricState
    data class Error(
        val message: String,
        val isAuthorizationError: Boolean = false
    ) : HomeOrdersTodayMetricState
}

data class HomeUiState(
    val configuredBusinessName: String? = null,
    val cashInTodayState: HomeCashInMetricState = HomeCashInMetricState.Loading,
    val ordersTodayState: HomeOrdersTodayMetricState = HomeOrdersTodayMetricState.Loading,
    val financialHighlights: List<DashboardSummaryItem> = listOf(
        DashboardSummaryItem(
            type = DashboardMetricType.ACTUAL_CASH_TODAY,
            isCurrency = true,
            isDataAvailable = false
        ),
        DashboardSummaryItem(
            type = DashboardMetricType.PENDING_PAYMENT,
            isCurrency = true,
            isDataAvailable = false
        )
    ),
    val operationalSummaries: List<DashboardSummaryItem> = listOf(
        DashboardSummaryItem(type = DashboardMetricType.NEW_ORDERS),
        DashboardSummaryItem(type = DashboardMetricType.IN_PROGRESS),
        DashboardSummaryItem(type = DashboardMetricType.WAITING_QC),
        DashboardSummaryItem(type = DashboardMetricType.READY_FOR_PICKUP),
        DashboardSummaryItem(type = DashboardMetricType.NOT_PICKED_UP)
    )
)

class HomeViewModel(
    private val homeDashboardRepository: HomeDashboardRepository? = null
) : ViewModel() {
    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val cashInLoadVersion = AtomicLong(0L)
    private val ordersLoadVersion = AtomicLong(0L)

    private var cashInLoadJob: Job? = null
    private var ordersLoadJob: Job? = null

    /**
     * Reloads both Home summary metrics independently whenever Home enters composition,
     * returns to foreground, or the active session changes. Cancels prior in-flight jobs
     * and transitions metrics back to Loading so stale values are never shown as current.
     */
    fun refresh() {
        loadCashInToday()
        loadOrdersToday()
    }

    fun retryCashInToday() {
        loadCashInToday()
    }

    fun retryOrdersToday() {
        loadOrdersToday()
    }

    fun resetForSessionChange() {
        cashInLoadVersion.incrementAndGet()
        ordersLoadVersion.incrementAndGet()
        cashInLoadJob?.cancel()
        ordersLoadJob?.cancel()
        cashInLoadJob = null
        ordersLoadJob = null
        _uiState.value = HomeUiState()
    }

    private fun loadCashInToday() {
        val repository = homeDashboardRepository ?: return
        val version = cashInLoadVersion.incrementAndGet()
        cashInLoadJob?.cancel()
        _uiState.update { it.copy(cashInTodayState = HomeCashInMetricState.Loading) }

        cashInLoadJob = viewModelScope.launch {
            val nextState = try {
                when (val result = repository.getConfirmedCashInToday()) {
                    is HomeDashboardReadResult.Success -> HomeCashInMetricState.Success(
                        totalNetReceived = result.data
                    )
                    is HomeDashboardReadResult.AuthorizationFailure -> HomeCashInMetricState.Error(
                        message = result.message,
                        isAuthorizationError = true
                    )
                    is HomeDashboardReadResult.DatabaseFailure -> HomeCashInMetricState.Error(
                        message = result.message
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                HomeCashInMetricState.Error(
                    message = "Gagal membaca uang masuk hari ini dari database lokal."
                )
            }

            if (cashInLoadVersion.get() != version) return@launch
            _uiState.update { current ->
                current.copy(
                    cashInTodayState = nextState,
                    financialHighlights = current.financialHighlights.map { item ->
                        if (item.type == DashboardMetricType.ACTUAL_CASH_TODAY) {
                            item.copy(isDataAvailable = nextState is HomeCashInMetricState.Success)
                        } else {
                            item
                        }
                    }
                )
            }
        }
    }

    private fun loadOrdersToday() {
        val repository = homeDashboardRepository ?: return
        val version = ordersLoadVersion.incrementAndGet()
        ordersLoadJob?.cancel()
        _uiState.update { it.copy(ordersTodayState = HomeOrdersTodayMetricState.Loading) }

        ordersLoadJob = viewModelScope.launch {
            val nextState = try {
                when (val result = repository.getOrdersCreatedTodayCount()) {
                    is HomeDashboardReadResult.Success -> HomeOrdersTodayMetricState.Success(
                        totalCount = result.data
                    )
                    is HomeDashboardReadResult.AuthorizationFailure -> HomeOrdersTodayMetricState.Error(
                        message = result.message,
                        isAuthorizationError = true
                    )
                    is HomeDashboardReadResult.DatabaseFailure -> HomeOrdersTodayMetricState.Error(
                        message = result.message
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                HomeOrdersTodayMetricState.Error(
                    message = "Gagal membaca jumlah pesanan hari ini dari database lokal."
                )
            }

            if (ordersLoadVersion.get() != version) return@launch
            _uiState.update { it.copy(ordersTodayState = nextState) }
        }
    }

    override fun onCleared() {
        cashInLoadJob?.cancel()
        ordersLoadJob?.cancel()
        super.onCleared()
    }

    class Factory(
        private val homeDashboardRepositoryProvider: () -> HomeDashboardRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(HomeViewModel::class.java)) {
                return HomeViewModel(homeDashboardRepositoryProvider()) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
