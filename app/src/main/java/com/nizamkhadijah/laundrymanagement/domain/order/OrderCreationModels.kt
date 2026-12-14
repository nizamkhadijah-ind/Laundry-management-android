package com.nizamkhadijah.laundrymanagement.domain.order

import com.nizamkhadijah.laundrymanagement.domain.license.H2OrderCreateMode
import com.nizamkhadijah.laundrymanagement.domain.model.AllocatedDocumentNumber
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberDefaults
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.SequenceResetPolicy
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceAdditionalFee
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceItem
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceVariant

enum class OrderStatus {
    RECEIVED,
    IN_PROGRESS,
    READY_FOR_HANDOVER,
    PARTIALLY_HANDED_OVER,
    HANDED_OVER,
    CANCELLED;

    companion object {
        fun fromStorage(value: String): OrderStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status pesanan tidak dikenali: $value")
    }
}

enum class PaymentStatus {
    UNPAID,
    PARTIAL,
    PAID;

    companion object {
        fun fromStorage(value: String): PaymentStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status pembayaran tidak dikenali: $value")
    }
}

enum class OrderAdjustmentType {
    DISCOUNT,
    ADDITIONAL_FEE,
    PRICE_CORRECTION;

    companion object {
        fun fromStorage(value: String): OrderAdjustmentType =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tipe penyesuaian pesanan tidak dikenali: $value")
    }
}

enum class OrderAdjustmentCalculationType {
    FIXED,
    PERCENTAGE;

    companion object {
        fun fromStorage(value: String): OrderAdjustmentCalculationType =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tipe kalkulasi penyesuaian tidak dikenali: $value")
    }
}

enum class OrderAdjustmentDirection {
    ADD,
    DEDUCT;

    companion object {
        fun fromStorage(value: String): OrderAdjustmentDirection =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Arah penyesuaian tidak dikenali: $value")
    }
}

sealed interface OrderItemWeightInput {
    data class Grams(val actualWeightGrams: Long) : OrderItemWeightInput
    data class KilogramsText(val rawKilograms: String) : OrderItemWeightInput
}

data class OrderManualPriceOverrideInput(
    val overrideUnitPrice: Long,
    val reason: String,
    val approvedByUserId: String? = null
)

data class OrderManualAdjustmentInput(
    val adjustmentType: OrderAdjustmentType,
    val calculationType: OrderAdjustmentCalculationType,
    val calculationValue: Long,
    val direction: OrderAdjustmentDirection? = null,
    val reason: String,
    val approvedByUserId: String? = null
)

data class OrderCreateItemInput(
    val serviceId: String,
    val variantId: String? = null,
    val quantity: Long = 1L,
    val weightInput: OrderItemWeightInput? = null,
    val manualPriceOverride: OrderManualPriceOverrideInput? = null,
    val selectedServiceFeeIds: List<String> = emptyList(),
    val excludedOptionalAutoFeeIds: List<String> = emptyList(),
    val manualAdjustments: List<OrderManualAdjustmentInput> = emptyList()
)

data class OrderCreateRequest(
    val businessId: String,
    val customerId: String,
    val idempotencyKey: String,
    val items: List<OrderCreateItemInput>,
    val selectedOrderFeeIds: List<String> = emptyList(),
    val excludedOptionalAutoOrderFeeIds: List<String> = emptyList(),
    val manualOrderAdjustments: List<OrderManualAdjustmentInput> = emptyList(),
    val estimatedCompletionAtUtcMillis: Long? = null,
    val notes: String? = null,
    val centralLicenseId: String? = null,
    val numberPrefix: String? = null,
    val numberPaddingLength: Int = DocumentNumberDefaults.ORDER_DEFAULT_PADDING_LENGTH,
    val numberResetPolicy: SequenceResetPolicy = DocumentNumberDefaults.ORDER_DEFAULT_RESET_POLICY
)

data class ValidatedManualPriceOverride(
    val overrideUnitPrice: Long,
    val reason: String,
    val approvedByUserId: String?
)

data class ValidatedManualAdjustment(
    val adjustmentType: OrderAdjustmentType,
    val calculationType: OrderAdjustmentCalculationType,
    val calculationValue: Long,
    val direction: OrderAdjustmentDirection,
    val reason: String,
    val approvedByUserId: String?
)

data class ValidatedOrderCreateItem(
    val serviceId: String,
    val variantId: String?,
    val quantity: Int,
    val actualWeightGrams: Int?,
    val manualPriceOverride: ValidatedManualPriceOverride?,
    val selectedServiceFeeIds: List<String>,
    val excludedOptionalAutoFeeIds: List<String>,
    val manualAdjustments: List<ValidatedManualAdjustment>
)

data class ValidatedOrderCreationInput(
    val businessId: String,
    val customerId: String,
    val idempotencyKey: String,
    val items: List<ValidatedOrderCreateItem>,
    val selectedOrderFeeIds: List<String>,
    val excludedOptionalAutoOrderFeeIds: List<String>,
    val manualOrderAdjustments: List<ValidatedManualAdjustment>,
    val estimatedCompletionAtUtcMillis: Long?,
    val notes: String?,
    val centralLicenseId: String?,
    val numberPrefix: String?,
    val numberPaddingLength: Int,
    val numberResetPolicy: SequenceResetPolicy,
    val canonicalPayloadJson: String,
    val payloadHash: String
) {
    fun requiresManualAdjustmentAuthority(): Boolean {
        return items.any { it.manualPriceOverride != null || it.manualAdjustments.isNotEmpty() } ||
            manualOrderAdjustments.isNotEmpty()
    }
}

data class ResolvedOrderItemMaster(
    val item: ValidatedOrderCreateItem,
    val service: ServiceItem,
    val variant: ServiceVariant?,
    val appliedServiceFees: List<ServiceAdditionalFee>
)

data class CalculatedAdjustmentPlan(
    val orderItemIndex: Int?,
    val adjustmentType: OrderAdjustmentType,
    val persistedCalculationType: OrderAdjustmentCalculationType,
    val persistedCalculationValue: Long,
    val calculatedAmount: Long,
    val direction: OrderAdjustmentDirection,
    val serviceAdditionalFeeId: String?,
    val feeCodeSnapshot: String?,
    val feeNameSnapshot: String?,
    val calculationTypeSnapshot: String?,
    val calculationValueSnapshot: Long?,
    val calculationBaseAmountSnapshot: Long?,
    val reason: String?,
    val approvedByUserId: String?
)

data class CalculatedOrderItemPlan(
    val serviceId: String,
    val serviceNameSnapshot: String,
    val serviceCodeSnapshot: String,
    val unitCodeSnapshot: ServiceUnitCode,
    val variantId: String?,
    val variantNameSnapshot: String?,
    val quantity: Int,
    val actualWeightGrams: Int?,
    val billableWeightGrams: Int?,
    val unitPrice: Long,
    val basePriceSnapshot: Long,
    val pricingFormulaSnapshot: String,
    val lineSubtotal: Long,
    val lineDiscount: Long,
    val lineAdditionalFee: Long,
    val lineTotal: Long,
    val itemAdjustments: List<CalculatedAdjustmentPlan>
)

data class CalculatedOrderPlan(
    val items: List<CalculatedOrderItemPlan>,
    val orderAdjustments: List<CalculatedAdjustmentPlan>,
    val allAdjustments: List<CalculatedAdjustmentPlan>,
    val subtotal: Long,
    val discountTotal: Long,
    val additionalFeeTotal: Long,
    val grandTotal: Long
)

data class CreatedOrderItem(
    val id: String,
    val businessId: String,
    val orderId: String,
    val serviceId: String,
    val serviceNameSnapshot: String,
    val serviceCodeSnapshot: String,
    val unitCodeSnapshot: ServiceUnitCode,
    val variantId: String?,
    val variantNameSnapshot: String?,
    val quantity: Int,
    val actualWeightGrams: Int?,
    val billableWeightGrams: Int?,
    val unitPrice: Long,
    val basePriceSnapshot: Long,
    val pricingFormulaSnapshot: String,
    val lineSubtotal: Long,
    val lineDiscount: Long,
    val lineAdditionalFee: Long,
    val lineTotal: Long,
    val createdAt: Long
)

data class CreatedOrderAdjustment(
    val id: String,
    val businessId: String,
    val orderId: String,
    val orderItemId: String?,
    val adjustmentType: OrderAdjustmentType,
    val calculationType: OrderAdjustmentCalculationType,
    val calculationValue: Long,
    val calculatedAmount: Long,
    val adjustmentDirection: OrderAdjustmentDirection,
    val serviceAdditionalFeeId: String?,
    val feeCodeSnapshot: String?,
    val feeNameSnapshot: String?,
    val calculationTypeSnapshot: String?,
    val calculationValueSnapshot: Long?,
    val calculationBaseAmountSnapshot: Long?,
    val reason: String?,
    val approvedByUserId: String?,
    val createdByUserId: String,
    val createdAt: Long
)

data class CreatedOrder(
    val id: String,
    val businessId: String,
    val customerId: String,
    val orderNumber: String,
    val idempotencyKey: String,
    val payloadHash: String,
    val orderStatus: OrderStatus,
    val paymentStatus: PaymentStatus,
    val subtotal: Long,
    val discountTotal: Long,
    val additionalFeeTotal: Long,
    val grandTotal: Long,
    val estimatedCompletionAt: Long?,
    val actualCompletedAt: Long?,
    val handedOverAt: Long?,
    val notes: String?,
    val createdByUserId: String,
    val createdAt: Long,
    val updatedAt: Long,
    val items: List<CreatedOrderItem>,
    val adjustments: List<CreatedOrderAdjustment>
)

enum class OrderAuthFailureReason {
    UNAUTHENTICATED_SESSION,
    INVALID_SESSION,
    TENANT_MISMATCH,
    PERMISSION_DENIED,
    APPROVAL_REQUIRED
}

enum class OrderEntitlementFailureReason {
    LICENSE_MISSING,
    LICENSE_INVALID,
    LICENSE_EXPIRED,
    ORDER_CREATE_DISABLED,
    PARTNER_PROFILE_MISSING,
    PARTNER_PROFILE_INACTIVE,
    PARTNER_RULE_UNAVAILABLE,
    PARTNER_RULE_UNCONTRACTED
}

enum class OrderTransactionFailureReason {
    G3_ALLOCATION_FAILED,
    CREDIT_LEDGER_FAILED,
    CREDIT_RECONCILIATION_FAILED,
    INVARIANT_MISMATCH,
    INVALID_STATE,
    PERSISTENCE_FAILED
}

sealed interface OrderCreationResult {
    data class Created(
        val order: CreatedOrder,
        val allocatedNumber: AllocatedDocumentNumber,
        val entitlementMode: H2OrderCreateMode
    ) : OrderCreationResult

    data class IdempotentReplay(
        val order: CreatedOrder
    ) : OrderCreationResult

    data class IdempotencyConflict(
        val businessId: String,
        val idempotencyKey: String,
        val existingOrderId: String,
        val message: String
    ) : OrderCreationResult

    data class ValidationFailure(
        val field: String?,
        val message: String
    ) : OrderCreationResult

    data class AuthorizationFailure(
        val reason: OrderAuthFailureReason,
        val message: String
    ) : OrderCreationResult

    data class EntitlementFailure(
        val reason: OrderEntitlementFailureReason,
        val message: String
    ) : OrderCreationResult

    data class InsufficientCredit(
        val message: String,
        val evaluatedAtUtcMillis: Long
    ) : OrderCreationResult

    data class TransactionFailure(
        val reason: OrderTransactionFailureReason,
        val message: String
    ) : OrderCreationResult
}
