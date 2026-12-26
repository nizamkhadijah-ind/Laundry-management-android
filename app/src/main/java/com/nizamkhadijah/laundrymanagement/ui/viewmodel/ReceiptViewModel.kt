package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nizamkhadijah.laundrymanagement.data.repository.ReceiptDocumentRepository
import com.nizamkhadijah.laundrymanagement.data.repository.UserPermissionRepository
import com.nizamkhadijah.laundrymanagement.domain.model.IssueReceiptResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCheckResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentListResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentReadResult
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentReadResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRecordStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRepository
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptOutputChannel
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptOutputHandler
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptOutputResult
import com.nizamkhadijah.laundrymanagement.domain.receipt.ThermalPrinterDiscoveryResult
import com.nizamkhadijah.laundrymanagement.domain.receipt.UnavailableReceiptOutputHandler
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Coordinates M5-UI-03C receipt issuance, immutable G6 snapshot preview,
 * owner-only receipt history, and separated output dispatch.
 *
 * Authorization is enforced primarily by `ReceiptDocumentRepository`; this
 * ViewModel mirrors repository outcomes explicitly without hiding denials
 * behind empty or zero-value states.
 */
class ReceiptViewModel(
    private val receiptDocumentRepository: ReceiptDocumentRepository,
    private val paymentRepository: PaymentRepository? = null,
    private val receiptOutputHandler: ReceiptOutputHandler = UnavailableReceiptOutputHandler(),
    private val userPermissionRepository: UserPermissionRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReceiptUiState())
    val uiState: StateFlow<ReceiptUiState> = _uiState.asStateFlow()

    private val issueVersion = AtomicLong(0L)
    private val previewReadVersion = AtomicLong(0L)
    private val orderHistoryVersion = AtomicLong(0L)
    private val paymentHistoryVersion = AtomicLong(0L)
    private val paymentTargetsVersion = AtomicLong(0L)
    private val orderCreatePermissionVersion = AtomicLong(0L)
    private val outputVersion = AtomicLong(0L)

    private var issueJob: Job? = null
    private var previewReadJob: Job? = null
    private var orderHistoryJob: Job? = null
    private var paymentHistoryJob: Job? = null
    private var paymentTargetsJob: Job? = null
    private var orderCreatePermissionJob: Job? = null
    private var outputJob: Job? = null

    @Volatile
    private var issueInFlight: Boolean = false

    fun syncSessionAndOrderContext(
        activeUser: User?,
        orderId: String?,
        createdPaymentsForOrder: List<CreatedOrderPaymentRef> = emptyList()
    ) {
        val nextBiz = activeUser?.businessId?.trim().orEmpty()
        val nextActor = activeUser?.id?.trim().orEmpty()
        val nextRole = activeUser?.role
        val nextOrderId = orderId?.trim()?.takeIf { it.isNotEmpty() }

        val current = _uiState.value
        val sessionChanged = current.activeBusinessId != nextBiz ||
            current.activeActorId != nextActor ||
            current.activeActorRole != nextRole

        if (sessionChanged) {
            resetForSessionChange()
            _uiState.update {
                it.copy(
                    activeBusinessId = nextBiz,
                    activeActorId = nextActor,
                    activeActorRole = nextRole,
                    isReceiptHistoryAvailable = nextRole == UserRole.OWNER
                )
            }
        }

        val orderChanged = _uiState.value.currentOrderId != nextOrderId
        if (orderChanged) {
            clearOrderScopedState()
            _uiState.update {
                it.copy(
                    currentOrderId = nextOrderId,
                    isReceiptHistoryAvailable = nextRole == UserRole.OWNER
                )
            }
        }

        if ((sessionChanged || orderChanged) && nextBiz.isNotEmpty() && nextActor.isNotEmpty() && nextRole != null) {
            loadOrderCreatePermission(nextBiz, nextActor, nextRole)
        }

        if (nextOrderId != null) {
            val createdTargets = createdPaymentsForOrder
                .filter { it.orderId == nextOrderId }
                .map { it.toReceiptTarget() }
            if (createdTargets.isNotEmpty()) {
                mergePaymentTargets(nextOrderId, createdTargets)
            }

            if (orderChanged || sessionChanged) {
                if (nextBiz.isNotEmpty() && nextRole != null) {
                    loadConfirmedPaymentTargets(nextBiz, nextOrderId)
                    if (nextRole == UserRole.OWNER) {
                        loadOrderReceiptHistory(nextOrderId)
                    }
                }
            }
        }
    }

    fun issueOrderReceipt(orderId: String? = _uiState.value.currentOrderId) {
        if (issueInFlight || _uiState.value.isAnyIssuing) return
        val current = _uiState.value
        val businessId = current.activeBusinessId.trim()
        val targetOrderId = orderId?.trim().orEmpty()
        if (businessId.isEmpty() || targetOrderId.isEmpty()) {
            _uiState.update {
                it.copy(
                    issueErrorMessage = "Data usaha atau pesanan belum siap untuk menerbitkan nota.",
                    isIssuePermissionDenied = false,
                    lastIssuedSuccessMessage = null
                )
            }
            return
        }

        issueInFlight = true
        val version = issueVersion.incrementAndGet()
        issueJob?.cancel()
        outputVersion.incrementAndGet()
        outputJob?.cancel()

        _uiState.update {
            it.copy(
                isIssuingOrderReceipt = true,
                issuingPaymentId = null,
                issueErrorMessage = null,
                isIssuePermissionDenied = false,
                lastIssuedSuccessMessage = null,
                outputFeedback = null,
                outputInFlightChannel = null
            )
        }

        issueJob = viewModelScope.launch {
            try {
                val result = receiptDocumentRepository.issueOrderReceipt(
                    businessId = businessId,
                    orderId = targetOrderId
                )
                if (issueVersion.get() != version) return@launch
                handleIssueResult(
                    businessId = businessId,
                    orderId = targetOrderId,
                    paymentId = null,
                    result = result
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (issueVersion.get() == version) {
                    _uiState.update {
                        it.copy(
                            isIssuingOrderReceipt = false,
                            issuingPaymentId = null,
                            issueErrorMessage = "Gagal menerbitkan nota pesanan. Silakan coba lagi.",
                            isIssuePermissionDenied = false,
                            lastIssuedSuccessMessage = null
                        )
                    }
                }
            } finally {
                if (issueVersion.get() == version) {
                    issueInFlight = false
                }
            }
        }
    }

    fun issuePaymentReceipt(paymentId: String) {
        if (issueInFlight || _uiState.value.isAnyIssuing) return
        val current = _uiState.value
        val businessId = current.activeBusinessId.trim()
        val targetPaymentId = paymentId.trim()
        if (businessId.isEmpty() || targetPaymentId.isEmpty()) {
            _uiState.update {
                it.copy(
                    issueErrorMessage = "Data usaha atau pembayaran belum siap untuk menerbitkan bukti pembayaran.",
                    isIssuePermissionDenied = false,
                    lastIssuedSuccessMessage = null
                )
            }
            return
        }

        // Guard against known PENDING target on UI side; repository still enforces authoritatively.
        val knownTarget = current.paymentTargets.firstOrNull { it.paymentId == targetPaymentId }
        if (knownTarget != null && knownTarget.paymentStatus != PaymentRecordStatus.CONFIRMED) {
            _uiState.update {
                it.copy(
                    issueErrorMessage = "Bukti pembayaran hanya dapat diterbitkan untuk pembayaran berstatus CONFIRMED.",
                    isIssuePermissionDenied = false,
                    lastIssuedSuccessMessage = null
                )
            }
            return
        }

        issueInFlight = true
        val version = issueVersion.incrementAndGet()
        issueJob?.cancel()
        outputVersion.incrementAndGet()
        outputJob?.cancel()

        _uiState.update {
            it.copy(
                isIssuingOrderReceipt = false,
                issuingPaymentId = targetPaymentId,
                issueErrorMessage = null,
                isIssuePermissionDenied = false,
                lastIssuedSuccessMessage = null,
                outputFeedback = null,
                outputInFlightChannel = null
            )
        }

        issueJob = viewModelScope.launch {
            try {
                val result = receiptDocumentRepository.issuePaymentReceipt(
                    businessId = businessId,
                    paymentId = targetPaymentId
                )
                if (issueVersion.get() != version) return@launch
                handleIssueResult(
                    businessId = businessId,
                    orderId = current.currentOrderId,
                    paymentId = targetPaymentId,
                    result = result
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (issueVersion.get() == version) {
                    _uiState.update {
                        it.copy(
                            isIssuingOrderReceipt = false,
                            issuingPaymentId = null,
                            issueErrorMessage = "Gagal menerbitkan bukti pembayaran. Silakan coba lagi.",
                            isIssuePermissionDenied = false,
                            lastIssuedSuccessMessage = null
                        )
                    }
                }
            } finally {
                if (issueVersion.get() == version) {
                    issueInFlight = false
                }
            }
        }
    }

    fun loadOrderReceiptHistory(orderId: String? = _uiState.value.currentOrderId) {
        val current = _uiState.value
        val businessId = current.activeBusinessId.trim()
        val targetOrderId = orderId?.trim().orEmpty()
        if (businessId.isEmpty() || targetOrderId.isEmpty()) {
            _uiState.update {
                it.copy(
                    orderReceiptHistoryState = ReceiptHistoryUiState.Error(
                        "Data usaha atau pesanan tidak tersedia untuk memuat riwayat nota."
                    )
                )
            }
            return
        }

        val version = orderHistoryVersion.incrementAndGet()
        orderHistoryJob?.cancel()
        _uiState.update {
            it.copy(orderReceiptHistoryState = ReceiptHistoryUiState.Loading)
        }

        orderHistoryJob = viewModelScope.launch {
            try {
                val result = receiptDocumentRepository.listOrderReceipts(
                    businessId = businessId,
                    orderId = targetOrderId
                )
                if (orderHistoryVersion.get() != version) return@launch
                val nextState = mapListResultToUiState(
                    result = result,
                    emptyCheck = { it.isEmpty() }
                )
                _uiState.update { state ->
                    if (state.activeBusinessId != businessId) return@update state
                    state.copy(orderReceiptHistoryState = nextState)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (orderHistoryVersion.get() == version) {
                    _uiState.update {
                        it.copy(
                            orderReceiptHistoryState = ReceiptHistoryUiState.Error(
                                "Gagal memuat riwayat nota pesanan. Silakan coba lagi."
                            )
                        )
                    }
                }
            }
        }
    }

    fun loadPaymentReceiptHistory(paymentId: String) {
        val current = _uiState.value
        val businessId = current.activeBusinessId.trim()
        val targetPaymentId = paymentId.trim()
        if (businessId.isEmpty() || targetPaymentId.isEmpty()) {
            _uiState.update {
                it.copy(
                    paymentReceiptHistoryState = ReceiptHistoryUiState.Error(
                        "Data usaha atau pembayaran tidak tersedia untuk memuat riwayat bukti pembayaran."
                    )
                )
            }
            return
        }

        val version = paymentHistoryVersion.incrementAndGet()
        paymentHistoryJob?.cancel()
        _uiState.update {
            it.copy(
                selectedPaymentIdForHistory = targetPaymentId,
                paymentReceiptHistoryState = ReceiptHistoryUiState.Loading
            )
        }

        paymentHistoryJob = viewModelScope.launch {
            try {
                val result = receiptDocumentRepository.listPaymentReceipts(
                    businessId = businessId,
                    paymentId = targetPaymentId
                )
                if (paymentHistoryVersion.get() != version) return@launch
                val nextState = mapListResultToUiState(
                    result = result,
                    emptyCheck = { it.isEmpty() }
                )
                _uiState.update { state ->
                    if (state.activeBusinessId != businessId ||
                        state.selectedPaymentIdForHistory != targetPaymentId ||
                        paymentHistoryVersion.get() != version
                    ) {
                        return@update state
                    }
                    state.copy(paymentReceiptHistoryState = nextState)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (paymentHistoryVersion.get() == version) {
                    _uiState.update { state ->
                        if (state.activeBusinessId != businessId ||
                            state.selectedPaymentIdForHistory != targetPaymentId ||
                            paymentHistoryVersion.get() != version
                        ) {
                            return@update state
                        }
                        state.copy(
                            paymentReceiptHistoryState = ReceiptHistoryUiState.Error(
                                "Gagal memuat riwayat bukti pembayaran. Silakan coba lagi."
                            )
                        )
                    }
                }
            }
        }
    }

    fun refreshAllHistory() {
        val current = _uiState.value
        val activeRole = current.activeActorRole
        if (current.activeBusinessId.isNotBlank() && current.activeActorId.isNotBlank() && activeRole != null) {
            loadOrderCreatePermission(current.activeBusinessId, current.activeActorId, activeRole)
        }
        val orderId = current.currentOrderId
        if (!orderId.isNullOrBlank()) {
            if (current.activeBusinessId.isNotBlank() && activeRole != null) {
                loadConfirmedPaymentTargets(current.activeBusinessId, orderId)
            }
            if (activeRole == UserRole.OWNER) {
                loadOrderReceiptHistory(orderId)
            }
        }
        if (current.activeActorRole == UserRole.OWNER) {
            val selectedPaymentId = current.selectedPaymentIdForHistory
                ?: current.confirmedPaymentTargets.firstOrNull()?.paymentId
            if (!selectedPaymentId.isNullOrBlank()) {
                loadPaymentReceiptHistory(selectedPaymentId)
            }
        }
    }

    fun openHistoricalReceiptForPreview(documentId: String) {
        val current = _uiState.value
        val businessId = current.activeBusinessId.trim()
        val targetDocumentId = documentId.trim()
        if (businessId.isEmpty() || targetDocumentId.isEmpty()) {
            _uiState.update {
                it.copy(
                    isPreviewVisible = true,
                    isPreviewLoading = false,
                    isHistoricalPreview = true,
                    previewDocument = null,
                    previewErrorMessage = "ID dokumen nota tidak valid.",
                    isPreviewPermissionDenied = false,
                    outputFeedback = null
                )
            }
            return
        }

        val version = previewReadVersion.incrementAndGet()
        previewReadJob?.cancel()
        outputVersion.incrementAndGet()
        outputJob?.cancel()

        _uiState.update {
            it.copy(
                isPreviewVisible = true,
                isPreviewLoading = true,
                isHistoricalPreview = true,
                previewDocument = null,
                previewErrorMessage = null,
                isPreviewPermissionDenied = false,
                outputInFlightChannel = null,
                outputFeedback = null
            )
        }

        previewReadJob = viewModelScope.launch {
            try {
                val result = receiptDocumentRepository.getReceiptForReprint(
                    businessId = businessId,
                    documentId = targetDocumentId
                )
                if (previewReadVersion.get() != version) return@launch
                when (result) {
                    is ReceiptDocumentReadResult.Found -> {
                        _uiState.update { state ->
                            if (state.activeBusinessId != businessId) return@update state
                            state.copy(
                                isPreviewVisible = true,
                                isPreviewLoading = false,
                                isHistoricalPreview = true,
                                previewDocument = result.document,
                                previewErrorMessage = null,
                                isPreviewPermissionDenied = false
                            )
                        }
                    }
                    ReceiptDocumentReadResult.NotFound -> {
                        _uiState.update {
                            it.copy(
                                isPreviewLoading = false,
                                previewDocument = null,
                                previewErrorMessage = "Dokumen nota tidak ditemukan.",
                                isPreviewPermissionDenied = false
                            )
                        }
                    }
                    ReceiptDocumentReadResult.InvalidInput -> {
                        _uiState.update {
                            it.copy(
                                isPreviewLoading = false,
                                previewDocument = null,
                                previewErrorMessage = "Permintaan dokumen nota tidak valid.",
                                isPreviewPermissionDenied = false
                            )
                        }
                    }
                    ReceiptDocumentReadResult.UnauthenticatedSession,
                    ReceiptDocumentReadResult.InvalidSession -> {
                        _uiState.update {
                            it.copy(
                                isPreviewLoading = false,
                                previewDocument = null,
                                previewErrorMessage = "Sesi login tidak aktif atau sudah berakhir. Silakan masuk ulang.",
                                isPreviewPermissionDenied = false
                            )
                        }
                    }
                    ReceiptDocumentReadResult.ActorNotActiveUser -> {
                        _uiState.update {
                            it.copy(
                                isPreviewLoading = false,
                                previewDocument = null,
                                previewErrorMessage = "Akun pengguna tidak aktif.",
                                isPreviewPermissionDenied = true
                            )
                        }
                    }
                    ReceiptDocumentReadResult.PermissionDenied -> {
                        _uiState.update {
                            it.copy(
                                isPreviewLoading = false,
                                previewDocument = null,
                                previewErrorMessage = "Akses riwayat dan cetak ulang nota hanya tersedia untuk Pemilik (Owner).",
                                isPreviewPermissionDenied = true
                            )
                        }
                    }
                    ReceiptDocumentReadResult.TenantMismatch -> {
                        _uiState.update {
                            it.copy(
                                isPreviewLoading = false,
                                previewDocument = null,
                                previewErrorMessage = "Akses ditolak karena dokumen tidak sesuai usaha aktif.",
                                isPreviewPermissionDenied = true
                            )
                        }
                    }
                    is ReceiptDocumentReadResult.DatabaseError -> {
                        _uiState.update {
                            it.copy(
                                isPreviewLoading = false,
                                previewDocument = null,
                                previewErrorMessage = sanitizeReceiptErrorMessage(
                                    raw = result.message,
                                    fallback = "Gagal membaca snapshot dokumen nota dari database lokal."
                                ),
                                isPreviewPermissionDenied = false
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (previewReadVersion.get() == version) {
                    _uiState.update {
                        it.copy(
                            isPreviewLoading = false,
                            previewDocument = null,
                            previewErrorMessage = "Gagal membaca snapshot dokumen nota. Silakan coba lagi.",
                            isPreviewPermissionDenied = false
                        )
                    }
                }
            }
        }
    }

    fun requestOutput(channel: ReceiptOutputChannel) {
        val document = _uiState.value.previewDocument ?: return
        val version = outputVersion.incrementAndGet()
        outputJob?.cancel()
        _uiState.update {
            it.copy(
                outputInFlightChannel = channel,
                outputFeedback = null
            )
        }

        outputJob = viewModelScope.launch {
            try {
                val result = receiptOutputHandler.dispatch(channel = channel, document = document)
                if (outputVersion.get() != version) return@launch
                val feedback = when (result) {
                    is ReceiptOutputResult.Unavailable -> ReceiptOutputFeedback(
                        channel = result.channel,
                        message = result.message,
                        isUnavailable = true,
                        isError = false
                    )
                    is ReceiptOutputResult.Failed -> ReceiptOutputFeedback(
                        channel = result.channel,
                        message = result.message,
                        isUnavailable = false,
                        isError = true
                    )
                    is ReceiptOutputResult.Dispatched -> ReceiptOutputFeedback(
                        channel = result.channel,
                        message = result.message,
                        isUnavailable = false,
                        isError = false
                    )
                }
                _uiState.update {
                    it.copy(
                        outputInFlightChannel = null,
                        outputFeedback = feedback
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (outputVersion.get() == version) {
                    _uiState.update {
                        it.copy(
                            outputInFlightChannel = null,
                            outputFeedback = ReceiptOutputFeedback(
                                channel = channel,
                                message = "Gagal memproses output nota. Dokumen nota dan pembayaran tetap aman.",
                                isUnavailable = false,
                                isError = true
                            )
                        )
                    }
                }
            }
        }
    }

    fun openThermalPrinterPicker() {
        val discovery = receiptOutputHandler.listPairedThermalPrinters()
        when (discovery) {
            is ThermalPrinterDiscoveryResult.Success -> {
                _uiState.update {
                    it.copy(
                        isPrinterPickerVisible = true,
                        pairedPrinters = discovery.devices,
                        printerDiscoveryMessage = if (discovery.devices.isEmpty()) {
                            "Belum ada printer thermal yang dipasangkan (paired)."
                        } else {
                            "Pilih printer Bluetooth yang akan digunakan."
                        }
                    )
                }
            }
            ThermalPrinterDiscoveryResult.PermissionRequired -> {
                _uiState.update {
                    it.copy(
                        isPrinterPickerVisible = false,
                        outputFeedback = ReceiptOutputFeedback(
                            channel = ReceiptOutputChannel.THERMAL_PRINTER,
                            message = "Izin Bluetooth diperlukan untuk mencari printer thermal.",
                            isUnavailable = false,
                            isError = true
                        )
                    )
                }
            }
            ThermalPrinterDiscoveryResult.BluetoothDisabled -> {
                _uiState.update {
                    it.copy(
                        isPrinterPickerVisible = true,
                        pairedPrinters = emptyList(),
                        printerDiscoveryMessage = "Bluetooth sedang nonaktif. Aktifkan Bluetooth terlebih dahulu."
                    )
                }
            }
            ThermalPrinterDiscoveryResult.BluetoothUnavailable -> {
                _uiState.update {
                    it.copy(
                        isPrinterPickerVisible = false,
                        outputFeedback = ReceiptOutputFeedback(
                            channel = ReceiptOutputChannel.THERMAL_PRINTER,
                            message = "Printer thermal Bluetooth tidak tersedia pada konfigurasi perangkat ini.",
                            isUnavailable = true,
                            isError = false
                        )
                    )
                }
            }
            is ThermalPrinterDiscoveryResult.Failed -> {
                _uiState.update {
                    it.copy(
                        isPrinterPickerVisible = true,
                        pairedPrinters = emptyList(),
                        printerDiscoveryMessage = discovery.message
                    )
                }
            }
        }
    }

    fun dismissThermalPrinterPicker() {
        _uiState.update {
            it.copy(
                isPrinterPickerVisible = false,
                printerDiscoveryMessage = null
            )
        }
    }

    fun onBluetoothPermissionResult(granted: Boolean) {
        if (granted) {
            openThermalPrinterPicker()
        } else {
            _uiState.update {
                it.copy(
                    isPrinterPickerVisible = false,
                    outputFeedback = ReceiptOutputFeedback(
                        channel = ReceiptOutputChannel.THERMAL_PRINTER,
                        message = "Izin Bluetooth ditolak. Aktifkan izin Perangkat Terdekat untuk mencetak.",
                        isUnavailable = false,
                        isError = true
                    )
                )
            }
        }
    }

    fun printToThermalPrinter(deviceAddress: String) {
        val document = _uiState.value.previewDocument ?: return
        val version = outputVersion.incrementAndGet()
        outputJob?.cancel()
        _uiState.update {
            it.copy(
                isPrinterPickerVisible = false,
                outputInFlightChannel = ReceiptOutputChannel.THERMAL_PRINTER,
                outputFeedback = null
            )
        }

        outputJob = viewModelScope.launch {
            try {
                val result = receiptOutputHandler.printToThermalPrinter(deviceAddress, document)
                if (outputVersion.get() != version) return@launch
                val feedback = when (result) {
                    is ReceiptOutputResult.Unavailable -> ReceiptOutputFeedback(
                        channel = result.channel,
                        message = result.message,
                        isUnavailable = true,
                        isError = false
                    )
                    is ReceiptOutputResult.Failed -> ReceiptOutputFeedback(
                        channel = result.channel,
                        message = result.message,
                        isUnavailable = false,
                        isError = true
                    )
                    is ReceiptOutputResult.Dispatched -> ReceiptOutputFeedback(
                        channel = result.channel,
                        message = result.message,
                        isUnavailable = false,
                        isError = false
                    )
                }
                _uiState.update {
                    it.copy(
                        outputInFlightChannel = null,
                        outputFeedback = feedback
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (outputVersion.get() == version) {
                    _uiState.update {
                        it.copy(
                            outputInFlightChannel = null,
                            outputFeedback = ReceiptOutputFeedback(
                                channel = ReceiptOutputChannel.THERMAL_PRINTER,
                                message = "Gagal mencetak ke printer thermal. Dokumen nota dan pembayaran tetap aman.",
                                isUnavailable = false,
                                isError = true
                            )
                        )
                    }
                }
            }
        }
    }

    fun dismissPreview() {
        previewReadVersion.incrementAndGet()
        previewReadJob?.cancel()
        outputVersion.incrementAndGet()
        outputJob?.cancel()
        _uiState.update {
            it.copy(
                isPreviewVisible = false,
                isPreviewLoading = false,
                previewDocument = null,
                isHistoricalPreview = false,
                previewErrorMessage = null,
                isPreviewPermissionDenied = false,
                outputInFlightChannel = null,
                outputFeedback = null
            )
        }
    }

    fun dismissIssueFeedback() {
        _uiState.update {
            it.copy(
                issueErrorMessage = null,
                isIssuePermissionDenied = false,
                lastIssuedSuccessMessage = null
            )
        }
    }

    fun dismissOutputFeedback() {
        _uiState.update { it.copy(outputFeedback = null) }
    }

    fun clearOrderScopedState() {
        issueVersion.incrementAndGet()
        previewReadVersion.incrementAndGet()
        orderHistoryVersion.incrementAndGet()
        paymentHistoryVersion.incrementAndGet()
        paymentTargetsVersion.incrementAndGet()
        orderCreatePermissionVersion.incrementAndGet()
        outputVersion.incrementAndGet()
        issueJob?.cancel()
        previewReadJob?.cancel()
        orderHistoryJob?.cancel()
        paymentHistoryJob?.cancel()
        paymentTargetsJob?.cancel()
        orderCreatePermissionJob?.cancel()
        outputJob?.cancel()
        issueInFlight = false
        _uiState.update { current ->
            ReceiptUiState(
                activeBusinessId = current.activeBusinessId,
                activeActorId = current.activeActorId,
                activeActorRole = current.activeActorRole,
                isReceiptHistoryAvailable = current.activeActorRole == UserRole.OWNER
            )
        }
    }

    fun resetForSessionChange() {
        issueVersion.incrementAndGet()
        previewReadVersion.incrementAndGet()
        orderHistoryVersion.incrementAndGet()
        paymentHistoryVersion.incrementAndGet()
        paymentTargetsVersion.incrementAndGet()
        orderCreatePermissionVersion.incrementAndGet()
        outputVersion.incrementAndGet()
        issueJob?.cancel()
        previewReadJob?.cancel()
        orderHistoryJob?.cancel()
        paymentHistoryJob?.cancel()
        paymentTargetsJob?.cancel()
        orderCreatePermissionJob?.cancel()
        outputJob?.cancel()
        issueInFlight = false
        _uiState.value = ReceiptUiState()
    }

    override fun onCleared() {
        resetForSessionChange()
        super.onCleared()
    }

    private fun handleIssueResult(
        businessId: String,
        orderId: String?,
        paymentId: String?,
        result: IssueReceiptResult
    ) {
        when (result) {
            is IssueReceiptResult.Success -> {
                val successMsg = "Dokumen ${result.document.documentNumber} berhasil diterbitkan."
                _uiState.update { state ->
                    if (state.activeBusinessId != businessId) return@update state
                    state.copy(
                        isIssuingOrderReceipt = false,
                        issuingPaymentId = null,
                        issueErrorMessage = null,
                        isIssuePermissionDenied = false,
                        lastIssuedSuccessMessage = successMsg,
                        previewDocument = result.document,
                        isPreviewVisible = true,
                        isPreviewLoading = false,
                        isHistoricalPreview = false,
                        previewErrorMessage = null,
                        isPreviewPermissionDenied = false
                    )
                }
                if (_uiState.value.activeActorRole == UserRole.OWNER) {
                    if (paymentId != null) {
                        loadPaymentReceiptHistory(paymentId)
                    } else if (!orderId.isNullOrBlank()) {
                        loadOrderReceiptHistory(orderId)
                    }
                }
            }
            is IssueReceiptResult.ValidationError -> {
                setIssueError(
                    message = sanitizeReceiptErrorMessage(
                        raw = result.message,
                        fallback = "Data penerbitan nota tidak valid."
                    ),
                    isPermissionDenied = false
                )
            }
            IssueReceiptResult.SourceNotFound -> {
                setIssueError(
                    message = "Transaksi sumber tidak ditemukan pada usaha aktif.",
                    isPermissionDenied = false
                )
            }
            IssueReceiptResult.PaymentNotConfirmed -> {
                setIssueError(
                    message = "Bukti pembayaran tidak dapat diterbitkan karena pembayaran belum dikonfirmasi (CONFIRMED).",
                    isPermissionDenied = false
                )
            }
            IssueReceiptResult.ActiveTemplateNotFound -> {
                setIssueError(
                    message = "Template nota aktif belum tersedia. Pastikan template default sudah dikonfigurasi.",
                    isPermissionDenied = false
                )
            }
            IssueReceiptResult.AttachmentNotActiveOrNotFound -> {
                setIssueError(
                    message = "Lampiran berkas nota tidak aktif atau tidak ditemukan.",
                    isPermissionDenied = false
                )
            }
            IssueReceiptResult.UnauthenticatedSession,
            IssueReceiptResult.InvalidSession -> {
                setIssueError(
                    message = "Sesi login tidak aktif atau sudah berakhir. Silakan masuk ulang.",
                    isPermissionDenied = false
                )
            }
            IssueReceiptResult.ActorNotActiveUser -> {
                setIssueError(
                    message = "Akun pengguna tidak aktif atau tidak memiliki akses.",
                    isPermissionDenied = true
                )
            }
            IssueReceiptResult.PermissionDenied -> {
                val message = if (paymentId != null) {
                    "Anda tidak memiliki izin menerbitkan bukti pembayaran ini. Karyawan hanya dapat menerbitkan bukti pertama dengan izin PAYMENT_RECEIVE."
                } else {
                    "Anda tidak memiliki izin menerbitkan nota pesanan. Diperlukan akses Owner atau izin ORDER_CREATE."
                }
                setIssueError(message = message, isPermissionDenied = true)
                if (paymentId == null) {
                    val current = _uiState.value
                    val role = current.activeActorRole
                    if (current.activeBusinessId.isNotBlank() && current.activeActorId.isNotBlank() && role != null) {
                        loadOrderCreatePermission(current.activeBusinessId, current.activeActorId, role)
                    }
                }
            }
            IssueReceiptResult.TenantMismatch -> {
                setIssueError(
                    message = "Akses ditolak karena transaksi tidak sesuai dengan usaha aktif.",
                    isPermissionDenied = true
                )
            }
            is IssueReceiptResult.DatabaseError -> {
                setIssueError(
                    message = sanitizeReceiptErrorMessage(
                        raw = result.message,
                        fallback = "Gagal menerbitkan dokumen nota ke database lokal."
                    ),
                    isPermissionDenied = false
                )
            }
        }
    }

    private fun setIssueError(message: String, isPermissionDenied: Boolean) {
        _uiState.update {
            it.copy(
                isIssuingOrderReceipt = false,
                issuingPaymentId = null,
                issueErrorMessage = message,
                isIssuePermissionDenied = isPermissionDenied,
                lastIssuedSuccessMessage = null
            )
        }
    }

    private fun loadOrderCreatePermission(
        businessId: String,
        actorId: String,
        actorRole: UserRole
    ) {
        val version = orderCreatePermissionVersion.incrementAndGet()
        orderCreatePermissionJob?.cancel()
        _uiState.update { state ->
            if (state.activeBusinessId != businessId ||
                state.activeActorId != actorId ||
                state.activeActorRole != actorRole
            ) {
                return@update state
            }
            state.copy(canIssueOrderReceipt = false)
        }
        val permRepo = userPermissionRepository ?: return

        orderCreatePermissionJob = viewModelScope.launch {
            val allowed = try {
                permRepo.checkPermission(
                    businessId = businessId,
                    userId = actorId,
                    permissionCode = PermissionCode.ORDER_CREATE
                ) is PermissionCheckResult.Allowed
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (orderCreatePermissionVersion.get() != version) return@launch
            _uiState.update { state ->
                if (orderCreatePermissionVersion.get() != version ||
                    state.activeBusinessId != businessId ||
                    state.activeActorId != actorId ||
                    state.activeActorRole != actorRole
                ) {
                    return@update state
                }
                state.copy(canIssueOrderReceipt = allowed)
            }
        }
    }

    private fun loadConfirmedPaymentTargets(businessId: String, orderId: String) {
        val payRepo = paymentRepository ?: return
        val version = paymentTargetsVersion.incrementAndGet()
        paymentTargetsJob?.cancel()
        _uiState.update {
            it.copy(
                isLoadingPaymentTargets = true,
                paymentTargetsError = null
            )
        }

        paymentTargetsJob = viewModelScope.launch {
            try {
                val result = payRepo.listPaymentsForOrder(
                    orderId = orderId,
                    requestedBusinessId = businessId,
                    statusFilter = PaymentRecordStatus.CONFIRMED
                )
                if (paymentTargetsVersion.get() != version) return@launch
                when (result) {
                    is PaymentReadResult.Success -> {
                        val targets = result.data
                            .filter { item ->
                                item.paymentStatus == PaymentRecordStatus.CONFIRMED &&
                                    item.orderAllocations.any { it.orderId == orderId }
                            }
                            .distinctBy { it.id }
                            .map { item ->
                                ReceiptPaymentTarget(
                                    orderId = orderId,
                                    paymentId = item.id,
                                    paymentNumber = item.paymentNumber,
                                    paymentStatus = item.paymentStatus,
                                    netReceivedAmount = item.netReceivedAmount,
                                    paymentMethodLabel = item.paymentMethodLabel,
                                    receivedAt = item.receivedAt
                                )
                            }
                        var applied = false
                        var selectedChanged = false
                        var nextSelectedForHistory: String? = null
                        _uiState.update { state ->
                            applied = false
                            selectedChanged = false
                            nextSelectedForHistory = null
                            if (paymentTargetsVersion.get() != version ||
                                state.activeBusinessId != businessId ||
                                state.currentOrderId != orderId
                            ) {
                                return@update state
                            }
                            applied = true
                            val isOwner = state.activeActorRole == UserRole.OWNER
                            val previousSelected = state.selectedPaymentIdForHistory
                            val nextSelected = if (isOwner) {
                                previousSelected
                                    ?.takeIf { sel -> targets.any { it.paymentId == sel } }
                                    ?: targets.firstOrNull()?.paymentId
                            } else {
                                null
                            }
                            selectedChanged = previousSelected != nextSelected
                            nextSelectedForHistory = if (isOwner) nextSelected else null
                            val nextPaymentHistoryState = if (selectedChanged) {
                                ReceiptHistoryUiState.Idle
                            } else {
                                state.paymentReceiptHistoryState
                            }
                            state.copy(
                                paymentTargets = targets,
                                isLoadingPaymentTargets = false,
                                paymentTargetsError = null,
                                selectedPaymentIdForHistory = nextSelected,
                                paymentReceiptHistoryState = nextPaymentHistoryState
                            )
                        }
                        if (!applied) return@launch
                        if (selectedChanged) {
                            paymentHistoryVersion.incrementAndGet()
                            paymentHistoryJob?.cancel()
                        }
                        if (paymentTargetsVersion.get() != version) return@launch
                        val currentState = _uiState.value
                        if (currentState.activeActorRole == UserRole.OWNER &&
                            currentState.activeBusinessId == businessId &&
                            currentState.currentOrderId == orderId &&
                            !nextSelectedForHistory.isNullOrBlank() &&
                            (selectedChanged || currentState.paymentReceiptHistoryState is ReceiptHistoryUiState.Idle)
                        ) {
                            loadPaymentReceiptHistory(nextSelectedForHistory!!)
                        }
                    }
                    is PaymentReadResult.AuthorizationFailure -> {
                        var applied = false
                        _uiState.update { state ->
                            applied = false
                            if (paymentTargetsVersion.get() != version ||
                                state.activeBusinessId != businessId ||
                                state.currentOrderId != orderId
                            ) {
                                return@update state
                            }
                            applied = true
                            state.copy(
                                paymentTargets = emptyList(),
                                isLoadingPaymentTargets = false,
                                paymentTargetsError = null,
                                selectedPaymentIdForHistory = null,
                                paymentReceiptHistoryState = ReceiptHistoryUiState.Idle
                            )
                        }
                        if (applied) {
                            paymentHistoryVersion.incrementAndGet()
                            paymentHistoryJob?.cancel()
                        }
                    }
                    is PaymentReadResult.DatabaseFailure -> {
                        _uiState.update { state ->
                            if (paymentTargetsVersion.get() != version ||
                                state.activeBusinessId != businessId ||
                                state.currentOrderId != orderId
                            ) {
                                return@update state
                            }
                            state.copy(
                                isLoadingPaymentTargets = false,
                                paymentTargetsError = "Gagal memuat daftar pembayaran terkonfirmasi."
                            )
                        }
                    }
                    is PaymentReadResult.NotFound,
                    is PaymentReadResult.ValidationFailure -> {
                        var applied = false
                        _uiState.update { state ->
                            applied = false
                            if (paymentTargetsVersion.get() != version ||
                                state.activeBusinessId != businessId ||
                                state.currentOrderId != orderId
                            ) {
                                return@update state
                            }
                            applied = true
                            state.copy(
                                paymentTargets = emptyList(),
                                isLoadingPaymentTargets = false,
                                paymentTargetsError = null,
                                selectedPaymentIdForHistory = null,
                                paymentReceiptHistoryState = ReceiptHistoryUiState.Idle
                            )
                        }
                        if (applied) {
                            paymentHistoryVersion.incrementAndGet()
                            paymentHistoryJob?.cancel()
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (paymentTargetsVersion.get() == version) {
                    _uiState.update { state ->
                        if (paymentTargetsVersion.get() != version ||
                            state.activeBusinessId != businessId ||
                            state.currentOrderId != orderId
                        ) {
                            return@update state
                        }
                        state.copy(
                            isLoadingPaymentTargets = false,
                            paymentTargetsError = "Gagal memuat daftar pembayaran terkonfirmasi."
                        )
                    }
                }
            }
        }
    }

    private fun mergePaymentTargets(orderId: String, additions: List<ReceiptPaymentTarget>) {
        _uiState.update { state ->
            if (state.currentOrderId != orderId) return@update state
            val merged = mergeTargets(state.paymentTargets, additions)
            val nextSelected = if (state.activeActorRole == UserRole.OWNER) {
                state.selectedPaymentIdForHistory
                    ?.takeIf { sel -> merged.any { it.paymentId == sel && it.paymentStatus == PaymentRecordStatus.CONFIRMED } }
                    ?: merged.firstOrNull { it.paymentStatus == PaymentRecordStatus.CONFIRMED }?.paymentId
            } else {
                null
            }
            state.copy(
                paymentTargets = merged,
                selectedPaymentIdForHistory = nextSelected
            )
        }
    }

    private fun mergeTargets(
        existing: List<ReceiptPaymentTarget>,
        incoming: List<ReceiptPaymentTarget>
    ): List<ReceiptPaymentTarget> {
        val byId = LinkedHashMap<String, ReceiptPaymentTarget>()
        for (item in incoming) {
            byId[item.paymentId] = item
        }
        for (item in existing) {
            if (!byId.containsKey(item.paymentId)) {
                byId[item.paymentId] = item
            }
        }
        return byId.values.toList()
    }

    private fun CreatedOrderPaymentRef.toReceiptTarget(): ReceiptPaymentTarget = ReceiptPaymentTarget(
        orderId = orderId,
        paymentId = paymentId,
        paymentNumber = paymentNumber,
        paymentStatus = paymentStatus,
        netReceivedAmount = netReceivedAmount,
        paymentMethodLabel = paymentMethodLabel,
        receivedAt = receivedAt
    )

    private fun mapListResultToUiState(
        result: ReceiptDocumentListResult,
        emptyCheck: (List<*>) -> Boolean
    ): ReceiptHistoryUiState = when (result) {
        is ReceiptDocumentListResult.Success -> {
            if (emptyCheck(result.documents)) {
                ReceiptHistoryUiState.Empty
            } else {
                ReceiptHistoryUiState.Success(result.documents)
            }
        }
        ReceiptDocumentListResult.InvalidInput -> {
            ReceiptHistoryUiState.Error("Permintaan riwayat nota tidak valid.")
        }
        ReceiptDocumentListResult.UnauthenticatedSession,
        ReceiptDocumentListResult.InvalidSession -> {
            ReceiptHistoryUiState.Error("Sesi login tidak aktif atau sudah berakhir. Silakan masuk ulang.")
        }
        ReceiptDocumentListResult.ActorNotActiveUser -> {
            ReceiptHistoryUiState.PermissionDenied("Akun pengguna tidak aktif.")
        }
        ReceiptDocumentListResult.PermissionDenied -> {
            ReceiptHistoryUiState.PermissionDenied(
                "Riwayat nota dan cetak ulang hanya tersedia untuk Pemilik (Owner)."
            )
        }
        ReceiptDocumentListResult.TenantMismatch -> {
            ReceiptHistoryUiState.PermissionDenied(
                "Akses ditolak karena usaha tidak sesuai dengan sesi aktif."
            )
        }
        is ReceiptDocumentListResult.DatabaseError -> {
            ReceiptHistoryUiState.Error(
                sanitizeReceiptErrorMessage(
                    raw = result.message,
                    fallback = "Gagal memuat riwayat nota dari database lokal."
                )
            )
        }
    }

    private fun sanitizeReceiptErrorMessage(raw: String, fallback: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return fallback
        val lower = trimmed.lowercase()
        val hasInternalDetail = lower.contains("sqlite") ||
            lower.contains("exception") ||
            lower.contains("stack") ||
            lower.contains("error (code")
        return if (hasInternalDetail) fallback else trimmed
    }

    class Factory(
        private val receiptDocumentRepositoryProvider: () -> ReceiptDocumentRepository,
        private val paymentRepositoryProvider: (() -> PaymentRepository)? = null,
        private val receiptOutputHandlerProvider: (() -> ReceiptOutputHandler)? = null,
        private val userPermissionRepositoryProvider: (() -> UserPermissionRepository)? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(ReceiptViewModel::class.java)) {
                "Unknown ViewModel class: ${modelClass.name}"
            }
            return ReceiptViewModel(
                receiptDocumentRepository = receiptDocumentRepositoryProvider(),
                paymentRepository = paymentRepositoryProvider?.invoke(),
                receiptOutputHandler = receiptOutputHandlerProvider?.invoke()
                    ?: UnavailableReceiptOutputHandler(),
                userPermissionRepository = userPermissionRepositoryProvider?.invoke()
            ) as T
        }
    }
}
