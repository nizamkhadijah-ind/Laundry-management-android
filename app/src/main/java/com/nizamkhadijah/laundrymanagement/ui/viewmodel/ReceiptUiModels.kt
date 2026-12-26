package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocument
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRecordStatus
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptOutputChannel
import com.nizamkhadijah.laundrymanagement.domain.receipt.ThermalPrinterDevice

data class ReceiptPaymentTarget(
    val orderId: String,
    val paymentId: String,
    val paymentNumber: String,
    val paymentStatus: PaymentRecordStatus,
    val netReceivedAmount: Long,
    val paymentMethodLabel: String = "",
    val receivedAt: Long? = null
)

sealed interface ReceiptHistoryUiState {
    data object Idle : ReceiptHistoryUiState
    data object Loading : ReceiptHistoryUiState
    data object Empty : ReceiptHistoryUiState
    data class Success(val documents: List<ReceiptDocument>) : ReceiptHistoryUiState
    data class PermissionDenied(val message: String) : ReceiptHistoryUiState
    data class Error(val message: String) : ReceiptHistoryUiState
}

data class ReceiptOutputFeedback(
    val channel: ReceiptOutputChannel,
    val message: String,
    val isUnavailable: Boolean = false,
    val isError: Boolean = false
)

data class ReceiptUiState(
    val activeBusinessId: String = "",
    val activeActorId: String = "",
    val activeActorRole: UserRole? = null,
    val currentOrderId: String? = null,
    val paymentTargets: List<ReceiptPaymentTarget> = emptyList(),
    val isLoadingPaymentTargets: Boolean = false,
    val paymentTargetsError: String? = null,
    val isIssuingOrderReceipt: Boolean = false,
    val issuingPaymentId: String? = null,
    val issueErrorMessage: String? = null,
    val isIssuePermissionDenied: Boolean = false,
    val lastIssuedSuccessMessage: String? = null,
    val previewDocument: ReceiptDocument? = null,
    val isPreviewVisible: Boolean = false,
    val isPreviewLoading: Boolean = false,
    val isHistoricalPreview: Boolean = false,
    val previewErrorMessage: String? = null,
    val isPreviewPermissionDenied: Boolean = false,
    val outputInFlightChannel: ReceiptOutputChannel? = null,
    val outputFeedback: ReceiptOutputFeedback? = null,
    val isReceiptHistoryAvailable: Boolean = false,
    val canIssueOrderReceipt: Boolean = false,
    val orderReceiptHistoryState: ReceiptHistoryUiState = ReceiptHistoryUiState.Idle,
    val paymentReceiptHistoryState: ReceiptHistoryUiState = ReceiptHistoryUiState.Idle,
    val selectedPaymentIdForHistory: String? = null,
    val isPrinterPickerVisible: Boolean = false,
    val pairedPrinters: List<ThermalPrinterDevice> = emptyList(),
    val printerDiscoveryMessage: String? = null
) {
    val isAnyIssuing: Boolean
        get() = isIssuingOrderReceipt || issuingPaymentId != null

    val isActiveOwner: Boolean
        get() = activeActorRole == UserRole.OWNER

    val confirmedPaymentTargets: List<ReceiptPaymentTarget>
        get() = paymentTargets.filter { it.paymentStatus == PaymentRecordStatus.CONFIRMED }

    val pendingPaymentTargets: List<ReceiptPaymentTarget>
        get() = paymentTargets.filter { it.paymentStatus == PaymentRecordStatus.PENDING }
}
