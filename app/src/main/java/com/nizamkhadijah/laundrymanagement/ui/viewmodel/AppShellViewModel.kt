package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nizamkhadijah.laundrymanagement.data.preferences.ThemePreferencesStore
import com.nizamkhadijah.laundrymanagement.domain.model.ThemeMode
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.state.PreviewStateType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class OrderFilter {
    ALL,
    NEW,
    IN_PROGRESS,
    WAITING_QC,
    READY
}

class AppShellViewModel(
    private val themePreferencesStore: ThemePreferencesStore
) : ViewModel() {

    private val _selectedDestination = MutableStateFlow(MainDestination.BERANDA)
    val selectedDestination: StateFlow<MainDestination> = _selectedDestination.asStateFlow()

    val themeMode: StateFlow<ThemeMode> = themePreferencesStore.themeMode
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = themePreferencesStore.initialThemeMode
        )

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

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            themePreferencesStore.setThemeMode(mode)
        }
    }

    fun selectPreviewState(type: PreviewStateType) {
        _previewStateType.value = type
    }

    class Factory(
        private val themePreferencesStore: ThemePreferencesStore
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AppShellViewModel(themePreferencesStore) as T
        }
    }
}
