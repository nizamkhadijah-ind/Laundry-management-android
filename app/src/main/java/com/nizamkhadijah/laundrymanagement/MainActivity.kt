package com.nizamkhadijah.laundrymanagement

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nizamkhadijah.laundrymanagement.ui.navigation.LaundryAppShell
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.AppShellViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.HomeViewModel

class MainActivity : ComponentActivity() {

    private val appShellViewModel: AppShellViewModel by viewModels()
    private val homeViewModel: HomeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )

        setContent {
            val selectedDestination by appShellViewModel.selectedDestination.collectAsStateWithLifecycle()
            val homeUiState by homeViewModel.uiState.collectAsStateWithLifecycle()
            val selectedOrderFilter by appShellViewModel.selectedOrderFilter.collectAsStateWithLifecycle()
            val customerSearchQuery by appShellViewModel.customerSearchQuery.collectAsStateWithLifecycle()

            LaundryManagementTheme {
                LaundryAppShell(
                    selectedDestination = selectedDestination,
                    onSelectDestination = appShellViewModel::selectDestination,
                    homeUiState = homeUiState,
                    selectedOrderFilter = selectedOrderFilter,
                    onSelectOrderFilter = appShellViewModel::selectOrderFilter,
                    onOpenOrdersWithFilter = appShellViewModel::openOrdersWithFilter,
                    customerSearchQuery = customerSearchQuery,
                    onCustomerSearchQueryChange = appShellViewModel::updateCustomerSearchQuery
                )
            }
        }
    }
}
