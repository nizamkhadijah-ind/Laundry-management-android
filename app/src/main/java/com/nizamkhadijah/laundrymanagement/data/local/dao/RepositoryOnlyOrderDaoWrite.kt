package com.nizamkhadijah.laundrymanagement.data.local.dao

/**
 * Opt-in marker restricting B10–B12 (`orders`, `order_items`, `order_adjustments`) DAO mutation
 * entrypoints strictly to the atomic order creation repository orchestrator.
 */
@RequiresOptIn(
    level = RequiresOptIn.Level.ERROR,
    message = "OrderDao write primitives are restricted to OrderCreationRepositoryImpl."
)
@Retention(AnnotationRetention.BINARY)
annotation class RepositoryOnlyOrderDaoWrite
