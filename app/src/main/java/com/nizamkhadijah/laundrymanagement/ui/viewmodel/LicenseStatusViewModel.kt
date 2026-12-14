package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseProvisioningService
import com.nizamkhadijah.laundrymanagement.domain.license.H2LocalLicenseStatusSnapshot
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LocalLicenseUiState(
    val isLoading: Boolean = false,
    val snapshot: H2LocalLicenseStatusSnapshot? = null
)

/**
 * Strictly read-only ViewModel for displaying verified local H2 license status.
 * Never fabricates licenses and exposes no fake sync action while central H2 endpoints are unavailable.
 */
class LicenseStatusViewModel(
    private val provisioningService: H2LicenseProvisioningService
) : ViewModel() {

    private val _uiState = MutableStateFlow(LocalLicenseUiState())
    val uiState: StateFlow<LocalLicenseUiState> = _uiState.asStateFlow()

    private val loadVersion = AtomicLong(0L)

    fun refresh(businessId: String?, centralLicenseId: String? = null) {
        val normalizedBusinessId = businessId?.trim().orEmpty()
        if (normalizedBusinessId.isEmpty()) {
            loadVersion.incrementAndGet()
            _uiState.value = LocalLicenseUiState()
            return
        }

        val version = loadVersion.incrementAndGet()
        _uiState.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            try {
                val snapshot = provisioningService.inspectLocalLicenseStatus(
                    businessId = normalizedBusinessId,
                    centralLicenseId = centralLicenseId
                )
                if (loadVersion.get() != version) return@launch
                _uiState.value = LocalLicenseUiState(
                    isLoading = false,
                    snapshot = snapshot
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (loadVersion.get() == version) {
                    _uiState.update { it.copy(isLoading = false) }
                }
            }
        }
    }

    fun resetForSessionChange() {
        loadVersion.incrementAndGet()
        _uiState.value = LocalLicenseUiState()
    }

    class Factory(
        private val provisioningServiceProvider: () -> H2LicenseProvisioningService
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(LicenseStatusViewModel::class.java)) {
                return LicenseStatusViewModel(provisioningServiceProvider()) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
