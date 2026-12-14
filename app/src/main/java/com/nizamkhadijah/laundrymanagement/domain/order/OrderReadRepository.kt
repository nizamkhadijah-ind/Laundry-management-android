package com.nizamkhadijah.laundrymanagement.domain.order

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

sealed interface OrderListResult {
    data class Success(val orders: List<OrderSummaryItem>) : OrderListResult
    data object UnauthenticatedSession : OrderListResult
    data object InvalidSession : OrderListResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : OrderListResult
}

interface OrderReadRepository {
    suspend fun listOrders(
        limit: Int = 50,
        offset: Int = 0
    ): OrderListResult
}
