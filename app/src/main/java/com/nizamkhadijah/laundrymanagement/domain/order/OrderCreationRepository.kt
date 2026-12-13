package com.nizamkhadijah.laundrymanagement.domain.order

/**
 * Single atomic order creation contract for B10–B12 (`orders`, `order_items`, `order_adjustments`)
 * orchestrating G3 document number allocation, H2 entitlement verification, conditional E11–E15
 * partner-credit gating, and A6 audit logging inside one caller-owned Room transaction.
 */
interface OrderCreationRepository {
    suspend fun createOrder(request: OrderCreateRequest): OrderCreationResult
}
