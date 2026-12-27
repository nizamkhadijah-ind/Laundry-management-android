package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nizamkhadijah.laundrymanagement.data.registration.QrBitmapEncodeResult
import com.nizamkhadijah.laundrymanagement.data.registration.QrBitmapEncoder
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantRegistrationRequestRecord
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantRegistrationRequestResult
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantRegistrationRequestStatus
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantRegistrationStateSnapshot
import com.nizamkhadijah.laundrymanagement.domain.repository.TenantRegistrationRepository
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TenantRegistrationUiState(
    val isOpen: Boolean = false,
    val isLoading: Boolean = false,
    val isWorking: Boolean = false,
    val businessName: String = "",
    val tenantId: String = "",
    val deviceId: String = "",
    val registrationStatus: RegistrationStatus? = null,
    val latestRequest: TenantRegistrationRequestRecord? = null,
    val qrBitmap: Bitmap? = null,
    val activeWirePayload: String? = null,
    val isRequestExpired: Boolean = false,
    val isAlreadyVerified: Boolean = false,
    val deviceConflictMessage: String? = null,
    val errorMessage: String? = null
) {
    val canShowActiveQr: Boolean
        get() = !isAlreadyVerified &&
            deviceConflictMessage == null &&
            !isRequestExpired &&
            latestRequest?.status == TenantRegistrationRequestStatus.ACTIVE &&
            qrBitmap != null

    val canCreateInitialRequest: Boolean
        get() = !isLoading &&
            !isWorking &&
            !isAlreadyVerified &&
            deviceConflictMessage == null &&
            tenantId.isNotBlank() &&
            latestRequest == null

    val canRegenerateExpiredRequest: Boolean
        get() = !isLoading &&
            !isWorking &&
            !isAlreadyVerified &&
            deviceConflictMessage == null &&
            isRequestExpired
}

class TenantRegistrationViewModel(
    private val repository: TenantRegistrationRepository,
    private val qrBitmapEncoder: (String) -> QrBitmapEncodeResult = { wire ->
        QrBitmapEncoder.encodeToBitmap(wire)
    },
    private val encodeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() }
) : ViewModel() {

    private val _uiState = MutableStateFlow(TenantRegistrationUiState())
    val uiState: StateFlow<TenantRegistrationUiState> = _uiState.asStateFlow()

    private val operationVersion = AtomicLong(0L)

    fun openScreen() {
        val version = operationVersion.incrementAndGet()
        _uiState.update {
            it.copy(
                isOpen = true,
                isLoading = true,
                errorMessage = null
            )
        }
        viewModelScope.launch {
            try {
                val result = repository.loadCurrentState()
                applyResult(version = version, result = result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (operationVersion.get() == version) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isWorking = false,
                            errorMessage = e.message ?: "Gagal memuat status registrasi tenant."
                        )
                    }
                }
            }
        }
    }

    fun closeScreen() {
        operationVersion.incrementAndGet()
        _uiState.update { it.copy(isOpen = false, isLoading = false, isWorking = false) }
    }

    fun createRequest() {
        val version = operationVersion.incrementAndGet()
        _uiState.update { it.copy(isWorking = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val result = repository.createOrReuseRequest()
                applyResult(version = version, result = result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (operationVersion.get() == version) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isWorking = false,
                            errorMessage = e.message ?: "Gagal membuat QR permintaan registrasi."
                        )
                    }
                }
            }
        }
    }

    fun regenerateExpiredRequest() {
        val version = operationVersion.incrementAndGet()
        _uiState.update { it.copy(isWorking = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val result = repository.regenerateExpiredRequest()
                applyResult(version = version, result = result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (operationVersion.get() == version) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isWorking = false,
                            errorMessage = e.message ?: "Gagal membuat ulang QR permintaan registrasi."
                        )
                    }
                }
            }
        }
    }

    fun refreshExpiry() {
        val current = _uiState.value
        val req = current.latestRequest ?: return
        if (req.status == TenantRegistrationRequestStatus.ACTIVE && req.expiresAt <= utcTimeProvider()) {
            _uiState.update {
                it.copy(
                    latestRequest = req.copy(status = TenantRegistrationRequestStatus.EXPIRED),
                    isRequestExpired = true,
                    qrBitmap = null,
                    activeWirePayload = null
                )
            }
        }
    }

    fun resetForSessionChange() {
        operationVersion.incrementAndGet()
        _uiState.value = TenantRegistrationUiState()
    }

    private suspend fun applyResult(
        version: Long,
        result: TenantRegistrationRequestResult<TenantRegistrationStateSnapshot>
    ) {
        if (operationVersion.get() != version) return

        when (result) {
            is TenantRegistrationRequestResult.Success -> {
                val snapshot = result.data
                val now = utcTimeProvider()
                val latest = snapshot.latestRequest
                val expired = latest != null && (
                    latest.status == TenantRegistrationRequestStatus.EXPIRED ||
                        (latest.status == TenantRegistrationRequestStatus.ACTIVE && latest.expiresAt <= now)
                    )
                val normalizedLatest = if (latest != null && expired && latest.status == TenantRegistrationRequestStatus.ACTIVE) {
                    latest.copy(status = TenantRegistrationRequestStatus.EXPIRED)
                } else {
                    latest
                }

                var bitmap: Bitmap? = null
                var encoderError: String? = null
                val wireToEncode = if (
                    !expired &&
                    snapshot.registrationStatus != RegistrationStatus.VERIFIED &&
                    snapshot.deviceConflictMessage == null
                ) {
                    snapshot.activeWirePayload
                } else {
                    null
                }

                if (wireToEncode != null) {
                    when (val encoded = withContext(encodeDispatcher) { qrBitmapEncoder(wireToEncode) }) {
                        is QrBitmapEncodeResult.Success -> bitmap = encoded.bitmap
                        is QrBitmapEncodeResult.Failure -> encoderError = encoded.message
                    }
                }

                if (operationVersion.get() != version) return
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isWorking = false,
                        businessName = snapshot.business.businessName,
                        tenantId = snapshot.business.id,
                        deviceId = snapshot.deviceId,
                        registrationStatus = snapshot.registrationStatus,
                        latestRequest = normalizedLatest,
                        qrBitmap = bitmap,
                        activeWirePayload = if (bitmap != null) wireToEncode else null,
                        isRequestExpired = expired,
                        isAlreadyVerified = snapshot.registrationStatus == RegistrationStatus.VERIFIED,
                        deviceConflictMessage = snapshot.deviceConflictMessage,
                        errorMessage = encoderError
                    )
                }
            }

            is TenantRegistrationRequestResult.AlreadyVerified -> {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isWorking = false,
                        businessName = result.business.businessName,
                        tenantId = result.business.id,
                        registrationStatus = RegistrationStatus.VERIFIED,
                        qrBitmap = null,
                        activeWirePayload = null,
                        isRequestExpired = false,
                        isAlreadyVerified = true,
                        deviceConflictMessage = null,
                        errorMessage = null
                    )
                }
            }

            is TenantRegistrationRequestResult.DeviceConflict -> {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isWorking = false,
                        qrBitmap = null,
                        activeWirePayload = null,
                        deviceConflictMessage = result.message,
                        errorMessage = null
                    )
                }
            }

            TenantRegistrationRequestResult.BusinessNotFound -> {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isWorking = false,
                        qrBitmap = null,
                        activeWirePayload = null,
                        errorMessage = "Data bisnis utama belum ditemukan di perangkat ini."
                    )
                }
            }

            is TenantRegistrationRequestResult.InvalidInstallationId -> {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isWorking = false,
                        qrBitmap = null,
                        activeWirePayload = null,
                        errorMessage = result.message
                    )
                }
            }

            is TenantRegistrationRequestResult.IdentityStoreError -> {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isWorking = false,
                        qrBitmap = null,
                        activeWirePayload = null,
                        errorMessage = result.message
                    )
                }
            }

            is TenantRegistrationRequestResult.CryptoUnavailable -> {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isWorking = false,
                        qrBitmap = null,
                        activeWirePayload = null,
                        errorMessage = result.message
                    )
                }
            }

            is TenantRegistrationRequestResult.PayloadValidationError -> {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isWorking = false,
                        qrBitmap = null,
                        activeWirePayload = null,
                        errorMessage = result.message
                    )
                }
            }

            is TenantRegistrationRequestResult.DatabaseError -> {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isWorking = false,
                        qrBitmap = null,
                        activeWirePayload = null,
                        errorMessage = result.message
                    )
                }
            }
        }
    }

    class Factory(
        private val repositoryProvider: () -> TenantRegistrationRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(TenantRegistrationViewModel::class.java)) {
                return TenantRegistrationViewModel(repositoryProvider()) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
