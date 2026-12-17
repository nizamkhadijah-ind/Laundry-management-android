package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import com.nizamkhadijah.laundrymanagement.domain.production.AcceptQcFindingRequest
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingSeverity
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingType
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckStatus
import com.nizamkhadijah.laundrymanagement.domain.production.RecordQualityCheckRequest
import com.nizamkhadijah.laundrymanagement.domain.production.ResolveQcFindingRequest

data class QcDraftFindingUiState(
    val draftId: String,
    val findingCode: String = "",
    val findingType: QcFindingType = QcFindingType.STAIN,
    val severity: QcFindingSeverity = QcFindingSeverity.MEDIUM,
    val description: String = ""
)

data class QcRecordDialogState(
    val orderId: String,
    val orderItemId: String,
    val itemIndex: Int,
    val itemTitle: String,
    val itemSubtitle: String,
    val idempotencyKey: String,
    val checkStatus: QualityCheckStatus = QualityCheckStatus.PASS,
    val notesInput: String = "",
    val draftFindings: List<QcDraftFindingUiState> = emptyList(),
    val validationError: String? = null,
    val isIdempotencyConflict: Boolean = false
)

enum class QcFindingActionType {
    RESOLVE,
    ACCEPT
}

data class QcFindingActionDialogState(
    val orderId: String,
    val orderItemId: String,
    val findingId: String,
    val findingCode: String,
    val findingDescription: String,
    val actionType: QcFindingActionType,
    val notesInput: String = "",
    val validationError: String? = null
)

sealed interface QcRetryableAction {
    val orderId: String

    data class RecordQc(
        override val orderId: String,
        val request: RecordQualityCheckRequest
    ) : QcRetryableAction

    data class ResolveFinding(
        override val orderId: String,
        val request: ResolveQcFindingRequest
    ) : QcRetryableAction

    data class AcceptFinding(
        override val orderId: String,
        val request: AcceptQcFindingRequest
    ) : QcRetryableAction

    data class ConfirmPacking(
        override val orderId: String
    ) : QcRetryableAction
}
