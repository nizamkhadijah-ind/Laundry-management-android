package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.nizamkhadijah.laundrymanagement.domain.model.DashboardMetricType
import com.nizamkhadijah.laundrymanagement.domain.model.DashboardSummaryItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class HomeUiState(
    val configuredBusinessName: String? = null,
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

class HomeViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()
}
