package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.production.CancelOrderHandoverRequest
import com.nizamkhadijah.laundrymanagement.domain.production.ExecuteOrderHandoverRequest

data class HandoverDraftItemInputUiState(
    val orderItemId: String,
    val serviceNameSnapshot: String,
    val unitCodeSnapshot: ServiceUnitCode,
    val totalOrderedQuantity: Int,
    val totalHandedOverQuantity: Int,
    val remainingQuantity: Int,
    val isSelected: Boolean,
    val quantityInput: String
)

data class ExecuteHandoverDialogState(
    val orderId: String,
    val orderNumber: String,
    val paymentStatus: PaymentStatus,
    val isPartialHandoverEnabled: Boolean,
    val idempotencyKey: String,
    val items: List<HandoverDraftItemInputUiState>,
    val recipientNameInput: String = "",
    val recipientRelationInput: String = "",
    val notesInput: String = "",
    val canUsePaymentOverride: Boolean = false,
    val paymentOverrideUsed: Boolean = false,
    val overrideReasonInput: String = "",
    val isConfirmationStep: Boolean = false,
    val hasSubmittedWithCurrentKey: Boolean = false,
    val validationError: String? = null,
    val isIdempotencyConflict: Boolean = false
)

data class CancelHandoverDialogState(
    val orderId: String,
    val handoverId: String,
    val handoverNumber: Long,
    val recipientSummary: String,
    val idempotencyKey: String,
    val reasonInput: String = "",
    val isConfirmationStep: Boolean = false,
    val hasSubmittedWithCurrentKey: Boolean = false,
    val validationError: String? = null,
    val isIdempotencyConflict: Boolean = false
)

sealed interface HandoverRetryableAction {
    val orderId: String

    data class Execute(
        override val orderId: String,
        val request: ExecuteOrderHandoverRequest
    ) : HandoverRetryableAction

    data class Cancel(
        override val orderId: String,
        val request: CancelOrderHandoverRequest
    ) : HandoverRetryableAction
}
