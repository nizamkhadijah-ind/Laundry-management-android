package com.nizamkhadijah.laundrymanagement.domain.model

enum class DashboardMetricType {
    NEW_ORDERS,
    IN_PROGRESS,
    WAITING_QC,
    READY_FOR_PICKUP,
    NOT_PICKED_UP,
    PENDING_PAYMENT,
    ACTUAL_CASH_TODAY
}

data class DashboardSummaryItem(
    val type: DashboardMetricType,
    val isCurrency: Boolean = false,
    val isDataAvailable: Boolean = false
)
