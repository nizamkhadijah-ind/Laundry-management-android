package com.nizamkhadijah.laundrymanagement

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nizamkhadijah.laundrymanagement.data.preferences.ThemePreferencesRepository
import com.nizamkhadijah.laundrymanagement.domain.model.ThemeMode
import com.nizamkhadijah.laundrymanagement.ui.navigation.LaundryAppShell
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.AppShellViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.HomeViewModel

class MainActivity : ComponentActivity() {

    private val themePreferencesRepository by lazy {
        ThemePreferencesRepository(applicationContext)
    }

    private val appShellViewModel: AppShellViewModel by viewModels {
        AppShellViewModel.Factory(themePreferencesRepository)
    }

    private val homeViewModel: HomeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val themeMode by appShellViewModel.themeMode.collectAsStateWithLifecycle()
            val selectedDestination by appShellViewModel.selectedDestination.collectAsStateWithLifecycle()
            val homeUiState by homeViewModel.uiState.collectAsStateWithLifecycle()
            val selectedOrderFilter by appShellViewModel.selectedOrderFilter.collectAsStateWithLifecycle()
            val customerSearchQuery by appShellViewModel.customerSearchQuery.collectAsStateWithLifecycle()

            val isDarkTheme = when (themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            DisposableEffect(isDarkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT
                    ) { isDarkTheme },
                    navigationBarStyle = SystemBarStyle.auto(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT
                    ) { isDarkTheme }
                )
                onDispose {}
            }

            LaundryManagementTheme(themeMode = themeMode) {
                LaundryAppShell(
                    selectedDestination = selectedDestination,
                    onSelectDestination = appShellViewModel::selectDestination,
                    homeUiState = homeUiState,
                    selectedOrderFilter = selectedOrderFilter,
                    onSelectOrderFilter = appShellViewModel::selectOrderFilter,
                    onOpenOrdersWithFilter = appShellViewModel::openOrdersWithFilter,
                    customerSearchQuery = customerSearchQuery,
                    onCustomerSearchQueryChange = appShellViewModel::updateCustomerSearchQuery,
                    themeMode = themeMode,
                    onSelectThemeMode = appShellViewModel::setThemeMode
                )
            }
        }
    }
}
