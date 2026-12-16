package com.nizamkhadijah.laundrymanagement.domain.order

import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode

data class OrderSummaryItem(
    val id: String,
    val businessId: String,
    val customerId: String,
    val customerName: String?,
    val customerNumber: String?,
    val orderNumber: String,
    val orderStatus: OrderStatus,
    val paymentStatus: PaymentStatus,
    val itemCount: Int,
    val subtotal: Long,
    val discountTotal: Long,
    val additionalFeeTotal: Long,
    val grandTotal: Long,
    val notes: String?,
    val createdAt: Long
)

data class OrderDetailItem(
    val id: String,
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
    val lineSubtotal: Long,
    val lineDiscount: Long,
    val lineAdditionalFee: Long,
    val lineTotal: Long,
    val createdAt: Long
)

data class OrderDetailAdjustment(
    val id: String,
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

data class OrderDetail(
    val id: String,
    val businessId: String,
    val orderNumber: String,
    val orderStatus: OrderStatus,
    val paymentStatus: PaymentStatus,
    val createdAt: Long,
    val estimatedCompletionAt: Long?,
    val actualCompletedAt: Long?,
    val handedOverAt: Long?,
    val notes: String?,
    val customerId: String,
    val customerName: String?,
    val customerNumber: String?,
    val subtotal: Long,
    val discountTotal: Long,
    val additionalFeeTotal: Long,
    val grandTotal: Long,
    val items: List<OrderDetailItem>,
    val adjustments: List<OrderDetailAdjustment>
)

sealed interface OrderListResult {
    data class Success(val orders: List<OrderSummaryItem>) : OrderListResult
    data object UnauthenticatedSession : OrderListResult
    data object InvalidSession : OrderListResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : OrderListResult
}

sealed interface OrderDetailResult {
    data class Success(val detail: OrderDetail) : OrderDetailResult
    data object OrderNotFound : OrderDetailResult
    data object UnauthenticatedSession : OrderDetailResult
    data object InvalidSession : OrderDetailResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : OrderDetailResult
}

interface OrderReadRepository {
    suspend fun listOrders(
        limit: Int = 50,
        offset: Int = 0
    ): OrderListResult

    suspend fun getOrderDetail(orderId: String): OrderDetailResult
}
