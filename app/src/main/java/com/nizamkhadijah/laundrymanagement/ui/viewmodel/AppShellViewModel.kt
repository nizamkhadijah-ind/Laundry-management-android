package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.state.PreviewStateType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class OrderFilter {
    ALL,
    NEW,
    IN_PROGRESS,
    WAITING_QC,
    READY
}

class AppShellViewModel : ViewModel() {

    private val _selectedDestination = MutableStateFlow(MainDestination.BERANDA)
    val selectedDestination: StateFlow<MainDestination> = _selectedDestination.asStateFlow()

    private val _selectedOrderFilter = MutableStateFlow(OrderFilter.ALL)
    val selectedOrderFilter: StateFlow<OrderFilter> = _selectedOrderFilter.asStateFlow()

    private val _customerSearchQuery = MutableStateFlow("")
    val customerSearchQuery: StateFlow<String> = _customerSearchQuery.asStateFlow()

    private val _previewStateType = MutableStateFlow(PreviewStateType.EMPTY)
    val previewStateType: StateFlow<PreviewStateType> = _previewStateType.asStateFlow()

    fun selectDestination(destination: MainDestination) {
        _selectedDestination.value = destination
    }

    fun openOrdersWithFilter(filter: OrderFilter) {
        _selectedOrderFilter.value = filter
        _selectedDestination.value = MainDestination.PESANAN
    }

    fun selectOrderFilter(filter: OrderFilter) {
        _selectedOrderFilter.value = filter
    }

    fun updateCustomerSearchQuery(query: String) {
        _customerSearchQuery.value = query
    }

    fun selectPreviewState(type: PreviewStateType) {
        _previewStateType.value = type
    }
}
